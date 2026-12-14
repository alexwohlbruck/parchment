# First store release: readiness (2026-12-13)

Branch `release/native-readiness`, off `feature/native-apps` at `ca79a98c3`. Nothing was uploaded and no store setting
was changed. The drafts beside this file are for Alex to review:
[listing](listing.md), [privacy](privacy.md), [export compliance](export-compliance.md),
[screenshots](screenshots.md), [release notes](release-notes-draft.md).

## Builds

Engine: `13.8.0-transit.1-terrain.54`. The fork release `parchment-v13.8.0-transit.1-terrain.54` has all three assets.
`fetch-maplibre-native.sh` downloaded and checksummed it, and its binaries match the local `dist-parchment` byte for
byte, Mac Catalyst slice included.

Toolchain: CI's `macos-26` image (2026-11-30) has Xcode 26.0.1 to 26.6, with **26.6 as the default** and no Xcode 27.
Locally the archive ran on Xcode 26.2; the code also builds on 27.1. The workflow doesn't pin a version, so CI uses
26.6, which wasn't run here. The iOS 26 SDK is still accepted by App Store Connect.

| Target | Local result | CI job |
|---|---|---|
| iPhone/iPad app | `xcodebuild archive` **succeeded** (Release, Xcode 26.2, API key) | Yes |
| Watch app + complications | In the archive, signed | Yes (embedded) |
| Widgets, Share, Notification Service, Location Push extensions | In the archive, signed | Yes (embedded) |
| App Intents | Built into `ParchmentKit`, no separate extension | Yes |
| App Store export | Provisioning **succeeded**: 7 App Store profiles created with Apple Distribution. Packaging then waited on a macOS keychain prompt for the distribution key and was stopped after 30 minutes. CI imports the `.p12` with a partition list, so it doesn't prompt | Yes |
| Mac Catalyst | **Not archived**: the disk was at 15 GB | **Added in this branch** |
| Android phone (`:app:bundleRelease`) | **Succeeded**. No upload keystore on this Mac, so the bundle was unsigned; a throwaway keystore proved the signing config signs it | Yes |
| Wear OS (`:wear:bundleRelease`) | **Succeeded**, signed the same way | **Added in this branch** |

The fixes on this branch came after the archive. They are covered by tests and `plutil`, not by a second archive,
because there wasn't disk to run one.

## Capabilities

Read from App Store Connect with the API key (read-only).

