# Publishing Echo Stone on Google Play

This is the step-by-step checklist, plus the exact answers for each Play Console form.
Everything in the repo is already set up for Play's current rules (checked December 2026):

| Requirement | Status in this repo |
|---|---|
| Target Android 16 (API 36) – required for new apps and updates from 31 Aug 2026 | `targetSdk = 36`, `compileSdk = 36` |
| 16 KB memory page support on 64-bit devices | SQLCipher 4.6.1 and CameraX 1.4.0 ship 16 KB-aligned libraries; CI fails the build if any `.so` isn't aligned (`scripts/check_16kb.py`) |
| Android App Bundle (.aab) | CI builds `EchoStone-N-release.aab` when signing secrets exist |
| Increasing versionCode | `versionCode = 1000 + GitHub run number`, automatic |
| No restricted battery permission | `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` removed; app opens the system battery settings instead |
| Minified release build tested | CI installs the R8-minified release build on an emulator, walks through it, and fails on a crash |
| Privacy policy | `docs/privacy.html` → https://el-ou.github.io/offgrid/privacy.html |
| Store text EN / FR / AR | `store/listing.md` |
| Icon 512×512, feature graphic 1024×500, 8 phone screenshots (9:16) | `store/graphics/`, `store/screenshots/` |

---

## Step 1 – Turn on signed release builds (5 min)

In GitHub: **EL-OU/offgrid → Settings → Secrets and variables → Actions → New repository secret**. Add the 4 values from the `SIGNING-README.txt` file you received:

| Name | Value |
|---|---|
| `KEYSTORE_BASE64` | contents of `KEYSTORE_BASE64.txt` |
| `KEYSTORE_PASSWORD` | the store password |
| `KEY_ALIAS` | `echostone` |
| `KEY_PASSWORD` | the key password |

Then **Actions → Build APK → Run workflow**. The new release `build-N` will contain `EchoStone-N-release.aab`. That `.aab` is the file you upload to Play.

**Keep `echostone-release.jks` and its passwords backed up in 2 places.** With Play App Signing (the default), this key becomes your *upload key*. If you lose it, Google can reset it, but that takes a support request.

## Step 2 – Turn on the privacy policy page (1 min)

GitHub repo → **Settings → Pages → Source: Deploy from a branch → Branch `main`, folder `/docs` → Save**.
After about a minute, https://el-ou.github.io/offgrid/privacy.html should open. Put your support email in section 8 if you want one listed there.

## Step 3 – Developer account

1. Sign up at https://play.google.com/console ($25 one-time fee, identity verification).
2. **Personal account created after 13 Nov 2023?** You must run a **closed test with at least 12 testers who stay opted in for 14 days in a row** before you can apply for production. Plan for this: it's the longest step. **Organization accounts** (with a D-U-N-S number) are exempt.

## Step 4 – Create the app

Play Console → **Create app**:
- App name: `Echo Stone: Offline Chat` · Default language: English (United States)
- App or game: **App** · Free or paid: **Free**
- Accept the declarations.

## Step 5 – App content (Policy → App content)

### Privacy policy
`https://el-ou.github.io/offgrid/privacy.html`

### Ads
**No, my app does not contain ads.**

### App access
**All functionality is available without special access.** (There are no logins.) Add this note for reviewers:
> Echo Stone needs a second phone running Echo Stone nearby to exchange messages. On a single device you can still create a profile, open the Campfire, Settings, SOS screen, QR code, outdoor tools and team channels.

### Content rating (IARC questionnaire)
- Category: **Communication / social**
- Violence, sexual content, profanity, drugs, gambling: **No**
- **Users can interact or exchange content: Yes** (chat, photos, voice, video)
- Shares the user's location with other users: **Yes** (SOS and the optional location sharing)
- Digital purchases: **No**
Expected result: around Teen / PEGI 12, because of user-to-user contact.

### Target audience
**18+** (or 13+ at the lowest). Don't select under-13 age groups: open chat with strangers nearby would bring in the Families policy.

### News app
**No.**

