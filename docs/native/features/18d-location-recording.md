# 18d · Location recording (native only)

The phone records where the user goes, in the background, and saves it to their own location tracker, so Timeline (18) and place visits (18b) fill in without a second tracking app. It's the first **native-only** feature: the web can't read location while a page is closed, so there's nothing on the web to clone. See *Parity exception*.

It's built on **Always** location, which the user approved for two uses, asked for in one flow:

| Use | Spec | Needs Always for |
|---|---|---|
| Recording location history | this file | Recording all day, whether or not the app has been opened |
| Sharing with friends after the app is closed or the phone restarts | [20](20-lookout.md) 20e, [22](22-friends.md) | Keeping the broadcaster alive with no session started on screen |
| Guidance | [14e](14e-guidance.md) | Not needed. Guidance stays on When In Use. |

Needs [18](18-timeline.md) (the Dawarich credentials and `isLocationHistoryActive`), [13](13-library.md) (the seed and personal key, to open those credentials with no UI), [13a](13a-data-layer.md) (the account database, the local vault and the mutation queue), [11](11-settings.md) (the Behavior page and Battery saver) and 14e's location plumbing (`CLServiceSession` handling, the Android location foreground service).

**Clones:** nothing from the web. The server code it reads, for the upload format and credentials, is:

- `server/src/services/integrations/dawarich/` (how the server talks to Dawarich: base URL, `Authorization: Bearer <apiToken>`)
- `server/src/services/integrations/core/integration-definitions.ts` (the `dawarich` definition: `user-e2ee` only, `locationHistory` capability)
- `web/src/services/integrations/integrations.service.ts` `hydrateE2eeConfigs` (already ported by 18)

## Scope

**In this phase:**

