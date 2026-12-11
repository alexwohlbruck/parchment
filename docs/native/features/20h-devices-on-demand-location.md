# 20h · Devices, primary device and on-demand location

Three changes to location sharing:

- **Every signed-in native device reports where it is.** The user sees their iPhone, iPad and Android phones and tablets under **Devices** in Lookout, each with its last location and battery, as in Find My's Devices list.
- **One device is the primary.** Only the primary's location goes to friends. The server refuses friend updates from any other session.
- **Friends can ask for a fresh fix.** Opening a friend's page wakes the friend's primary device by push for one location. Because of this, the always-on cadence can relax while the phone is still.

It also adds a sharer setting, **Let me know when friends check my location**. With it on, nothing about the sharer is drawn on friends' maps. A friend sees the location only by opening the sharer's page, and that sends the sharer a notification.

Needs [20](20-lookout.md) (20d receiving, 20e *Share control*, *The broadcaster*, *Device location and background*), [22](22-friends.md) (ECIES v2), [18d](18d-location-recording.md) (the shared location pipeline and the Always flow), [13](13-library.md) (seed and key derivation), [13a](13a-data-layer.md) (realtime catalogue, account storage), [11](11-settings.md) (device id, Sessions, Behavior). Spec 23's departure-countdown push (its decision 1) uses the push infrastructure defined here.

## Decided

| Question | Decision |
|---|---|
| iOS wake-up | The **Location Push Service Extension**. The `com.apple.developer.location.push` entitlement is being requested from Apple now, and the iOS path below is built on it. Until it's granted, iOS devices register no location push token, and requests to them answer `unavailable` (*Fallback*). |
| Push credentials | The user is setting up a Firebase project and an APNs `.p8` key. The server reads them from the environment variables in *Server configuration*. With none of them set, push is off and every request answers `unavailable`. |
| Notify on look | **Off by default, with a setting for each user.** Turning it on hides the sharer from friends' maps and makes each look an explicit, notified request (*Let me know when friends check my location*). |
| Web reporting | **Off now**, done in a separate web change on `dev`. The web never broadcasts. It still shows friends' locations and manages shares, with a line pointing to the app. This spec assumes that change and has no transition period: only a primary native device ever sends a friend's location. |

## Scope

**In this feature:**

- 20h-a: device registration, the Devices tab, the primary, own-device reports encrypted to the user
- 20h-b: push infrastructure (tokens, APNs and FCM senders, cleanup)
- 20h-c: on-demand requests, live mode, the device's power rules, the relaxed cadence
- 20h-d: *Let me know when friends check my location*
- the web's share of each, listed under *Web*

**Not here:**

| What | Why |
|---|---|
| Location sharing with friends on another server | Still refused (20 *Scope*). Requests aren't offered for remote friends (*Federation*). |
| Spec 23's departure countdown | Only its push transport is defined here. The countdown poller stays in 23. |
| A history of device locations | Each device keeps only its latest report. Location history is 18d's. |
| Remote "play sound", "lost mode", erase | Find My features with no Parchment counterpart |
| Desktop and web as devices | Browsers don't report location any more (*Decided*) |

## The legacy tables

`server/src/schema/location.schema.ts` has three tables that nothing reads or writes. The only code that touches them is `identity-reset.service.ts`, which deletes the user's rows, and its test.

| Table | State | Action |
|---|---|---|
| `user_device` (`userDevices`, with `fingerprint` and `isPrimary`) | Created in migration 0017; never written. Its one foreign key, `location_event.device_id`, went with `location_event` in 0028. | **Drop.** Its shape is wrong for this feature: a browser fingerprint instead of the device id that 11 already keeps, `desktop` and `web` types, no session link, and nothing that guarantees a single primary. |
| `location_sharing_relationship` | Replaced by `location_sharing_config` (per-friend shares) | **Drop** |
| `tracked_device` | Never written. Vehicles (20f) store their own locations, and `user_vehicle.tracker_device_id` is a bare text column with no foreign key. | **Drop.** Remove the "Future: FK to tracked_devices" comment as well. A future tracker integration belongs under `services/integrations/`. |

One migration drops all three, removes them from the schema, from `identity-reset.service.ts` and from its test, and adds the new tables below.

---

# 20h-a · Devices and the primary

## A device

A **device** is one signed-in install of the iOS or Android app. Its id is 11's `parchment-device-id`, the UUID each install already keeps across sign-outs. A device belongs to exactly one session, so the server always knows which device sent a request from the session that sent it. No header is needed and none can be spoofed.

| Field | Value | Stored |
|---|---|---|
| `id` | `parchment-device-id` | clear (11 already sends it in `DELETE /auth/sessions/others`) |
| `platform` | `ios` \| `android` | clear: picks the push service |
| `formFactor` | `phone` \| `tablet` | clear: picks the copy ("this phone" or "this tablet") and the glyph |
| `appVersion`, `osVersion` | strings | clear, as `sessions.user_agent` already is |
| name and model | `{ name, model }` JSON | **encrypted** to the user (*Own-device encryption*) |
| `isPrimary` | boolean | clear: the server enforces it |
| last report | `LocationData` | **encrypted** to the user |
| `lastSeenAt` | the time of the last report or friend broadcast | clear |

**Name and model:**

