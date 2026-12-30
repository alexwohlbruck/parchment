# Privacy disclosures draft

Draft answers for the App Store privacy details ("nutrition label") and the Google Play Data safety form for the first
native release of `app.parchment`: iOS, iPadOS, Mac Catalyst and watchOS on one App Store record, and Android phone,
tablet and Wear OS on one Play listing. Nothing here has been entered in App Store Connect or the Play Console.

Every answer comes from what the code sends off the device and what the server keeps, as of `release/native-readiness`
on 2026-12-13. It covers the hosted service (`api.parchment.app`, `map.parchment.app`). Users who point the app at
their own server are outside it.

Companions: [`listing.md`](listing.md), [`export-compliance.md`](export-compliance.md).

## Blockers

1. ~~No account deletion.~~ Built on `feature/store-musts`: **Settings → Account → Delete account** on web, iOS, Mac,
   Android and both watches, backed by `DELETE /users/me` after a passkey or emailed-code step-up. Play's deletion URL
   is the public page `https://map.parchment.app/delete-account`, which names the app, explains deleting in the app, on
   the web and by email, and lists what is deleted and kept. Its web link,
   `https://map.parchment.app/settings/account#delete-account`, sends a signed-out visitor to sign in with the hash
   kept, then scrolls to the section.
2. **No privacy policy URL.** Drafts are in [`privacy-policy.md`](privacy-policy.md) and
   [`terms-of-service.md`](terms-of-service.md), served at `/privacy` and `/terms` only in development or when a build
   sets `VITE_LEGAL_PAGES=true`. They go live once Alex sets the effective dates, settles the EU/UK note, and sets the
   flag. `/delete-account` is always routed.
3. **`PrivacyInfo.xcprivacy` declares no collected data.** `ios/Parchment/PrivacyInfo.xcprivacy` has an empty
   `NSPrivacyCollectedDataTypes`. Fill it in to match the label below before submitting.

## How the data moves

- **Parchment's server is the only first party.** Both apps talk to `api.parchment.app` with a session bearer token
  and a `User-Agent` of `Parchment/<version> (<OS> <version>; <model>)`. Map styles, glyphs and sprites come from
  `map.parchment.app`. Basemap vector tiles go through the server's `/proxy/barrelman`.
- **The server calls data providers with its own keys.** It sends them search text, coordinates and route points,
  never a user id, email or the user's IP. They act as service providers.
- **No analytics, crash reporting, ads or tracking SDKs.** There is no Sentry, Crashlytics, Firebase Analytics,
  MetricKit upload, IDFA, App Tracking Transparency or Android Advertising ID. Android includes only
  `firebase-messaging` from Firebase.
- **Server logs.** Every request gets an OpenTelemetry span with method, URL (sensitive query keys redacted, but search
  text and coordinates kept), user agent and request id. There is no user id on spans. Failed (4xx/5xx) and slow
  (over 3 s) requests are also logged with user id, client IP, user agent, query and the redacted request body. Both
  go to Axiom in production, kept up to 30 days (assumed; see open question 2).
