# OFFGRID testing

Testing happens at three levels. Level 1 has been run; levels 2 and 3 need Android hardware.

| Level | What | Where | Status |
|---|---|---|---|
| 1 | Protocol, crypto, router (real `MeshNode`s over simulated links) | JVM, `./gradlew :core:test` | **27/27 pass**, repeated runs, at a simulated 250 KB/s per link |
| 2 | Keystore, SQLCipher/Room store, crypto on ART, router on Room | Phone/emulator, `./gradlew :app:connectedDebugAndroidTest` | Written, **not yet run** |
| 3 | Real radios between physical phones | Field protocol below | **Not yet run** |

## Level 1 — automated core tests

`core/src/test/kotlin/app/offgrid/core/`

| Test | Requirement it proves |
|---|---|
| `twoDevicesCommunicateDirectly` | Direct A↔B messaging, SENT + DELIVERED (signed ACK), reply path |
| `multiHopChainAtoD_relaysCannotRead` | A→B→C→D delivery, hop count 3, ACK returns to A, relays never surface plaintext, ACK purges relay copies |
| `relayStoredCopyIsCiphertextOnly` | Relay's stored copy contains no plaintext and cannot be opened with the relay's key |
| `storeAndForward_offlineRecipientGetsMessageWhenReachable` | Recipient offline → B carries the message → B meets D → delivered → ACK reaches A later |
| `duplicatePreventionInARing` | Each node receives a flooded packet exactly once in a cycle |
| `ttlLimitsPropagationRadius` | TTL=2 reaches 2 hops and stops |
| `messageExpiresWhenNeverDelivered` | Expiry purges the packet and reports FAILED |
| `replayViaInjectionIsDropped` | Same packet injected 3× (including with bumped hop count) is delivered once |
| `tamperedPacketIsRejectedByRelay` | One flipped payload byte → rejected ("bad signature") |
| `fileTransferResumesAfterDisconnection` | 41-chunk file, link cut mid-transfer, reconnect, only missing chunks flow, SHA-256 matches |
| `congestion_manyMessagesAllDeliveredExactlyOnce` | 300 messages over 2 hops, no loss, no duplicates, all ACKed |
| `sosOvertakesBulkFileTraffic` | SOS raised behind 3.6 MB of queued file chunks overtakes them (priority queue) |
| `groupMessagesReadableOnlyByMembers` | Group invite over 1:1 sealed messages; non-member relay forwards but can't read |
| `announcesBuildTopologyAndNames` | Topology map and names learned from signed multi-hop announces; RTT measured |
| `anonymousModeHidesNameAndStaysOneHop` | Anonymous: no name, announce not propagated beyond 1 hop |
| `rejectedConnectionIsNotUsed` | "Reject" in the connection prompt really prevents the link |
| `duplicateLinksCollapseToOne` | Both phones dialling simultaneously → one link survives on both sides |
| `relayDisabledDoesNotCarryTrafficButStillRelaysSos` | "Relay for others" off: no relaying except SOS |
| `CryptoAndProtocolTest` (9 tests) | Sealed box, forged identity binding, safety number symmetry, signature covers payload/lifetime/sender, expiry/clock-skew, codecs (incl. Arabic text), handshake key agreement, forged HELLO rejected, replayed link frame rejected |

## Level 2 — on-device instrumented tests

```bash
adb devices                                  # one phone or emulator
./gradlew :app:connectedDebugAndroidTest
```
`app/src/androidTest/.../OnDeviceTests.kt`: Keystore wrapping is stable across instances;
BouncyCastle + AES-GCM work on ART; SQLCipher DB opens and the Room `PacketStore` keeps the
atomic duplicate check; two routers on Room stores deliver a message over a link.

## Level 3 — physical multi-device field protocol

### Equipment
* **Minimum 4 Android phones** (Android 10+), ideally from ≥ 2 vendors (e.g. Pixel + Samsung + Xiaomi).
* Labels A, B, C, D. Debug build installed on all. All have Bluetooth ON.
* **Mobile data OFF, Wi-Fi not connected to any network, SIM optional** — verify by opening a web page: it must fail.
* Optional: `adb logcat -s OffgridBle OffgridP2p OffgridAware` on a laptop for diagnostics.

Record for every test: phone models + Android versions, distances, pass/fail, time to deliver.