### Data safety
Google says data sent off the device but readable only by the sender and recipient because of end-to-end encryption doesn't need to be declared. Private messages, files, calls and shared locations in Echo Stone are end-to-end encrypted. But a few items are broadcast **readable** to phones nearby, so the honest, safe answer is to declare them:

- **Does your app collect or share any of the required user data types?** → **Yes**
- **Is all of the user data collected by your app encrypted in transit?** → **No** (display name, Campfire posts and SOS are signed but readable by nearby users)
- **Do you provide a way for users to request that their data is deleted?** → **Yes** (in-app deletion, clear data or uninstall; nothing is held on a server)

Data types to tick (for each: **Collected: Yes · Shared: No · Processed ephemerally: No · Optional (users can choose) · Purpose: App functionality**):

| Data type | Why |
|---|---|
| Personal info → **Name** | Display name broadcast to nearby users |
| Location → **Precise location** | Included in SOS alerts sent to nearby users. Optional |
| Messages → **Other in-app messages** | Public Campfire channel posts |

Don't tick: photos, audio, files, contacts, device IDs, analytics or crash data. These are either end-to-end encrypted or never leave the phone, and there are no SDKs collecting them.

### Government apps, financial features, health
**No** for all.

### Foreground service declaration (Android 14+)
The manifest declares `connectedDevice`, `microphone` and `camera`. For each one, Play asks for a description and a video link. Record a 30–60 s screen video (upload as an unlisted YouTube video) showing each one:

| Type | What to write |
|---|---|
| **Connected device** | “Keeps Bluetooth LE / Wi-Fi Direct / Wi-Fi Aware links to nearby phones open so offline messages and SOS alerts can be received and relayed. Users start it by opening the app; a persistent notification shows the number of connected phones and has a Stop button.” |
| **Microphone** | “Used only during a voice or video call the user started or accepted, so the call continues when the screen is off or the user switches apps.” |
| **Camera** | “Used only during a video call the user started or accepted, so the video keeps streaming while the call is active.” |

### Full-screen intent (Android 14+)
Declare **Calling** (incoming voice and video calls) and note that it is also used for incoming SOS alerts.

### Location permission
Echo Stone asks for foreground location only (no background location), so no extra location declaration should be needed. If Play asks, explain: “Required by Android for Wi-Fi Direct / Wi-Fi Aware peer discovery on Android 10–12, and used for SOS and user-initiated location sharing.”

## Step 6 – Store listing (Grow → Store presence → Main store listing)

- Copy the text from `store/listing.md` (EN). Add FR and AR via **Manage translations**.
- App icon: `store/graphics/icon-512.png`
- Feature graphic: `store/graphics/feature-1024x500.png`
- Phone screenshots: `store/screenshots/phone-01.png` … `phone-08.png`
- Category: **Communication** · Contact email: required

## Step 7 – Closed test (personal accounts: 12 testers × 14 days)

1. **Test and release → Testing → Closed testing → Create track** (for example “Friends”).
2. Add testers by email list or a Google Group; Play gives you an opt-in link to share.
3. Upload `EchoStone-N-release.aab` → release name auto-fills → **Roll out**.
4. At least **12 testers must opt in and stay in for 14 consecutive days.** Ask them to really use it in pairs (it's a mesh app: two phones in a room). Feedback from this helps your production application.
5. After 14 days: **Dashboard → Apply for production**, then answer the questions about your test.

Tip: run an **internal test** (up to 100 testers, available within minutes, no review) first, to check the Play-signed build works.

## Step 8 – Production

**Production → Create new release** → upload the newest `.aab` → release notes from `store/listing.md` → **Review → Start rollout**. A staged rollout of 20% → 100% is a good idea for a first release. The first review usually takes a few days.

## Every later update

Push to `main` → CI builds a new `.aab` with a higher versionCode automatically → upload it to a track. Before 31 Aug each year, check Play's new target API requirement and bump `targetSdk`.

## Things a reviewer may flag, and the answer

- **“App doesn't work”**: reviewers often test on one device. The App access note above explains why, and what works on one phone.
- **Background battery use**: the app no longer requests a battery-optimization exemption directly; Settings just opens the system battery screen.
- **SOS wording**: the listing says clearly that SOS does **not** contact emergency services. Keep that wording.