- **iOS:** model from `utsname.machine` through a small table of identifiers ("iPhone17,1" → "iPhone 16 Pro"), falling back to "iPhone" or "iPad". The name is the model name. `UIDevice.current.name` returns only "iPhone" since iOS 16 without a user-assigned-name entitlement, which this feature doesn't need.
- **Android:** the name is `Settings.Global.DEVICE_NAME` (the user's own "Sam's Pixel"), falling back to the model. The model is `Build.MANUFACTURER` + `Build.MODEL`, the manufacturer dropped when the model already starts with it.
- **Form factor:** iOS `userInterfaceIdiom == .pad`; Android `smallestScreenWidthDp >= 600`.

## Registering

`POST /devices` runs after sign-in, on every launch (an upsert), and after an identity is set up or restored on the device, since the name can only be encrypted then. It binds the current session to the device:

```
POST /devices
{ deviceId, platform, formFactor, appVersion, osVersion, encryptedInfo?: string }
→ { device, primaryDeviceId: string | null }
```

- **Session binding:** the row's `session_id` is set to the calling session. If the same device id was bound to an older session of the same user, that old session is revoked: one device has one session.
- **First native device becomes primary.** When the request **creates** the row and the user has no primary, the new device becomes primary. Upserts of an existing row never claim primary, so a secondary that's already signed in doesn't take over by itself when the primary goes away (*When the primary goes away*).
- `encryptedInfo` is omitted until the identity is ready. Until then the row shows the model glyph and "Phone" or "Tablet" (`friends.devices.kind.*`).

## Signing out and removing

- **Signing out** on the device: `DELETE /devices/current` (tokens and row), then 01's sign-out.
- **Session gone for another reason** (expired, "Sign out other sessions", a session revoked in 11's Sessions page): `devices.session_id` references `sessions.id` with `ON DELETE CASCADE`, so the row goes with its session, and its push tokens go with the row.
- **Removing from another device** (Devices tab → Remove): `DELETE /devices/:id` deletes the row and revokes its session. That device is signed out the next time it calls the API.
- Every removal emits `device:removed` to the user's sessions. Removing the primary also emits `device:primary-changed { primaryDeviceId: null }`.

## Choosing the primary

**Use this phone as my location** (`friends.devices.useThis`, with `{kind}` = `friends.devices.kind.iphone` / `.ipad` / `.phone` / `.tablet`), as Find My's "Use This iPhone as My Location":

- It is offered only on the device itself, never for a remote one. The device that becomes primary has to be the one holding the location session, the permission and the push token.
- `POST /devices/current/primary` makes the calling session's device primary and clears the flag on the others in one transaction. A partial unique index (`user_id` where `is_primary`) guarantees there is never more than one.
- The server then drops the user's held friend ciphertext rows **without** sending `location:cleared`. Each device stamps the replay nonce from its own clock, and the new primary's clock may run behind the old one's, which would get its first updates refused as `replayed`. Friends' markers stay on screen until the new primary's first update replaces them.
- It emits `device:primary-changed { primaryDeviceId }` to the user's sessions and, when any share is active, sends the new primary a request (*On-demand*) so friends get a fix within seconds.
- **On the new primary:** if any share is on and Always isn't held, 18d's flow runs (`reason: .sharing`) right after the switch. The broadcaster starts.
- **On the old primary:** on `device:primary-changed`, or on the first `not-primary` refusal if it missed the event, it stops the broadcaster and releases its sharing location request. Recording (18d) and guidance are unaffected.

## When the primary goes away

There is **no automatic failover**. Other devices offer the switch instead:

- **No primary** (it signed out or was removed): every other signed-in device shows, while any share is active, a notice at the top of the Friends tab and on the Devices tab: `friends.devices.noPrimary` ("Your location isn't being shared from any device") with **Use this {kind} as my location**.
- **The primary hasn't reported for 24 h** (`lastSeenAt`): the same notice with `friends.devices.primaryQuiet` ("{name} hasn't updated in a day").
- Friends see the last location go stale and then disappear after the server's 24 h hold, as they do today when a phone dies.

**Why not fail over silently.** The secondary is often an iPad at home or an old phone in a drawer. Moving the user's location to it without asking would show friends that the user is at home while they're travelling with a dead phone. That is worse than a stale marker, which friends already know how to read. Failover would also hand the location to a device the user may not carry, wake a tablet's location stack the user never asked for, and flip back and forth when a phone with patchy service reports late. Find My doesn't fail over either. The offer costs one tap, and only the user knows which device is in their pocket.

## Server enforcement

`POST /location/e2ee/update` resolves the calling session's device:

| Caller | Result per item |
|---|---|
| The primary device | As today (friend, share active, nonce newer) |
| A non-primary device | `{ stored: false, reason: 'not-primary' }` |
| A session with no device (web, scripts, a scoped token) | `not-primary` |

`BroadcastResult.reason` gains `not-primary`. The Swagger description says: "Only the user's primary device may send friends its location. Every other session's items are refused with `not-primary`." The web no longer calls this endpoint (*Decided*), so there's nothing to migrate.

## Own-device reports

Each device sends its own location to the user, separately from friends.

```
POST /devices/current/location { encryptedLocation, nonce }   → 204
```

- **Plaintext:** 20d's `LocationData`, with the same field order and battery fields.
- **`nonce`:** the sender's `sentAt`, ISO 8601 with milliseconds and `Z`. It must be strictly newer than the stored one for this device (`409` otherwise), as with friend rows.
- **Stored** on the device's row: `encrypted_location`, `location_nonce`, `location_updated_at`. Only the latest is kept. Emits `device:updated` to the user's sessions.
- **Rate:** 30 a minute per session.

**When a device reports:**

| Trigger | Primary | Secondary |
|---|---|---|
| App comes to the foreground; app leaves the foreground | yes | yes |
| Every friend broadcast (20e), throttled to one report a minute while moving and one per stationary refresh while still | yes | — |
| A fix from 18d's recorder or 14e's guidance, under the same throttle | yes | yes, when that device records or guides |
| iOS significant-change or visit event, with Always | yes | yes |
| A request to this device (*Locate a device*) | yes | yes |

A secondary never starts a location session just to report. It uses the location it gets anyway, plus pushes. Reporting asks for no permission of its own: with When In Use only, a device reports while it's open and when it's asked while the app is running.

## Own-device encryption

A new key, derived from the seed the same way as the Library's keys (13 *Key derivation*):

| Key | Input | `info` | Length |
|---|---|---|---|
| Device key | seed | `parchment-devices-v1` | 32 |

v2 envelopes (13) with this AAD:

| Record | `userId` | `recordType` | `recordId` | `keyContext` | Plaintext |
|---|---|---|---|---|---|
| Device location | the user's id | `device-location` | the device id | `parchment-devices-v1\|ts=<nonce>` | `LocationData` JSON |
| Device info | the user's id | `device-info` | the device id | `parchment-devices-v1` | `{"name":…,"model":…}` |

- Only the user's own devices and the web, which all hold the seed, can open them. The server sees the ciphertext, the device id and the timing.
- The `ts` binding stops a captured report from being replayed onto another time, as `friend-share-v2` does.
- **Vectors:** add `device-location` and `device-info` to `web/src/test/fixtures/identity/vectors.json` (seed A, device id `00000000-0000-4000-8000-000000000001`, nonce `2026-01-02T03:04:05.000Z`, the 22 plaintext, a fixed 12-byte nonce). Both apps and the web run them.
- **Identity reset or rotation (13i):** reports under the old seed won't open. On reset, the server nulls `encrypted_info` and `encrypted_location` for the user's devices, replacing the old `userDevices` delete in `identity-reset.service.ts`. Each device re-sends both the next time it runs. A report that doesn't open is shown as "No location yet", never as an error.

## Locate a device

The user can refresh any of their own devices: `POST /devices/:id/locate` → `{ status }`. It uses the same push path and power rules as a friend's request (*On-demand*), with its own limits: 1 a minute per device, 20 an hour per user. The device answers with an own-device report, and also with a friend broadcast when it is the primary and a share is on.

## The Devices tab

A new tab in Lookout, second after Friends: **Friends · Devices · Trackers · Invitations** (`lookout.tabs.devices`, "Devices"). It's a tab, not a section of Friends, because a user with three devices and ten friends would otherwise push their friends below the fold. Find My also keeps People and Devices apart. Shown with `social:read`, like Friends, since the primary exists only to share with friends.

**List**, header `friends.devices.title` ("Your devices"). This device first, then the primary, then by `lastSeenAt`:

- **Leading:** a 40 pt disc with the device glyph (*Icons*), filled when the location is fresh (< 10 min), muted otherwise. Battery as a small ring around the disc, as Find My draws it.
- **Title:** the device name. A trailing secondary tag `friends.devices.thisDevice` ("This device") on the current one.
- **Second line:** `friends.devices.primary` ("Shares your location") on the primary; then `·` and the time ago (`general.timeAgo.*`) of the last report, or `friends.devices.noLocation` ("No location yet").
- **Trailing:** battery percent (`friends.devices.battery`, "{n}%") with the charging glyph when charging.
- **Tap:** opens the device detail page and flies the map to it at z15.
- **More:** **Update location** (`friends.devices.update`; other devices only); **Remove** (`friends.devices.remove`; other devices only) with a confirmation: title `friends.devices.removeTitle` ("Remove {name}?"), message `friends.devices.removeConfirmation` ("It will be signed out and stop sharing its location."), **Remove** destructive, `general.cancel`.
- **The offer** (*When the primary goes away*), when it applies, sits above the list.
- **Empty** (only this device, which hasn't reported yet): the row for this device alone. The tab is never empty on a native device.

**Device detail** (`/lookout/device/:id`, `device-detail`):

- **Hero:** glyph disc (80), name, model under it.
- **Status pill:** fresh or stale, as 20d's, with `friends.devices.updating` while a locate is in flight.
- **Actions:** **Directions** (14, named with the device name, `placeType` `device`; disabled without a location) and **Update location**.
- **Details:** battery, `friends.devices.lastReport` with the time ago, platform and OS version, app version.
- **This device, not primary:** a full-width **Use this {kind} as my location** button.
- **Other devices:** **Remove** (destructive) at the bottom.

**On the map:** the user's devices with a location are drawn as 20g's disc plates with the device glyph, in the accent paint when fresh (the list's 10 min) and the default paint at 80 % opacity when stale, with no pulse. They show whenever the Friends layer is on, and while the Devices tab is open even with it off; with both off, only the device whose page is open is drawn. The device in hand is skipped, since 14's location puck already shows it. Tapping a plate opens that device's page. A row's menu has **Show on map** (`friends.devices.showOnMap`), which flies the map to it at z15. There is no separate entry in the layers sheet; devices ride on the Friends layer.

**Data:** `GET /devices` → `{ devices: [{ id, platform, formFactor, appVersion, osVersion, encryptedInfo, encryptedLocation, locationNonce, locationUpdatedAt, isPrimary, lastSeenAt, isCurrent }], primaryDeviceId }`. Stored decrypted in account `documents` `devices` (13a), replaced on each fetch and on `device:*` events, and cleared on sign-out.

---

# 20h-b · Push infrastructure

## Tokens

```
PUT    /devices/current/push-tokens { kind, token, environment?, capabilities: string[] }  → 204
DELETE /devices/current/push-tokens/:kind                                                 → 204
```

| `kind` | Platform | Token from | Used for |
|---|---|---|---|
| `apns-location` | iOS | `CLLocationManager.startMonitoringLocationPushes(completion:)` | waking the Location Push Service Extension |
| `apns` | iOS | `registerForRemoteNotifications` | look notifications (20h-d), spec 23's countdown |
| `fcm` | Android | `FirebaseMessaging.getToken()` and `onNewToken` | requests, look notifications, spec 23 |

- `environment` (APNs only) is `sandbox` for debug and TestFlight-from-Xcode builds and `production` otherwise. It is read from the `aps-environment` entitlement at build time.
- `capabilities` lists what the device can answer now: `locate` when a push will get a fix (iOS: Always held and the location token registered; Android: background location held). The device re-sends the token on every launch and whenever the permission changes.
- **iOS** registers `apns-location` only with Always. On a downgrade it calls `stopMonitoringLocationPushes()` and deletes the token. Without the entitlement (*Decided*), it registers nothing.
- Stored in `push_tokens` (*Data model*), unique on `(kind, token)`. A token that moves to another device or user replaces the old row.

## Sending (`server/src/services/push/`)

A new service module; its only callers are other services.

| File | Does |
|---|---|
| `push.service.ts` | `sendToDevice(deviceId, message)` picks the device's token for the message's kind, sends, handles errors |
| `apns.client.ts` | HTTP/2 to `api.push.apple.com` or `api.sandbox.push.apple.com`. Token auth: an ES256 JWT (`kid` = key id, `iss` = team id, `iat`) from the `.p8` key, cached and reissued every 50 min (APNs refuses one older than an hour and throttles refreshes more often than every 20 min) |
| `fcm.client.ts` | `POST https://fcm.googleapis.com/v1/projects/{FCM_PROJECT_ID}/messages:send` with an OAuth 2 access token for the scope `https://www.googleapis.com/auth/firebase.messaging`, minted from the service account and cached until 5 min before expiry |

**Messages.** Payloads carry no location, name, handle or user id. Only a random request id goes out, which the device resolves over TLS.

| Message | APNs | FCM |
|---|---|---|
| Locate | to `apns-location`: `apns-push-type: location`, `apns-topic: <bundle id>.location-query`, `apns-priority: 10`, `apns-expiration: now + 30 s`, body `{"r":"<requestId>"}` | `android.priority: HIGH`, `android.ttl: "30s"`, `collapse_key: "locate"`, data `{"t":"locate","r":"<requestId>"}` |
| Look notification (20h-d) | to `apns`: `apns-push-type: alert`, `apns-priority: 10`, `mutable-content: 1`, `thread-id: "looks"`, alert with the localised generic body (*Copy*), custom `{"t":"look","r":"<requestId>"}` | `android.priority: HIGH`, data `{"t":"look","r":"<requestId>"}`; the app builds the notification |
| Share changed (*Starting a share remotely*) | to `apns`: `apns-push-type: background`, `apns-priority: 5`, `content-available: 1`, `{"t":"shares"}` | `android.priority: HIGH`, data `{"t":"shares"}` |

**Errors and cleanup:**

| Response | Action |
|---|---|
| APNs `410 Unregistered`; `400 BadDeviceToken`, `DeviceTokenNotForTopic` | Delete the token |
| FCM `404 UNREGISTERED`; `400 INVALID_ARGUMENT` naming the token | Delete the token |
| APNs `429`, `5xx`; FCM `429`, `503` | One retry after `Retry-After` or 1 s, then give up. Requests are short-lived and never queued |
| APNs `403 ExpiredProviderToken` | Reissue the JWT, retry once |

- Tokens not refreshed in 60 days are deleted by the nightly sweep. Every launch refreshes them, and FCM treats tokens idle for 270 days as expired anyway.
- Device removal and sign-out delete the device's tokens (cascade).
- Logs carry the request id, kind and result. Never tokens, handles or user ids.

## Server configuration

All optional. Push is on for a platform only when all of its variables are set, and `GET /devices` reports `push: { ios, android }` so clients can tell. Add them to `.env.example` with comments.

| Variable | Value |
|---|---|
| `APNS_KEY_ID` | The `.p8` key's id (10 characters) |
| `APNS_TEAM_ID` | The Apple developer team id |
| `APNS_PRIVATE_KEY` | The `.p8` file's PEM text, newlines as `\n` |
| `APNS_BUNDLE_ID` | `app.parchment.ios` (the topic base; the location topic adds `.location-query`) |
| `FCM_PROJECT_ID` | The Firebase project id |
| `FCM_SERVICE_ACCOUNT` | The service account JSON, base64-encoded |

One `.p8` key serves both `apns` and `apns-location` pushes and both environments. Location pushes accept token authentication only, which this is.

## Fallback

A request answers `unavailable` when the primary has no route:

- push isn't configured on the server for its platform
- the iOS entitlement isn't granted yet
- no Google Play services on Android (no FCM token)
- the device hasn't reported the `locate` capability
- the user turned off notifications from Parchment (Android: `areNotificationsEnabled()` is false, so FCM would demote the high-priority message, and the app removes `locate`)

Friends then get the existing cadence only: a 3 m move, or the stationary refresh at **5 min**, as 20e (*Relaxed cadence* applies only to devices with a working route).

---

# 20h-c · On-demand location

## The request

```
POST /location/e2ee/request { friendHandle, reason: 'open' | 'live' }
→ { status, requestId?, requestedAt, expiresAt, retryAfter? }
```

**Authorisation** (`location:sharing`; each failure is `404 errors.notFound.user`, so the endpoint can't be used to probe):

1. `friendHandle` is an accepted friend of the caller.
2. It's a local handle (*Federation*).
3. The friend has an active share with the caller (`enabled`, unexpired: `isShareActive`).

**Answer:**

| `status` | When | What happens |
|---|---|---|
| `fresh` | The ciphertext held for the caller is under 60 s old | Nothing is sent; the viewer already has it |
| `requested` | A push (and the realtime event) went to the friend's primary | |
| `pending` | A request for this friend's primary is already in flight (sent < 20 s ago) | The caller joins it; nothing new is sent |
| `throttled` | Over a sharer-side limit | Nothing sent; `retryAfter` in seconds |
| `unavailable` | No primary, or no route (*Fallback*) | Nothing sent |

`expiresAt` = `requestedAt` + 20 s. Over the per-viewer limit the endpoint returns `429` with `Retry-After`, and the client treats that as `throttled`.

**Limits** (the existing `RateLimiter`, in memory):

| Key | Limit |
|---|---|
| Viewer → sharer pair | One push per 30 s. Inside that, `pending` or `fresh` |
| Viewer, across all friends | 60 an hour (`429`) |
| Sharer's primary, all viewers together | 30 pushes an hour, 120 a day (`throttled`) |
| Look notifications (20h-d) | 1 per viewer per sharer per 15 min, coalesced |

**De-duplication.** One in-flight entry per sharer: `{ requestId, sentAt, viewers: Set<handle> }`. Every viewer within 20 s joins it, and one push answers them all, since the primary's reply is one broadcast to every active share. The entry expires at 20 s.

**What the server keeps.** The in-flight map and the limiter buckets exist in memory only and expire within the day. No request is written to the database or logged with handles. The server necessarily learns that viewer A asked for sharer B at time T. It forgets it when the buckets expire.

**Delivery.** `location:requested { requestId }` is sent over realtime to the primary device's session only (the registry's connections carry `sessionId`). A locate push follows by the device's platform. Both go out, because the server can't tell whether a socket it still holds is alive; the device ignores a request id it has already answered.

**Swagger:** tag `Location`, summary "Ask a friend's primary device for a fresh location". The description lists the statuses, the limits, the 404 rule and "The push carries only a request id."

### Federation

Not offered for friends on another server. Sharing with them is still refused (20 *Scope*), so there's never an active share to request against. Clients hide every request UI for remote handles. When cross-server sharing lands, the request crosses servers as the existing signed `LOCATION_REQUEST` federation message, which today reaches `handleIncomingLocationRequest` and checks the share. The sharer's server then applies the limits and de-duplication above and pushes to its own user's primary. The viewer's server never holds the sharer's push token. That work belongs to the cross-server sharing spec.

## The device's answer

The same rules on both platforms, from a push, a realtime `location:requested` or a locate:

1. **Resolve.** `GET /location/e2ee/requests/:requestId` → `{ kind: 'friend' | 'device', viewers: [handle], look: boolean }`. A 404 (expired, or meant for another device) ends here.
2. **Pick a fix:**
   - the last fix is **< 60 s** old → send it
   - the device is **still** (motion activity stationary for 3 min, or no 10 m move in 3 min) and the last fix is **< 5 min** old with accuracy ≤ 100 m → send it
   - otherwise take one fix:

     | Motion | iOS (`requestLocation`) | Android (`getCurrentLocation`) | Timeout |
     |---|---|---|---|
     | moving (activity walking, running, cycling or automotive, or last speed > 1 m/s) | `kCLLocationAccuracyNearestTenMeters` | `PRIORITY_HIGH_ACCURACY` | 10 s |
     | still or unknown | `kCLLocationAccuracyHundredMeters` | `PRIORITY_BALANCED_POWER_ACCURACY` | 8 s |

   - on timeout, send the best fix received, else the cached one if it's < 30 min old (`MAX_RESEND_FIX_AGE_MS`), else nothing
3. **Budget** (`MAX_REQUEST_FIXES_PER_HOUR`): at most **12** new fixes an hour from requests, of which at most **4** high-accuracy. Over budget, step 2 answers from the cache (< 30 min) or not at all.
4. **Low Power Mode / Battery Saver** (and 11's Battery saver): no high-accuracy fixes for requests, a budget of **6** an hour, and the still rule's cache window grows to 15 min.
5. **Send.** A friend broadcast (20e's payload and endpoint) to **every** active share when this is the primary, then an own-device report. One fix, one round of encryption, every friend refreshed.
   - In *on-request only* mode (20h-d), the broadcast goes only to `viewers`, with `requestId` on each item.
6. **Look notification** (20h-d) when `look` is true.

### iOS: the Location Push Service Extension

A new target, `ParchmentLocationPush` (`NSExtensionPointIdentifier` `com.apple.location.push.service`), with the `com.apple.developer.location.push` entitlement.

- **Runs** in its own process, even when the app isn't running, without launching it. `didReceiveLocationPushPayload(_:completion:)` gets the payload. `serviceExtensionWillTerminate()` is the last chance to call `completion`.
- **Budget:** Apple documents no fixed time. Aim to call `completion` within 10 s, at the timeouts above. Memory is capped (crash reports show about 24 MB), so the extension links only CoreLocation, CryptoKit, Foundation and the shared `lib/identity` crypto and `LocationData` files. No MapLibre, no database.
- **Needs Always** and, for useful answers, precise location. The token is registered only with Always (*Tokens*).
- **Shared state** (App Group `group.app.parchment`, keychain access group `<team>.app.parchment.shared`):

  | What | Where | Notes |
  |---|---|---|
  | Session token, server URL | shared keychain, `kSecAttrAccessibleAfterFirstUnlock` | |
  | Seed | shared keychain, same accessibility | Already readable after first unlock for 20e's background launch. Sharing it with an extension signed by the same team adds no new exposure. |
  | `location-push.json` | App Group file, sealed with v1 `encrypt` under the personal key | The user's handle, the user id, the active share configs with each friend's **trusted** encryption public key (20c's pins applied), cached friend display names, the on-request flag. Rewritten when configs, pins or friends change |
  | Last fix | `CLLocationManager().location` (the system's cache) | |
  | Answered request ids | App Group, last 20 | |

- **Motion state:** `CMMotionActivityManager.queryActivityStarting` over the last 5 min, when motion is authorised; otherwise "unknown".
- **Upload:** an ephemeral `URLSession`, then the two POSTs. The session token identifies the same device as the app.
- **Look notification:** the extension can't present UI. The server's separate alert push (20h-b) carries it, and a **Notification Service Extension** (`ParchmentNotificationService`) rewrites the generic body to `friends.looks.notification` with the viewer's display name from `location-push.json`.
- When the app itself is running, `location:requested` over realtime reaches it first, and it answers the same way through `LocationSharingStore`. The extension then sees an answered id and returns at once.

### Android: FCM

`ParchmentMessagingService : FirebaseMessagingService`, `onMessageReceived`:

- **`BackgroundLocationService` is running** (the usual case: a share is on and background location is held): hand it `ACTION_LOCATE(requestId)`. It already runs as a `location` foreground service, so `getCurrentLocation` is unthrottled. No new service, no new notification.
- **Not running** (no share right now, the process was killed, a secondary being located), with `remoteMessage.priority == PRIORITY_HIGH` and background location held: `startForegroundService(ACTION_LOCATE)`.
  - A high-priority FCM message is an exemption from Android 12's background-start ban.
  - `ACCESS_BACKGROUND_LOCATION` lets a `location` service started from the background read the location, which satisfies Android 14's while-in-use check.
  - The service calls `startForeground` with `FOREGROUND_SERVICE_TYPE_LOCATION` and a notification on 18d's `background-location` channel, `backgroundLocation.notification.locating` ("Updating your location"), set to `FOREGROUND_SERVICE_DEFERRED` so a sub-10 s run usually never shows it. It takes one fix, sends, and calls `stopSelf`.
  - A `location` service isn't affected by Android 15's `dataSync` timeouts. The `shortService` type can't read the location, so it isn't an option.
- **Message demoted** (`priority != PRIORITY_HIGH`; check `originalPriority` in logs): no service. An expedited `WorkManager` job calls `getCurrentLocation` with `CurrentLocationRequest.Builder().setMaxUpdateAgeMillis(5 min)`. A background app gets new fixes only a few times an hour, so this usually returns the cache. It's still better than nothing.
- **`CurrentLocationRequest`:** `setPriority` per the table, `setDurationMillis` = the timeout, `setMaxUpdateAgeMillis(60 s)` (the "fresh" rule, handled by the provider), `setGranularity(GRANULARITY_PERMISSION_LEVEL)`.
- **Demotion risk:** FCM demotes high-priority messages that seldom lead to a visible notification. Locate pushes mostly don't, but the ongoing sharing notification and 20h-d's look notifications are visible. Track `originalPriority` against `priority` in debug logs and the device checklist. If demotion shows up, send locates at normal priority to devices whose service is running, where an immediate wake isn't needed.

## Starting a share remotely

Turning a share on from another device (or the web) must start the primary. The server emits `location-share:changed {}` to the user's sessions on every `POST`/`DELETE /location/e2ee/config`. This server event is new; the web's local `location-config:changed` bus event is separate. Then:

- **Primary connected:** it re-reads configs at once.
- **Otherwise:**
  - **Android:** the high-priority `shares` message starts `BackgroundLocationService` (the same exemptions) and the broadcaster.
  - **iOS:** the `content-available` push gives the app background time to re-read configs and recreate the 20e session. iOS may delay or drop background pushes, so the server also sends a locate request: friends get a first fix from the extension either way. Continuous updates then start on the next app launch or relaunch event. Check on a device whether a background-launched app with Always can start the session (device checklist).

## Relaxed cadence

With on-demand available, a still phone doesn't need to refresh friends every 5 minutes. Someone who wants to know opens the page and gets a fix in seconds. A device whose `locate` capability is registered and whose server has push configured for its platform uses:

| | 20e today | 20h, with a push route |
|---|---|---|
| Stationary refresh (`STATIONARY_REFRESH_MS`) | 5 min | **15 min** |
| Android still tier | balanced, 60 s interval | balanced, **300 s** interval |
| iOS still tier | hundred metres, `distanceFilter` 10 m | hundred metres, `distanceFilter` **50 m** |
| Moving | unchanged (3 m, 10 s / 10 m) | unchanged |
| Friend stale after (`LOCATION_STALE_AFTER_MS`, 2 × refresh) | 10 min | **30 min** |

`LOCATION_STALE_AFTER_MS` is shared and read by every viewer, so it moves to 30 min for everyone (web and apps), in the same change. A device without a route keeps the 5 min refresh, and its markers then stay fresh for 30 min instead of 10. Since the stale marker now means "more than 30 min", the detail's request is what makes a still friend current.

**Battery win, estimated.** Assumptions: about 47 kJ in an iPhone battery (13 Wh), and about 5–8 J for one background wake, fix and upload over LTE including the radio's tail. A still phone currently sends 12 broadcasts an hour and will send 4: 8 × ~6.5 J ≈ 52 J/h ≈ **0.11 % an hour**. On Android, dropping the still tier from 60 s to 300 s removes about 48 Wi-Fi and cell fixes an hour at roughly 0.5–1 J each: another **0.05–0.1 %**. Together that's about **0.15–0.2 % an hour off 20e's 0.5 % still target**. Over a day with 14 still hours (overnight, at a desk), that's **2–3 % of the battery**.

Requests cost energy back. At the device budget's worst case (12 fixes an hour) the win is gone for that hour, but typical use is a few looks a day. The device checklist measures both with `dumpsys batterystats` and Xcode's Energy report. 20e's *Battery* table gains a row: "Sharing, still, with a push route: ≤ 0.35 % per hour."

## What the viewer sees

**Friend detail** (20c), for a friend who shares, on this server:

- **On open, on pull to refresh and on a tap of the status pill:** if the shown fix is ≥ 60 s old, `request(reason: 'open')`.
- **While waiting** (`requested` or `pending`): the status pill reads `friends.detail.updating` ("Updating…") with a small spinner in place of the time ago.
- **A sample newer than `requestedAt` arrives** (`location:updated`): the pill returns to "Recently seen · now", and the marker glides as in 20d.
- **Nothing within 20 s** (`expiresAt`): the pill goes back to its normal state with the last fix's age, for example "Last seen · 25 min ago". No error is shown: the age says it all.
- **`fresh`, `throttled`, `unavailable`:** no "Updating…" at all.
- **Live mode:** while the detail is on screen and the app is in the foreground, `request(reason: 'live')` every **45 s**, stopping **5 min** after the last interaction (open, scroll, tap, pull). Any interaction restarts the 5 min. Background, another page or a closed sheet stop it at once.
- The list rows and the map never send requests. Only the detail does, because opening it is the explicit "where are you now".

**Device detail** follows the same rules through `POST /devices/:id/locate`, without live mode.

---

# 20h-d · Let me know when friends check my location

A per-user setting for the **sharer**, off by default: **Let me know when friends check my location** (`friends.looks.setting`), with the description `friends.looks.settingDescription` ("Friends won't see you on their map. They can open your page to check where you are, and you'll get a notification.").

## Where it lives

- **Lookout → Friends tab:** a row in the sharing footer with 20e's Stop sharing, shown while any share is on.
- **Settings → Behavior → Location sharing:** a new section beside 18d's Location history, with the same switch. There is no Privacy page in Settings (11). Behavior already holds the location settings, so the switch sits there, and a Privacy page with one switch in it would be a page for one row. Settings search indexes it under "privacy", "notify" and "check".

## Storage

A server-side flag, because friends' clients and the server both need it:

- **Table** `location_sharing_settings (user_id pk → users, notify_on_look boolean not null default false, updated_at)`.
- `GET /location/e2ee/settings` → `{ notifyOnLook }`; `PUT /location/e2ee/settings { notifyOnLook }` → `{ notifyOnLook }` (`location:sharing`).
- **Visible to friends:** each row of `GET /friends` gains `locationOnRequest: boolean`, true when that friend has the flag on **and** an active share with the caller. A friend with no share for the caller has nothing to hide, so the flag says nothing to them.
- **Realtime:** `location-settings:changed { senderHandle, locationOnRequest }` to each friend with an active share, and `{ notifyOnLook }` to the user's own sessions.

## What changes for the sharer

With the flag on, the primary stops sharing continuously. It is a stronger promise than hiding a marker: a modified client can't draw what the server doesn't have.

- **No broadcasts.** The broadcaster doesn't run for friend shares, and the primary releases its sharing location request. On Android, `BackgroundLocationService` stops unless recording needs it, so the ongoing notification goes away. On iOS, the background session and its location arrow stop.
- **Server:**
  - On turning the flag on, it deletes the user's held ciphertext rows and sends `location:cleared` to each friend.
  - It accepts `POST /location/e2ee/update` items for this user only when the item's `requestId` names an open request from that friend; others are refused with a new reason, `on-request`.
  - It keeps a row answered this way for **5 min** after the friend's last request, then deletes it with `location:cleared`.
- **Requests still work,** through the device's answer step 5 with `viewers`.
- **Needs a push route.** Without one (*Fallback*), friends can't see the sharer at all while the flag is on. When the primary has no `locate` capability, the switch's description adds `friends.looks.needsPush` ("Friends can't check your location from this device yet").
- **Turning it on asks for notifications:** iOS `requestAuthorization([.alert, .sound])`, or Android `POST_NOTIFICATIONS` (13+), directly, with no explainer first. Declining keeps the setting on (hiding from maps still works) and shows `friends.looks.notificationsOff` under the switch, with Open Settings.
- **Turning it off:** the server deletes `location_sharing_settings`'s flag, the broadcaster resumes, and friends get a fix at once (a locate is sent to the primary).

## What the viewer sees

For a friend whose `locationOnRequest` is true:

- **Map:** no marker, ever, on the Friends layer or 22's People layer. A location that arrives (from the viewer's own request) is drawn only while that friend's detail page is open, and is dropped from memory when it closes.
- **Friend row:** in place of the location line, `friends.looks.tapToSee` ("Tap to see location") with the eye glyph. No time ago.
- **Detail page:** opening it is the request (`reason: 'open'`). While the request runs, the Location block shows "Updating…", then the location and the friend on the map. Under the block, in secondary text: `friends.looks.theyllKnow` ("{name} gets a notification when you check"). Nothing within 20 s: `friends.looks.unavailable` ("{name}'s location isn't available right now").
- **Live mode** works as for anyone. Its repeats are `reason: 'live'`, and only the open notifies (below).
- **Directions** works with the fetched location while the page is open.

## The notification

- **Copy:** `friends.looks.notification` ("{name} checked your location"). When the name can't be resolved (the notification extension couldn't read its cache): `friends.looks.notificationGeneric` ("A friend checked your location"). Tapping opens that friend's detail.
- **Who triggers it:** the server, on a request with `reason: 'open'` to a sharer with the flag on. A `live` request counts as an `open` when the same viewer made no `open` to this sharer in the last 5 min, so live repeats can't be used to look without notifying.
- **Coalescing:**
  - At most one per viewer per sharer every **15 min**. Within that window, further opens update the existing notification's time and don't alert again (iOS `apns-collapse-id` = a hash of the viewer handle and the sharer's user id; Android a notification tag with the same value).
  - Several viewers within 15 min stay separate notifications grouped as "looks" (iOS `thread-id`, Android a group with a summary `friends.looks.summary`: "{n} friends checked your location").
- **Channel (Android):** a new `friend-looks` channel, default importance, named `friends.looks.channel` ("Location checks").
- **iOS:** the alert push and the Notification Service Extension (*Push messages*). The extension rewrites the body. If it can't, the generic line stands.
- **The web** gets no notification (no push on the web). A sharer who uses only the web still has the setting. Their looks reach their native devices.
- **Rate:** the 15 min coalescing sits under the request limits above, so at most 4 notifications an hour per viewer.

---

## Web

The web broadcaster is gone (*Decided*, done on `dev`). 20h adds to the web:

1. **Devices tab** (`views/lookout`, `components/devices/DeviceList.vue`, `DeviceRow.vue`, `views/devices/DeviceDetail.vue`, `stores/devices.store.ts`, `services/devices/devices.service.ts`, `lib/identity/device-encryption.ts` with the vectors): list, detail, Update location and Remove, as on the apps, without "Use this … as my location", since the web is never a device.
2. **Pointing to the app:** the sharing strip and detail's status line, which the `dev` change gave a line pointing to the app, now name the device when there is a primary: `friends.devices.usingOther` ("Shared from {name}"). With no primary: `friends.devices.noPrimary`.
3. **Requests as a viewer:** friend detail sends requests, shows "Updating…" and runs live mode (`composables/friends/useLocationRequest.ts`, `lib/friends/location-request.ts` for the timing rules with its tests).
4. **On-request friends:** the row, the detail and the map rules from 20h-d (`useFriendLocations`, `friend-locations-layer.ts`, `useFriendLocationFeatures`).
5. **The setting:** in Lookout's sharing footer and Settings → Behavior.
6. **`friend-location.ts`:** `LOCATION_STALE_AFTER_MS` to 30 min. The request constants (`REQUEST_FRESH_MS` 60 s, `REQUEST_TIMEOUT_MS` 20 s, `LIVE_INTERVAL_MS` 45 s, `LIVE_MAX_MS` 5 min) live here, shared by the apps' ports.
7. **Realtime handlers:** `device:*`, `location-settings:changed`, `location-share:changed`.

## Data model

One migration (with the drops in *The legacy tables*):

```sql
CREATE TABLE devices (
  user_id             text NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  id                  text NOT NULL,           -- parchment-device-id
  session_id          text NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
  platform            text NOT NULL,           -- 'ios' | 'android'
  form_factor         text NOT NULL,           -- 'phone' | 'tablet'
  app_version         text,
  os_version          text,
  encrypted_info      text,
  encrypted_location  text,
  location_nonce      text,
  location_updated_at timestamp,
  is_primary          boolean NOT NULL DEFAULT false,
  last_seen_at        timestamp,
  created_at          timestamp NOT NULL DEFAULT now(),
  updated_at          timestamp NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, id)
);
CREATE UNIQUE INDEX devices_one_primary ON devices (user_id) WHERE is_primary;
CREATE UNIQUE INDEX devices_session ON devices (session_id);

CREATE TABLE push_tokens (
  id            text PRIMARY KEY,
  user_id       text NOT NULL,
  device_id     text NOT NULL,
  kind          text NOT NULL,                 -- 'apns-location' | 'apns' | 'fcm'
  token         text NOT NULL,
  environment   text,                          -- 'sandbox' | 'production' (APNs)
  capabilities  text[] NOT NULL DEFAULT '{}',
  created_at    timestamp NOT NULL DEFAULT now(),
  updated_at    timestamp NOT NULL DEFAULT now(),
  FOREIGN KEY (user_id, device_id) REFERENCES devices(user_id, id) ON DELETE CASCADE,
  UNIQUE (kind, token),
  UNIQUE (user_id, device_id, kind)
);

CREATE TABLE location_sharing_settings (
  user_id        text PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  notify_on_look boolean NOT NULL DEFAULT false,
  updated_at     timestamp NOT NULL DEFAULT now()
);
```

Drizzle files: `schema/devices.schema.ts` and `schema/push-tokens.schema.ts`; the settings table in `location.schema.ts`.

**Server code:**

| Where | What |
|---|---|
| `controllers/devices/devices.controller.ts` | `/devices*`, Swagger tag `Devices` |
| `controllers/location/location-sharing.controller.ts` | `/location/e2ee/request`, `/requests/:id`, `/settings`; the `not-primary` and `on-request` rules in `storeBroadcastItem` |
| `services/devices/devices.service.ts` | registration, primary, removal, reports |
| `services/location/location-request.service.ts` | requests, limits, the in-flight map, look notifications |
| `services/push/` | 20h-b |
| `lib/location/location-request.ts` | pure timing and limit rules, with tests |
| `types/devices.types.ts` | `Device` on the wire (`Serialized<T>`); the web re-exports it |

## Endpoints

| Call | Auth | Notes |
|---|---|---|
| `POST /devices` | session | Register or upsert; binds the session; auto-primary on create when none |
| `GET /devices` | session | List with `primaryDeviceId` and `push: { ios, android }` |
| `POST /devices/current/primary` | session | Make this device primary |
| `DELETE /devices/current` | session | Before sign-out |
| `DELETE /devices/:id` | session | Remove and sign out another device |
| `POST /devices/current/location` | session, 30/min | Own report |
| `POST /devices/:id/locate` | session, 1/min per device, 20/h | Ask own device |
| `PUT` / `DELETE /devices/current/push-tokens[/:kind]` | session | Tokens and capabilities |
| `POST /location/e2ee/request` | `location:sharing`, limits above | Ask a friend's primary |
| `GET /location/e2ee/requests/:id` | session, the primary's (or the located device's) only | `{ kind, viewers, look }` |
| `GET` / `PUT /location/e2ee/settings` | `location:sharing` | `notifyOnLook` |
| `POST /location/e2ee/update` | as 20e | New reasons `not-primary`, `on-request`; optional `requestId` per item |
| `GET /friends` | as 20b | Each friend gains `locationOnRequest` |

## Realtime

New rows for 13a's catalogue, after 29:

| Event | Sent by | To | Payload | Handler |
|---|---|---|---|---|
| `device:updated` | register, report, primary change | user's sessions | the device row (as `GET /devices`) | devices: upsert |
| `device:removed` | removal, session gone | user's sessions | `{ deviceId }` | devices: remove |
| `device:primary-changed` | primary set or cleared | user's sessions | `{ primaryDeviceId }` | devices; the broadcaster starts or stops |
| `location:requested` | a request | the primary's (or located device's) session | `{ requestId }` | answer (*The device's answer*) |
| `location-share:changed` | share config set or deleted | user's sessions | `{}` | the broadcaster re-reads configs |
| `location-settings:changed` | settings `PUT` | friends with an active share; user's sessions | `{ senderHandle, locationOnRequest }` or `{ notifyOnLook }` | friends store; the broadcaster |

## Privacy

- **The server can't read** device names, models, own-device locations, or friends' locations. It can read: which devices a user has, their platform, versions and which one is primary; when each reported; when a friend asked for a location (in memory only); and the notify-on-look flag.
- **Apple and Google** see a push token, the timing, and a random request id. Never a name, handle or location.
- **Looks are told** to the sharer only when they turned the setting on. Otherwise, as in Find My and Google Maps, opening a friend's page tells no one. Anyone sharing has already agreed that the friend may see where they are, and a fresh fix reveals no more than the share allows. A look log would mostly create social pressure and a stored record of who checked whom.
- **On-request mode** is enforced by the server holding nothing, not by the viewer's client hiding a marker.
- **Devices are removable** from any other device, which signs them out.

## Copy

New keys in `web/src/lib/i18n/en-US.json` and `es-ES.json`:

| Key | English |
|---|---|
| `lookout.tabs.devices` | Devices |
| `friends.devices.title` | Your devices |
| `friends.devices.thisDevice` | This device |
| `friends.devices.primary` | Shares your location |
| `friends.devices.useThis` | Use this {kind} as my location |
| `friends.devices.kind.iphone` / `.ipad` / `.phone` / `.tablet` | iPhone / iPad / phone / tablet |
| `friends.devices.kind.phoneTitle` / `.tabletTitle` | Phone / Tablet (fallback name) |
| `friends.devices.usingOther` | Shared from {name} |
| `friends.devices.noPrimary` | Your location isn't being shared from any device |
| `friends.devices.primaryQuiet` | {name} hasn't updated in a day |
| `friends.devices.noLocation` | No location yet |
| `friends.devices.battery` | {n}% |
| `friends.devices.lastReport` | Last update |
| `friends.devices.update` | Update location |
| `friends.devices.updating` | Updating… |
| `friends.devices.remove` / `.removeTitle` / `.removeConfirmation` | Remove device / Remove {name}? / It will be signed out and stop sharing its location. |
| `friends.detail.updating` | Updating… |
| `friends.looks.setting` | Let me know when friends check my location |
| `friends.looks.settingDescription` | Friends won't see you on their map. They can open your page to check where you are, and you'll get a notification. |
| `friends.looks.needsPush` | Friends can't check your location from this device yet |
| `friends.looks.notificationsOff` | Notifications are off, so you won't hear when friends check |
| `friends.looks.tapToSee` | Tap to see location |
| `friends.looks.theyllKnow` | {name} gets a notification when you check |
| `friends.looks.unavailable` | {name}'s location isn't available right now |
| `friends.looks.notification` | {name} checked your location |
| `friends.looks.notificationGeneric` | A friend checked your location |
| `friends.looks.summary` | {n} friends checked your location |
| `friends.looks.channel` | Location checks |
| `backgroundLocation.notification.locating` | Updating your location |
| `settings.behavior.locationSharing.title` | Location sharing |
| `errors.location.notPrimary` | Your location is shared from another device |

Reused: `friends.sharing.*` (`stopAll`, `activeCount`), `friends.detail.recentlySeen` / `lastSeen`, `general.timeAgo.*`, `general.remove`, `general.cancel`, `general.more`, `friends.detail.directions`, `backgroundLocation.settings.open`.

The iOS Notification Service Extension and the Android notification read the generated strings (00b). The alert push's fallback body is localised on the server from `friends.looks.notificationGeneric` using the sharer's language (`Accept-Language` saved at token registration).

## Icons

| Use | Web (Lucide) | iOS | Android |
|---|---|---|---|
| Devices tab, phone | `Smartphone` | `iphone` | `smartphone` |
| Tablet | `Tablet` | `ipad` | `tablet_android` |
| Primary | `MapPin` | `location.fill` | `location_on` |
| Update location | `RefreshCw` | `arrow.clockwise` | `refresh` |
| Tap to see location | `Eye` | `eye` | `visibility` |
| Look notification | `Eye` | app icon (system) | `visibility` small icon |

## Platform differences

- **Waking a device:** iOS uses the Location Push Service Extension, a separate process that never launches the app. Android uses a high-priority FCM data message, then the running sharing service or a short `location` foreground service with a deferred notification. The answer is the same.
- **Look notification:** on iOS, a server alert push rewritten by a Notification Service Extension; on Android, built by the app from a data message. Same text, same coalescing.
- **Remote share start:** reliable on Android (the FCM message starts the service). Best effort on iOS (a background push), with a locate as the guaranteed first fix.
- **Name:** Android shows the user's own device name. iOS shows the model name, since its device name API returns only "iPhone".
- **The web** has the Devices tab and requests as a viewer, but is never a device, never primary, never reports and gets no look notifications.

## Native design

### iOS (after Find My)

- **Devices tab:** a fourth segment. Rows in an inset-grouped `List`, 44 pt minimum, the glyph disc with a battery ring (`Gauge(.accessoryCircularCapacity)` styling), "This device" as a secondary `Text`, actions in `.contextMenu` and `.swipeActions` (Remove, destructive).
- **Offer:** an inset section at the top with `.footnote` text and a `.borderedProminent` "Use this iPhone as my location", as Find My's Me tab.
- **Device detail:** 20g's detail layout; Update location as a `.glass` button beside Directions.
- **Updating…:** `ProgressView().controlSize(.mini)` inside the status capsule.
- **On-request friend row:** `eye` and "Tap to see location" in `.footnote` secondary.
- **Setting:** a `Toggle` row with the description as a footer.

### Android (after Google Maps' location sharing)

- **Devices tab:** `ListItem`s (48 dp minimum) with a 40 dp `Surface` disc and a `CircularProgressIndicator` ring for battery, a trailing `more_vert` menu.
- **Offer:** a `secondaryContainer` card with a `Button`.
- **Device detail:** as 20g's.
- **Updating…:** a 12 dp `CircularProgressIndicator` in the status pill.
- **On-request friend row:** `visibility` and the line in `bodySmall`.
- **Setting:** a `ListItem` with a trailing `Switch` and supporting text. The look notifications use the `friend-looks` channel.

## Acceptance checks

**Devices and primary (both):**

1. Signing in on a first native device makes it primary ("Shares your location" on its row). Signing in on a second device lists both, with the second not primary.
2. "Use this {kind} as my location" on the second moves the primary: the first stops broadcasting within a second (Android's sharing notification goes, unless recording), friends' markers keep their place and update from the new device, and no `replayed` refusals appear.
3. `POST /location/e2ee/update` from a non-primary device, or from a web session, is refused per item with `not-primary`.
4. Signing the primary out shows the other device's offer at once. Nothing fails over by itself. A primary silent for 24 h (fixture) shows "{name} hasn't updated in a day".
5. Removing a device from another signs it out; its row and push tokens are gone.
6. Own-device reports open on another device and on the web. The server's row holds only ciphertext. The `device-location` and `device-info` vectors pass on web, iOS and Android.
7. Identity reset clears device names and locations, and each device re-sends them on its next run.

**On-demand (device checklist; needs the entitlement and push credentials):**

8. iPhone with the app terminated (`xcrun simctl terminate` doesn't apply: use a device) and Always: opening its owner's page on the web gets "Updating…", then a fresh fix within 10 s.
9. Pixel with the app swiped away and the service not running: the same, through a deferred `location` service. `adb shell dumpsys activity services` shows it start and stop; no notification stays.
10. Two viewers opening the same friend within 20 s cause one push (server logs one request id).
11. A still phone with a fix 2 min old answers from the cache: no GPS (`dumpsys location` / Instruments).
12. More than 12 requests in an hour: the 13th answers from the cache. Low Power Mode / Battery Saver: no high-accuracy fix.
13. Live mode sends a request every 45 s and stops after 5 min without interaction, or at once on leaving the page.
14. No push route (push variables unset): requests return `unavailable`, the pill never says "Updating…", and the device keeps the 5 min stationary refresh.
15. A still phone with a route sends 4 broadcasts an hour. The device checklist records battery against 20e's still row.
16. A token that APNs answers `410` for is deleted.

**Notify on look (both, plus the web as viewer):**

17. Turning the setting on clears the sharer's marker from every friend's map at once, stops the sharer's background location, and asks for notifications.
18. The friend's row reads "Tap to see location". Opening the page fetches a fix, shows it and the marker only while the page is open, and the sharer gets "{name} checked your location".
19. Reopening within 15 min updates the same notification without alerting. Live mode doesn't notify again. A `live` request with no recent `open` notifies.
20. A forged update without an open request is refused `on-request`. The answered row is gone 5 min after the last request.
21. Turning it off resumes sharing, and friends get a fix within seconds.

**Unit tests:** the request timing rules (`lib/friends/location-request.ts` on the web and its ports), the server's limits and de-duplication (`lib/location/location-request.ts`), `isShareActive` with requests, the device's fix choice (cache windows, motion, budget, power modes), device-encryption vectors, primary transitions (create claims, upsert doesn't), the `not-primary` and `on-request` refusals.

## Screenshots

Same conventions as 20: phone portrait, `--friends-fixture`, light and dark for the first two.

| Name | State |
|---|---|
| `light-lookout-devices` | Devices tab: this phone (primary), an iPad, an Android tablet stale |
| `dark-lookout-devices` | same, dark |
| `light-lookout-devices-offer` | no primary: the offer on top |
| `light-device-detail` | another device's detail with battery and Update location |
| `light-device-detail-this` | this device, not primary, with "Use this … as my location" |
| `light-friend-detail-updating` | friend detail, pill "Updating…" |
| `light-friend-row-on-request` | a friend row with "Tap to see location" |
| `light-friend-detail-on-request` | that friend's detail with the location and "{name} gets a notification when you check" |
| `light-settings-location-sharing` | Settings → Behavior → Location sharing |
| `light-notification-look` | the look notification on the lock screen |
| `light-map-devices` | device plates on the map, one stale, beside friends |

Web references: `/lookout` Devices tab and `/lookout/friend/<handle>` from the web build of the same change.

## Dependencies (outside the apps)

1. **Server:** the migration, the modules and endpoints above, Swagger, the push env vars in `.env.example`, the realtime rows in 13a.
2. **Web:** *Web* above, in the same change as the server.
3. **Apple:** the `com.apple.developer.location.push` entitlement (requested), the Push Notifications capability (`aps-environment`), the App Group and shared keychain group for both extensions, the `.p8` key.
4. **Firebase:** the project, `google-services.json` in `android/app` (not committed for release builds; injected in CI), `com.google.firebase:firebase-messaging`, and the service account for the server.
5. **iOS project:** targets `ParchmentLocationPush` and `ParchmentNotificationService`; the shared crypto and `LocationData` files in both.
6. **Android manifest:** `ParchmentMessagingService`; `BackgroundLocationService` gains `ACTION_LOCATE`; the `friend-looks` channel.
7. **Store review:** the App Store notes describe the location push use, as Apple's entitlement grant expects. Play's background-location declaration adds "a friend can ask for your current location".
8. **Docs:** `parchment-docs` gets the Devices page, the on-request setting, and a self-hosting page for the push variables.

## Server as built

- **Migration** `0073_location_devices`: drops `user_device`, `location_sharing_relationship` and `tracked_device`; adds `devices`, `push_tokens` and `location_sharing_settings` as in *Data model*. `push_tokens` gains a `locale` column: the `Accept-Language` sent with `PUT /devices/current/push-tokens`, which picks the language of the look alert's generic body. Identity reset nulls `encrypted_info` and `encrypted_location` and keeps the rows.
- **Modules:** `controllers/devices/` (tag `Devices`), `services/devices/devices.service.ts`, `services/location/location-request.service.ts`, `services/location/location-settings.service.ts`, `services/push/` (`push.service`, `apns.client`, `fcm.client`, `relay.client`, `push-tokens.service`), `lib/location/location-request.ts` (`LocationRequestTracker`: every limit, the in-flight map and look coalescing, clock-injected), `lib/push/` (payload builders and response classification), `config/push.config.ts`. `RateLimiter` moved to `lib/http/rate-limiter.ts` so the tracker can use it.
- **Realtime:** `emit.session` reaches one session (`Recipients.sessionIds`); `emit.user` the user's sessions. Removing, signing out or revoking a session (`destroySession`, `destroyOtherSessions`, `destroyAllSessions`, `revokeSession`) emits `device:removed` first. A session that merely expires loses its device by cascade without an event.
- **Routes from a device:** a session with a scoped API key is refused (`403`) on every `/devices` route. A device that changes its id under the same session replaces its old row.
- **Route to a device:** a primary counts as reachable when its session holds an open socket *or* it has a push route; `unavailable` only when it has neither. `location:requested` goes over the socket either way.
- **Request windows:** viewers join a request for 20 s; its id resolves (`GET /location/e2ee/requests/:id`) and admits on-request answers for 60 s, so a slow extension can still answer. Between 20 s and 30 s after a push, the same viewer gets `pending` with the original id, or `fresh` once a fix newer than that push is held.
- **Look notifications** go to every device of the sharer with an `apns` or `fcm` token, collapsed per viewer (`apns-collapse-id` = the first 32 hex of SHA-256 of `viewerHandle \0 sharerUserId`). The push carries the request id; any of the sharer's devices may resolve a look's id (`look: true`) to name the viewer. A look on an `open` that answers `fresh` gets its own look-only id. `throttled` and `unavailable` never notify.
- **Hold:** on-request rows are swept each minute once 5 min pass since both the viewer's last request and the row's write; after a restart the row's age alone decides.
- **Primary change:** `POST /devices/current/primary` asks the new primary for a fix when any share is active; `PUT /location/e2ee/settings` turning the flag off does the same. Changing a share emits `location-share:changed`, and when the primary has no open socket sends it a `shares` push and a locate.
- **Limits:** registration 30 a minute per user; token writes 30 a minute per user; reports 30 a minute per session; requests and locates per *The request* and *Locate a device*.
- **Push relay (client only):** with `PUSH_RELAY_URL` set, a platform without its own credentials sends through `POST {PUSH_RELAY_URL}/push/relay` with `{ kind, token, environment, message }`, where `message` is the same `PushMessage` the direct senders build from (`{ type, requestId?, collapseId?, alertBody? }`). The relay answers `{ outcome: 'sent' | 'invalid-token' | 'retry' | 'failed' }`; `invalid-token` deletes the token here. **TODO (hosted relay):** the parchment.app endpoint that accepts these is not built. It needs per-server authentication (a registered server key or signed requests), its own rate limits per sending server, and must log nothing beyond outcome counts.
- **Tests:** unit tests for the tracker, payloads (no names, handles or places), response handling and token cleanup, the APNs JWT, the request service, the devices and location controllers. `devices.service.db.test.ts` covers primary transitions, session binding, removal cascades, report replay, token moves and the 60-day sweep, and notify-on-look; it was written without a running Postgres and has not been run yet.

## Web as built

- **Devices tab** (`components/devices/DeviceList.vue`, `DeviceRow.vue`, `DeviceDisc.vue`; `views/devices/DeviceDetail.vue` at `/lookout/device/:id`): list, detail, Update location and Remove, without "Use this … as my location". The quiet or missing primary shows as a notice above the list, without the switch button. Each row's menu has **Show on map** (`friends.devices.showOnMap`).
- **Map plates:** `services/layers/markers/device-locations-layer.ts` draws `components/map/markers/DeviceMarker.vue`: 20g's disc plate with the `Smartphone` or `Tablet` glyph, the accent while the report is under 10 min old, the default paint at 80 % after, never a pulse. All the user's other devices show while the Friends layer is on or the Devices tab is open (`devicesStore.listOpen`); with both off, only the device whose page is open (`openDeviceId`). The current device is never drawn. Tapping a plate opens the device. Which devices show is `deviceMarkers` in `lib/devices/devices.ts`; reports arrive through `device:updated`, so Update location moves the plate.
- **State:** `stores/devices/devices.store.ts` (opened with `lib/identity/device-encryption.ts`, the `device-location` and `device-info` vectors in `vectors.json`), realtime in `stores/devices/devices-realtime.ts`; pure rules in `lib/devices/devices.ts`.
- **Requests:** `composables/friends/useLocationRequest.ts` with `lib/friends/location-request.ts`. Opening the friend's page, or tapping its status pill, asks; any pointer or wheel event on the page keeps live mode going; hiding the tab stops it and showing it asks again. The request constants and `LOCATION_STALE_AFTER_MS` (30 min) live in `lib/friends/friend-location.ts`.
- **On request:** `useFriendLocations().mapLocations` hides on-request friends except the one whose page is open (`revealedHandle`), and closing that page drops its fix. The row reads "Tap to see location".
- **Setting:** Settings → Behavior → Location sharing (`stores/friends/location-settings.store.ts`). The web has no Lookout sharing footer, so the switch lives only there. `friends.looks.needsPush` isn't shown on the web: the server doesn't expose the primary's `locate` capability.
- **Shared from:** the friend page's sharing row and the Friends tab's encryption notice say `friends.devices.usingOther` with the primary's name, or `friends.devices.noPrimary`. `friends.sharing.fromApp` is gone.

## iOS as built

- **Rules and crypto:** `lib/identity/DeviceEncryption.swift` (byte-identical to the web on both `device-record` vectors, run in `IdentityVectorsTests`); `lib/devices/Devices.swift` (opening, order, freshness, the quiet primary, the offer, the report throttle), `DeviceModel.swift` (the `utsname.machine` table), `RequestFix.swift` (fix choice, hourly budget, Low Power Mode); `lib/friends/LocationRequest.swift` (viewer timing and `isOnMap`). `FriendLocation` gains the relaxed refresh, the 50 m still filter and the 30 min stale window. Tests: `DevicesTests.swift` (`DevicesTests`, `RelaxedCadenceTests`, `LocationRequestTests`, `RequestFixTests`).
- **Devices:** `stores/devices/DevicesStore.swift` registers on every account open and again when the seed arrives (`IdentityStore.seed`'s `didSet`), sends sealed own reports (foreground, background, every broadcast under the throttle, every answer), handles `device:*` and `location:requested`, and calls `DELETE /devices/current` from `AuthStore.signOut`. Unknown primary counts as primary until the server says otherwise; a `not-primary` refusal clears it and reloads.
- **Broadcaster:** runs only on the primary with "Let me know when friends check my location" off; `sendOnce` carries `requestId`; the still tier uses `distanceFilter` 50 m and the gate 15 min once `locate` is registered with an iOS push route.
- **Requests:** `components/friends/FriendLocationRequest.swift` (open, pull, status tap, live every 45 s, stops on any other page or in the background; taps and scrolls keep it alive). On-request friends read "Tap to see location", stay off the map and the People layer except while their page is open (`FriendLocationsStore.mapEntries`, `reveal`/`conceal`), and their page says they'll know.
- **Answering:** `services/devices/LocationRequestAnswerer.swift` with `OneShotLocator` (motion over 5 min, `requestLocation` at the chosen accuracy) and `RequestLedger` (answered ids and the budget in the App Group, shared with the extension).
- **UI:** Lookout's Devices tab (`components/devices/DeviceList.swift`), the offer on the Devices and Friends tabs, `views/devices/DeviceDetailView.swift` at `device-detail` (this fixes `RouteParserTests.routeNamesMirrorTheWeb`), the switch in the Friends tab's sharing footer and Settings → Behavior → Location sharing.
- **Not runnable yet:** `ParchmentLocationPush` (`CLLocationPushServiceExtension`) and `ParchmentNotificationService` are built and embedded but inert. `PushRegistration` registers nothing while the build settings `PARCHMENT_PUSH` and `PARCHMENT_LOCATION_PUSH` are `NO` (the default). To turn them on: add `aps-environment` to the app's entitlements and `com.apple.developer.location.push` to the app's and `ParchmentLocationPush`'s entitlements in `project.yml`, set both settings to `YES`, regenerate. Only then is the seed copied to the shared keychain group and `location-push.json` (sealed v2 under the personal key, not v1) written. The extension links ParchmentKit as well as the listed shared files; check its memory on a device.
- **Map plates:** `components/map/DeviceMarkers.swift` (annotation views beside `TrackerMarkers`, held by `FriendMarkers`): a 28 pt accent disc with the `iphone`/`ipad` symbol, `.systemGray` at 80 % once stale, no pulse. Which devices show is `Devices.markers` (tests in `DevicesTests`); `DevicesStore.listOpen` follows Lookout's Devices tab and `openDeviceId` the device page. A row's context menu has Show on map. Shot on `--friends-fixture` without a server, so no basemap tiles.
- **Not built:** the look notification's lock-screen screenshot.
- **Engine crash, not 20h:** flying the camera into a detail page sometimes crashes the simulator build in `MLNMapView cameraIsChanging`, called from the engine's update thread (`_dispatch_assert_queue_fail`). The same stack appears in another worktree's report. The detail shots were taken with the fly disabled locally.

## Android as built

- **Rules and crypto:** `lib/identity/DeviceEncryption.kt` (byte-identical, `DeviceEncryptionTest` and `VectorsTest`), `lib/devices/Devices.kt`, `lib/devices/RequestFix.kt`, `lib/friends/LocationRequest.kt`; `FriendLocation` as on iOS, plus the 300 s still interval. Tests: `DevicesTest`, `RequestFixTest`, `LocationRequestTest`, `FriendsTest`.
- **Devices:** `stores/devices/DevicesStore.kt`, as on iOS. The name is `Settings.Global.DEVICE_NAME`, falling back to `Devices.model(MANUFACTURER, MODEL)`; tablets are `smallestScreenWidthDp >= 600`. `AuthStore.beforeSignOut` removes the device first. `AppContainer.wireDevices` connects it to sharing and push.
- **Answering:** `services/devices/LocationRequestAnswerer.kt` with `DeviceLocator` (`getCurrentLocation` with `CurrentLocationRequest`, Battery Saver) and `RequestLedger`. `BackgroundLocationService` gains `ACTION_LOCATE`: with sharing or recording running it just answers; otherwise it starts as a `location` service with `backgroundLocation.notification.locating` and `FOREGROUND_SERVICE_DEFERRED`, then stops.
- **FCM:** `ParchmentMessagingService` handles `locate` (service, or an expedited `LocateWorker` when demoted or refused), `look` and `shares`. `LookNotifications` posts on the `friend-looks` channel, tagged with the server's collapse id and grouped with a summary. `PushRegistration` sends `locate` only with background location and notifications on.
- **Firebase without a file:** `firebase-messaging` is a dependency, but there is no google-services plugin. `app/build.gradle.kts` reads `android/app/google-services.json` into `BuildConfig.FCM_*` when the file exists, and `PushRegistration` initialises Firebase from those fields. Without the file the fields are empty, Firebase never starts and the app runs with push off. The file is git-ignored. It needs clients for both `app.parchment` and `app.parchment.debug`.
- **UI:** the Devices tab (`components/devices/DeviceList.kt`; Lookout's tabs now scroll so all four fit), `views/devices/DeviceDetail.kt` at `device-detail` (added to `RoutePathTest`), the friend page's requests (`components/friends/FriendLocationRequest.kt`), "Tap to see location", and the switch (`components/friends/NotifyOnLookSection.kt`) in the sharing footer and Settings → Behavior.
- **Map plates:** `components/map/markers/DeviceMarkers.kt` over the map beside the tracker plates: a 28 dp `primary` disc with `ic_smartphone`/`ic_tablet_android`, `outline` at 80 % once stale, no pulse. `Devices.markers` picks them (tests in `DevicesTest`); `DevicesStore.listOpen` and `openDeviceId` follow the Devices tab and the device page. The row's `more_vert` menu has Show on map. Checked on `--ez friends-fixture true`: plates, the stale tablet, Show on map and a plate tap opening the device.
- **Not run live:** everything signed-in was checked with `--ez friends-fixture true` (`--es devices-fixture secondary|no-primary`, `--ez request-fixture true`) and unit tests. The FCM paths, the deferred service and the look notification need Firebase and a device.

## Decisions for the user

1. **Push for self-hosted servers.** APNs and FCM accept pushes for the App Store and Play builds only from servers holding Parchment's own `.p8` key and Firebase service account. A self-hosted Parchment server won't have them, so on-demand requests, look notifications and spec 23's countdown would answer `unavailable` there. The usual fix is a **push relay** run by the hosted service, as Matrix's Sygnal and Mastodon's relays are. The self-hosted server sends `{ token, kind, requestId }`, and since payloads carry nothing else, the relay learns only timing. Options: build the relay, accepting that self-hosters' timing passes through parchment.app; or leave push off for self-hosters, who fall back to the 5 min cadence and can't use the on-request setting. **Recommended:** the relay, behind an opt-in variable (`PUSH_RELAY_URL`), after this feature ships on the hosted server.

## References

- Apple, [Creating a location push service extension](https://developer.apple.com/documentation/corelocation/creating-a-location-push-service-extension)
- Apple, [Location Push Service Extension entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.location.push)
- Apple, [`startMonitoringLocationPushes(completion:)`](https://developer.apple.com/documentation/corelocation/cllocationmanager/startmonitoringlocationpushes(completion:))
- Apple, [Sending notification requests to APNs](https://developer.apple.com/documentation/usernotifications/sending-notification-requests-to-apns): `apns-push-type: location`, the `.location-query` topic, token auth only, priority 10 for an immediate answer
- Apple, [Establishing a token-based connection to APNs](https://developer.apple.com/documentation/usernotifications/establishing-a-token-based-connection-to-apns)
- Apple Developer Forums, [Location push token vs the APNs token](https://forums.developer.apple.com/forums/thread/693361) (`DeviceTokenNotForTopic`) and [extension memory limit](https://developer.apple.com/forums/thread/734870) (about 24 MB)
- Apple, [Modifying content in newly delivered notifications](https://developer.apple.com/documentation/usernotifications/modifying-content-in-newly-delivered-notifications)
- Firebase, [Setting the priority of a message](https://firebase.google.com/docs/cloud-messaging/android/message-priority): demotion when no notification follows, `onMessageReceived` time, expedited jobs
- Firebase, [Send a message using FCM HTTP v1](https://firebase.google.com/docs/cloud-messaging/send-message) and [Best practices for token management](https://firebase.google.com/docs/cloud-messaging/manage-tokens)
- Android, [Restrictions on starting a foreground service from the background](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start): the FCM exemption, the while-in-use check and the `ACCESS_BACKGROUND_LOCATION` rule
- Android, [Background location limits](https://developer.android.com/about/versions/oreo/background-location-limits): "only a few times each hour" without a foreground service
- Android, [Foreground service types: location](https://developer.android.com/develop/background-work/services/fgs/service-types#location) and [changes by version](https://developer.android.com/develop/background-work/services/fgs/changes)
- Android, [`Notification.Builder.setForegroundServiceBehavior`](https://developer.android.com/reference/android/app/Notification.Builder#setForegroundServiceBehavior(int)) (`FOREGROUND_SERVICE_DEFERRED`)
- Google Play services, [`CurrentLocationRequest.Builder`](https://developers.google.com/android/reference/com/google/android/gms/location/CurrentLocationRequest.Builder)
