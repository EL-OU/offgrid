# Building and installing OFFGRID

## Requirements
* Android Studio Ladybug (2024.2) or newer, **or** command-line: JDK 17+ and the Android SDK
  (platform 35, build-tools 35).
* Internet access **once**, to download Gradle 8.11.1 and dependencies. The app itself never needs it.

## Open in Android Studio
1. *File → Open…* → select the `offgrid/` folder.
2. Let Gradle sync (it creates `local.properties` with your SDK path).
3. Pick the `app` run configuration and a connected phone → **Run**.

## Command line

```bash
cd offgrid
echo "sdk.dir=$ANDROID_HOME" > local.properties      # if not created by Android Studio
./gradlew :core:test                                   # JVM tests for the networking core
./gradlew :app:assembleDebug                           # debug APK
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (package `app.echostone.debug`, so it can
sit next to a release build).

## Release APK (signed)

1. Create a signing key once (keep it safe — updates must be signed with the same key):
   ```bash
   keytool -genkeypair -v -keystore offgrid-release.jks -alias offgrid -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Create `offgrid/keystore.properties` (git-ignored):
   ```properties
   storeFile=/absolute/path/offgrid-release.jks
   storePassword=...
   keyAlias=offgrid
   keyPassword=...
   ```
3. Build:
   ```bash
   ./gradlew :app:assembleRelease      # → app/build/outputs/apk/release/app-release.apk
   ./gradlew :app:bundleRelease        # → .aab for Google Play
   ```
   Release builds are minified with R8 (`app/proguard-rules.pro` keeps BouncyCastle and SQLCipher).

## Installing on phones

**With a cable (adb):**
```bash
adb devices                                   # each phone must show "device"
adb -s <serial> install -r app-debug.apk      # repeat per phone
```

**Without a computer, phone to phone** (useful in the field): send the APK file via any
offline method (e.g. Android's Quick Share / Nearby Share works without internet), open it,
and allow "Install unknown apps" for the app that opened it.

## First launch on each phone
1. Go through the three welcome screens.
2. Tap **Grant permissions** — Nearby devices (Bluetooth), Nearby Wi-Fi devices, Notifications.
   On Android 10–12 the system calls the Bluetooth permission "Location"; it is required there.
3. Choose a display name (or anonymous mode).
4. **Settings → Battery → Allow background running**, plus the vendor battery manager on
   Xiaomi/Huawei/Oppo/Vivo/Samsung ("No restrictions" / "Unrestricted"), otherwise the OS may
   pause the mesh with the screen off.
5. Keep Bluetooth on. Wi-Fi does **not** need to be connected to any network, but must be
   switched on for Wi-Fi Direct / Aware.

## Troubleshooting
| Symptom | Check |
|---|---|
| "Permission needed" on Network tab | Settings → Apps → OFFGRID → Permissions → Nearby devices = Allow |
| Phones never see each other | Bluetooth on both; screens on for the first discovery; < 10 m apart; try toggling Bluetooth |
| BLE "advertising failed (code 1/2)" | Phone's BLE controller is busy/limited; reboot Bluetooth; some cheap phones cannot advertise — they can still connect *to* others |
| Wi-Fi Direct never links | Wi-Fi switched on; accept the system "invitation" dialog on the other phone; turn off hotspot |
| Wi-Fi Aware "not supported" | Expected on phones without NAN hardware; BLE and Wi-Fi Direct still work |
| Mesh stops in background | Battery optimisation (see step 4) |

## Signed release builds on GitHub
Add these 4 repository secrets once (GitHub → repo → Settings → Secrets and variables → Actions):
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Every push to `main` then also
publishes `EchoStone-N-release.apk` (minified, signed) next to the debug APK on the Releases page.
