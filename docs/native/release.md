# Releasing the native apps

The native iOS and Android apps ship from the same release as everything else. `deploy.sh` stamps their versions,
merging `dev` into `main` tags the release, and `release.yml` calls `native-release.yml`. That workflow builds the
iPhone app (with its watch app and extensions), the Mac Catalyst app, and the Android phone and Wear OS apps, signs
them, and uploads them to TestFlight and the Play internal track, using the release's CHANGELOG section as the notes.
The Wear OS bundle goes to Play's `wear:` form-factor track of the same name.

Pull requests that touch `ios/`, `android/`, the web's i18n JSON or the string export run `native-tests.yml`: the
native strings check, the Android unit tests and lint, and the iOS unit tests.

## Turning it on

The release jobs are off until the repository variable `NATIVE_RELEASE` is `true` (Settings → Secrets and variables →
Actions → Variables). Before turning it on:

1. Publish a release of the MapLibre Native fork and pin it (below). Done: `parchment-v13.8.0-transit.1-terrain.57`.
2. Add the secrets below.
3. Make sure the App Store Connect app `app.parchment` and the Play app `app.parchment` both exist. They do already,
   from the retired Tauri apps.

The Ressel build requires the `RESSEL_ANDROID_URL` and `RESSEL_APPLE_URL` secrets for the respective platforms.
Provide direct HTTPS downloads accessible to the existing CI identity. Pin the Android AAR digest in the workflow
and the lowercase SHA-256 of the Apple zip in the `RESSEL_APPLE_SHA256` repository variable. The zip must contain
`Ressel.xcframework/` at its root. The app links a static arm64 iOS framework, and the Mac build requires a separate
arm64 Catalyst slice. The phone includes CarPlay and the watch companion. The companion does not link the iOS SDK.
Use `platforms=ios` for an iOS-only SDK. The release runner defaults to `macos-26`. To pin another image and Xcode
installation set `IOS_RELEASE_RUNNER` and `IOS_RELEASE_DEVELOPER_DIR`.

To check a compiled iOS SDK before signing, select `ios-check` with `ressel` enabled and `upload` disabled.
Use a separate short-lived `RESSEL_APPLE_PROBE_URL` secret and `RESSEL_APPLE_PROBE_SHA256` variable. Remove both
after the fetch. The job verifies the digest and links Swift consumers for arm64 iOS and Simulator at deployment
targets 16 and 26. It does not check out the repository, use signing credentials, or publish build artifacts.
Use the same verified digest for the subsequent signed build.

Tagged native releases require Ressel. Android Ressel builds are restricted to Play internal testing. Leave
`NATIVE_PLAY_TRACK` unset or set to `internal`. The Actions artifact store never receives Ressel bundles.

## Testing builds

To send a branch to testers without a release, run **Native Release** from the Actions tab (or
`gh workflow run native-release.yml --ref <branch> -f upload=true`). It builds the same apps, uploads the iPhone and
Mac apps to TestFlight, where the Internal group gets every build, and the phone and Wear OS apps to Play's `internal`
and `wear:internal` tracks. It never submits anything for review. Leave `upload` off to build and sign everything
without uploading. Select `platforms=android` for both Play tracks or `phone` or `wear` for a single upload. The
Android job always verifies both bundles. Select `apple`, `ios` or `mac` for the corresponding Apple builds.
A dispatch on a release tag retains its version and release notes. A branch dispatch uses testing versions.
Testing builds do not need `NATIVE_RELEASE`. Clear `ressel` only for a MapLibre-only comparison build.

## Versions

`deploy.sh` stamps every app from one version:

