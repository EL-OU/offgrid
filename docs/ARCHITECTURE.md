# OFFGRID — Technical Architecture

## 1. Goals and honest constraints

OFFGRID lets Android phones exchange messages, files and SOS alerts with **no internet,
no cellular, no Wi-Fi router and no server**. Every phone is a peer. Messages travel
over short radio links (Bluetooth LE, Wi-Fi Direct, Wi-Fi Aware) and are **relayed hop by
hop** by other OFFGRID phones, and **carried** by phones that move (store-and-forward).

Physical facts the design respects:

| Link | Typical range (open air) | Real throughput | Notes |
|---|---|---|---|
| BLE advertising/scan | 10–50 m (more with BLE 5 Coded PHY on supporting phones) | n/a (discovery) | Works on all Android 10+ phones |
| BLE L2CAP CoC stream | 10–40 m | ~20–150 KB/s | Android 10+ (API 29). Vendor quality varies |
| Wi-Fi Direct (TCP) | 30–100 m | 1–20 MB/s | Connection may need a one-time user confirmation dialog on some vendors |
| Wi-Fi Aware (NAN, TCP) | 30–100 m | 1–20 MB/s | Only on phones with `FEATURE_WIFI_AWARE` (Pixel, many Samsung). Android 10+ data path |

Bluetooth does **not** have unlimited range. Distance is covered only by **multi-hop**
relaying through participating devices, or by **physically carrying** messages.

## 2. Module layout (Clean Architecture)

```
offgrid/
├── core/                 Pure Kotlin/JVM. No Android imports. Fully unit-tested.
│   ├── util/             Binary encoding (ByteWriter/ByteReader), hex
│   ├── crypto/           Ed25519, X25519, HKDF-SHA256, AES-256-GCM, sealed boxes, identity
│   ├── protocol/         Mesh packet format, link frames, payloads (announce, SOS, content)
│   ├── mesh/             SecureSession (link handshake), MeshNode (router), stores, events
│   ├── files/            Chunking, assembly with bitmap (resume), SHA-256 verification
│   └── group/            Group key encryption
└── app/                  Android (Kotlin, Jetpack Compose, MVVM)
    ├── security/         Android Keystore master key, key wrapping, DB passphrase
    ├── data/db/          Room + SQLCipher (encrypted). Entities, DAOs
    ├── data/             Room-backed PacketStore & IdentityDirectory; repositories
    ├── transport/        BLE discovery + L2CAP, Wi-Fi Direct, Wi-Fi Aware → FrameLink
    ├── service/          Foreground MeshService (connectedDevice), notifications
    ├── location/         One-shot GPS for SOS (only when the user taps share-location)
    ├── media/            Voice recorder (AAC)
    └── ui/               Compose screens + ViewModels (one per screen)
```

Dependency rule: `ui → (viewmodels) → repositories → core`. Transports only produce
`FrameLink`s; the router never knows which radio a link uses except for preference.

## 3. Identity and keys

* Each install generates an **Ed25519 signing key** and an **X25519 key-agreement key**.
* `NodeId = SHA-256(Ed25519 public key)[0..16]` (128-bit, shown as hex).
* `PublicIdentity = (signPub, dhPub, binding)`, `binding = Ed25519-sign("echostone/id/v1" ‖ dhPub)`,
  so nobody can attach a different encryption key to someone's identity.
* Private keys are wrapped with an AES-256-GCM key that lives in the **Android Keystore**
  (hardware-backed where available) and never leave the device.
* **Safety number**: 40 digits derived from both signing keys. Users compare in person
  to mark a contact *verified* (protects against a malicious first contact / MITM).

## 4. Link layer (one radio hop)

Every radio connection is turned into a `FrameLink` (length-prefixed frames, max 96 KB).
`SecureSession` then runs an authenticated handshake:

1. Both sides send `HELLO = (PublicIdentity, ephemeral X25519 pub, 16-byte nonce, Ed25519 sig)`.
2. Each side verifies the signature and the identity binding.
3. `shared = X25519(myEphemeral, peerEphemeral)`;
   `keys = HKDF(shared, salt = SHA-256(HELLO_low ‖ HELLO_high), "echostone/link/v1")` → two
   directional AES-256-GCM keys (forward secret per link).
4. Both send an encrypted `CONFIRM(transcript hash)`. Wrong keys → link dropped.
5. Every following frame: `counter(8) ‖ AES-GCM(key, nonce=counter, aad=counter)`. Counters
   must strictly increase → **replay/reorder on the link is rejected**.

Then the connection gate runs: blocked nodes are refused, and if the user enabled
"Ask before connecting", the UI shows an **accept/reject request**.

## 5. Mesh packets (end to end)

```
version u8 | type u8 | flags u8 | ttl u8 | hops u8 | id[16] | srcKey[32] | dst[16]
createdAt i64 | expiresAt i64 | payloadLen i32 | payload | signature[64]
```

* `signature = Ed25519(srcKey, everything except ttl/hops)`. **Every node verifies every
  packet**, so relays cannot modify content, sender, recipient, or lifetime.