| App ID | On the App ID | Code needs | Status |
|---|---|---|---|
| `app.parchment` | App Groups, Associated Domains, Push, Access Wi-Fi, In-App Purchase | App Groups, Associated Domains (`map.parchment.app`), Keychain groups | OK. Push is on the App ID but off in the build (`PARCHMENT_PUSH: NO`) |
| `.widgets`, `.share`, `.notification-service` | App Groups | App Groups, Keychain groups | OK |
| `.location-push` | App Groups | `com.apple.developer.location.push` (needs Apple's approval) | Extension ships but stays unused until approved |
| `.watchkitapp`, `.watchkitapp.widgets` | App Groups | App Groups; Push for 31j sign-out | OK for this release. Push is missing on the watch App ID |
| CarPlay | Not granted | `carplay-maps` | **Now removed from device builds** (below) |
| Live Activities | Needs no capability (`NSSupportsLiveActivities`) | | OK |
| WeatherKit, HealthKit | Not used | | n/a |
| Background modes | `location`, `audio` (spoken guidance) in Info.plist | | App Review will ask for the reason for `location`, so put it in the review notes |

Associated domains: `map.parchment.app` serves the AASA (`applinks` and `webcredentials`) and it matches the repo.
`parchment.app` serves neither file, and the apps don't claim it.

Android: `map.parchment.app/.well-known/assetlinks.json` lists 3 SHA-256 fingerprints for `app.parchment`. One of
them (`FA:CA:…:71:42`) is this Mac's **debug** key. The other two (`9A:F8:…` and `21:08:…`) couldn't be checked
against Play's app signing key without Play Console access.

## Fixed on this branch

| Problem | Fix |
|---|---|
| No `PrivacyInfo.xcprivacy` anywhere. The app reads UserDefaults, file dates, free disk space and uptime, so App Store Connect rejects the upload (ITMS-91053) | Privacy manifests for the app, ParchmentKit (iOS and watch), the watch app and the location push extension |
| Export compliance unanswered on every build (`usesNonExemptEncryption: null`) | `ITSAppUsesNonExemptEncryption: false` (the app and the watch app), with the reasoning in [export-compliance.md](export-compliance.md) |
| The CarPlay scenes were in the release Info.plist (checked in the archive) without the entitlement | `scripts/strip-carplay.sh` removes them unless `PARCHMENT_CARPLAY` is `YES`, which only Simulator builds set; tested |
| The Mac build had no App Group, Keychain group or Associated Domains entitlement. Sign-in tokens are written to `<team>.app.parchment.shared`, which fails without the entitlement, so the Mac would lose its session; passkeys and widgets wouldn't work either | Added to `ios/Mac/*.entitlements` |
| The release workflow never built or uploaded the Mac app | It now archives for Mac Catalyst, uploads it and sets What to Test per platform (`testflight-notes.ts --platform`; tested) |
| The Wear OS app was never built or uploaded, and kept `versionCode 1` | `deploy.sh` stamps Wear OS at the phone's code + 10,000,000; CI builds `:wear:bundleRelease` and uploads it to `wear:<track>`; tested |

## Blockers

### Only Alex can do

1. **Privacy policy and support pages.** `parchment.app/privacy` and `/terms` return 404, and `map.parchment.app/privacy`
   is the web app's catch-all page. Both stores require a privacy policy URL; Play also needs a contact email. Sign-in
   already says users agree to both.
2. **Account deletion scope.** Nobody can delete their own account: `DELETE /users/:id` is admin-only and refuses your
   own id. Apple 5.1.1(v) and Play both require it, and Play wants a web deletion URL. Decide what deletion removes
   (encrypted data, shares, integrations, Polar, Quackback, logs), then an agent can build it.
3. **CI secrets and the flag:** `ASC_KEY_*`, `IOS_SIGNING_P12_BASE64` (add a *Mac Installer Distribution* identity
   for the Mac upload), the Play upload keystore and its passwords, `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON`,
   optionally `ANDROID_GOOGLE_SERVICES_JSON` (without it Android ships with push off), then `NATIVE_RELEASE=true`.
4. **Play Console:**
   - Turn on the Wear OS form factor.
   - Decide on Android Auto: opt in and pass the car quality review, or have an agent remove the car service from
     release builds.
   - Fill in the background location declaration (with a video), the foreground service declarations (`location`,
     `dataSync`), Data safety, content rating, target audience and app access (a demo account).
   - Confirm the app signing key's SHA-256 is one of the two non-debug fingerprints in `assetlinks.json`.
5. **App Store Connect:** age rating, categories, privacy labels, support and privacy URLs, review notes (background
   location and audio, a demo account that can sign in without email), and confirm the export compliance answer.
6. **Screenshots:** pick from [screenshots.md](screenshots.md). Missing: Mac at 16:10, the Play 1024×500 feature graphic,
   iPhone 6.9" (recommended) and Play 16:9 tablet. Every PNG needs re-saving without alpha, and the watch map shots
   show the debug tile grid.
7. **Review risks to decide:**
   - The in-app "Upgrade to Basic" leads to web checkout (Apple 3.1.1).
   - Reviews, map notes and Ask answers have no report or block action (Apple 1.2).
   - The licences for Open Landmarks and the Transitland feeds are unconfirmed, which matters for the content rights
     answer.
8. **Not blocking this release:** CarPlay approval, location push approval, Push on the watch App ID.
9. **A keychain prompt** may still be on screen from the stopped export ("codesign wants to use … Apple
   Distribution"). Deny it; nothing depends on it.

### Agents can fix

1. **Account deletion** (server, web, iOS, Android), once 2 above is decided.
2. **Report and block** for user content, if Alex wants it before review.
3. **`NSPrivacyCollectedDataTypes`** in `ios/Parchment/PrivacyInfo.xcprivacy`, once the privacy labels are final (it's
   empty now).
4. **Pin Xcode in CI** (`DEVELOPER_DIR` or `xcode-select` to 26.6 or 27.x), then run the Mac Catalyst archive and a
   full archive with this branch's fixes once there's 25 GB or more free.
5. **Drop the debug key from `assetlinks.json`** if the Play key check in 4 passes without it.
6. **Leave Android Auto out of release builds**, if that's Alex's call.
7. **Watch screenshots without the debug tile grid**, and Mac shots at 16:10.