- **End-to-end encryption.** Much of the user's private data is sealed on the device under keys from the identity
  seed. The server stores only ciphertext. See [End-to-end encrypted data](#end-to-end-encrypted-data).

## App Store privacy details

**Tracking:** No. No data is used to track users, and the app makes no tracking-domain requests.

All collected data is used for **App Functionality** only. Nothing is used for Third-Party Advertising, Developer's
Advertising or Marketing, Analytics or Product Personalization. Server telemetry is for keeping the service running
and fast, which Apple counts as App Functionality.

| Data type | Collected | Linked to user | Tracking | Purposes | What it is |
|---|---|---|---|---|---|
| **Contact Info** · Name | Yes | Yes | No | App Functionality | Optional first and last name (`users.first_name`, `last_name`). Shown to friends and on shares |
| **Contact Info** · Email Address | Yes | Yes | No | App Functionality | Required. Sign-in codes, invitations, friends finding each other. Also passed to the feedback board when the user sends feedback |
| **Contact Info** · Phone Number | No | | | | No phone field anywhere |
| **Contact Info** · Physical Address | Yes | Yes | No | App Functionality | Home, Work and other saved places outside private collections are stored in cleartext with their address (`bookmarks.address`, `preset_type`) |
| **Contact Info** · Other User Contact Info | No | | | | |
| **Health & Fitness** | No | | | | No HealthKit or Health Connect. Motion type and battery level go only to the user's own Dawarich server, never to Parchment |
| **Financial Info** | No | | | | No in-app purchases. Subscriptions are bought on the web through Polar |
| **Location** · Precise Location | Yes | Yes | No | App Functionality | Coordinates sent for search near you, directions, departures, weather and Ask. Kept linked in: saved places (cleartext collections), vehicles' last parked spot (`user_vehicles.last_known_lat/lng`), shared trip links (`planned_trips`, 30 days), failure logs. Not kept: friend sharing and device locations (end-to-end encrypted), location history (goes to the user's own Dawarich) |
| **Location** · Coarse Location | Yes | Yes | No | App Functionality | Same paths when the user grants approximate location only. IP addresses are not turned into locations |
| **Sensitive Info** | No | | | | |
| **Contacts** | Yes | Yes | No | App Functionality | The in-app friends list: friend handles, invitations and shares (`friendships`, `friend_invitations`, `shares`). The device address book is not read. The system contact picker hands back one postal address the user picks, which is used as a destination like typed text (`ContactPicker.swift`, `ContactAddressPicker.kt`) |
| **User Content** · Emails or Text Messages | No | | | | |
| **User Content** · Photos or Videos | Yes | Yes | No | App Functionality | Optional profile photo (`POST /users/me/avatar`) and up to 4 screenshots attached to feedback. Both are stored as public files |
| **User Content** · Audio Data | No | | | | No microphone use. `/speech` is text-to-speech of guidance instructions |
| **User Content** · Gameplay Content | No | | | | |
| **User Content** · Customer Support | Yes | Yes | No | App Functionality | Feedback posts (title, body, screenshots) go to the Quackback board with the user's name and email |
| **User Content** · Other User Content | Yes | Yes | No | App Functionality | Places in cleartext collections and their bookmarks, cleartext canvas and layer bodies, cleartext route geometry, OpenStreetMap edits and notes, Ask questions (processed by the AI model; not stored by Parchment unless the encrypted history is on), Mangrove place reviews (published by the user to Mangrove's public network) |
| **Browsing History** | No | | | | |
| **Search History** | Yes | Yes | No | App Functionality | Search text is sent to the server and to search providers. Saved search history is end-to-end encrypted, but query strings are kept in request traces and, for failed requests, in logs with the user id. See open question 2 |
| **Identifiers** · User ID | Yes | Yes | No | App Functionality | Account id, federation handle (`alias@server`), public keys |
| **Identifiers** · Device ID | Yes | Yes | No | App Functionality | App-generated device id (`devices.id`), APNs and FCM push tokens (`push_tokens`), Firebase installation id (FCM SDK) |
| **Purchases** | No | | | | The apps read subscription status but don't collect purchases. iOS and Android locked features say "Available on Parchment Basic" with no link |
| **Usage Data** · Product Interaction | Yes | Yes | No | App Functionality | Monthly Ask question, token and cost counts per user (`ask_usage`) for plan allowances. Request traces record which endpoints are called |
| **Usage Data** · Advertising Data | No | | | | |
| **Usage Data** · Other Usage Data | No | | | | |
| **Diagnostics** · Crash Data | No | | | | No crash reporter. Apple's and Google's own opt-in crash reports don't count |
| **Diagnostics** · Performance Data | Yes | Yes | No | App Functionality | Request durations and slow-request logs |
| **Diagnostics** · Other Diagnostic Data | Yes | Yes | No | App Functionality | Failure logs with user agent (device model, OS and app version), client IP and request; `devices.platform`, `form_factor`, `app_version`, `os_version` |
| **Other Data** | Yes | Yes | No | App Functionality | Vehicles (type, energy, name), app preferences synced to the account (`user_preferences`: language, units, navigation and Ask settings) |

**Collected** is Apple's sense: sent off the device and kept longer than it takes to answer the request.
Everything collected is linked: it's either stored against the user id or can be tied to the account in logs.

### Not collected (end-to-end encrypted)

Apple lets you leave out data that the developer can't read. Each item below is sealed on the device and stored on
the server only as ciphertext:

| Data | Stored as | Sealed on device by |
|---|---|---|
| Live location shared with friends | `encrypted_locations.encrypted_location` (per friend, ECIES) | `ios/Parchment/services/friends/LocationBroadcaster.swift`, `LocationShareService.swift`; `android/.../stores/friends/FriendLocationsStore.kt` |
| Each device's own location, battery and name (Lookout → Devices) | `devices.encrypted_location`, `encrypted_info` | `ios/Parchment/services/devices/DevicesService.swift`, `lib/devices/Devices.swift` |
| Saved trips (door-to-door records) | `saved_trips.metadata_encrypted`, `body_encrypted` | Always encrypted (`server/src/schema/saved-trips.schema.ts`) |
| Names, descriptions and icons of collections, routes and canvases | `*.metadata_encrypted` | Always encrypted for routes (`routes.schema.ts`); for collections and canvases under the private scheme |
| Places in private collections | `encrypted_points` | `user-e2ee` scheme (`server/src/services/library/encrypted-points.service.ts`) |
| Recent places and search history | Personal blobs `recent-places`, `search-history` | `ios/Parchment/services/identity/PersonalBlobService.swift`, `android/.../services/identity/PersonalBlobService.kt` (spec 13d) |
| Ask conversation history | Personal blob, kept 30 days by default | `ios/Parchment/stores/ask/AskHistoryStore.swift` |
| Integration credentials (Dawarich address and token, OpenRouter key, OSM) | Personal blob `integration-config:*` | Spec 18, `user-e2ee` integrations |
| Shared collections, routes and maps | `shares.encrypted_data`, `incoming_shares.encrypted_data` | Spec 13g |
| Master key backups | `wrapped_master_keys.wrapped_km` (wrapped under a passkey PRF key) | Spec 13i |

Two cases are not collected by Parchment because they never reach it:

- **Location history** goes straight from the phone to the user's own Dawarich server (`LocationRecordingStore.swift`,
  `DawarichUploader.kt`). Timeline reads pass through the server without being stored (spec 18).