### T1 — Two devices, direct
1. A and B within 2 m. Open the **Nearby** tab on both.
2. ✅ Within 30 s each lists the other under "Connected now" with a quality reading (RTT in ms, RSSI in dBm).
3. A taps B → sends "T1". ✅ B gets it; A's tick goes ⏱ → ✓ → ✓✓ (delivered).
4. B replies. ✅ A receives.
5. Walk B away until the link drops (note the distance). ✅ Nearby shows 0 connected; send from A → stays ⏱.
6. Walk back. ✅ Message delivers automatically and turns ✓✓.

### T2 — Multi-hop chain A → B → C → D
Place phones in a line so that **only neighbours** are in range: A–B–C–D, ~20–30 m apart
outdoors or one room apart through walls. Confirm on A's Nearby tab that only B is "Connected
now", and that C/D appear under "Reachable through the mesh" (after ≤ 2 min).
1. Add D as contact on A (Nearby → D, or paste D's contact code).
2. A sends "T2 via mesh" to D. ✅ D receives it; the bubble shows "via 3 hops"; A gets ✓✓.
3. On B and C: ✅ no notification, no conversation, nothing readable (relays only).
4. **Mesh map** on A: ✅ shows A–B direct and C, D as multi-hop.

### T3 — Recipient offline, delivery after reconnection
1. Turn **D's Bluetooth off**.
2. A sends 3 messages to D. ✅ They reach ✓ (sent into mesh) but not ✓✓.
3. Wait 2 min, then turn D's Bluetooth on. ✅ All 3 arrive in order of sending time; A gets ✓✓ on all.
4. Variant (data mule): A and B together, A sends to D, B walks to D (A–D never in range). ✅ D receives; when B returns to A, A gets ✓✓.

### T4 — Disconnection during file transfer
1. A and B direct. A sends a ~10 MB video to B (Wi-Fi Direct, if it links, is much faster than BLE).
2. At ~40 % on B's progress bar, turn A's Bluetooth **and** Wi-Fi off for 60 s.
3. ✅ Progress freezes, nothing restarts from 0. Turn radios back on.
4. ✅ Transfer continues from where it stopped and completes; the video plays; no "damaged" warning (SHA-256 verified).
5. Repeat by **force-stopping** the app on B mid-transfer (bitmap persistence). ✅ Resumes after reopening.

### T5 — Network congestion
1. A, B, C in a chain. A sends a 20 MB file to C **and** while it is transferring, sends 20 text messages to C.
2. ✅ Texts arrive while the file is still in progress (texts are high priority, chunks low).
3. Press SOS on A during the transfer. ✅ C (and B) get the SOS alert within seconds, before the file finishes.
4. Network tab on B: ✅ "Relayed for others" increases; "Duplicates dropped" may increase; "Rejected" stays ~0.

### T6 — Encryption & authentication
1. **Safety numbers:** open A's contact for B and B's for A. ✅ Identical 40-digit numbers. Mark verified → ✅ shield icon.
2. **Relay can't read:** on relay B, use `adb shell run-as app.offgrid.debug ls databases` — DB is SQLCipher; `sqlite3` cannot open it without the key.
3. **Impersonation:** wipe D (Settings → Erase all data) and reinstall; D gets a new identity. ✅ On A, the "new D" is a *different* contact/ID and the safety number changes — old conversation is not hijacked.
4. **Block:** A blocks B. ✅ A refuses B's links (Network → Nearby no longer lists B); messages from B are dropped.
5. **Ask before connecting:** enable on A; bring a new phone E. ✅ A shows an accept/reject prompt; Reject → E never appears as connected.

### T7 — Emergency mode
1. Enable "Attach my GPS location" on A (grant location). Go outdoors for a GPS fix.
2. Long-press SOS on A. ✅ Every phone in the chain (including D, 3 hops away) gets an alarm-style notification;
   the Emergency screen shows message, hops, battery, coordinates; tapping coordinates opens an offline map app (if installed).
3. Turn location toggle off and repeat. ✅ Alert has no coordinates.

### T8 — Background & battery
1. All phones: lock screen, wait 15 min, then send A→D through the chain.
2. ✅ Delivered. If not, record vendor/model — apply BUILD.md "Battery" steps and retest.
3. Note battery drain per hour with the mesh idle (expected: low single-digit % per hour; BLE scanning is the main cost).

### T9 — Languages / RTL
Settings → Language → العربية. ✅ Layout mirrors (back arrows, bubbles, navigation), all text Arabic. Repeat for Français.

### Results template
```
Test | Phones (model/Android) | Distance/layout | Result | Time to deliver | Notes
T1   | Pixel 7 (14) ↔ A54 (14) | 2 m            | PASS   | 1.2 s           |
```