1. The shared **background location permission flow**, used by this spec and by 20e, so the user is asked once.
2. Recording on iOS and Android: stays (visits), and the routes between them in **Places and routes** mode.
3. Uploading straight from the phone to the user's Dawarich, through an offline queue.
4. Settings → Behavior → **Location history**: turn on and off, detail, pause, the upload queue and its deletion, the permission state.
5. Battery rules: Low Power Mode, Battery saver, low battery.
6. Store review material and the privacy copy, as new web strings.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| A Parchment-hosted, end-to-end encrypted history store (option B) | A product decision once there's demand from users without a tracker | See *Where the points go*. The recorder writes to a sink interface, so B can be added later without touching it. |
| Connecting Dawarich from the app | Integrations settings (18's deferral) | Until then, recording's "Connect a tracker" opens the Integrations placeholder, and users connect on the web |
| Other trackers (OwnTracks HTTP, Home Assistant) | A tracker the server can also read from | Recording writes only where Timeline can read back. Today that's Dawarich only. |
| Editing or deleting history already uploaded | Dawarich | That's the tracker's own UI. Settings links to it. |
| A Control Centre / Quick Settings tile for pausing | Later | *Open questions* 3 |

## Where the points go

This was 18's open question 1. Both options were weighed against the server's integration code and Dawarich's API.

### A · Straight to the user's Dawarich (recommended)

The phone posts batches to the user's own Dawarich using the address and token it already opens for Timeline. Parchment's server never sees a point.

- **Endpoint:** `POST <url>/api/v1/overland/batches` with `Authorization: Bearer <apiToken>` and a JSON body `{ "locations": [Feature, …] }` in the [Overland](https://github.com/aaronpk/Overland-iOS#api) format. Dawarich's `ApiController` accepts the token as a bearer header or as `?api_key=`. Use the header so the token never sits in a URL or a log line. The `batches` controller answers **201** `{ "result": "ok" }`, **422** for an unreadable timestamp, **401** for a bad key *or* an exceeded points limit, and **500** for anything else.
- **What Dawarich keeps** (`Overland::Params`): `geometry.coordinates` → position; `properties.timestamp`; `altitude`; `speed` → velocity; `horizontal_accuracy`, `vertical_accuracy`; `battery_level` (0–1, stored × 100) and `battery_state`; `device_id` → tracker id; `motion` → motion data. It also stores the **whole feature** as `raw_data`, so the apps send nothing beyond the fields below.
- **Stops and trips:** Dawarich derives visits and tracks from points itself. That's what Timeline and 18b already read (`/api/v1/timeline`, `/api/v1/tracks`, `/api/v1/visits`), so a recorded day shows in Timeline with no server change.
- **No CORS on native.** The web couldn't post to an arbitrary Dawarich from the browser. The apps can.

### B · A new end-to-end encrypted Parchment store

Points sealed on the phone with a key from the identity seed, stored by Parchment's server, readable only on the user's devices.

- **Key:** HKDF-SHA256(seed, no salt, info `parchment-location-history-v1`, 32 bytes), added to 13's key table.
- **Record** `location-history-batch`, a v2 envelope with AAD:

  | Field | Value |
  |---|---|
  | `userId` | the signed-in user |
  | `recordType` | `location-history-batch` |
  | `recordId` | the batch id, a UUID v4 minted on the phone |
  | `keyContext` | `parchment-location-history-v1\|day=<YYYY-MM-DD>` (the day the server indexes it under, so the server can't move a batch to another day) |

- **Plaintext:** `{ "v": 1, "tz": "<IANA zone>", "points": [[tMs, lat, lng, acc, alt|null, speed|null, course|null, motion|null], …], "visits": [{ "arrivedAt", "departedAt"|null, "lat", "lng", "radius" }] }`, at most 1,000 points.
- **Server, new module `location-history-e2ee`** (controller, service, a Drizzle table `location_history_batches (id uuid pk, user_id, day date, start_at, end_at, encrypted_batch, km_version, size, created_at)` with an index on `(user_id, day)`):

  | Call | Returns |
  |---|---|
  | `PUT /location-history/e2ee/batches/:id { day, startAt, endAt, encryptedBatch, kmVersion }` | 204; idempotent by id; 409 `{ kmVersion }` on a stale key version; 413 above 256 KB |
  | `GET /location-history/e2ee/batches?from=YYYY-MM-DD&to=YYYY-MM-DD&cursor=` | `{ batches: [{ id, day, startAt, endAt, encryptedBatch, kmVersion }], nextCursor }` |
  | `DELETE /location-history/e2ee/batches/:id` and `DELETE /location-history/e2ee?from&to` (no range: everything) | 204 |
  | `GET /location-history/e2ee/usage` | `{ batches, bytes, oldestDay, quotaBytes }` |

  Gated by `location:sharing`, as Timeline is, with a per-tier quota and a server-side retention sweep by `day`. 13i's rotation re-seals the batches (`rebuild-records` gains the type).
- **Timeline** would need a second provider that works on the client: fetch the batches, open them, then run stop and trip detection and daily totals locally to build the same `LocationHistory` shape. The web would need that too, or recorded history would be app-only.
- **What it leaks:** day, time span, batch count and size, which show when the user moves. That can be reduced by indexing by day only and padding batches to size buckets.

### Recommendation: A now, B later

1. **It keeps the privacy promise as it stands.** Today's promise is "Parchment never holds your location history" (18, *What the web does*). With A, the history goes from the phone to a server the user runs, and Parchment's server isn't involved at all. B would change the promise to "Parchment holds it, encrypted". That's defensible, but it's a new claim and needs its own review.
2. **Timeline works unchanged.** Dawarich already turns points into the stays and tracks that 18 and 18b draw. B needs a client-side stop and trip detector, on three platforms, before a single day shows.
3. **No server work and no storage costs.** B is a new server module, a table that grows without bound, quotas, retention and key-rotation support.
4. **The credentials are already there.** The phone already opens `{ url, apiToken }` from the user's sealed integration config for Timeline.

**The cost:** recording only helps users who run Dawarich. Users without a tracker see "Connect a tracker" (*Settings*). That's the case for building B later, behind the same recorder: the recorder writes to a `LocationHistorySink`, with `DawarichSink` in this phase and room for an `E2eeHistorySink` that seals batches per the format above.

## What the apps have today

| | iOS | Android |
|---|---|---|
| Location permission | When In Use (`NSLocationWhenInUseUsageDescription`, hard-coded text) | `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` |
| Background location | none yet; 14e adds `UIBackgroundModes` `location` and a When In Use background session | none yet; 14e adds a `location` foreground service started from the Start tap |
| Motion | 14e adds `NSMotionUsageDescription` | 14e adds `ACTIVITY_RECOGNITION` |
| Dawarich credentials | 18 opens them on demand, in memory | same |
| Queue | 13a's `mutations` table and handler registry | same |

**New in both apps:** the background location permission flow; `LocationRecorder` with its stay detector and point thinning; `DawarichSink` and the `location-history.upload` queue handler; the `recording_points` buffer table; the Location history settings section; a boot and update receiver on Android.

## Background location permission (shared with 20e)

One flow, `BackgroundLocationPermission.request(reason:)`, with reason `recording` or `sharing`. It runs **only** when the user turns one of those on, never at launch, never for Directions or guidance.

### The steps

Run only the steps that are still undecided:

1. **When In Use.** If location was never asked, ask for When In Use first, through the same prompt 14e uses (on iOS this step merges with step 3; see below).
2. **Android only: Play's prominent disclosure** (*Copy*: `backgroundLocation.explainer.*`, *Store review*). Google Play requires it right before the background request, accepted with a tap, so it stays, kept to the title, one line and one primary button, `backgroundLocation.explainer.continue`. Swiping it away cancels the request. **iOS shows no sheet** (no priming or explainer dialogs; the user asked for none): the system prompt is the first thing the user sees.
3. **Always.**
   - **iOS:** `requestAlwaysAuthorization()`.
     - When In Use already granted (the usual case, after Directions): iOS shows the upgrade prompt straight away, "Change to Always Allow" or "Keep Only While Using".
     - Never asked: iOS shows the When In Use prompt instead. "Allow While Using App" grants **provisional Always**: the status reads `.authorizedAlways`, Settings still shows While Using, and iOS asks the user to confirm Always later, the first time the app gets a location event in the background. The apps start recording or sharing at once, so that confirmation comes soon,.
     - The call works **once per install**. After that, Always can only be changed in Settings, so a second request opens the *Settings sheet* instead.
   - **Android (API 31+):** `ACCESS_BACKGROUND_LOCATION` alone, after fine location is held. The system doesn't prompt. It opens the app's location page in Settings, where the user picks "Allow all the time" (the label is `PackageManager.getBackgroundPermissionOptionLabel()`, which the *Settings sheet* quotes). When `shouldShowRequestPermissionRationale` is false after a denial, the system won't open it again. Open `ACTION_APPLICATION_DETAILS_SETTINGS` from the *Settings sheet* instead.
4. **Precise.**
   - iOS: if precise location is off, a sheet `backgroundLocation.precise.*` with Open Settings. `requestTemporaryFullAccuracyAuthorization` lasts one session, which isn't enough for all-day recording.
   - Android: if only coarse is held, ask for `ACCESS_FINE_LOCATION` again, which shows the upgrade.
   - Approximate fixes (kilometres wide) make stays and routes meaningless.
5. **Motion**, for recording only: iOS's motion prompt on the first `CMMotionActivityManager` query; Android `ACTIVITY_RECOGNITION`. Both may already be granted by 14e.
6. **Notifications** (Android 13+): `POST_NOTIFICATIONS`, for the foreground service's notification while moving or sharing.

### Outcomes

| Result | Recording | Sharing (20e) |
|---|---|---|
| Always (or provisional Always) and precise | On | Keeps going after the app is closed and after a restart |
| When In Use only (declined the upgrade, or "Keep Only While Using" later) | Stays off. The switch turns back off and the *Settings sheet* explains. | Works as 20e did before: while the app runs, with the blue indicator (iOS) or the notification (Android). The sharing row says `backgroundLocation.sharing.stopsWhenClosed`. |
| Location denied | Off, *Settings sheet* | Off (20e's denied alert) |
| Approximate only | Off, precise sheet | Shares, with the large accuracy (22's *Open questions* 14) |
| Motion denied | On. Stay detection uses location alone (slower to notice a stop, see *Recording*). | Not used |
| Notifications denied (Android) | On. The service still runs; its notification is only in the task manager. One notice, `backgroundLocation.notificationsOff`. | Same |

**Settings sheet:** title `backgroundLocation.settings.title`, body `.body` (says what to pick: "Always" on iOS, the system's background label on Android), one primary button `backgroundLocation.settings.open` (iOS `UIApplication.openSettingsURLString`; Android `ACTION_APPLICATION_DETAILS_SETTINGS`). When the app comes back to the foreground, re-read the state. If Always is now granted, finish turning the feature on.

**Asked once:** the Android disclosure's "shown" flag is device-wide (`background-location-explainer` in device prefs), shared by both reasons. A second feature turned on later goes straight to step 3, or skips it when Always is already held.

### Losing it later

`locationManagerDidChangeAuthorization` on iOS; a permission check on every foreground, boot and service start on Android (revoking a permission kills the process there).

- **Downgraded to When In Use:**
  - Recording stops. Its settings row reads `locationRecording.status.needsAlways`, with Open Settings.
  - Sharing falls back to while-the-app-runs.
  - iOS's periodic "Parchment has been using your location in the background" reminder can cause this at any time. Nothing re-asks by itself.
- **Denied or location off:** both stop. Points already buffered still upload.

## Recording

`LocationRecorder`, one per app, at app scope (never in a view), started when recording is on, its permission holds and it isn't paused. It records for the account that turned it on.

### Two levels of detail

| Mode | Default | Records | Uses | Battery budget (attributed to the app in the OS battery screen) |
|---|---|---|---|---|
| **Places and routes** (`routes`) | yes | Every stay, plus the route between stays at walking-to-driving detail | Stays as below, plus GPS only while moving | ≤ 3 % per hour of travel, about 0 while still; ≤ 6 % on a typical day with 1–1.5 h of travel |
| **Places only** (`places`) | | Every stay, plus coarse points when the system reports a large move (about 500 m) | No GPS session | ≤ 1 % per day |

**Drops to Places only by itself** (and back when the condition clears), and the settings row says why (`locationRecording.status.savingBattery`):

- iOS Low Power Mode (`ProcessInfo.isLowPowerModeEnabled`, `NSProcessInfoPowerStateDidChange`) or Android Battery Saver (`PowerManager.isPowerSaveMode`)
- 11's Battery saver
- battery under 15 % and not charging
- Android's `getLocationPowerSaveMode()` turning GPS off with the screen off

### iOS

| Piece | API | Role |
|---|---|---|
| Authorization | [`CLServiceSession(authorization: .always)`](https://developer.apple.com/documentation/corelocation/clservicesession), held while recording | Declares that the app needs Always, so the system can explain and recover it |
| Stays | [`startMonitoringVisits()`](https://developer.apple.com/documentation/corelocation/cllocationmanager/startmonitoringvisits()) → `CLVisit` arrivals and departures | The low-power stay signal, the same one behind the system's Significant Locations. **Relaunches** a terminated app. |
| Large moves | [`startMonitoringSignificantLocationChanges()`](https://developer.apple.com/documentation/corelocation/cllocationmanager/startmonitoringsignificantlocationchanges()) | About 500 m moves, from cell and Wi-Fi. **Relaunches** a terminated app. The backbone of Places only, and the safety net that wakes Places and routes if everything else has stopped. |
| Leaving a stay | [`CLMonitor`](https://developer.apple.com/documentation/corelocation/clmonitor) named `recording`, one `CircularGeographicCondition` of 150 m around the current stay | Notices a departure in seconds rather than minutes (a `CLVisit` departure can lag). It persists across launches and relaunches the app. |
| Routes (Places and routes only) | [`CLLocationUpdate.liveUpdates(_:)`](https://developer.apple.com/documentation/corelocation/cllocationupdate) with a [`CLBackgroundActivitySession`](https://developer.apple.com/documentation/corelocation/clbackgroundactivitysession), from a departure until the next stay | The detailed track. Configuration from `CMMotionActivity`: `.automotiveNavigation` for automotive, `.fitness` for walking, running and cycling, `.default` when unknown. Switches when the activity changes. |
| Motion | `CMMotionActivityManager` | Activity for the configuration, and the `motion` field |

- **Starting a route:** a `CLMonitor` exit, a `CLVisit` departure, or a significant change more than 200 m from the stay starts `liveUpdates`.
- **Ending a route:** `CLLocationUpdate.stationary` true for 3 min, or a `CLVisit` arrival, ends it. Then record the stay and re-arm the monitor condition there.
- **Gaps:** `liveUpdates` reports `insufficientlyInUse` or `serviceSessionRequired` when authorization fell short. Stop the route and update the settings status.
- **Relaunch:** in `application(_:didFinishLaunchingWithOptions:)`, before returning, on every launch including a background one (`launchOptions[.location]`), recreate the `CLServiceSession`, the `CLLocationManager` with visit and significant-change monitoring, the `CLMonitor` (by the same name, then read its `events`), and, if a route was in progress, the `CLBackgroundActivitySession` and `liveUpdates`. Apple's documented pattern: sessions don't survive a relaunch, and events wait until they're recreated.
- **Force quit:** visit and significant-change monitoring are expected to relaunch the app after a force quit too. Routes stop until the next relaunch. This is a device-checklist item, not something to work around.
- **Indicator:** `showsBackgroundLocationIndicator = false` (the default for Always). The status-bar arrow and Settings → Privacy show the app's use, as for Find My.
- **Project:** `UIBackgroundModes` `location` (14e adds it), `NSLocationAlwaysAndWhenInUseUsageDescription`, `NSMotionUsageDescription`.

### Android

`WorkManager` can't do this: periodic work runs at most every 15 min, and is deferred further under Doze. Background location requests without a foreground service are [limited to a few fixes an hour](https://developer.android.com/about/versions/oreo/background-location-limits). So:

| Piece | API | Role |
|---|---|---|
| Activity | [Activity Recognition Transition API](https://developer.android.com/develop/sensors-and-location/location/transitions) (`ActivityRecognitionClient.requestActivityTransitionUpdates`, `PendingIntent`) for `STILL`, `WALKING`, `RUNNING`, `ON_BICYCLE`, `IN_VEHICLE`, enter and exit | The low-power "started moving" and "stopped" signal. Its events are an [exemption](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) that lets the app start a foreground service from the background. |
| Leaving a stay | [Geofencing API](https://developer.android.com/develop/sensors-and-location/location/geofencing), one 150 m geofence around the current stay, `GEOFENCE_TRANSITION_EXIT`, `PendingIntent` | The fallback departure signal, also an exemption. Needs background location. |
| Stays (both modes) | `STILL` enter, then a balanced-power fix after 3 min still → arrival at the time `STILL` began; departure at the next moving enter or geofence exit | The stay detector (*Stays*), because Android has no visit API |
| Coarse points (Places only) | `FusedLocationProviderClient.requestLocationUpdates(request, pendingIntent)`, `PRIORITY_BALANCED_POWER_ACCURACY`, interval 15 min, minimum distance 500 m | Batched background fixes, the counterpart of iOS's significant change |
| Routes (Places and routes only) | Foreground service `BackgroundLocationService`, type `location`, from a moving transition until the next stay; fused `PRIORITY_HIGH_ACCURACY`, interval 5 s walking or cycling and 2 s in a vehicle, minimum distance 10 m | The detailed track |

- **Starting the service from the background is allowed here**, on two counts:
  - The transition or geofence event exempts the start from Android 12's background-start ban.
  - Holding `ACCESS_BACKGROUND_LOCATION` exempts a `location`-type service from Android 14's [while-in-use check](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start#wiu-restrictions).

  Catch `ForegroundServiceStartNotAllowedException` and `SecurityException` anyway, and fall back to coarse points until the next transition.
- **One service, several reasons.** The same `BackgroundLocationService` serves recording while moving and 20e's sharing. It runs while either needs it, with one notification (*Notification*). It's `START_STICKY`: a system restart comes from a system component, which background location covers. On restart, if no reason holds any more, it stops itself.
- **Reboot and update:** geofences and transition registrations are cleared on reboot and on reinstall. A receiver for `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` (`RECEIVE_BOOT_COMPLETED`) re-registers transitions, the geofence and the coarse request when recording is on and background location is held. If a route or a share was in progress, it starts the service. `location` isn't one of the types Android 15 bars from `BOOT_COMPLETED` (`dataSync`, `camera`, `mediaPlayback`, `phoneCall`, `mediaProjection`, `microphone`). Not `LOCKED_BOOT_COMPLETED`: the account database and the Keystore-wrapped secrets need the user's first unlock.
- **Doze:** a running foreground service keeps sensor and network access. Between routes, the app relies on transition and geofence `PendingIntent`s, which Doze delivers. No wake locks, no `AlarmManager`, no `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- **Manifest:** `ACCESS_BACKGROUND_LOCATION`, `ACTIVITY_RECOGNITION`, `RECEIVE_BOOT_COMPLETED`, plus 14e's `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION` and `POST_NOTIFICATIONS`; the service with `foregroundServiceType="location"`; the boot receiver, not exported.

**Notification** (Android, while the service runs): channel `background-location` (`backgroundLocation.channel.name` / `.description`), `IMPORTANCE_LOW`, ongoing, `location_on` small icon.

- Title, by what's active:
  - `backgroundLocation.notification.recording`: "Recording this trip"
  - `.sharing`, with `{n}` friends
  - `.both`
- Actions:
  - `locationRecording.pause` (pause for 1 h), while recording
  - 20e's Stop sharing, while sharing
- Tapping opens Settings → Behavior → Location history, or Lookout when only sharing.
- Between routes there is no service and no notification.

### Stays

A **stay** is the user staying within 100 m for at least 5 min:

- On iOS, a `CLVisit`, or a route ended by 3 min of `stationary`.
- On Android, the stay detector above.
- Without motion permission, both platforms fall back to location alone: a stay begins once 5 min of fixes fall within 100 m of their centroid, and ends when a fix lands outside 150 m.

A stay is recorded as two points, uploaded in order:

- **Arrival:** the stay's centre, timestamp the arrival, `motion: ["stationary"]`.
- **Departure:** the same point at the departure time.

CLVisit's `departureDate` of `distantFuture` means it's still going on.

### Points kept while moving (`thinning`)

A pure function, `lib/location-history/thinning` on both platforms. It keeps a fix when **all** of these hold:

1. `horizontal_accuracy` ≤ 50 m (≤ 200 m in Places only).
2. It isn't older than the last kept fix, and isn't from the cache: iOS skips fixes older than 10 s at delivery; Android skips `Location.isMock` outside debug builds.

and **any** of these holds:

| Rule | Walking, running | Cycling | Vehicle, unknown |
|---|---|---|---|
| moved ≥ d and ≥ t since the last kept fix | 15 m, 5 s | 25 m, 4 s | 50 m, 3 s |
| course changed ≥ 30° and moved ≥ 5 m | ✓ | ✓ | ✓ |
| 60 s since the last kept fix, moved ≥ accuracy | ✓ | ✓ | ✓ |

A typical hour comes to about 300–700 points walking and 700–1,200 driving. Shared test cases live in `docs/native/fixtures/location-recording/thinning.json` (*Dependencies* 3).

### What a point looks like

Each kept point is buffered as one Overland feature, the exact JSON that gets uploaded:

```json
{
  "type": "Feature",
  "geometry": { "type": "Point", "coordinates": [-80.84313, 35.22709] },
  "properties": {
    "timestamp": "2026-12-07T14:03:11Z",
    "horizontal_accuracy": 8,
    "altitude": 221,
    "vertical_accuracy": 4,
    "speed": 1.4,
    "course": 270,
    "motion": ["walking"],
    "battery_state": "unplugged",
    "battery_level": 0.82,
    "device_id": "parchment-ios-3f9a1c2e"
  }
}
```

- Coordinates in degrees, 5 decimals (about 1 m). `timestamp` in ISO 8601 UTC, whole seconds. Distances in metres, speed in m/s, course in degrees from north.
- Unknown values are **left out**: negative `speed` or `course` on iOS, a missing `hasSpeed()` on Android.
- `motion`: one of `stationary`, `walking`, `running`, `cycling`, `driving`, from the platform's activity.
- `battery_state`: `unknown`, `charging`, `full`, `unplugged`. `battery_level` 0–1.
- `device_id`: `parchment-<ios|android>-` plus the first 8 hex characters of 11's device id. It's Dawarich's tracker id, so the user can tell the phone's points from other trackers. It never includes the device name.
- Nothing else: no Wi-Fi name, no address, no place name. Dawarich keeps the raw feature.

## Upload and offline queue

### The buffer

- **Table** `recording_points` in the account database (the next schema version):

  ```sql
  CREATE TABLE recording_points (seq INTEGER PRIMARY KEY AUTOINCREMENT, recorded_at INTEGER NOT NULL, point BLOB NOT NULL);
  ```

  `point` is the feature JSON sealed by 13a's **local vault**, with `recordId` `recording_points:<seq>`. Plaintext locations never reach the disk unsealed (13a's rule).
- **Written** by the recorder as points are kept, in one transaction per delivery.
- **Retention:** at most 14 days or 100,000 points. Past either limit, the oldest are dropped and the settings row says `locationRecording.queue.dropped` once. Uploaded points are deleted from the phone. Nothing recorded stays on the phone after upload, except the recorder's own state (the current stay's centre and the last kept fix, in memory, and the stay centre in account `settings` for relaunches).

### Batches into 13a's mutation queue

- **When to batch:**
  - the buffer holds ≥ 100 points
  - the oldest point is 15 min old
  - a stay begins (so a finished route reaches Timeline soon)
  - the app comes to the foreground
  - the user taps Upload now
- **How:** in one transaction, take up to 500 of the oldest points, delete them from `recording_points`, and `enqueue("location-history.upload", { batchId, points }, label)` in `mutations`. 13a seals the payload and label.
- **Handler** `location-history.upload`, registered at app start like every handler. The steps:
  1. Open the Dawarich config (18's *The tracker's credentials*) from the cached `integrations:configurations` envelope and the seed. This works in the background: the seed is in the Keychain (`AfterFirstUnlockThisDeviceOnly`) or the Keystore, readable once the phone has been unlocked once since boot.
  2. Keep the opened values in memory for this flush only. **Never write them**, the same rule as 18.
  3. `POST /api/v1/overland/batches` with the batch.
- **Results:**

  | Result | Kind | Then |
  |---|---|---|
  | 201 | success | Clear Dawarich's degraded flag if set |
  | network error, timeout, 5xx, 429 | retriable | Stays `pending`; the flush stops (13a) |
  | identity not ready, no credentials, tracker off | retriable | Stays queued. The status says `locationRecording.status.needsTracker`. |
  | 401 | failed | Mark Dawarich degraded (18's flag). Status `locationRecording.status.trackerRefused`. Pause new batching, but keep recording into the buffer. Dawarich uses 401 both for a bad key and for an exceeded points limit, so the copy covers both. |
  | 422 | failed | One point in the batch has a bad timestamp: split it in halves and re-enqueue, down to single points, then drop the bad one and log it |
  | other 4xx | failed | Keep the entry `failed`, and show the count in settings with Retry and Delete |

- **Replays are safe:** Dawarich skips a point with the same position, time and user. A batch that landed before the app was killed doesn't double up (*Acceptance checks* 9 confirms this).
- **Flush triggers** are 13a's, plus every batch made in the background. iOS wraps each flush in `beginBackgroundTask(withName: "location-upload")`. Android flushes inside the service when it's running, and otherwise through a one-time expedited `WorkManager` request with `NetworkType.CONNECTED`. A one-time request has no 15 min floor.
- **Address:** the tracker URL must be `https://`. An `http://` address (allowed on the web for LAN servers) fails ATS on iOS and cleartext rules on Android. Recording stays off with `locationRecording.status.needsHttps` (*Open questions* 2).

## Settings → Behavior → Location history

A section on 11's Behavior page, titled `locationRecording.sectionTitle`, anchor `#location-history`, after Location. Native only: 11's `shippedSections` gains `behavior.location-history` in the apps, and the web never renders it.

| Row | Shows | Does |
|---|---|---|
| **Record location history** (`locationRecording.title`), a switch | Off: `locationRecording.descriptionOff` ("Saves where you go to your Dawarich"). On: the status line (below). | On → the permission flow with reason `recording`, then start. Off → stop at once and unregister everything. Points already buffered still upload. |
| **Detail** (`locationRecording.detail.title`), on only | `locationRecording.detail.routes` ("Places and routes") / `.places` ("Places only"), second line `.routesHint` / `.placesHint` with the battery cost in plain words | Picks the mode (stored per device, *Stored state*) |
| **Pause** (`locationRecording.pause`), on only | While paused: `locationRecording.pausedUntil` with the time, or `.pausedIndefinitely` | A menu: `locationRecording.pauseFor.1h`, `.tomorrow` (09:00 tomorrow, 20e's rule), `.untilResumed`. While paused the row reads **Resume** (`locationRecording.resume`). Pausing unregisters everything, as Off does, but keeps the setting and records nothing. A timed pause ends by itself. iOS has no timed wake, so a timed pause keeps only significant-change monitoring, discards its fixes and checks the end time on each one and on every foreground. Android uses a one-time `WorkManager` request at the end time. |
| **Waiting to upload** (`locationRecording.queue.title`), when the buffer or queue isn't empty | `locationRecording.queue.count` (`{n}` points, plural), and failures if any | **Upload now** (`locationRecording.queue.upload`), and **Delete** (`locationRecording.queue.delete`, destructive, with a confirmation `locationRecording.queue.deleteConfirm`) which clears `recording_points` and every `location-history.upload` entry |
| **Background location** (`backgroundLocation.title`) | `backgroundLocation.state.always` / `.whileUsing` / `.off`, and what uses it: `backgroundLocation.usedBy` with "Location history" and/or "Sharing with {n} friends" | Opens the system Settings page for the app |
| **Open my tracker** (`locationRecording.openTracker`) | The tracker's host | Opens the Dawarich URL in the browser, where the user edits or deletes history |
| Footer | `locationRecording.privacy` (the privacy copy below) | |

**Status line** (second line of the main switch, first match wins):

1. No active tracker: `locationRecording.status.needsTracker`, and the switch is disabled. A **Connect a tracker** button (`timeline.noIntegration.configure`) opens Integrations settings.
2. Not Always: `.needsAlways` with Open Settings.
3. Not precise: `.needsPrecise`.
4. Tracker refused: `.trackerRefused`.
5. `http://` tracker: `.needsHttps`.
6. Saving battery: `.savingBattery`.
7. Paused: `locationRecording.pausedUntil`.
8. Otherwise `.lastSaved` with the time since the last 201 ("Saved 4 min ago"), or `.recording` before the first upload.

**From Timeline:** when a tracker is active and recording is off, Timeline's toolbar menu gains **Record on this phone** (`locationRecording.timelineEntry`), which opens this section. Nothing is added to the timeline list itself.

**Account:** recording belongs to the account that turned it on. Signing out of that account stops recording and deletes its buffer and queue, with the account (13a). Switching the active account doesn't stop it.

### Stored state

| What | Where | Cleared by |
|---|---|---|
| Recording on, mode, paused until | account `settings` (`location-recording`): `{ enabled, mode, pausedUntil }` | sign-out |
| Current stay centre, route in progress | account `settings` (`location-recording:state`), sealed by the vault | sign-out, turning off |
| Buffered points | account `recording_points`, sealed by the vault | upload, Delete, retention, sign-out |
| Upload batches | account `mutations` (13a), sealed | flush, Delete, sign-out |
| Disclosure shown (Android) | device prefs `background-location-explainer` | never |
| Dawarich `url`, `apiToken` | memory, per flush | — |

Not synced through 11b: recording is a per-device choice.

## Copy

All new, in `en-US.json` and `es-ES.json` (00b). The web uses none of them.

| Key | English |
|---|---|
| `systemPermissions.locationAlways` → `NSLocationAlwaysAndWhenInUseUsageDescription` | Parchment uses your location in the background only for what you turn on: saving your location history to your own tracker, and sharing your location with friends you choose. |
| `backgroundLocation.explainer.titleRecording` | Record where you go |
| `backgroundLocation.explainer.titleSharing` | Keep sharing when Parchment is closed |
| `backgroundLocation.explainer.leadRecording` | Parchment will save the places you visit and the routes between them to your Dawarich, even when the app is closed. |
| `backgroundLocation.explainer.leadSharing` | Friends you share with will keep seeing where you are, even when the app is closed or your phone restarts. |
| `backgroundLocation.explainer.continue` | Continue |
| `backgroundLocation.settings.title` / `.body` / `.open` | Allow location all the time / To keep this working when Parchment is closed, set Location to "{option}" in Settings. / Open Settings |
| `backgroundLocation.precise.title` / `.body` | Turn on Precise Location / Location history needs your exact location. Turn on Precise Location in Settings. |
| `backgroundLocation.notificationsOff` | Notifications are off, so you won't see when Parchment is using your location |
| `backgroundLocation.title` | Background location |
| `backgroundLocation.state.always` / `.whileUsing` / `.off` | Always / While using the app / Off |
| `backgroundLocation.usedBy` | Used by {uses} |
| `backgroundLocation.uses.recording` / `.sharing` | Location history / Sharing with {n} friend \| Sharing with {n} friends |
| `backgroundLocation.sharing.stopsWhenClosed` | Stops when Parchment is closed |
| `backgroundLocation.sharing.continuesWhenClosed` | Keeps sharing when Parchment is closed |
| `backgroundLocation.channel.name` / `.description` | Location in use / Shows when Parchment is recording a trip or sharing your location |
| `backgroundLocation.notification.recording` / `.sharing` / `.both` | Recording this trip / Sharing your location with {n} friend \| … with {n} friends / Recording this trip · Sharing with {n} friends |
| `locationRecording.sectionTitle` | Location history |
| `locationRecording.title` | Record location history |
| `locationRecording.descriptionOff` | Saves where you go to your Dawarich |
| `locationRecording.detail.title` / `.routes` / `.places` | Detail / Places and routes / Places only |
| `locationRecording.detail.routesHint` / `.placesHint` | Uses more battery while you travel / Barely uses battery |
| `locationRecording.pause` / `.resume` | Pause / Resume |
| `locationRecording.pauseFor.1h` / `.tomorrow` / `.untilResumed` | For 1 hour / Until tomorrow / Until I resume |
| `locationRecording.pausedUntil` / `.pausedIndefinitely` | Paused until {time} / Paused |
| `locationRecording.queue.title` / `.count` | Waiting to upload / {n} point \| {n} points |
| `locationRecording.queue.upload` / `.delete` / `.deleteConfirm` | Upload now / Delete / Delete {n} points that haven't been saved yet? They can't be recovered. |
| `locationRecording.queue.dropped` | Your tracker was unreachable for too long, so the oldest points were removed |
| `locationRecording.status.recording` / `.lastSaved` | Recording / Saved {time} |
| `locationRecording.status.needsTracker` | Connect Dawarich to record your history |
| `locationRecording.status.needsAlways` | Needs location access all the time |
| `locationRecording.status.needsPrecise` | Needs Precise Location |
| `locationRecording.status.trackerRefused` | Your tracker turned down the upload. Check its API key and point limit. |
| `locationRecording.status.needsHttps` | Your tracker needs an https address to record from this phone |
| `locationRecording.status.savingBattery` | Places only while saving battery |
| `locationRecording.openTracker` | Open my tracker |
| `locationRecording.timelineEntry` | Record on this phone |
| `locationRecording.privacy` | Your location goes straight from this phone to your own Dawarich. Parchment's servers never see it. Points waiting to upload are encrypted on this phone. |

Reused: `timeline.noIntegration.configure`, `general.cancel`, 20e's `friends.sharing.duration.tomorrow` rule for "tomorrow".

`systemPermissions.location` (14e's When In Use text) stays about the map, Directions and guidance. It doesn't mention history, so the first prompt never promises more than When In Use delivers.

## Components

### iOS

Present it the way iOS's own Settings → Privacy → Location Services → System Services → Significant Locations and Find My's "Share My Location" do: a plain Form with a switch, a few rows, and an explanatory footer.

- **Section:** a `Form` section on the Behavior page with the header `locationRecording.sectionTitle`, the main `Toggle` whose label has the status line as a `.footnote` secondary second line, then `Picker` (`.navigationLink` style) for Detail, a `Menu` row for Pause (or a plain `Button` for Resume), the queue row with trailing count and a `.swipeActions` Delete, the Background location row as a `LabeledContent` with a chevron, and **Open my tracker** as a `Link`. The privacy copy is the section footer. HIG: [Settings](https://developer.apple.com/design/human-interface-guidelines/settings), [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles).
- **No explainer:** the system prompt is the first thing shown. HIG: [Requesting permission](https://developer.apple.com/design/human-interface-guidelines/privacy#Requesting-permission).
- **Settings and precise sheets:** a `.sheet` with `.presentationDetents([.medium])`, the title in `.title2.bold()`, the body in `.body`, and one `.borderedProminent` full-width Open Settings.
- **Delete confirmation:** `.confirmationDialog` with a destructive button.
- **Motion (00c):** the status line changes with `.contentTransition(.opacity)`; the count with `.numericText()`; rows appear and disappear with the Form's own insert animation when recording turns on.

### Android

Present it the way Google Maps' Timeline settings and Android's location settings do.

- **Section:** 11's `SettingsSection` with a `ListItem` + `Switch` (headline `locationRecording.title`, supporting text the status line), a `ListItem` opening a single-choice `AlertDialog` (radio rows) for Detail, a `ListItem` with a `DropdownMenu` for Pause, the queue `ListItem` with a trailing `TextButton` Upload now and an overflow with Delete, the Background location `ListItem` with `open_in_new`, Open my tracker likewise. The privacy copy as `bodySmall` `onSurfaceVariant` supporting text under the section. 48 dp minimum rows (parity density rule). M3: [Lists](https://m3.material.io/components/lists/overview), [Switch](https://m3.material.io/components/switch/overview).
- **Play's prominent disclosure:** a `ModalBottomSheet` with the `headlineSmall` title, the `bodyLarge` lead, and one full-width `Button` Continue. Dismissing by swipe or back cancels. It never appears on top of the system page. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Delete confirmation:** `AlertDialog` with an error-coloured confirm `TextButton`.
- **Colour (00c):** every colour from the theme. **Motion:** rows `animateContentSize`; the Detail dialog is the standard M3 dialog motion.

## Store review

### App Store

- **Guideline 2.5.4** (background modes for their intended purpose) and **5.1.1 / 5.1.5** (location only when relevant, explained, with consent). The review notes say:
  1. Background location is used for two user-enabled features: location history saved to the user's own self-hosted Dawarich server, and sharing location with chosen friends, end-to-end encrypted. Both are off by default and asked for in context.
  2. Steps to reach them, with a demo account that has a test Dawarich connected and a friend to share with. Settings → Behavior → Location history; Lookout → a friend → Share my location.
  3. Guidance uses `location` and `audio` background modes under When In Use only.
- **Usage strings:** `NSLocationAlwaysAndWhenInUseUsageDescription` must name both uses (above). Vague strings are a common rejection.
- **App Privacy (nutrition label):** points go to a server the user controls, which the developer can't access. Friend locations are end-to-end encrypted. Check both against Apple's definition of "collected" when filling the label, and record the answers in the release checklist.

### Google Play

- **Background location declaration** (Play Console → App content → Sensitive permissions), [policy](https://support.google.com/googleplay/android-developer/answer/9799150):
  - **Core feature:** location history saved to the user's own server, and sharing with friends after the app is closed. Both are user-enabled.
  - **Video** (≤ 30 s): turning on Record location history → the prominent disclosure → the system's "Allow all the time" page → recording with the app closed (the notification while moving) → the points in Timeline. Then the same for a friend share.
- **Prominent disclosure:** Android's disclosure sheet. Policy requires it to:
  - appear in the app's normal flow, not only in the privacy policy
  - say "location" and that it's used "when the app is closed or not in use"
  - give the purpose
  - appear immediately before the runtime request
  - need an affirmative tap

  `backgroundLocation.explainer.*` is written to meet each of these. Keep it so when translating.
- **Foreground service type `location`:** extend 14e's declaration with "recording a trip the user asked to record" and "sharing location with friends", with the notification shown in the video.
- **Data safety form:** location, precise. It's sent to a server the user chooses, and friend locations are end-to-end encrypted. Check against Play's definitions of "collected" and "shared" when filling the form.
- **Activity recognition:** a normal runtime permission, with no declaration needed. Name it in the privacy policy.

## Dependencies (outside the apps)

1. **Web i18n:** every key in *Copy*, both locales. The export script maps `systemPermissions.locationAlways` to `NSLocationAlwaysAndWhenInUseUsageDescription` in the generated `InfoPlist.xcstrings` (14e's key map).
2. **`parity.md`:** the native-only exception (*Parity exception*), and a row for 18d.
3. **Shared fixtures:** `docs/native/fixtures/location-recording/thinning.json` (fix sequences with expected kept indices) and GPX routes for each mode, generated from the web's `web/src/dev/gpx-simulator` (`route-drive.ts`, `fix-model.ts`) by the same export script 14e uses: a walk with a café stop, a commute drive with a 20-min stop, a bike ride, and a day with three stays.
4. **11:** `shippedSections` gains `behavior.location-history`. The settings search index gains the section's title and description in the apps only.
5. **Privacy policy** (`parchment-docs`): a section on background location covering both uses, what goes where, and how to stop. Plus a native "Location history" docs page when 18d ships.
6. **Release checklist:** the App Store and Play answers above, and the review video.

## iOS build notes

- **Files:** `lib/location-history/` (`RecordingPoint`: thinning, the location-only stay detector, the Overland encoder and the upload result table; `BackgroundLocationSteps`), `services/location/BackgroundLocationPermission`, `services/location-history/` (`LocationRecorder`, `RecordingBuffer`), `stores/location-history/LocationRecordingStore` (settings, status line, batching, the `location-history.upload` handler), `components/settings/LocationRecordingSection` on the Behavior page, and Timeline's "Record on this phone" menu.
- **Schema:** account migration `v2` adds `recording_points` with the SQL above. Points are vault-sealed with `recordId` `recording_points:<seq>`. Android needs the matching Room 1→2 migration.
- **Batches:** the oldest 500 are queued, then deleted from the buffer. A crash in between sends the batch twice, which Dawarich ignores. That's simpler than one transaction across the buffer and 13a's queue.
- **Refusals inline, no sheets:** the Settings and precise sheets became the status line, in orange, with an inline Open Settings button (the no-dialogs rule). Turning on goes straight to iOS's prompt.
- **Differences from the plan above, to revisit on a device:**
  - Departures come from `CLVisit`, motion changes and significant changes more than 200 m from the stay. There's no `CLMonitor` geofence yet.
  - Routes use `startUpdatingLocation` inside a `CLBackgroundActivitySession`, not `CLLocationUpdate.liveUpdates`.
  - 11's Battery saver doesn't exist on iOS yet, so only Low Power Mode and a battery under 15 % switch to Places only.
  - A refused (401) batch stays `failed` in the queue rather than going back to the buffer. Upload now retries it.
  - The settings search index has no entry for the section, because the web's index doesn't list it.
  - Relaunching from a background location event depends on the account opening without a scene. That's a device-checklist item.
- **Not run live:** nothing here can run in the simulator against a real Dawarich without the user's credentials. Thinning, stays, the encoder, batching, the result table, permission steps and the sealed buffer are covered by `LocationRecordingTests`. The settings screenshots show the no-tracker state and a fixture tracker (`--timeline-fixture`).

## Android build notes

- **Files:** `lib/locationhistory/` (`RecordingPoint`: thinning, the location-only stay detector, the Overland encoder, the upload result table and the 422 halves; `BackgroundLocationSteps`), `components/location/BackgroundLocationFlow` (the shared flow and Play's disclosure sheet), `services/locationhistory/` (`LocationRecorder`, `BackgroundLocationService`, `RecordingReceiver`, `RecordingBuffer`, `DawarichUploader`, `RecordingUploadWorker`, `RecordingResumeWorker`), `stores/locationhistory/` (`LocationRecordingStore`, `BackgroundPermissionStore`), `components/settings/LocationRecordingSection` on the Behavior page, and Timeline's "Record on this phone" menu. New dependencies: `play-services-location` and WorkManager.
- **Schema:** the account database is at version 3, matching iOS: Room migrations 1→2 (`recording_points`) and 2→3 (`friends`, `friend_invitations`, run now so Android's numbering stays in step for 20). Points are vault-sealed with record id `recording_points:<seq>`.
- **Flow:** only undecided steps run, each once per turn-on: When In Use, then the precise upgrade (before background, so "Allow all the time" isn't approximate), Play's disclosure (once per device, `background-location-explainer`), `ACCESS_BACKGROUND_LOCATION`, activity recognition, notifications. A refusal turns the switch on with the reason as its status line and an inline Open Settings row; swiping the disclosure away leaves it off.
- **Recorder:** activity transitions (STILL, walking, running, cycling, vehicle) and a 150 m exit geofence through `PendingIntent`s to `RecordingReceiver`; coarse balanced-power fixes every 15 min / 500 m; the `location` service records routes at 5 s (2 s in a vehicle) and 10 m. Boot and `MY_PACKAGE_REPLACED` re-apply everything. The notification's tap opens the section (`MainActivity.EXTRA_OPEN_PATH`), and Pause pauses for an hour. A timed pause ends through a one-time WorkManager request.
- **Differences from the plan above, to revisit on a device:**
  - In Places only, a STILL transition records the stay at once at a balanced fix, without waiting 3 minutes; Places and routes waits 3 minutes of slow fixes as specified.
  - The current stay's centre is kept in memory, not in a sealed settings row, so a process restart forgets it until the next stay.
  - 11's Battery saver doesn't exist on Android yet, so Battery Saver, the location power-save mode and a battery under 15 % switch to Places only.
  - Signing out or switching accounts both close the store and stop recording, since `AccountScope` doesn't tell them apart.
  - A 401 batch stays `failed` in the queue; Upload now clears the refusal and retries it.
- **Debug:** `adb shell am broadcast -a app.parchment.recording.DEBUG_TRANSITION --es activity walking -p app.parchment.debug` fakes a transition (debug manifest only).
- **Not run live:** no real Dawarich, so no upload reached a tracker. Thinning, stays, the encoder, batching, the result table, the 422 split, the steps and the sealed buffer are covered by `LocationRecordingTest`, `RecordingBufferTest` and `SchemaTest` (v1 fixture migrating to v3). Seen on emulator-5554 through the throwaway proxy: the whole permission flow (system prompt, disclosure, "Allow all the time", activity, notifications), the section on and off, a faked walking transition starting the foreground service with its notification, emulator fixes buffered as points ("8 points" waiting), no plaintext coordinates in the account database, the notification path opening the section, and the Timeline menu.

## Acceptance checks

### Simulator and emulator

Drive location from outside the app with *Dependencies* 3's GPX files: on iOS, an Xcode scheme location or `xcrun simctl location booted start --speed=<m/s> <waypoints>`; on Android, Extended controls → Location → Routes. On the emulator, fake activity transitions with `adb shell am broadcast` to the transition receiver (a debug-only intent; gate it per CLAUDE.md's dev-only rule).

1. **Permission, already When In Use.** Turning recording on shows iOS's "Change to Always Allow" prompt directly, or on Android the disclosure and then the location page. Choosing Always (or "Allow all the time") turns it on. A second turn-on, or turning on sharing (20e), asks nothing.
2. **Permission, never asked (iOS).** One When In Use prompt; recording starts with provisional Always. The confirmation prompt appears at the first background visit or significant change. "Keep Only While Using" turns recording off with `needsAlways`.
3. **Declined.** Declining the upgrade turns the switch back off and shows the Settings sheet. Granting Always in Settings and returning turns it on.
4. **Places and routes.** Playing the commute GPX with the app in the background (and, on iOS, after the app was terminated by `xcrun simctl terminate`) records the drive and the stop. After upload, the Dawarich instance has the points with `tracker_id` `parchment-…`, and the app's Timeline shows the stop and the drive for that day.
5. **Places only.** The three-stay day records three stays and only coarse points between them, with no GPS session: no notification on Android, no `liveUpdates` on iOS.
6. **Thinning.** Both apps pass `thinning.json`. A 1 h walk GPX keeps 300–700 points.
7. **Offline.** With the network off during the commute, points buffer. The settings row shows the count. Reconnecting uploads them in batches of ≤ 500, oldest first, and the count reaches 0.
8. **At rest.** During the offline run, the account database holds no plaintext coordinates (search the file for the GPX's latitude string), and no file or log holds the Dawarich URL or token.
9. **Replay.** Killing the app between Dawarich's 201 and the queue delete, then relaunching, re-sends the batch and Dawarich's point count doesn't change.
10. **Tracker errors.** A revoked key gives `trackerRefused`, keeps the buffer and marks Dawarich degraded in Timeline. Fixing the key on the web and tapping Upload now drains it. A 422 batch is split and only the bad point is dropped.
11. **Pause.** Pause for 1 hour records nothing (Android: `dumpsys location` shows no requests for the app; iOS: only significant-change monitoring) and resumes by itself.
12. **Battery rules.** Low Power Mode / Battery Saver switches to Places only and the status says so. Turning it off goes back.
13. **Android reboot.** `adb reboot` with recording on: after unlock, `dumpsys activity broadcasts` shows the boot receiver ran, the geofence and transitions are re-registered, and a GPX drive starts the service.
14. **Android update.** `adb install -r` re-registers through `MY_PACKAGE_REPLACED`.
15. **Delete.** Delete clears the buffer and the queue entries; nothing uploads afterwards.
16. **Sign-out.** Signing out stops recording, unregisters everything and deletes `recording_points`.
17. **Unit tests:** `thinning`, the stay detector (location-only fallback included), the batcher (≤ 500, oldest first, one transaction), the upload handler's result table (201, 401, 422 split, 5xx), the Overland feature encoder (field set, omitted unknowns, 5-decimal coordinates), and the permission flow's step selection for each starting state.

### Device checklist

- [ ] A full day in Places and routes on an iPhone and a Pixel: Timeline matches the day; battery attributed to Parchment is within budget (record both in the ticket).
- [ ] A full day in Places only: within budget.
- [ ] iOS: force quit, then travel 2 km. The app relaunches (a point appears) through visits or significant change.
- [ ] iOS: the periodic "has been using your location in the background" prompt, answered with "Change to While Using", turns recording off with `needsAlways`.
- [ ] Android on a Samsung (OEM battery manager): transitions and the service survive a day; note any OEM setting needed in the docs page.
- [ ] A walk with the phone in a pocket, a drive in a mount and a train ride: all recorded with plausible motion.
- [ ] Airplane mode for a flight: points buffer, nothing drains, and they upload on landing.
- [ ] Recording and a 20e share at once on Android: one notification showing both.

## Screenshots

There's no web route to compare against, so compare iOS with Android only.

| Name | State |
|---|---|
| `light-settings-location-history-off` | the section, recording off, tracker connected |
| `light-settings-location-history-on` | on, Places and routes, "Saved 4 min ago" |
| `dark-settings-location-history-on` | as above, dark |
| `light-settings-location-history-queue` | 1,240 points waiting, tracker refused |
| `light-settings-location-history-no-tracker` | no Dawarich: disabled switch and Connect a tracker |
| `light-background-location-explainer-recording` | Android's disclosure, recording |
| `light-background-location-explainer-sharing` | Android's disclosure, sharing |
| `light-background-location-notification` | Android shade: recording and sharing |

## Platform differences

- **Native only.** The web has no recording and no equivalent screen (*Parity exception*). Timeline on the web shows the recorded history like any other Dawarich data.
- **Stays:** iOS uses the system's `CLVisit`. Android detects stays from activity transitions and a fix. Both record a stay as the same two points.
- **What the user sees while recording:** iOS shows the status-bar location arrow, with no blue pill for an Always app. Android shows a notification only while a route is being recorded, because a foreground service must have one, and nothing between routes.
- **Asking:** iOS's prompt is a system alert (and possibly a later confirmation). Android shows Play's disclosure, then opens a Settings page where the user picks "Allow all the time".
- **Relaunch:** iOS relaunches through visits, significant change and `CLMonitor`. Android re-registers on boot and update and restarts its sticky service.

## Parity exception

Proposed text for `docs/native/parity.md`. Not applied here.

> **After "How a feature is built", a new section:**
>
> ## Native-only features
>
> A feature may exist only in the apps when the web platform can't do it at all, not because the web hasn't built it yet. Such a feature:
>
> - is marked *(native only)* in its spec's title and in the table below, with the reason the web can't do it
> - still ships on iOS and Android together, with the same behaviour and copy. Parity between the two apps applies in full.
> - takes every string from the web's i18n files (00b), even though the web doesn't use them
> - lists in *Platform differences* what the web shows instead, if anything
>
> | Feature | Spec | Why the web can't |
> |---|---|---|
> | Location recording | [18d](features/18d-location-recording.md) | Browsers give a page location only while it's open and visible; there is no background location on the web |
>
> Native-only *capabilities* inside a shared feature (guidance in the background, 14e; sharing after the app is closed, 20e) aren't listed here. Their specs record them under *Platform differences*.

> **In the Features table, after 18b:**
>
> `| 18d | Location recording (native only) | [18d-location-recording](features/18d-location-recording.md) | | |`

## Open questions

1. **Option B.** When enough users without a tracker ask for history, build the encrypted Parchment store (*Where the points go*). It needs the web's Timeline to derive stays and trips on the client, and a revised privacy promise.
2. **`http://` trackers.** LAN or Tailscale Dawarich servers often use plain `http`. The apps refuse to upload there. Options: iOS `NSAllowsLocalNetworking` plus Android `networkSecurityConfig` for private ranges, or relaying through Parchment's server in memory, as reads already do (which breaks "Parchment never sees it").
3. **Quick pause.** A Control Centre control (iOS `ControlWidget`) and a Quick Settings tile (Android `TileService`) for pausing recording and stopping all shares. Worth it after the first release?
4. **Dawarich lag.** Dawarich builds tracks in a background job, so a route uploaded a minute ago may not be in Timeline yet. Should Timeline show today's not-yet-uploaded points from the buffer, or say "Updating"?
5. **One account at a time.** Recording follows the account that turned it on. Should turning it on in a second account on the same phone be refused, or move it?
6. **Server-side recording flag.** The server can't tell whether a user records, so Timeline on the web can't offer "Record on your phone". Should the apps write a non-sensitive flag through 11b?