- **Map tiles, imagery and photos** fetched straight from third parties (below) carry only the device IP and the tile
  or image being viewed.

### Third parties that receive data

None of these is a tracking or advertising partner.

| Party | From | Receives | Linked to user |
|---|---|---|---|
| OpenRouter, and the model provider it routes to (default `anthropic/claude-haiku-5.5`) | Server | Ask questions, earlier turns, map centre and time zone, the place asked about, tool results including saved places and vehicles. Every request sends `provider: { data_collection: "deny", zdr: true }` | No user id sent; server's key, or the user's own key |
| Google Maps/Places, Foursquare, Geoapify, Nominatim, Overpass | Server | Search text, coordinates, place ids | No |
| GraphHopper, Geoapify (routing) | Server | Route origin, destination and waypoints | No |
| Transitland, OpenWeatherMap, OpenAQ, NASA FIRMS | Server | Coordinates or areas | No |
| LiteAPI, SerpApi | Server | Hotel searches: area, dates, guest count | No |
| Axiom | Server | Traces and failure logs (see *How the data moves*) | Failure logs carry the user id |
| Polar (billing, web only) | Server | User id and email at checkout | Yes |
| Resend (email) | Server | Email address, sign-in codes, invitations, report alerts to admins | Yes |
| Apple Push Notification service, Firebase Cloud Messaging | Server and device | Push token, generic alert text. No names or places | Device token only |
| Mapillary (Meta) | Device | Image ids, and coordinates with a 30 m radius for nearby images | No |
| Mangrove | Device | Reviews the user writes, with the place's name and coordinates, under the user's Mangrove identity | User's own Mangrove account; user-initiated |
| DiceBear (`api.dicebear.com`) | Device | The user's alias as the avatar seed, when no photo is set | Alias in the URL |
| Mapterhorn, USGS National Map, EOX (Sentinel-2) | Device | IP and tile coordinates (terrain and imagery) | No |
| Wikimedia, Foursquare CDN, Google (photo redirect), Mapillary CDN | Device | IP and the image URL of the place being viewed | No |
| Hugging Face (iOS only) | Device | One-time download of the on-device voice model; IP only | No |
| User's own Dawarich, user-added canvas sources | Device | Location history; tile requests | User-controlled |