| File | Field | Value for `0.28.11-1` |
|---|---|---|
| `ios/project.yml` | `MARKETING_VERSION` | `0.28.11` (the App Store takes no hotfix suffix) |
| `ios/project.yml` | `CURRENT_PROJECT_VERSION` | `10028111` |
| `android/app/build.gradle.kts` | `versionName` | `0.28.11-1` |
| `android/app/build.gradle.kts` | `versionCode` | `10028111` |
| `android/wear/build.gradle.kts` | `versionName` | `0.28.11-1` |
| `android/wear/build.gradle.kts` | `versionCode` | `20028111` (the phone's plus 10,000,000) |

The build number is `major·100000 + minor·1000 + patch·10 + hotfix` plus 10,000,000, and always at least one above
the number already stamped. CI treats that as a floor: `scripts/native/build-number.ts` raises it to one above the
highest build App Store Connect or Play already holds, so testing builds and releases share one increasing sequence.
Testing builds keep the stamped marketing version, and add `-testing.<run>` to Android's `versionName`. The offset keeps every native build above the builds the retired Tauri apps uploaded to
`app.parchment` on both stores, which used the formula without it. Play needs a distinct version code for each bundle
in one app, so the Wear OS app adds another 10,000,000.

## The map engine

Both apps link our MapLibre Native fork (`alexwohlbruck/maplibre-native`). Locally it comes from a sibling checkout's
`dist-parchment/`. CI downloads it from a GitHub release of the fork instead, through
`scripts/native/fetch-maplibre-native.sh` and the `.github/actions/maplibre-native` action, which caches it by version.

The version is `maplibre` in `android/gradle/libs.versions.toml`, and it picks the fork release tagged
`parchment-v<version>`. It is pinned to the engine's terrain releases: `13.8.0-transit.1-terrain.51` is the first
(`parchment-v13.8.0-transit.1-terrain.51`). A fork build without `VERSION_NAME` publishes `13.8.0-parchment.dev`, which
the app no longer reads: to try an unreleased engine locally, build it with `VERSION_NAME` set to the pinned version, or
pin `13.8.0-parchment.dev` while you work (it can't be downloaded, so CI skips the builds).

### What the fork must publish

For each version, a GitHub release on the fork tagged `parchment-v<version>` (for example
`parchment-v13.8.0-parchment.1`), with these assets:

| Asset | Contents | Made by |
|---|---|---|
| `MapLibre.xcframework.zip` | The iOS xcframework at the zip's root | `scripts/parchment/build-ios.sh --release` |
| `MapLibre.xcframework.zip.checksum` | Its SHA-256, as `swift package compute-checksum` prints | the same script |
| `maplibre-android-maven.zip` | A Maven repo with `org/maplibre/gl/android-sdk-opengl/<version>/` at the zip's root | `scripts/parchment/build-android.sh` with `VERSION_NAME=<version>`, release build type |

From the fork checkout:

```sh
version=13.8.0-parchment.1
scripts/parchment/build-ios.sh --release
VERSION_NAME=$version scripts/parchment/build-android.sh   # with its release build type and LTO on
(cd dist-parchment/android/maven && zip -qr ../maplibre-android-maven.zip org)
gh release create "parchment-v$version" --title "Parchment engine $version" \
  dist-parchment/ios/MapLibre.xcframework.zip \
  dist-parchment/ios/MapLibre.xcframework.zip.checksum \
  dist-parchment/android/maplibre-android-maven.zip
```

Then set `maplibre = "13.8.0-parchment.1"` in `libs.versions.toml`. To build locally against the same version, build
the fork with that `VERSION_NAME`, or download the release into the sibling checkout with
`scripts/native/fetch-maplibre-native.sh all ../maplibre-native`.

## What each build leaves out

- **CarPlay:** `scripts/strip-carplay.sh` removes the CarPlay scenes from the built Info.plist unless
  `PARCHMENT_CARPLAY` is `YES`, which only Simulator builds set. Once Apple grants
  `com.apple.developer.carplay-maps`, add it to the app's entitlements and set `PARCHMENT_CARPLAY: "YES"` for every
  SDK.
- **Push:** `PARCHMENT_PUSH` and `PARCHMENT_LOCATION_PUSH` stay `NO` until the capabilities are on the App IDs.
- **Location push:** the app doesn't embed `ParchmentLocationPush` until Apple grants
  `com.apple.developer.location.push`; re-add it to the app's dependencies in `ios/project.yml` then.

Every target that calls a required-reason API (UserDefaults, file dates, disk space, uptime) carries a
`PrivacyInfo.xcprivacy`; add the reason there when code starts using another one. Encryption is declared in
Info.plist (`ITSAppUsesNonExemptEncryption`, see [`store/export-compliance.md`](store/export-compliance.md)).

## Secrets

Add these under Settings → Secrets and variables → Actions → Secrets.

### iOS

| Secret | What it is |
|---|---|
| `APPLE_API_KEY` | The App Store Connect API key's ID |
| `APPLE_API_ISSUER` | The key's issuer ID |
| `APPLE_API_KEY_CONTENT` | The key file's contents, `-----BEGIN PRIVATE KEY-----` and all |
| `APPLE_CERTIFICATE_BASE64` | A `.p12` of the team's Apple Distribution identity, base64 |
| `APPLE_CERTIFICATE_PASSWORD` | The password set when exporting that `.p12` |

Automatic signing archives with a development identity before export re-signs for distribution. CI makes one per run
with `scripts/native/development-certificate.ts` and revokes it when the job ends, so no development `.p12` is stored.
`APPLE_MACOS_CERTIFICATE_*` holds a Developer ID identity from the retired Tauri app; the App Store builds don't use it.

**The API key.** App Store Connect → Users and Access → Integrations → App Store Connect API → Team Keys → generate a
key with the **Admin** role. Admin lets Xcode create provisioning profiles and use cloud-managed distribution
certificates. Download the `.p8` (it can only be downloaded once). The key ID is in the table, the issuer ID above it.

**The certificates.** Without them, Xcode's automatic signing creates certificates through the API key on every run,
and the team's certificate limit fills up. To avoid that: on a Mac signed in to the team, open Keychain Access, select
the "Apple Development" and "Apple Distribution" certificates for team QPNGAD5BD2 with their private keys, export
them as one `.p12` with a password, then `base64 -i Certificates.p12 | pbcopy`.

The archive signs with automatic signing, creating profiles for the app and its extensions (`app.parchment`,
`.kit`, `.widgets`, `.share`, `.location-push`, `.notification-service`, `.watchkitapp`,
`.watchkitapp.widgets`), for iOS and for Mac Catalyst. The Mac upload is a signed installer package, so the `.p12` should
also hold a "Mac Installer Distribution" identity. Each of those App IDs must exist with its
capabilities (App Groups `group.app.parchment`, Associated Domains, Keychain Sharing) in Certificates, Identifiers &
Profiles. Xcode registers missing ones, but a capability that needs Apple's approval, such as CarPlay navigation or
location push, has to be granted first.

### Android

| Secret | What it is |
|---|---|
| `ANDROID_UPLOAD_KEYSTORE_BASE64` | The Play upload keystore (`.jks`), base64 |
| `ANDROID_UPLOAD_KEYSTORE_PASSWORD` | The keystore's password |
| `ANDROID_UPLOAD_KEY_ALIAS` | The upload key's alias in it |
| `ANDROID_UPLOAD_KEY_PASSWORD` | The upload key's password |
| `ANDROID_GOOGLE_SERVICES_JSON` | Optional. `google-services.json` for push (FCM). Without it the build ships with push off |
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | The Play service account's JSON key |

**The upload key.** Play App Signing holds the key users' devices see; CI signs with the upload key Play has on record
for `app.parchment`. Use the existing one (Play Console → the app → Test and release → App integrity → App signing
shows its fingerprint), or create one and register it there with "Request upload key reset":

```sh
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
base64 -i upload.jks | pbcopy
```

The release build reads it from `PARCHMENT_UPLOAD_KEYSTORE`, `PARCHMENT_UPLOAD_KEYSTORE_PASSWORD`,
`PARCHMENT_UPLOAD_KEY_ALIAS` and `PARCHMENT_UPLOAD_KEY_PASSWORD`. Without them `bundleRelease` writes an unsigned
bundle. Passkeys check the app's signing certificate against `web/public/.well-known/assetlinks.json`, which must list
the Play app signing key's SHA-256.

**The service account.** Google Cloud console → IAM → Service accounts → create one, then Keys → Add key → JSON. In
the Play Console → Users and permissions → invite its email with "Release to testing tracks" (and "Release to
production" if `NATIVE_PLAY_TRACK` is ever `production`) for the app.

## Release notes

Testing builds say which branch and commit they came from; TestFlight's notes add the `[Unreleased]` section.
Releases get the newest released section of `CHANGELOG.md` as plain text, through `scripts/changelog.sh latest
--plain <limit>`, which keeps whole lines within the limit:

- TestFlight's "What to Test", 4000 characters, set after upload by `scripts/native/testflight-notes.ts` through the
  App Store Connect API. It waits up to 30 minutes for the build to appear.
- Play's "What's new", 500 characters. Put the notable changes first.

Until the apps ship, native-only bullets wait in [`release-notes-pending.md`](release-notes-pending.md) so web releases
don't announce them. Move them into `[Unreleased]` in the release that first turns on `NATIVE_RELEASE`.

## Running it again

A failed native job doesn't block the other release jobs. Re-run it from the workflow run, or dispatch Tag Release
with `force` for a version whose tag exists. An upload that already went through fails on the rerun, because the store
already has that build number; bump with `deploy.sh hotfix` instead.