* `ttl` (max 16) is decremented at each hop; `expiresAt` is signed and capped at 7 days.
* Types: `ANNOUNCE` (presence + keys + neighbour list), `DIRECT` (1:1, sealed), `ACK`
  (signed delivery receipt), `GROUP` (group-key encrypted), `SOS` (intentionally readable
  by everyone, signed).
* **DIRECT payload** = sealed box to the recipient's X25519 key:
  `ephPub ‖ nonce ‖ AES-GCM(HKDF(X25519(eph, recipient)), aad = id‖srcKey‖dst)`.
  Inside: the sender's `PublicIdentity` + application content. **Relays see only the
  routing header (sender id, recipient id, size, time) — never content or keys.**

### Anti-replay / duplicate prevention
* Each node persists a *seen-table* of packet ids until expiry (+1 h).
* Packets dated > 5 min in the future, expired, or with lifetime > 7 days are rejected.
* App database has a unique index on message id (second line of defence).

## 6. Routing: epidemic store-and-forward with acknowledgements

Inspired by DTN/Serval/Briar's approach — robust when the topology is unknown and changing.

1. **New packet** (own or received & valid & unseen) → stored → queued to every neighbour
   that does not already have it (except the one it came from).
   *Optimisation*: if the recipient is a direct neighbour, it is sent only there.
2. **New link** → both sides exchange an **inventory** (`INV`: ids held); each requests
   (`REQ`) what it has not seen. This is how messages reach people who were offline, and
   how a phone carried across town delivers what it picked up (data mule).
3. **ACK** packets travel back to the sender; every relay that verifies an ACK (signed by
   the original recipient) **deletes its stored copy** ("vaccine"), stopping further spread.
4. **Expiry**: stored packets are purged at `expiresAt`; the sender's UI marks them failed.
5. **Quota**: relay storage is capped (default 64 MB); lowest-priority/oldest relayed
   packets are evicted first; your own unsent messages are never evicted.

### Congestion control
Each neighbour has two pull-based queues (HIGH: SOS, ACK, ANNOUNCE, text; LOW: file chunks).
The writer always drains HIGH first, and pulls packet bodies from the store only when the
socket is ready, so a large file never blocks an SOS and nothing is silently dropped.

### Delivery status
`QUEUED` (stored, no neighbour yet) → `SENT` (handed to at least one neighbour) →
`DELIVERED` (signed ACK from recipient) — or `FAILED` (expired without ACK).

## 7. Files, voice, images, video
* Files ≤ 25 MB are split into 24 KB chunks; each chunk is its own sealed DIRECT packet.
* A `FileOffer` carries name, MIME type, size, chunk count and SHA-256.
* The receiver writes chunks into place and keeps a **bitmap**; chunks that did not
  arrive are delivered automatically after reconnection (they stay in the sender's store
  until ACKed) → **transfers resume**, they never restart from zero.
* The whole file is verified with SHA-256 before being shown.

## 8. Groups
* Creator generates a random 256-bit group key and sends a `GroupInvite` (sealed, 1:1)
  to each member.
* Group messages are `GROUP` packets flooded through the mesh, encrypted with
  AES-GCM(groupKey) and signed by the sender. Non-members relay but cannot read.
* Limitation: no automatic key rotation when a member leaves (create a new group).

## 9. Emergency (SOS)
* SOS packets are **signed but not encrypted** (anyone must be able to read them), have
  max TTL, a 6-hour lifetime, and HIGH priority on every hop.
* Location is attached only if the user explicitly enables "Attach my location" and
  grants permission. One GPS fix is taken; no background tracking.
* SOS notifications use a dedicated high-importance channel.

## 10. Discovery details
* **BLE**: each phone advertises the OFFGRID service UUID with service data
  `[proto version][L2CAP PSM (2 bytes)][8-byte rotating token]`. Scanners connect an
  insecure L2CAP channel to the PSM; identity is only revealed inside the encrypted-
  handshake transcript. The token rotates every 15 minutes (and in anonymous mode the
  name is never broadcast).
* **Wi-Fi Direct**: peers advertise a DNS-SD service `_echostone._tcp`; the phone with the
  lower device address initiates; group owner listens on TCP 47321.
* **Wi-Fi Aware**: publish/subscribe `offgrid.mesh`; subscriber requests a NAN data path
  with PSK; TCP over IPv6 link-local on port carried in the network specifier.

## 11. Privacy
* No accounts, phone numbers, email, analytics, or cloud. No Firebase.
* Display name is optional; anonymous mode hides it and the neighbour list, and limits
  announcements to one hop.
* Location is never collected except a single fix attached to an SOS the user sends.
* Local database encrypted with SQLCipher (key in Android Keystore).

## 12. Known limitations (also in LIMITATIONS.md)
* No double-ratchet: compromise of a device's long-term key exposes past messages
  addressed to it that an attacker recorded. (Link layer is forward-secret.)
* Routing metadata (sender/recipient ids, timing, size) is visible to relays.
* Flooding scales to hundreds of nodes, not tens of thousands.