Self-hosted, so not third parties: Pelias (address search), MOTIS and Valhalla (routing), Barrelman (map engine) and
Quackback (feedback board). Namecheap is only the domain registrar and receives no user data.

### Third-party SDKs

| SDK | Platform | Collects |
|---|---|---|
| GRDB 7.12.0 | iOS | Nothing. Local SQLite. Ships its own privacy manifest |
| FluidAudio (via `Packages/NeuralVoices`) | iOS | Nothing sent. Downloads models from Hugging Face; speech runs on device. No privacy manifest |
| Clipper2 (`Packages/Clipper2`) | iOS | Nothing. Geometry |
| MapLibre Native (our fork) | Both | No telemetry. Fetches the style's sources only |
| `firebase-messaging` (BoM 34.0.0) | Android, Wear OS | Firebase installation id and FCM token. No Analytics; delivery-metrics export is off (not set) |
| `play-services-location`, `-wearable`, `-code-scanner`, `credentials-play-services-auth` | Android | Google Play services. Code scanning runs on device |
| OkHttp, Coil, Room, Tink, JTS, ZXing, AndroidX | Android | Nothing |

## Google Play Data safety

### Overview questions

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all of the user data collected by your app encrypted in transit? | Yes. Android blocks cleartext traffic except `localhost` and the emulator host (`res/xml/network_security_config.xml`). iOS ATS allows only `localhost` |
| Which account creation methods does your app support? | Email (one-time code) and passkeys. No social sign-in |
| Do you provide a way for users to request that their data is deleted? | Yes. In the app (Settings → Account → Delete account) and on the web |
| Delete account URL (App content → Data deletion) | `https://map.parchment.app/delete-account` |
| Data shared with third parties | None. Every recipient above is a service provider acting for Parchment, or the transfer is one the user starts (Mangrove reviews, Dawarich, OpenStreetMap edits), which Play doesn't count as sharing |
| Independent security review | No |

End-to-end encrypted data is left out of the form, as Play's guidance allows; same list as the App Store's
*Not collected* table.

### Data types

"Collected" is Yes and "Shared" is No for every row below. "Processed ephemerally" is No for all of them, because logs
keep request data (open question 2).

| Category | Data type | Required or optional | Purposes |
|---|---|---|---|
| Location | Approximate location | Optional (the app works without location) | App functionality |
| Location | Precise location | Optional | App functionality |
| Personal info | Name | Optional | App functionality, Account management |
| Personal info | Email address | Required | App functionality, Account management, Developer communications (sign-in codes, invitations) |
| Personal info | User IDs | Required | App functionality, Account management |
| Personal info | Address | Optional (Home, Work and saved places) | App functionality |
| Photos and videos | Photos | Optional (profile photo, feedback screenshots) | App functionality, Account management |
| Contacts | Contacts | Optional (in-app friends list; not the address book) | App functionality |
| App activity | App interactions | Required (Ask usage counts, request traces) | App functionality |
| App activity | In-app search history | Optional | App functionality |
| App activity | Other user-generated content | Optional (saved places, routes, canvases, Ask questions, feedback, OSM edits) | App functionality |
| App info and performance | Diagnostics | Required | App functionality |
| App info and performance | Other app performance data | Required (request durations) | App functionality |
| Device or other IDs | Device or other IDs | Required (device id, FCM token, Firebase installation id) | App functionality |

