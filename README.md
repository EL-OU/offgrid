# Echo Stone

*Your crew, no signal needed.* Echo Stone keeps small teams talking where there is no network —
campers and hikers in the hills, coworkers on an office floor without Wi-Fi, staff at a festival.
Like a voice echoing through a cave, messages bounce stone to stone (phone to phone).

**Features:** encrypted 1:1 and group chat · public **Campfire** channel for everyone nearby ·
1-to-1 **video & voice calls** between phones in range · hold-to-talk **walkie-talkie** ·
**Pebble** sticker pack (14 original stickers) · **nudges** · photos, video, files with resume ·
**SOS** with GPS · mesh map · English / Français / العربية.

**Team & fun:** message reactions and replies · status/mood · Pebble, Office and Outdoor sticker packs (animated) ·
tic-tac-toe and rock-paper-scissors · polls · shared to-do lists · pinned announcements with read count ·
team channels you join with a code.
**Outdoor:** friends radar (opt-in live location, compass + distance) · meet-up points with a compass arrow ·
check-in timer that alerts your crew · battery saver.
**Security:** app lock (fingerprint/PIN) · QR-code contacts · disappearing messages · signed release builds.


Decentralised, encrypted messaging for Android that works **with no internet, no mobile
data, no Wi-Fi router and no server**. Phones talk directly over Bluetooth LE, Wi-Fi Direct
and Wi-Fi Aware, and relay each other's encrypted messages hop by hop (A → B → C → D).
Messages for people who are out of range are stored and delivered when a path appears.

| | |
|---|---|
| Language / UI | Kotlin, Jetpack Compose (Material 3), MVVM, Clean Architecture |
| Min / target SDK | Android 10 (API 29) / Android 15 (API 35) |
| Radios | BLE advertising + L2CAP CoC · Wi-Fi Direct (TCP) · Wi-Fi Aware (NAN data path) |
| Crypto | Ed25519, X25519, HKDF-SHA256, AES-256-GCM (BouncyCastle + platform JCA) |
| Storage | Room on SQLCipher; keys wrapped by the Android Keystore |
| Languages | English, Français, العربية (RTL) |
| Cloud / Firebase | none |

## Project layout

```
core/   Pure Kotlin: crypto, wire protocol, mesh router, file chunking. 27 JVM tests.
app/    Android: radios, foreground service, encrypted DB, Compose UI (10 screens).
docs/   ARCHITECTURE · BUILD (APK + install) · TESTING · LIMITATIONS
```

## Quick start

```bash
./gradlew :core:test            # protocol, crypto & multi-hop simulation tests (no phone needed)
./gradlew :app:assembleDebug    # APK → app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Install on **at least two phones** (three or more to see relaying), open OFFGRID on each,
grant the permissions, and they will find each other within ~10–30 s.

See **docs/BUILD.md** for release signing, and **docs/TESTING.md** for the physical multi-device
test plan. **docs/LIMITATIONS.md** lists what is not implemented yet and what was not verified.


## Publishing on Google Play
See [docs/PLAY_STORE.md](docs/PLAY_STORE.md) for the step-by-step checklist, form answers and store assets (`store/`). Privacy policy: [docs/privacy.html](https://el-ou.github.io/offgrid/privacy.html).
