# Status, limitations and what is not implemented

This document is deliberately blunt. Read it before relying on OFFGRID in a real emergency.

## Verification status

| Part | Status |
|---|---|
| `:core` (crypto, protocol, router, store-and-forward, files, groups, SOS) | Compiled and **tested: 27 automated tests pass** on the JVM, with real routers on simulated bandwidth-limited links |
| `:app` (Android radios, service, DB, UI) | **Written but not yet compiled or run.** It was produced in an environment without the Android SDK. Expect a short round of compile fixes on first build in Android Studio (imports, API signatures) |
| Real radio behaviour (BLE L2CAP, Wi-Fi Direct, Wi-Fi Aware) | **Not yet tested on physical phones.** See docs/TESTING.md level 3 |

## Hardware and Android constraints (cannot be engineered away)
* **Range is physical.** BLE ≈ 10–40 m, Wi-Fi Direct/Aware ≈ 30–100 m in open air; walls, bodies
  and pockets cut that sharply. Long distance only through participating phones or by carrying messages.
* **BLE L2CAP CoC** (Android 10+) quality varies by vendor; some older/cheap phones cannot BLE-advertise
  (they can still connect to others). ~6 simultaneous BLE links per phone.
* **Wi-Fi Direct**: one group per phone → star clusters; some vendors show a system confirmation dialog
  the first time; it competes with a phone's hotspot and sometimes with normal Wi-Fi.
* **Wi-Fi Aware**: only on phones with NAN hardware (Pixel 2+, many Samsung flagships); usually 1–2
  concurrent data paths.
* **Background execution**: Doze and vendor battery managers (Xiaomi, Huawei, Oppo, Vivo, Samsung) can
  suspend the service. The app requests exemption, but some vendors need manual settings.
* **iOS is not supported** (Apple does not allow the needed background BLE/peer-to-peer behaviour).

## Security limitations
* **No forward secrecy end-to-end.** Messages are sealed to the recipient's long-term X25519 key (fresh
  ephemeral sender key per message). If a device's keys are stolen, previously recorded traffic addressed
  to it can be decrypted. (Each radio link *is* forward-secret.) A Double-Ratchet session layer is the
  recommended next step.
* **Metadata is visible to relays**: sender ID, recipient ID, size, timing (needed for routing).
* **Group keys are not rotated** when someone leaves — create a new group to remove a member.
* **Trust on first use**: the first key you receive for someone is trusted until you compare safety
  numbers in person.
* **SOS is plaintext by design** (signed, not encrypted) so anyone can help.
* **Flooding/DoS**: a malicious participant can flood the mesh with validly-signed junk; quotas and
  expiry limit damage but there is no per-sender rate limiting yet.
* The Wi-Fi Aware passphrase is a public constant; it only gates the data path — confidentiality and
  authentication come from OFFGRID's own handshake.
* Wi-Fi Direct server socket binds all interfaces (port 47321); unauthenticated peers are dropped at the handshake.
* No independent security audit has been performed.

## Notes on the v1.1 features
* **Database upgrades reset local data** (pre-1.0 setting `fallbackToDestructiveMigration`). Add real Room
  migrations before a public release.
* **Team channels** are protected only by name + join code: anyone who has both can read and post.
* **Live location** is opt-in per chat and time-limited; positions travel like messages (encrypted in private
  chats and groups, readable by everyone in the public Campfire).
* **Check-in timer** runs inside the mesh service; if Android kills the app the alert is sent when it restarts.
* **Announcement read counts** only count members who are your contacts (read receipts go back privately).
* **Signed release builds** need the 4 signing secrets in GitHub (see docs/BUILD.md); without them CI builds debug only.

## Not yet implemented
* Typing indicators.
* Delivery receipts inside groups (group messages show "sent into mesh" only).
* Routing optimisation beyond controlled flooding (e.g. spray-and-wait, link-state routes) — fine for
  hundreds of nodes, not tens of thousands.
* BLE Coded PHY (long range) and BLE 5 extended advertising.
* Message deletion for everyone, editing, reactions.
* Multi-device accounts / identity backup (by design there is no cloud; losing the phone loses the identity).
* Thumbnails for videos; in-app video player (videos open in the system player).
* Battery-adaptive scan duty cycling.