**Not collected:** Phone number, race and ethnicity, political or religious beliefs, sexual orientation, other
personal info, all financial info, health and fitness, emails, SMS, other in-app messages, audio, files and docs,
calendar, installed apps, other actions, web browsing history, crash logs.

Ask chats could also fit "Other in-app messages". They're filed as user-generated content because they're questions to
an assistant, not messages between people.

## Evidence

- **API clients:** `ios/ParchmentKit/lib/api/ApiClient.swift`, `ios/ParchmentKit/lib/api/ServerPreset.swift`,
  `ios/ParchmentKit/lib/AppInfo.swift` (User-Agent); `android/core/src/main/java/app/parchment/lib/api/ApiClient.kt`.
- **Tiles through the server:** `web/scripts/export-map-styles.ts`, `ios/Parchment/services/map/BasemapStyleService.swift`,
  `android/app/.../lib/mapstyle/StylePlaceholders.kt`.
- **Dependencies:** `ios/project.yml` (packages), `ios/Packages/NeuralVoices/Package.swift`,
  `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `android/wear/build.gradle.kts`.
- **Permissions:** `ios/project.yml` (usage descriptions: location, camera for QR, motion; no microphone, contacts or
  photos permission), `android/app/src/main/AndroidManifest.xml`, `android/wear/src/main/AndroidManifest.xml` (no
  `AD_ID`, no `READ_CONTACTS`, no `RECORD_AUDIO`).
- **Privacy manifests:** `ios/Parchment/PrivacyInfo.xcprivacy`, `ios/ParchmentKit/`, `ios/ParchmentLocationPush/`,
  `ios/ParchmentWatch/` (required-reason APIs only).
- **Account fields:** `server/src/schema/users.schema.ts`.
- **Cleartext places and addresses:** `server/src/schema/library.schema.ts` (`bookmarks`, `server-key` scheme).
- **Vehicles:** `server/src/schema/user-vehicles.schema.ts`.
- **Trip links:** `server/src/schema/planned-trips.schema.ts`, `PLANNED_TRIP_TTL_MS` in
  `server/src/controllers/directions/directions.controller.ts`.
- **Friends:** `server/src/schema/friendships.schema.ts`, `friend-invitations.schema.ts`, `shares.schema.ts`.
- **Devices and push:** `server/src/schema/devices.schema.ts`, `push-tokens.schema.ts`;
  `ios/Parchment/services/devices/PushRegistration.swift` (push is off: `PARCHMENT_PUSH: "NO"` in `ios/project.yml`);
  `android/app/.../services/devices/PushRegistration.kt`.
- **Preferences:** `server/src/schema/user-preferences.schema.ts`.
- **Ask:** `server/src/services/integrations/openrouter/openrouter-integration.ts`,
  `server/src/services/ask/ask-agent.service.ts`, `ask-library-tools.ts`, `server/src/schema/ask-usage.schema.ts`.
- **Logs and traces:** `server/src/middleware/logger.middleware.ts`, `server/src/lib/logging/redact.ts`,
  `server/src/lib/http/client-ip.ts`, `server/src/services/integrations/observability.service.ts`.
- **Feedback:** `server/src/controllers/system/feedback.controller.ts`, `server/src/services/system/feedback.service.ts`,
  `server/src/services/integrations/quackback/`; `ios/Parchment/services/feedback/FeedbackService.swift`,
  `android/app/.../components/feedback/FeedbackDialog.kt`.
- **Avatar:** `ios/Parchment/services/user/UserService.swift` (`users/me/avatar`);
  `ios/Parchment/lib/onboarding/OnboardingSteps.swift` (DiceBear).
- **Contact picker:** `ios/Parchment/services/contacts/ContactPicker.swift` (`CNContactPickerViewController`, no
  permission); `android/app/.../services/contacts/ContactAddressPicker.kt` (`ACTION_PICK`).
- **Direct third-party calls:** `ios/Parchment/services/street-view/MapillaryService.swift`,
  `android/app/.../services/streetview/MapillaryGraph.kt`, `ios/Parchment/services/place/MangroveReviewService.swift`,
  `android/app/.../services/place/MangroveReviewService.kt`, `ios/Parchment/services/speech/NeuralSpeech.swift`,
  `server/src/constants/default-layers/imagery.ts`, `web/src/lib/map-style/terrain.ts`.
- **Location history:** `ios/Parchment/stores/location-history/LocationRecordingStore.swift`,
  `android/app/.../services/locationhistory/DawarichUploader.kt`, `docs/native/features/18d-location-recording.md`.
- **Encryption in transit:** `android/app/src/main/res/xml/network_security_config.xml`, `NSAppTransportSecurity` in
  `ios/project.yml`.
- **No self-deletion:** `server/src/controllers/user/user.controller.ts` (`DELETE /:id`, `cannotDeleteSelf`),
  `server/src/services/user/user-admin.service.ts` (`deleteUser`), `web/src/views/settings/pages/AccountPage.vue`.
- **Billing:** `server/src/services/billing/polar.service.ts`; no StoreKit or `BillingClient` in `ios/` or `android/`;
  `ios/Parchment/lib/settings/SettingsIndex.swift` hides subscriptions.
- **Retention:** `server/src/services/location/location-sweep.service.ts` (shared locations 24 h),
  `server/src/services/push/push-tokens.service.ts` (tokens 60 days).

## Database backups

The `parchment-backup` job dumps the production database at 04:00 UTC each night, encrypts it with age to a public
key whose private half is kept offline, and streams it to the R2 bucket `parchment-backups` (WEUR). R2 lifecycle
rules delete `daily/` copies after 30 days and `monthly/` copies (the first of each month) after 365 days. A deleted
account therefore persists in backups for up to a year, which the policy states. See `docs/infra/backups.md`.

## Open questions for Alex

Settled on `feature/store-legal` (2026-12-14): the operator (Alex Wohlbruck, New York), the contact email, governing
law, the refund default, OpenRouter (`data_collection: "deny"` and `zdr: true` on every request), self-hosted Pelias,
MOTIS, Valhalla and Quackback, Resend for email, feedback posts kept after deletion, the Play deletion URL, Android's
locked-feature text, and report handling (reported content hides from the reporter; admins get one email per report).

Still open:

1. **Effective dates** for both drafts (**[Alex: …]** at the top of each).
2. **Axiom log retention.** Infisical wasn't signed in on the machine that checked, and Axiom's API needs a token,
   so the 30-day log retention is assumed (Axiom's default on its free plan). Backups are settled: see
   [Database backups](#database-backups).
3. **OpenRouter Safety Retention.** `zdr: true` still admits endpoints that keep prompts briefly for abuse checks
   unless the OpenRouter account's privacy setting is "ZDR only". Set it so, or the policy's "don't keep them" should
   gain "except briefly to prevent abuse". Some models have no ZDR endpoint and will fail under `zdr: true`.
4. **EU and UK.** Whether to name a legal basis and the right to complain to a data protection authority.
5. **Refund policy.** A default (cancel any time; stores' own refunds; 14 days on the web) until Alex decides.
6. **Push at launch.** iOS: off (`PARCHMENT_PUSH: "NO"`). Android: only when CI has `google-services.json`.
7. **Cleartext Home, Work and parked spots.** The policy says they are stored readable.
8. **DiceBear.** Still listed.
9. **One record.** No Mac-only or watch-only data flows exist in the code; confirm none are planned.
10. **Session IPs.** Confirmed: `sessions.ipv4` is never written. Android `AD_ID`: answer "No".
