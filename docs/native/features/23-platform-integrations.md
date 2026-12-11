# 23 · Platform integrations *(native only)*

The places Parchment shows up outside its own screens, and the system gestures inside them: predictive back on Android, Live Activities and the Dynamic Island on iOS, live notifications on Android, home and lock screen widgets, shortcuts and intents, and opening locations from other apps.

**Why the web can't:** a web page can't post a lock-screen activity or a promoted notification, can't put a widget on the home screen, can't register intents, shortcuts or a Quick Settings tile, and can't be the target of `geo:` links or another app's share sheet. Predictive back has no web counterpart.

Each phase is built and reviewed on its own, on both platforms together where it has two halves. Build in this order; later phases rely on earlier ones as noted.

| Phase | What | iOS | Android | Depends on |
|---|---|---|---|---|
| 23a | Predictive back everywhere | — (system edge swipe, already done in 00c) | ✓ | 00c |
| 23b | Live Activities, Dynamic Island, StandBy, Watch Smart Stack | ✓ | — | 14e, 14g |
| 23c | Rich live notifications (Live Updates) | — | ✓ | 14e, 14g |
| 23d | Home and lock screen widgets | ✓ | ✓ | 23w, 13c, 15 |
| 23e | Shortcuts, intents, Spotlight, Control Center, Quick Settings tile | ✓ | ✓ | 23w, 13c; *Share my location* waits on 20/22 |
| 23f | Opening locations from other apps, share targets | ✓ | ✓ | 23w (iOS extension), 13b |
| 23j | Deep links: association files shipped, `parchment://` on Android, a documented link format, link previews, smart banners | ✓ | ✓ | 23f |
| 23i | Widgets, second round: Leave by, Nearby departures, Around you, Friends, Line status, Want to go, Your week (replaces Trip time and Directions home) | ✓ | ✓ | 23d, 20, 18, 15 |
| 23h | More system hooks: icon quick actions, PiP guidance, system search, text selection, map files, Handoff, contacts, Visual Intelligence, themed icons | ✓ | ✓ | 23e, 23f, 17 |
| 23g | Later: not built here | | | |

23b and 23c are one feature on two platforms (the lock-screen card); they share the content model and copy, and get one parity review.

**23w** is groundwork for 23d–23f, not a user-facing phase. It's built as the first step of 23d.

## What exists (audit, 7 Dec 2026)

| Integration | iOS | Android |
|---|---|---|
| Lock-screen guidance card | **Built.** `GuidanceActivityAttributes`, `GuidanceLiveActivity` (local updates: on change, ≤ 1/s, ≥ every 60 s, stale after 120 s), `ParchmentWidgets/GuidanceLiveActivityWidget.swift`: lock screen, compact, minimal and expanded island, Mute and End as `LiveActivityIntent`s, get-off `AlertConfiguration`. Transit only swaps the headline and road strings in; no bullet, countdown, stops left or progress. No StandBy or Watch tuning, no push. | **Built.** `GuidanceNotification`: `CATEGORY_NAVIGATION`, End and Mute, maneuver glyph or line bullet as large icon, promoted on API 36 with `ProgressStyle().setProgress(%)` and `setShortCriticalText`. No segments, points or tracker icon; no countdown chip; below 36 a plain notification. Get-off heads-up on `guidance-alerts`. |
| Predictive back | n/a | **Partial.** Tracks the finger: `ContentSheet`, `BottomSheet` (M3 sheet shrink, 48 × 24 dp), `PhotoViewer`, `GuidancePanelSwitch`, and the two `NavDisplay` stacks (seeked shared axis). **Instant pop:** dashboard search (`DashboardHome` `BackHandler`), the Immersive and Page routes in `AppRouterView` (guidance, route preview, not found, OAuth consent), the guidance sheet (`Guidance.kt`), the layer store detail (`LayerStoreDialog`), the settings dialog's root dismiss. `enableOnBackInvokedCallback="true"` is set. |
| Widgets | Widget extension exists but holds only the Live Activity. | None. No Glance or WorkManager dependency. |
| App Intents, App Shortcuts, Spotlight, controls | Only the two Live Activity intents. | No shortcuts, no Quick Settings tile. |
| Deep links | `parchment://` scheme, routed through `RouteParser` (covers every web path). No universal links: the entitlement has only `webcredentials:`, although `web/public/.well-known/apple-app-site-association` already lists `/shared/*` and `/r/*`. | None. No intent filters beyond the launcher; no path → `Route` parser. `assetlinks.json` already lists both packages. |
| Opening locations, share targets | None. | None. The server parses `geo:` text in search (`server/src/lib/search/coordinate-query.ts`), but nothing resolves Google or Apple Maps links. |

## Shared rules

- **No dialogs.** No explainers, priming or one-time notices. Permissions are asked at the moment of need, by the system prompt alone.
- **Nothing keeps the app or GPS awake** beyond what guidance already holds. A widget, notification or activity outside guidance never starts location updates; it uses the last known fix or none. Each phase states its cadence.
- **Formatting happens in the app** (or the shared kit, 23w), never re-derived in a widget or notification. Text uses the same formatters as the banner, the stop page and the trip card, so every surface reads the same.
- **Strings** only in `web/src/lib/i18n/{en-US,es-ES}.json`, under the new `platform.*` namespace unless an existing key already says it, then `bun scripts/export-native-strings.ts`. Keys proposed below with English; Spanish is written with them at build time.
- **Look:** behaviour and data from the web where the web has them; presentation the platform's way (HIG for widgets, activities and controls; M3 Expressive for notifications, Glance and tiles). Android widgets and notifications take colours from the Material You scheme (`GlanceTheme`, `system_accent1_*`), except data colours (transit lines).
- **Privacy.** The Library is end-to-end encrypted (13). Anything a widget, Spotlight or an intent shows is decrypted by the app and written to on-device storage only, protected `completeUntilFirstUserAuthentication` on iOS and in the app's private storage on Android. Sign-out and identity reset wipe it, de-index Spotlight and reload widgets.

## 23w · Shared groundwork (iOS)

Widgets, App Intents that run outside the app, Control Center controls and the share extension run in other processes. They need the session, the API client and a snapshot of the user's places without the app open.

- **App Group** `group.app.parchment` on the app, `ParchmentWidgets` and the share extension (23f). Holds `platform-snapshot.json`: frequents (home, work, school, custom: name, coordinate, icon, colour, place route path), saved stops (feed and stop ids, name), and the collections list (id, name, icon, colour) for the share extension's picker. Written by the app whenever the Library store changes (debounced 2 s), never read back by it.
- **Keychain access group** `$(AppIdentifierPrefix)app.parchment.shared` for the session token (`SessionStorage`) so extensions can call the API. Migrate the existing item on first launch. Identity keys stay app-only: extensions never decrypt or encrypt.
- **`ParchmentKit`** framework target with the API client, `ServerStore`'s base URL, the formatters (duration, distance, departures, bullet colours) and `RouteParser`, linked by the app and every extension. Today the widget target compiles individual app files by path (`project.yml`); 23w replaces that list. This is the biggest refactor here and touches `project.yml`: coordinate with the iOS main agent.
- Android needs none of this: widgets, tiles and share targets run in the app's process and read the stores directly.

**Acceptance:** with the app force-quit, a widget and an intent fetch with the shared token; signing out empties the snapshot and the token in the shared group.

## 23a · Predictive back (Android)

Every back gesture shows where it will go and follows the finger; letting go commits, sliding back cancels. At the root, back previews the home screen.

### Motion

| Surface kind | M3 motion while tracking (`progress` 0 → 1) | On commit |
|---|---|---|
| **Sheet** (content sheet, dashboard sheet, guidance sheet, modal sheets) | Scale down by up to 48 dp wide and 24 dp tall, anchored at the bottom edge (M3 bottom sheet). Existing constants `PREDICTIVE_BACK_SHRINK_X/Y` | Content sheet: pop its stack or close. Dashboard and guidance sheet: settle at peek |
| **Full-screen page** (route preview, guidance's own pages, not found, OAuth consent, settings and layer store dialogs at their root) | Scale 1 → 0.9 about the centre; shift toward the swipe edge by up to `width / 20 − 8 dp`, and with the touch's vertical movement by up to `height / 20 − 8 dp`; corners round 0 → 28 dp (`shapes.extraLarge`). What's underneath is drawn already (the map, the trip sheet), so the preview is real | Continue out with the platform's exit (shrink and fade), reveal what's beneath |
| **Stack inside a sheet or dialog** (`NavDisplay` in `MapScreen`, `SettingsDialog`, the layer store's detail) | Shared axis X **seeked** by progress (`predictivePopTransitionSpec`): the page beneath slides in from the start edge as the top one slides out | Finish the seeked transition |
| **Search mode** | Results fade and scale toward the search field (scale 1 → 0.9 anchored at the field, alpha 1 → 0.3); the field's expanded shape tracks back toward the bar | Collapse to the dashboard bar, as `ExpandedFullScreenSearchBar` does |
| **Photo viewer** | Existing: the photo shrinks (0.85) and the scrim fades | Fly back to the thumbnail |
| **Guidance panels** | Existing: shift 48 dp and fade 40 % | Back to the menu |

- **One implementation.** `components/ui/PredictiveBack.kt` holds `Modifier.predictiveBackPage(state)` (the full-screen motion above, including edge and touch-Y), the sheet shrink (moved there from `BottomSheet.kt`) and `rememberPredictiveBack(enabled, onBack)` wrapping `PredictiveBackHandler` with commit and cancel springs from `MaterialTheme.motionScheme`. Every surface uses it; no handler hand-rolls its own `Animatable`.
- **Instant pops to fix** (each becomes tracking): `DashboardHome` search; `AppRouterView`'s Immersive and Page routes (replace the `BackHandler` + `AnimatedContent` pair with a `SeekableTransitionState` driven by the gesture, so the outgoing page uses the full-screen motion and the route beneath is composed during the gesture); `Guidance.kt`'s panel and sheet collapse; `LayerStoreDialog`'s detail; `SettingsDialog` and `LayerStoreDialog` root dismiss.
- **Back from guidance** with nothing open goes to the home screen with the system's back-to-home animation, and guidance keeps running in the background with its notification, as Google Maps does. No handler is registered there.
- **Back-to-home and cross-activity.** At the root (dashboard sheet at peek, no search, no content) every handler is disabled, so the system's back-to-home preview runs. An enabled handler at the root would swallow it; this is the most common regression and the first check. The share target activity (23f) gets the system cross-activity animation for free.
- **Reduce Motion:** progress still drives the gesture, but with alpha only (no scale, shift or corners).
- **Hot files:** `AppRouterView.kt` (Router) is shared; tell main first.

### Battery
Nothing runs between gestures. During a gesture, one `graphicsLayer` update per frame on the moving surface; no recomposition of content (read progress only inside `graphicsLayer`).

### Copy
None.

### Acceptance (emulator API 36, gesture navigation)
1. At the dashboard root, a back swipe previews the home screen and commits to it.
2. Each surface in the table tracks the finger from either edge, cancels cleanly when released early, and commits on release past the threshold. No surface pops instantly: search, a place in the content sheet, a second place on top, the route preview, guidance's menu and its pages, the guidance sheet expanded, the photo viewer, settings root and a settings subpage, the layer store and a store item, every `ModalBottomSheet`.
3. Back from guidance with nothing open goes home; the notification stays and guidance still speaks.
4. Animator duration 0: gestures fade only.
5. `adb shell dumpsys window | grep -i backnavigation` (or a recording) shows no app callback registered at the root.
6. A recording per row of the table: `23a-predictive-back-*.mp4`.

## 23b · Live Activities and the Dynamic Island (iOS)

The guidance card already exists (14e). This phase gives transit its own layout, adds progress, adds a standalone departure countdown, and tunes StandBy, the Watch and the foreground.

### Content model

`GuidanceActivityAttributes.ContentState` gains optional fields (Codable stays backward compatible; keep each update under ActivityKit's 4 KB):

- `progress: Double?`: distance travelled over the route's length, quantized to 1 %.
- `stepProgress: Double?`: how close the next maneuver is (1 − distance to it over its step's length), quantized to 5 %.
- `transit: TransitState?`: `stage` (`walkToStop`, `waiting`, `riding`, `getOff`, `transfer`), `line` (name, colour, text colour, mode icon), `departure: Date?`, `stopsLeft: Int?`, `stopsTotal: Int?`, `alightStop: String?`, `boardStop: String?`. Filled from the same `TransitStageText` inputs the banner uses (14g).

A second attributes type, **`DepartureActivityAttributes`** (stop name, line, headsign as the web shows it, mode), with `ContentState { departure: Date, realtime: Bool, delayMinutes: Int? }`, for the countdown outside guidance.

### Presentations

| | Drive, walk, cycle guidance | Transit guidance | Departure countdown |
|---|---|---|---|
| **Compact leading** | Maneuver icon | Line bullet (colour, name) | Line bullet |
| **Compact trailing** | Distance to the turn | Waiting or walking: countdown `Text(timerInterval:)`; riding: stops left with a stop glyph; get off: the get-off symbol, tinted | Countdown |
| **Minimal** | Maneuver icon inside a ring that fills with `stepProgress` | Bullet inside a ring: time to departure, then ride progress | Bullet with countdown ring |
| **Expanded** | Leading maneuver; centre distance and road; trailing arrival time and remaining; bottom a thin route progress bar, then Mute and End | Leading bullet; centre the stage headline (the banner's) and the detail line; trailing countdown or stops left; bottom a stop-by-stop progress bar to the get-off stop, then Mute and End | Leading bullet; centre line and headsign, the stop; trailing countdown and the departure time; bottom *Live* or *Scheduled* |
| **Lock screen** | Existing card plus the route progress bar | Bullet, stage headline and detail, countdown or stops left, the stop-by-stop bar with the get-off stop named at its end | Bullet, line and headsign, stop, large countdown, departure time |

- **Countdowns never cost an update.** `Text(timerInterval:countsDown:)` and `ProgressView(timerInterval:)` tick on their own; an update is sent only when the departure time itself changes.
- **StandBy** (`activityFamily` / `isLuminanceReduced`): the lock-screen view scaled up. No fixed dark-green background in StandBy: use the system material and keep text at `.primary`; in night mode (`isLuminanceReduced`) drop tints to red-safe monochrome as the system expects. Check the card at both StandBy sizes.
- **Apple Watch Smart Stack and CarPlay:** `.supplementalActivityFamilies([.small, .medium])`; the `.small` layout is the compact pair stacked (icon or bullet over distance or countdown). CarPlay (iOS 26) shows the same activity; it needs no extra code, but check it in the CarPlay simulator window.
- **Foreground.** The system doesn't show an app's own Live Activity in the Dynamic Island while that app is in front, so the island never duplicates the banner. Verify on the simulator; if it does show, leave it: there's no API to hide only the island, and ending the activity would lose the lock-screen card the moment the phone locks.
- **Status bar.** Over guidance's banner the status bar uses light content in both appearances (the banner is always dark); over the map elsewhere it follows the appearance. Check both.
- **Starting the departure countdown.** On a stop's departures (10b, 15), each departure row gets a context-menu item *Count down on Lock Screen* (`platform.departure.track`). Only one countdown at a time; starting another replaces it. It ends 2 minutes after departure, or on tap of its End button (`platform.departure.stop`). With Live Activities off in Settings, the item is hidden.
- **Taps** open `parchment:///navigate` for guidance and the stop's place path for a countdown.

### Push

Local updates while the app runs stay the default. Push is needed only for the departure countdown when the app is suspended (a delay posted after the phone locked).

- `pushType: .token` on `Activity.request`; send `pushTokenUpdates` to a new server endpoint `POST /notifications/live-activities` (activity id, token, stop, trip id). The server polls the trip's realtime at most every 60 s while a token is registered and sends `apns-push-type: liveactivity` updates only when the departure moves by a minute or more, plus `end` at departure + 2 min.
- Needs an APNs auth key on the server and the Push Notifications capability (`aps-environment`). **Decision for the user** (below). Without it, the countdown keeps ticking on its last known time and marks itself *Scheduled* when stale.
- Guidance never uses push: the app is alive in the background for the whole session.

### Battery and cadence
- Guidance: unchanged (on change, ≤ 1/s, ≥ every 60 s). Quantizing `progress` and `stepProgress` keeps them from adding updates; distance changes already drive the rate.
- Departure countdown: zero updates locally; with push, at most one per minute and only on change. No location.

### Copy (`platform.*`, new)
`platform.departure.track` "Count down on Lock Screen", `platform.departure.stop` "Stop", `platform.departure.live` "Live", `platform.departure.scheduled` "Scheduled", `platform.departure.departed` "Departed", `platform.departure.in` "In {duration}". Reused: `guidance.transit.departsIn`, `guidance.transit.stopsLeft`, `guidance.transit.getOffAt`, `guidance.transit.getOffNext`, `guidance.transit.getOffNow`, `guidance.background.*`.

### Files
`lib/guidance/GuidanceActivityAttributes.swift` (fields), `lib/transit/DepartureActivityAttributes.swift`, `services/transit/DepartureLiveActivity.swift`, `ParchmentWidgets/TransitActivityViews.swift`, `ParchmentWidgets/DepartureLiveActivityWidget.swift`. `GuidanceStore.publish()` fills the new fields (hot file: tell main).

### Acceptance (a simulator with a Dynamic Island)
1. Drive guidance: compact, minimal, expanded and lock screen show the turn, distance, road, arrival and progress, matching the banner; the minimal ring fills toward the turn.
2. Transit guidance, each stage (`--transit-scenario`): waiting counts down without updates (watch the update log stay quiet for a minute); riding shows stops left and the bar; the get-off alert fires on the locked phone.
3. Departure countdown starts from a row, survives locking, ends 2 min after departure, and End removes it.
4. StandBy (simulator: rotate the locked, charging device) shows a legible card in both sizes and in night mode.
5. With the app in front the island is empty; after Home it shows the compact pair.
6. With push: a delay set on the server reaches the locked countdown within 60 s.
7. Shots: `23b-island-compact-drive`, `23b-island-expanded-drive`, `23b-island-compact-transit-waiting`, `23b-island-expanded-transit-riding`, `23b-lock-transit-riding`, `23b-lock-departure`, `23b-standby`, light and dark.

## 23c · Rich live notifications (Android)

The guidance notification already exists and promotes on API 36 (14e). This phase makes it progress-centric, adds the countdown, and gives older releases a rich fallback.

### API 36: `Notification.ProgressStyle` as a Live Update
- **Segments:** one per guidance leg (drive, walk, cycle), or one per itinerary segment for transit, length proportional to distance. Colours: the Material You accent (`system_accent1_600` / `_200` in dark) for drive, walk and cycle; the line's own colour for each ride; neutral (`system_neutral2_400`) for walks between rides. `setStyledByProgress(true)` so travelled parts read as done.
- **Points:** waypoints for drive guidance; boarding and get-off stops for transit, the get-off point in the accent.
- **Tracker icon:** the travel mode's icon (car, bike, walk, or the vehicle's mode) at the current position. **End icon:** the destination flag.
- **Progress:** travelled over total, as an integer of the segments' summed length, quantized to 1 %.
- **Status-bar chip:** `setShortCriticalText` with the distance to the turn (drive), `platform.chip.stops` "{n} stops" (riding), `directions.leg.getOff` (get off). While waiting or walking to a stop, no short text: `setWhen(departure)`, `setUsesChronometer(true)`, `setChronometerCountDown(true)`, so the chip and the notification count down on their own.
- **Promotion rules** (already met, keep them): ongoing, has a title, standard style only (never a custom `RemoteViews` on 36, which blocks promotion), not colourized. Falls back to the plain rich layout when `canPostPromotedNotifications()` is false.

### Below API 36
- First try `NotificationCompat.ProgressStyle` (androidx.core, already at 1.19), which renders a fallback bar on older releases. If its fallback loses the segments' meaning, use `DecoratedCustomViewStyle` with a collapsed `RemoteViews` (maneuver or bullet, distance, road) and an expanded one adding the segmented bar drawn into a `Bitmap` (`ImageView`; `RemoteViews` can't host custom views). Redraw the bitmap only when progress changes by a whole percent. This choice is the builder's and reversible.

### Departure countdown
Same entry as iOS (*Count down on Lock Screen*). An ongoing, silent notification on the `guidance-shade` channel with the bullet, line and headsign, the stop, and a chronometer countdown; promoted on 36 with the chip counting down; End action. No service, no polling: it refreshes only when the app is in front, and with server push (23b's decision, via FCM) when it isn't. `setTimeoutAfter` departure + 2 min removes it.

### Wear OS
Ongoing notifications don't bridge to a paired watch by default, so a watch card would need a Wear app using the Ongoing Activity API. Not free: left to 23g. Check once on a Wear emulator that nothing half-bridges.

### Battery and cadence
Guidance: unchanged (on change, ≤ 1/s). Segments and points are built once per route or reroute and cached; per-update work is the progress integer and the chip text. Countdown: zero updates.

### Copy
`platform.chip.stops` "{n} stops", plus 23b's `platform.departure.*`. Reused: `guidance.background.*`, `guidance.transit.*`.

### Files
`services/guidance/GuidanceProgressStyle.kt` (segments, points, icons, cached per route), `services/transit/DepartureNotification.kt`; `GuidanceNotification.build` calls the former.

### Acceptance (Parchment_Data emulator, API 36; plus an API 34 image for the fallback)
1. Drive guidance: the shade shows segments, the tracker at the right place, the flag at the end; the chip shows the distance.
2. Transit: rides in their line colours, walks neutral, the get-off point marked; waiting shows a counting-down chip with no notification updates in `dumpsys notification --noredact` history for a minute.
3. API 34: the fallback shows the maneuver, distance, road and a segmented bar.
4. Promotion off in system settings: the plain notification, no crash.
5. Shots: `23c-notification-drive`, `23c-notification-transit-riding`, `23c-chip-waiting`, `23c-notification-api34`, light and dark, Wallpaper on.

## 23d · Home and lock screen widgets

### Widgets

| Widget | Shows | Interaction | Sizes |
|---|---|---|---|
| **Departures** | Next 3–4 departures at a chosen saved stop, as the stop page lists them (bullet, headsign, countdowns, realtime marker) | Tap a row: the stop's place page. Refresh button | iOS small, medium, accessory rectangular; Android 2×2, 4×2, resizable |
| **Trip time** | Travel time to a chosen frequent (Home, Work, School or custom) from the last known location, with the mode the user last used for it, and *Leave by* when transit | Tap: directions to it. *Directions* button starts them | iOS small, accessory circular and rectangular, inline; Android 2×1, 2×2 |
| **Directions home** | A single button | Opens directions to Home (or the first frequent) | iOS small, Control (23e); Android 1×1 |

- **Configuration:** iOS `AppIntentConfiguration` with a `StopEntity` / `FrequentEntity` parameter (from the 23w snapshot); Android a Glance configuration activity listing the same. Preselect the most used stop or Home so the widget works without configuring (UI copy rule: preselect the common case).
- **Signed out or no frequents:** the widget says so in one line and opens the app (`platform.widget.signIn`, `platform.widget.noPlaces`).
- **Data:** departures from `GET /transit/departures` (server caches 30 s); trip time from the directions API with one mode. Both through `ParchmentKit` on iOS, the existing services on Android.
- **Location:** iOS widgets set `NSWidgetWantsLocation` and read `CLLocationManager().location` only (the system shares the last fix; never request updates). Android reads `FusedLocationProviderClient.lastLocation` (no fresh fix); needs background location only if the user granted it for 18d, otherwise the widget shows the time from the last place the app saw.

### Cadence and battery
- **Departures:** the timeline holds one entry per departure with countdowns as `Text(date, style: .timer)` (iOS) / `Chronometer`-free text refreshed by the entry (Android), and asks to reload after the second departure passes, and no more often than every 10 min. Android: one `CoroutineWorker` (WorkManager, 15 min minimum, `NetworkType.CONNECTED`, not on battery saver) shared by all departure widgets, one request per distinct stop.
- **Trip time:** reload at most every 30 min, plus when the app has just computed a route to that frequent (the app pushes a reload). Night (00–05 local): every 2 h.
- Both stop updating while the device is in battery saver, and reload when the app returns to the foreground.

### Interactivity
iOS: `Button(intent:)` for Refresh and Directions (`OpenIntent`), as App Intents run in the extension or open the app. Android: Glance `actionRunCallback` for Refresh, `actionStartActivity` with a deep link for Directions.

### Copy (`platform.widget.*`)
`departures.title` "Departures", `departures.description` "Next departures at a saved stop", `tripTime.title` "Trip time", `tripTime.description` "How long to get to a saved place", `directionsHome.title` "Directions home", `refresh` "Refresh", `signIn` "Sign in to Parchment", `noPlaces` "Save a stop or place to see it here", `noDepartures` "No departures soon", `leaveBy` (reuse `directions.advice.status.leaveIn` where it fits), `chooseStop` "Stop", `choosePlace` "Place".

### Dependencies and hot files
iOS: 23w; widget kinds join `ParchmentWidgets`' bundle. Android: `androidx.glance:glance-appwidget`, `glance-material3`, `androidx.work:work-runtime-ktx` in the version catalog; `<receiver>`s in the manifest (hot: tell main).

### Acceptance
1. Each widget at each size in light and dark (Android also Wallpaper on, two wallpapers).
2. Force-quit app: departures widget still refreshes on schedule; tapping a row opens the stop.
3. `adb shell dumpsys jobscheduler` shows one periodic job, not one per widget; no location request in `dumpsys location` from the widget.
4. Sign-out clears every widget to the sign-in state.
5. Shots: `23d-widget-departures-medium`, `23d-widget-triptime-small`, `23d-lock-accessory`, `23d-widget-directions-home`.

## 23e · Shortcuts, intents, Spotlight, controls, Quick Settings

### iOS
- **App Intents:** `GetDirectionsIntent(destination: PlaceEntity, mode: TravelModeEnum?)` opens directions; `ShowDeparturesIntent(stop: StopEntity)` returns a snippet view of the next departures (runs in the extension via `ParchmentKit`) with *Open*; `OpenPlaceIntent(place: PlaceEntity)`; `StartGuidanceHomeIntent`. **`ShareMyLocationIntent`** waits on friends (20, 22) and ships with it.
- **`PlaceEntity`** (`IndexedEntity`): saved places and frequents from the snapshot, plus `EntityStringQuery` that searches the API for places not saved. `StopEntity` from saved stops.
- **App Shortcuts** (`AppShortcutsProvider`): "Directions to \(place) in \(.applicationName)", "Departures at \(stop) in \(.applicationName)", "Directions home with \(.applicationName)". Phrases are localised in `AppShortcuts.xcstrings`, which `scripts/export-native-strings.ts` must learn to write from `platform.shortcuts.*`.
- **Spotlight:** saved places and collections indexed through `IndexedEntity` and `CSSearchableIndex` (name, address line, collection name; no notes). On-device only. Reindex on Library change (debounced), delete all on sign-out or identity reset. Tapping a result opens its place or collection path.
- **Control Center / Lock Screen controls** (`ControlWidgetButton`): *Directions home*, *Search*. A *Share my location* toggle ships with 20/22.
- **Siri and Maps suggestions:** donate `GetDirectionsIntent` when the user starts directions, so the system can suggest frequent trips.

### Android
- **Static shortcuts** (`res/xml/shortcuts.xml`): *Search*, *Directions*. **Dynamic shortcuts** (`ShortcutManagerCompat.setDynamicShortcuts`): the frequents (Home, Work, …) as *Directions to {name}*, rebuilt when frequents change; `pushDynamicShortcut` reports use so the launcher ranks them. Max 4 total.
- **Pinned shortcut:** a place page overflow item *Add to Home screen* (`requestPinShortcut`), opening that place.
- **Quick Settings tile** (`TileService`, `ACTION_QS_TILE`): *Directions home* (`startActivityAndCollapse(PendingIntent)` on API 34+). Inactive state with the subtitle `platform.widget.noPlaces` when no Home is saved. *Share location* tile ships with 20/22.
- **Google Assistant App Actions** (`capability` in `shortcuts.xml` for `actions.intent.GET_THING` / navigation) are left for later; note only.

### Cadence and battery
Intents and tiles run only on invocation. Spotlight and dynamic shortcuts rebuild on Library change, debounced 5 s, no network.

### Copy (`platform.shortcuts.*`)
`directionsTo` "Directions to {place}", `directionsHome` "Directions home", `departuresAt` "Departures at {stop}", `search` "Search", `directions` "Directions", `addToHome` "Add to Home screen", `openPlace` "Open {place}", and the App Shortcut phrase variants (`phrase.directions`, `phrase.departures`, `phrase.home`), each a list of a few natural variants.

### Acceptance
1. iOS: Shortcuts app lists the three App Shortcuts; Siri "Directions home with Parchment" opens directions to Home; a Spotlight search for a saved place's name finds it and opens it; the Control Center button works locked and unlocked.
2. Android: long-press the launcher icon shows Search, Directions and the frequents; the QS tile opens directions home from the locked shade after unlock; a pinned place opens that place.
3. Sign-out removes Spotlight items and dynamic shortcuts.
4. Shots: `23e-shortcuts-ios`, `23e-spotlight`, `23e-control`, `23e-launcher-shortcuts`, `23e-qs-tile`.

## 23f · Opening locations from other apps

### Links Parchment opens
- **Parchment links:** universal links (iOS: `applinks:map.parchment.app` in the entitlement; extend the AASA `components` from `/shared/*` and `/r/*` to every web path the apps route) and verified app links (Android: `autoVerify` intent filter on `https://map.parchment.app`). Both go through the router: iOS `RouteParser` already; Android needs a port of it, `router/RouteParser.kt` with a test against the same path list.
- **`geo:` URIs** (Android `VIEW` + `BROWSABLE` filter on scheme `geo`): `geo:lat,lng`, `geo:lat,lng?z=`, `geo:0,0?q=lat,lng(label)`, `geo:0,0?q=address`. Coordinates open `/place/coords/…` (or `/place/location/{label}/…`); a query opens search with it. iOS has no `geo:` handler; nothing to do.
- **Maps URLs:** Android filters for `maps.google.com`, `www.google.com/maps`, `maps.app.goo.gl`, `goo.gl/maps` and `maps.apple.com` (not verifiable, so they appear in the disambiguation chooser, as for other map apps). iOS can't claim other domains; those arrive through the share extension.
- **Resolving:** a new server endpoint `GET /places/resolve-link?url=` (Swagger-documented) follows short-link redirects server-side (no client fetches a third-party page), then parses Google (`@lat,lng`, `!3d!4d`, `q=`, `ll=`, `daddr=` for directions, `place/{name}`) and Apple (`ll`, `q`, `address`, `daddr`, `auid`) forms into a coordinate, a name and an intent (place or directions). Pure parsing in `server/src/lib/links/map-link.ts` with tests; the web's search box may use the same endpoint later. A `daddr` link opens directions to it.
- **Navigation app registration (iOS):** declare `MKDirectionsApplicationSupportedModes` (car, pedestrian, bike, transit) with a coverage GeoJSON so Maps offers Parchment for directions, and handle `MKDirectionsRequest` URLs into `/directions`. The EU default-navigation-app setting needs an Apple-managed entitlement: a decision for the user (below).

### Share targets
- **iOS share extension** (`ParchmentShare`): activates for URLs, plain text and vCards (Apple Maps shares a location as a vCard carrying its URL). It resolves the shared item with `resolve-link` (or the geocoder for an address), shows the place's name and address, and a collection picker from the 23w snapshot, with *Save* as the one action. Because extensions can't decrypt or encrypt, the save is written to the App Group as a pending item and committed by the app the next time it runs (foreground, or a background refresh task); the extension says *Saved* once queued. The alternative (giving the extension the identity key) is a decision for the user.
- **Android `ACTION_SEND`** (`text/plain`, and `text/x-vcard`): a translucent `ShareTargetActivity` showing a bottom sheet over the sending app, same content and single *Save* action, committing immediately through the Library store (same process). Predictive back dismisses the sheet with the cross-activity animation (23a). **Direct Share** targets: the three most-used collections as sharing shortcuts (`share-target` in `shortcuts.xml`).
- **Open instead of save:** both offer *Open in Parchment* as a secondary text button, opening the resolved place in the app.

### Battery
None at rest. One server call per shared or opened link.

### Copy (`platform.share.*`, `platform.links.*`)
`share.title` "Save to Parchment", `share.saveTo` "Save to", `share.save` "Save", `share.saved` "Saved", `share.open` "Open in Parchment", `share.notAPlace` "Couldn't find a place in this", `share.signIn` "Sign in to Parchment to save places", `links.unsupported` "Parchment can't open this link". Reused: collection names and `library.*` save copy (13c).

### Hot files
Manifest intent filters and the share activity; `project.yml` and the entitlements for applinks and the extension target; `MainActivity` intent handling. Tell main before each.

### Acceptance
1. `adb shell am start -a android.intent.action.VIEW -d "geo:35.22,-80.84?q=35.22,-80.84(Test)"` opens the place card at that point; `-d "geo:0,0?q=1600 Amphitheatre"` opens search.
2. A Google Maps share link (`maps.app.goo.gl/…`) and an Apple Maps link open the right place on Android; on iOS, the same shared into Parchment's extension saves it.
3. `https://map.parchment.app/place/…` from Notes (iOS) and Messages (Android) opens in the app, not the browser.
4. Apple Maps → Directions → *Parchment* (routing app list) opens directions to the same place.
5. Android share sheet from Chrome on a Google Maps place: the sheet appears over Chrome, Save adds it to the chosen collection, back dismisses with the cross-activity animation.
6. Shots: `23f-share-ios`, `23f-share-android`, `23f-geo-link`.

## 23i · Widgets, second round

23d's widgets copy what the app already shows when opened. This round answers the questions people actually glance for: *when do I need to leave*, *what's coming near me*, *where are my people*, *is anything wrong with my lines*, *what's open that I wanted to try*. Each widget is useful with no configuration, picks what's relevant from what the app already knows, and stays quiet when it has nothing to say. **Trip time** and **Directions home** are replaced by **Leave by**; **Departures** becomes **Nearby departures**.

All data comes from the 23w snapshot (iOS) or the stores (Android), decrypted by the app. No widget starts location updates: each reads the last fix the system shares.

| Widget | At a glance | Picks what to show from | Sizes |
|---|---|---|---|
| **Leave by** | Big: *Leave in 6 min* (or *Leave now*, *You're late by 3 min*); under it the plan in one line of bullets and times: `[Blue] 8:51 from 7th St · arrive 9:14`. Medium adds the next two options as *or 8:57 → 9:21*. Turns to the accent colour inside 5 min | The destination the user most likely heads to next: an upcoming saved trip (13e) or calendar-free guess from place visits by weekday and hour (18b), then frequents by time of day (Work in the morning, Home in the evening). Mode is the one last used for that destination | iOS small, medium, accessory rectangular and circular (minutes left in a gauge), inline (*Leave in 6 min · Blue 8:51*); Android 2×2, 4×2, resizable |
| **Nearby departures** | The nearest one or two stations from the last fix, grouped by line and direction: `[Blue] UNC Charlotte  4 · 12 · 19 min`. A line with an active alert gets the alert glyph on its bullet. No setup | Last fix, then the user's saved stops as a fallback when the last fix is old (> 30 min) or far from any stop | iOS small (one line, next two times), medium, large (adds a mini map of the stops); Android 2×2, 4×2, 4×4 |
| **Around you** | A map snapshot of the surroundings in the user's style (light/dark, accent), with friends sharing with them (20), saved places, and live vehicles at the time it was drawn. Small: the map with one line, e.g. *Sam is 6 min away*. Tap opens the map there | Last fix; friends and vehicles from the last foreground or refresh | iOS small, medium, large; Android 2×2, 4×2, 4×4 |
| **Friends** | Up to 4 friends: avatar, place name or neighbourhood, distance and how fresh (*Downtown · 2 mi · 5 min ago*). Small: the closest one | Friends sharing with the user (20, 22) | iOS small, medium, accessory rectangular; Android 2×2, 4×2 |
| **Line status** | Only speaks up when something is wrong: *Blue Line · 10 min delays*. Otherwise one calm line: *Your lines are running normally* with their bullets | The lines on the user's saved stops, saved trips and the last 2 weeks of transit trips | iOS small, accessory rectangular and inline; Android 2×1, 4×1 |
| **Want to go** | One place from a chosen collection (default: the one named or iconned as a to-do list, else the largest) that is **open now and close**: photo, name, *Open until 10 PM · 12 min walk*. Medium: up to 3. Rotates through candidates each refresh | Saved places with hours (10) and a photo, ranked by distance and closing time; skips places closing within 30 min | iOS small, medium, large; Android 2×2, 4×2, 4×4 |
| **Your week** *(needs 18d recording)* | Distance moved and new places this week as a ring and a number; medium adds a 7-day strip of mode colours (walk, bike, transit, drive) | Timeline (18) | iOS small, medium; Android 2×2, 4×2 |

### Interaction
- **Leave by:** a button cycles through the next likely destinations (iOS `Button(intent:)`, Android `actionRunCallback`); tapping the plan opens directions with that plan, the big text starts guidance.
- **Nearby departures:** tap a line opens its stop; tap the header refreshes.
- **Around you / Friends:** tap a friend opens their Lookout page; tap the map opens the map at that view.
- **Want to go:** tap opens the place; a *Next* button rotates.

### How the pictures are made
- **Map snapshot (Around you, Nearby departures large):** widgets can't host the GL engine (iOS widget memory cap, Glance has no surfaces). The app draws it with the fork's snapshotter (`MLNMapSnapshotter` / `MapSnapshotter`) in the bundled style at widget pixel sizes, on foreground and on the existing background refresh, writes PNGs to the App Group / app files, and the widget shows the image with live overlays (friend avatars, the position dot) laid out by the widget from projected coordinates stored with the image. Night mode follows the system appearance at draw time; both variants are drawn.
- **Countdowns** are words (*Leave in 6 min*), never a stopwatch. On iOS they tick on their own (`Text(timerInterval:)`), so the widget isn't reloaded every minute. Glance can't tick text, so Android redraws them, without fetching, as the minutes change.

### Cadence and battery
Leave by: reload when the chosen plan's departure passes or every 15 min, whichever comes first; overnight (00–05) every 2 h. Nearby departures: as 23d's Departures. Around you and Friends: at most every 15 min and on foreground; never while in battery saver. Line status: every 30 min. Want to go and Your week: every hour. Android shares 23d's single refresh worker; iOS stays inside the WidgetKit budget by using timelines with precomputed entries.

### Copy (`platform.widget.*`)
`leaveBy.title` "Leave by", `leaveBy.description` "When to leave for where you're headed next", `leaveBy.leaveIn` "Leave in {duration}", `leaveBy.leaveNow` "Leave now", `leaveBy.late` "You're late by {duration}", `leaveBy.or` "or {depart} → {arrive}", `nearby.title` "Nearby departures", `nearby.description` "What's leaving from stops near you", `around.title` "Around you", `around.description` "Friends, saved places and vehicles near you", `around.friendAway` "{name} is {duration} away", `friends.title` "Friends", `friends.description` "Where your friends are", `friends.fresh` "{place} · {distance} · {ago}", `lines.title` "Line status", `lines.description` "Delays on the lines you ride", `lines.normal` "Your lines are running normally", `wantToGo.title` "Want to go", `wantToGo.description` "Places you saved that are open nearby", `wantToGo.openUntil` "Open until {time}", `week.title` "Your week", `week.description` "How you got around this week", `next` "Next". Reuse existing keys for durations, distances, modes and alerts.

### Acceptance
1. With no configuration, a freshly added Leave by shows a real plan in the morning to Work and in the evening to Home (debug clock), and Nearby departures shows the closest station.
2. Line status is silent with no alerts and shows the alert text within one refresh of `transit/alerts` returning one for a saved line.
3. Around you's snapshot matches the app's map style in light and dark, and friend avatars sit on their positions.
4. No widget appears in `dumpsys location` or iOS location usage as requesting updates.
5. Shots for every widget and size, light and dark, Android with two wallpapers: `23i-<widget>-<size>-<light|dark>`.

**Built** on both platforms; see the *as built* sections.

## 23j · Deep links

23f made every web path open the same screen in the apps (iOS universal links and `parchment://`, Android App Links, `geo:` and Maps links). This phase closes the gaps so any link, from anywhere, lands in the right place on whichever client the person has.

| Item | What | Where |
|---|---|---|
| **Ship the association files** | Deploy the extended `apple-app-site-association` (every routed path) and check `assetlinks.json` lists the release and debug signing fingerprints for `app.parchment` and `app.parchment.debug`. Validate with Apple's AASA validator and `adb shell pm verify-app-links --re-verify app.parchment` | `web/public/.well-known/` (web deploy) |
| **`parchment://` on Android** | The same custom scheme iOS has, routed through `RouteParser.kt`, so Shortcuts-style automation (Tasker, launchers, NFC tags) and other apps can open any screen | Manifest, `MainActivity` |
| **A link format other apps can build** | Documented, stable query links that work on web and both apps, modelled on Google's Maps URLs: `/dir/?api=1&origin=&destination=&waypoints=&travelmode=driving\|walking\|bicycling\|transit`, `/search/?api=1&query=`, `/place/?api=1&query=&ll=`, `/@lat,lng,zoomz`. Same parameters accepted under `parchment://`. Parsing lives once per client (`lib/links/`) with a shared test table | web router, `RouteParser` on both apps, docs |
| **One path for every internal link** | Notifications, widgets, Live Activities, shortcuts, Spotlight, Handoff and share links all build the same web paths, so a link copied from any of them works everywhere | audit only |
| **Link previews** | Place, route, canvas and collection share links render Open Graph and Twitter cards (title, address or summary, a static map image) so they look right in Messages, Slack and social apps; private items show a generic card | server-rendered meta for crawlers |
| **Smart banners** (when the apps are in the stores) | iOS Smart App Banner (`apple-itunes-app` with `app-argument` set to the current path) and an Android install prompt on the web, hidden once the app is installed | web `index.html` |

**Not doing:** App Clips and Instant Apps (a full app install is a better first run for an end-to-end encrypted library), deferred deep links through a third-party service (universal links already fall back to the web page).

**Acceptance:** each link form in the shared table opens the same screen on web, iOS (`xcrun simctl openurl`) and Android (`adb shell am start -d`); a shared place link pasted into Messages shows its card; `pm verify-app-links` reports `verified`.

### Opening Parchment from other apps (for the docs)

Any app, website, shortcut or NFC tag can open Parchment with a link. Links work on the web at `https://map.parchment.app` and open the app when it's installed; under `parchment://` they always open the app. The parameters follow Google's Maps URLs, so a link built for Google Maps usually needs only its host changed.

| To open | Link | Parameters |
|---|---|---|
| Directions | `https://map.parchment.app/dir/?api=1&destination=35.2271,-80.8431` | `destination` (required): `lat,lng`, optionally `,Name`; text searches for it instead. `origin`: `lat,lng`; left out, the trip starts from your location. `waypoints`: stops separated by `\|`. `travelmode`: `driving`, `walking`, `bicycling` or `transit` |
| Search | `https://map.parchment.app/search/?api=1&query=coffee` | `query`: what to search for |
| A place | `https://map.parchment.app/place/?api=1&query=Romare%20Bearden%20Park&ll=35.2246,-80.8459` | `ll`: `lat,lng` of the place; `query`: its name, or `lat,lng`. A name without `ll` searches for it |
| A spot on the map | `https://map.parchment.app/@35.2271,-80.8431,14z` | `lat,lng` and an optional zoom; opens a pin at that spot |
| Anything in the app | `parchment://dir/?api=1&destination=…`, `parchment://place/coords/35.1/-80.9` | Every link above, and any page's own web path, under `parchment://` |

Text and names are URL-encoded (`%20` or `+` for a space). A link the app can't open lands on the map with *This link couldn't be opened*.

### As built (23j)

- **One parser per client**, `web/src/lib/links/link-format.ts`, `ios/Parchment/lib/links/LinkFormat.swift`, `android/.../lib/links/LinkFormat.kt`, each tested against the same table, `web/src/test/fixtures/links/links.json` (30 rows: input link → web path). iOS and Android read the file from the checkout rather than a copy. The parser rewrites the format into an existing route and passes every other path through unchanged. Coordinates keep the link's own digits so all three produce identical paths.
  - **`wp=here`:** a first directions stop of `here` is the person's location, filled from the last fix on every client. On the web it fills in when the first fix arrives after a cold load. `/dir` with no `origin` writes it.
  - **Text stops:** a `destination` in words opens search for it (the place page's Directions finishes the job). An `origin` or `waypoints` in words is dropped, since no client geocodes from a link.
  - **`/@lat,lng,zoomz`** opens a dropped pin at the point, because no client has a camera-only route. The zoom is read but not applied.
  - **Web:** a global `beforeEach` guard (`router/guards.ts`) redirects any format link before auth runs, so `/dir`, `/@…`, `/search?api=1` and `/place?api=1` need no routes of their own.
- **Association files:** the AASA now also claims `/dir`, `/dir/*`, `/@*`, `/settings`, `/settings/*` and `/edit/*` (`UniversalLinks.sections` mirrors them). Android's App Link filter adds `/dir` and `/@` and widens `/place/` to `/place`, so `/place?api=1` matches.
  - **`assetlinks.json` is unchanged.** Its debug fingerprint `FA:CA:9A:…:71:42` matches the local debug keystore and is listed for both `app.parchment` and `app.parchment.debug`. The release fingerprint can't be determined from the repo: the native release build type has no signing config, and Play App Signing re-signs uploads. Add the Play app-signing SHA-256 from the Play Console before the native app ships. The AASA isn't deployed yet, and `pm verify-app-links` wasn't run against production.
- **`parchment://` on Android:** a `VIEW`/`BROWSABLE` filter on the scheme. `PlatformIntents.openLink` reads it, and Parchment web links, through `parchmentLinkRoute` (`LinkFormat.path` then `RoutePath.parse`). The section can be the host (`parchment://dir/…`) or the path (`parchment:///dir/…`).
- **Unknown links (both apps):** a universal link, App Link or `parchment://` link that matches no route opens the map with *This link couldn't be opened* (`platform.links.notFound`), a dismissible notice, as Apple Maps and Google Maps do. Signed out, the notice shows over sign-in. `AppRoute.notFound` / `Route.NotFound` and the not-found view stay only for tests, debugging and in-app navigation.
- **One path for every internal link:** share links, Handoff, Spotlight, AppSearch, notifications, Live Activities and widgets already built web paths through `RouteParser`/`RoutePath`. The exception was iOS `AppLinks.directions(to:)`, used by widgets, App Shortcuts, quick actions and the Directions home control. It built `parchment:///directions?to=lat,lng,Name`, a shape only iOS understood. It now builds `parchment:///dir/?api=1&destination=lat,lng,Name&travelmode=…`, so the same link works on the web and Android. `AppLinks.destination` and `PlatformLinks.directions(to:)` are gone: Apple Maps routing requests take the same path. Android widgets and shortcuts use explicit intents with extras rather than links, which aren't shareable, so they were left as they are.
- **Link previews:** the web is a static SPA on Netlify, so `index.html` is the same file for every path. The `link-preview` edge function (`web/netlify/edge-functions/link-preview.ts`, routed in `netlify.toml` for `/place/*`, `/directions`, `/shared/*`, `/r/*`, `/c/*`) passes people through untouched. For link-preview crawlers (`isPreviewCrawler`) it asks the API's new `GET /link-preview?url=` (Swagger-documented, public, IP-rate-limited, cached 5 min) and splices the returned tags into `<head>` (`withPreviewMeta`). If the call fails or takes over 2.5 s, the page goes out unchanged.
  - **Server:** `lib/links/link-preview.ts` holds the pure parsing, formatting and escaping. `services/link-preview/link-preview.service.ts` does the reads: public collection, route and canvas by token; OSM places through our own engine only, so crawlers spend no paid quota. Strings are under `linkPreview.*` in the server locales, and answers follow `Accept-Language`. Tested in `lib/links/link-preview.test.ts` and `controllers/link-preview/link-preview.controller.test.ts`.
  - **Cards:** a place gets its name and address. A dropped pin gets *Dropped pin* and its coordinates. Directions get *Directions to {place}* and *From A to B*. A public route gets its name (or *A route on Parchment*) and distance · time. A collection or canvas gets its name and description. A private, revoked or e2ee item gets *Shared on Parchment* with no name.
  - **No static map:** the server has no static-map renderer, so every card uses the app icon (`/icons/pwa-512.png`) with `twitter:card` `summary`.
  - **Self-hosted:** the Docker web image (`http-server --spa`) has no edge function, so self-hosted instances serve no cards.
- **Smart banners: not built.** No App Store app id is configured anywhere in the repo, so there is no `apple-itunes-app` meta to add. Add it to `web/index.html` (`app-id=<id>`, with `app-argument` set to the current URL) once the iOS app has an App Store record. The Android install prompt waits on a Play listing in the same way.
- **Follow-ups:**
  - **Android:** the *Continue to {place}* offer (`GuidanceResumeOffer`, not the return bar) sat at the same top offset as the compass column and was drawn over it. Its state is now hoisted (`rememberGuidanceResumeOffer`), so `MapScreen` moves the compass, zoom and *Search this area* below it while it shows.
  - **Map files while signed out:** Android's sign-in screen now shows pending notices, so *Sign in to open map files in Parchment* (`platform.files.signIn`) appears there. On iOS the banner already drew over sign-in, warm and cold (checked with a GPX in the app's Inbox); banners can now also be tapped away.
- **Verified:**
  - **Tests:** web vitest 31 table rows plus guard cases. Android `LinkFormatTest` reads the table and checks each path routes. iOS `LinkFormatTests` does the same, with updated `AppLinksTests` and `QuickActionsTests`.
  - **Android (API 36.1 emulator):** `adb shell am start -d` for every table row: 29 open the app with no crash. The bare origin with no trailing `/` doesn't resolve, as the filter's `path="/"` needs the slash browsers always send.
  - **iOS (iOS 26.2 Simulator):** `xcrun simctl openurl` for every row under `parchment://`: all 30 reach the app with no crash. The `https` rows open Safari until the AASA is deployed.
  - **Shots** (`/tmp/parchment-native/23j/`): the unknown-link notice on sign-in on both apps (iOS warm and cold launch), and *Sign in to open map files in Parchment* on sign-in on both apps.
- **Not run live:** there was no local API and no session, so signed-in landings weren't seen: the directions, search and place screens a link opens, and the compass with the *Continue* offer showing. A crawler fetching a card from a deployed edge function wasn't run. `pm verify-app-links` and Apple's AASA validator need the files deployed.

## 23h · More system hooks

Built after 23a–23f land, on both platforms together where there are two halves. Strings under `platform.*` as before.

| Hook | iOS | Android | Notes |
|---|---|---|---|
| **App icon quick actions** | `UIApplicationShortcutItem`s: *Search* (static), then the frequents as *Directions to {name}* (dynamic, rebuilt with 23e's Spotlight index) | Already 23e's static and dynamic shortcuts | Same four, same order, same copy (`platform.shortcuts.*`) |
| **Picture-in-picture guidance** | Not built: the Live Activity and Dynamic Island are the platform's answer, as in Apple Maps | `setAutoEnterEnabled` while guiding; a compact Compose PiP layout with the maneuver glyph, distance and next road, plus *End* and *Mute* `RemoteAction`s; leaves PiP on arrival | Moved here from 23g |
| **System search beyond Spotlight** | 23e indexes places and collections; add saved routes, canvases and recent searches to the same `CSSearchableIndex` | `AppSearch` `PlatformStorage` with `setSchemaTypeVisibilityForSystemUi` (Pixel launcher search): the same entities, rebuilt on Library change, wiped on sign-out | On-device only; names and address lines, no notes |
| **Search selected text** | — (no system hook outside the share sheet) | `ACTION_PROCESS_TEXT` activity: *Search in Parchment* in every app's text selection menu, opening search with the text | |
| **Open map files** | `CFBundleDocumentTypes` / exported UTTypes for GPX, KML, KMZ and GeoJSON; *Open in Parchment* imports into a new canvas | `VIEW` intent filters for the same MIME types and extensions; same import | Reuses 17's file import (`GeoRead`) |
| **Handoff** | `NSUserActivity` with `webpageURL` on place, directions and canvas pages, so a Mac or iPad picks up at `map.parchment.app` | — | Free once 23f's universal links exist |
| **Directions to a contact** | `CNContactPickerViewController` (no Contacts permission) from the directions field | `ACTION_PICK` on `StructuredPostal` (no permission) | Geocodes the chosen address |
| **Visual Intelligence** | iOS 26 `IntentValueQuery` over `SemanticContentDescriptor`: a camera or screenshot search shows matching Parchment places | — | Uses 23e's `PlaceEntity` |
| **Themed and tinted icons** | Icon Composer icon with dark, tinted and clear variants | Check the adaptive icon's `monochrome` layer for themed icons | Design asset work |

**Acceptance:** each row's hook works from a cold start, signed out where it can (search text, map files open search or the signed-out canvas preview), and sign-out empties every index and shortcut.

## 23g · Later (not built here)

- **CarPlay and Android Auto:** specced in [14h](14h-carplay-android-auto.md), navigation templates driven by the same guidance session; the Live Activity already appears in CarPlay on iOS 26.
- **Wear OS** watch card via the Ongoing Activity API (needs a Wear app), and **Apple Watch** beyond the Smart Stack.
- **Assistant App Actions** on Android.
- iPad, tablet and foldable layouts, keyboard and pointer, and accessibility belong to their own spec, owned separately.

## Platform differences

- **Lock-screen card:** iOS uses Live Activities with island presentations; Android uses a promoted progress notification with a status-bar chip. Both show the same text, progress and actions.
- **Countdowns** tick on their own on both (`Text(timerInterval:)`; chronometer count-down).
- **Widgets out of process:** iOS widgets and extensions need the 23w groundwork (App Group, shared Keychain, `ParchmentKit`); Android's run in the app's process.
- **Saving from another app:** Android saves at once; the iOS extension queues the save for the app to commit, because only the app holds the identity key.
- **Links:** Android can be offered for Google and Apple Maps links and `geo:` URIs; iOS can't claim them and gets them through the share extension and the routing-app registration.
- **Back:** predictive back is Android-only; iOS keeps the system edge swipe (00c).
- **Route parsing outside the app (iOS):** `RouteParser` stays in the app, because it pulls in the whole router. Widgets, intents and controls hand the app a stored path or a `parchment://` link instead of parsing one.
- **Activity card background (iOS):** the cards use the system background, not the fixed dark green, because the background can't be set separately for StandBy.
- **Activity right column (iOS):** in the expanded island and on the Lock Screen the right column shows the arrival time. The countdown sits in the headline, and stops left in the detail line and bar, because the right column is too narrow for them.
- **Departure times:** iOS widgets count down ("4 min", one timeline entry a minute); Android shows clock times so a row never goes stale between fetches.
- **System hooks (23h):** picture-in-picture and *Search in Parchment* are Android-only; Handoff and Visual Intelligence are iOS-only. iOS quick actions mirror Android's launcher shortcuts (Search, Directions, two frequents).
- **Widget countdowns (23i):** both say *Leave in 5 min* in words. iOS ticks on its own; Glance can't, so Android redraws when the minutes change (below). Android's departure rows show clock times rather than minutes, and Nearby's small size still counts its next run down with a chronometer.
- **Around you's overlays (23i):** iOS lays friends and places out as views over the snapshot. Glance can't place views freely, so Android draws them into the bitmap when the widget renders.
- **Map credit (23i):** Android's snapshotter writes a short credit (`© OSM / MapTiler / Mapterhorn`) into the bottom corner itself. iOS's writes the full text across the image, so iOS turns it off and the widget draws the same short line in the corner.
- **Widget sizes (23i):** Line status is iOS small and lock-screen accessories, and Android 2×1 and 4×1. Leave by and Friends have lock-screen accessories only on iOS.
- **Unknown links (23j):** both apps open the map with a short notice. The web keeps its 404 page, because a browser address the person typed is theirs to fix.
- **Link previews and smart banners (23j)** are web-only by nature: crawlers and Safari read the web pages.
- **Opening the app from a share:** the iOS share extension has no *Open in Parchment*, as iOS gives extensions no supported way to open their app. A shared address with no point says *Couldn't find a place in this*; Android offers it as a search.

## Android as built

- **23a.** `components/ui/PredictiveBack.kt` is the one handler: `rememberPredictiveBack(enabled, commit, onBack)` (commit and cancel on the motion scheme's fast springs) with `predictiveBackSheet`, `predictiveBackPage`, `predictiveBackCollapse` (search results) and `predictiveBackPanel`. Progress is read only in `graphicsLayer`. With animations off every motion is alpha only. Converted: `ContentSheet`, `BottomSheet`, `PanelSwitch`, `PhotoViewer`, the dropped pin and map tool sheets, dashboard search, the guidance sheet (drawn as its own `Surface` so it can shrink), the layer store (its detail now a `NavDisplay`) and the settings and layer store roots.
  - **Router pages** keep their `AnimatedContent`, not the spec's `SeekableTransitionState`. A page uses the full-screen motion and exits on commit. While the gesture runs, `AppNavigator.previewingBack` drops the top route from what the map draws, so the trip sheet beneath rises under the page.
  - **Guidance** registers no router handler, so back from guidance goes home with guidance running. Back on its expanded sheet collapses it.
  - **Not converted:** the canvas editor's deselect and tool-exit handlers. They clear a selection rather than navigate.
- **23c.** `lib/guidance/LiveProgress.kt` (segments merged by look, board and get-off points, positions in whole percents, `transitChip`) feeds `services/guidance/GuidanceProgressStyle.kt`. On API 36 that builds the `ProgressStyle` with at most four points (get-offs first), the travel mode or vehicle as the tracker, and `ic_flag` at the end. The model is built once per route.
  - **Below 36** a `DecoratedCustomViewStyle` (`notification_guidance*.xml`) shows the glyph or bullet, distance and road, plus a segmented bitmap bar that's redrawn only when the percent changes. `NotificationCompat.ProgressStyle` isn't in core 1.19.1.
  - **While walking to a stop or waiting**, the notification counts down with a chronometer and holds still otherwise: *Board the {line}* and the arrival time only, so it isn't re-posted every minute.
  - **The countdown** (`services/transit/DepartureNotification.kt`, `lib/transit/DepartureCountdown.kt`) starts from a long press on a stop's departure rows, which shows *Count down on Lock Screen*. Notifications are asked for at that moment. It's promoted, has Stop, removes itself 2 minutes after departure, and refreshes while the stop's board is open. It's local only: no FCM, as decided.
- **23d.** These are Glance 1.2 widgets in `components/widgets/`: Departures (2 or 4 rows by height), Trip time (short and square, with Directions) and Directions home.
  - **Data:** they read `PlatformSnapshotStore`, the decrypted frequents and saved places in `files/platform-snapshot.json`, written 2 s after bookmarks change and wiped on sign-out. What was fetched is in `WidgetStore`.
  - **One `WidgetRefreshWorker`** runs every 15 minutes, only on a network, never in battery saver. Each distinct place is fetched once. It reloads after the second run leaves (never within 10 minutes), and when the app comes to the front. Trip time uses `POST /directions/estimates` in the last selected mode from `LocationManager`'s last fix, every 30 minutes (2 h overnight).
  - **Differences from the spec:** departures show clock times, not countdowns, so a row never goes stale between fetches. Any saved place can be a stop, since boards come from `GET /transit/departures` near it. *Leave by* isn't shown. `WidgetConfigActivity` is optional and preselects the first non-frequent place, or Home.
- **23e.** `PlatformShortcuts` publishes Search, Directions and up to two frequents (*Directions to {place}*) at runtime, because static XML shortcuts can't follow the `.debug` package. *Add to Home screen* is in a place page's More menu. `DirectionsHomeTile` is inactive with *Save a stop or place to see it here* until a frequent exists. Every entry point goes through `PlatformIntents`.
- **23f.** The App Link filter now claims every routed path prefix. `lib/links/LinkTarget.kt` reads `geo:` URIs, resolved map links and Parchment links (`appLinkRoute` over `RoutePath`). Google and Apple Maps hosts have their own unverified filters and resolve through the new server endpoint `GET /places/resolve-link` (`server/src/lib/links/map-link.ts`, `services/place/map-link.service.ts`, with tests). That endpoint follows short links only through map hosts.
  - **The share sheet:** `ShareTargetActivity` is a translucent `ModalBottomSheet` for `text/plain` and vCards, with a collection list and Save. Save files the place at once through `SavedPlaces`, private collections included. A share that names only text offers *Open in Parchment* as a search.
  - **Direct Share** lists the three fullest collections, which are kept off the launcher.
- **23h.**
  - **Picture-in-picture guidance:** `MainActivity` sets `GuidancePip.params` from `pipPhase` (`lib/guidance/PictureInPicture.kt`): auto-enter while a route is guided, Mute and End `RemoteAction`s on the guidance service's intents, 16:9. Arriving brings the app back full screen; ending moves the task back, closing the window. `GuidancePip` draws the notification's own content (maneuver glyph or line bullet, distance, road) in the banner colours over the app. Debug: `--es notification-fixture pip-<kind>` shows a fixture card in the window.
  - **System search:** `SystemSearchIndex` writes places with pages, unlocked collections, named routes and canvases, and the 20 newest recent searches (`lib/platform/SystemSearchEntries.kt`, no Ask) to AppSearch `PlatformStorage` as `ParchmentItem` documents (name, kind, `map.parchment.app` URL), `setSchemaTypeDisplayedBySystem`. Rebuilt 5 s after any of them change, emptied at once on sign-out.
  - **Search in Parchment:** `ProcessTextActivity` hands the selection to `PlatformIntents.searchSelection`. A selection that is only a link or `geo:` URI opens as one (`lib/links/SelectedText.kt`); other text opens search results, capped at 200 characters.
  - **Map files:** `VIEW` filters by MIME type and by extension. `MapFileOpener` reads the file with `readGeoFile` (now shared with the canvas editor's picker), which unzips a KMZ's KML (`importGeoBytes`), and creates a canvas named after the file. Signed out it says *Sign in to open map files in Parchment*.
  - **Directions to a contact:** *Choose a contact* under Current location while the field is empty. `ACTION_PICK` on `StructuredPostal` (no permission); the address is joined into one line (`lib/contacts/ContactAddress.kt`), geocoded with the stop field's autocomplete, and the stop is named after the contact.
  - **Icon:** the adaptive icon is now the web's brand mark (three strips, gradient) on `#1B1B1B`, with a solid `ic_launcher_monochrome` for themed icons.
  - **Shots** (`/tmp/parchment-native/23h/`, API 36.1): PiP light and dark, the selection menu, the themed icon, the splash icon, a map file opened signed out.
  - **Not run live:** PiP's action row (the PiP menu doesn't appear in `screencap` or `uiautomator`; actions checked in code only), arriving or ending while in PiP with a real route, the Pixel Launcher showing indexed items (documents confirmed in `dumpsys app_search`, three for the fixture, gone after sign-out), a map file importing signed in, directions to a contact (needs a session).
- **23i.** Seven Glance widgets in `components/widgets/`, all on the one `WidgetRefreshWorker`, which now fetches per kind of widget on the home screen (`WidgetSurfaces`) and keeps each answer in `WidgetCache`. Trip time, Directions home and Departures are gone, with their setup screen and per-widget place.
  - **Pure logic** in `lib/widgets/` with tests: `LeaveBy.kt` (destination ranking, visit patterns, status, reload), `NearbyDepartures.kt`, `LineStatus.kt`, `WantToGo.kt` (list choice, weekly hours to spans, picks), `FriendsNearby.kt`, `MapFrame.kt` (Web Mercator, redraw rule) and `YourWeek.kt`.
  - **Leave by:** ranks a saved trip leaving within 4 hours, then places the timeline shows the user arriving at around this hour on this weekday (28 days, read daily), then frequents by time of day. Plans in the mode last taken to that destination (trip memory, below), else the last selected mode; bullets are lettered as the stop page letters them. Next moves to the next destination.
  - **Leave by's countdown** is words, *Leave in 5 min*, in the accent inside 5 minutes. `leaveCountdown` rounds down so it never promises time there isn't; past an hour it keeps to quarter hours. Glance can't tick text, and since API 31 an alarm without the exact-alarm permission may be held up to 10 minutes (that permission is off by default and Play keeps it for clocks and calendars). So the worker's redraw-only job chains itself instead: each redraw queues the next for the moment the words change (`leaveByRedrawAtMs`: the next minute, the accent, *Leave now*, the plan gone). It re-renders only, with no network, and runs in battery saver too, so the countdown is never left wrong. The cost is about one render a minute while a plan is within the hour and four an hour beyond it. JobScheduler holds the jobs while the device dozes, so nothing runs while no one is looking, and the words can trail by a few seconds just after the screen comes on.
  - **Nearby departures:** `GET /transit/departures` 400 m around a fix under 30 minutes old, else the saved stops (snapshot places with a transit icon). Platforms merge by name; one row per line and direction from the stop page's `groupDepartures`; the warning glyph on a line with an alert in effect. Rows show clock times; the small size counts its next run down with a chronometer. Large shows Around you's medium map (drawn whenever Nearby or Around you is on the home screen) with the two stations as tram pins, the nearest in the accent, and the position dot, above the nearest station's five rows. It uses `SizeMode.Exact` so the map is as tall as the widget's real width needs.
  - **Line status:** the lines at the saved stops and on saved trips, read daily, with the lines ridden in the last two weeks (`watchedWithRides`); alerts every 30 minutes, one query per feed. Silent with *Your lines are running normally* and their bullets.
  - **Trip memory** (`lib/widgets/TripMemory.kt`, in `WidgetCache`, wiped on sign-out): when guidance starts a trip, `TripMemoryRecorder` notes its destination with its mode (as Directions selects it, so cycling is `biking`) and the lines it rides, then asks for a refresh. A destination within 200 m of one gone to before is the same place; rides older than 14 days drop out. The timeline can't supply this: its transit segments don't name the line.
  - **Want to go:** the list named or iconned as places to try, else the largest; its 12 places nearest the fix with hours and a photo (720 px, app files), daily. Open now, not closing within 30 minutes, within 5 km, nearest first.
  - **Friends:** decrypted positions from `FriendLocationsStore`, neighbourhood by reverse geocoding only after a friend moves 300 m, pictures saved at 180 px.
  - **Around you:** `MapSnapshotter` draws the user's basemap at the three sizes, light and dark, when the fix moves 250 m or after 6 hours. Glance can't place views, so the widget draws saved places, the position dot and friends onto the bitmap from `MapFrame` (`WidgetMapDrawing`, shared with Nearby's map), keeping friends and places above the engine's credit line. Each map is written to a `.part` file and moved into place, and a map whose file is missing or empty is drawn again: a process killed mid-write had left an empty file the cache still listed, so the widget said *Open Parchment to draw your map* until the 6-hour redraw.
  - **Your week:** two weeks of timeline, hourly; a ring of this week against the same span of last week, and a bar a day stacked by mode colour.
  - **Bullets:** every transit widget letters lines with the Portolan bullet, as the stop page does, so a numbered Metro-North train shows its line.
  - **Design pass:** `views/debug/WidgetGalleryActivity` (debug only) hosts the real widgets at launcher sizes on a chosen wallpaper (`--es widgets … --ei wallpaper 1|2`). Every size was shot light and dark on two wallpapers.
  - **Fixture:** Grand Central, with the same places, plans, friends, Want to go list and week as iOS's `PlatformFixture`, so the two apps' shots compare one to one (`/tmp/parchment-native/polish/after-composite-*.png`).
- **Design pass** (`/tmp/parchment-native/23-android/`, API 36.1 and 35, light and dark):
  - **Shot:** the four notifications and their chips (`notification-fixture`), the API 35 fallback, widgets filled (`widget-fixture`) and signed out, the widget picker, launcher shortcuts, the tile, the signed-out share sheet, and back mid-swipe on the share sheet and at the root.
  - **Fixed after shooting:** widget messages had no surface, the picker had no previews, the share sheet's text button was indented, and the fallback showed its glyph twice.
- **Not run live:** there was no local server and no session, so these weren't run. Signed-in in-app surfaces and their back gestures (search, place, route preview, guidance, settings, layer store). A real departure board, a real trip time, `geo:` and maps links opening a place, saving from the share sheet. Launchers truncate the long label *Directions to Home*. No Wear OS check.

## iOS as built

- **23w.** The app, widgets and share extension share `group.app.parchment` and the `app.parchment.shared` Keychain group. The app's own group is listed first, so identity keys stay app-only; session tokens move to the shared group on first read. `ParchmentKit` holds the API client, server presets, `t()`, formatters, the transit departure model and bullets, the Live Activity types, the entities and the widget and control intents. `PlatformSnapshotService` writes `platform-snapshot.json` 2 s after the Library changes, then reloads widgets, updates the App Shortcut parameters and Spotlight; closing the account wipes all three and the share queue.
- **23b.** As the spec, with the card differences above. Departure rows get *Count down on Lock Screen* with Stop, ending 2 minutes after departure. Push isn't wired (local updates only).
- **23d.** Departures (small, medium, accessory rectangular), Trip time (small and the three accessory sizes) and Directions home (small), with stop and place pickers that preselect the first stop or Home.
  - **Boards** come from the stop page's own `/places/widgets/transit`, so rows carry line colours. Saved stops are the bookmarks with transit icons.
  - **Rows** are grouped by `BoardRows` on the stop page's route key, so numbered trains (Metro-North) each get a row. The timeline has one entry a minute for 30 minutes, drops runs that have left, and reloads after the second run leaves (never within 10 minutes). `Text(timerInterval:)` can't be used in a row: it has no fixed width and blanks the widget.
- **23e.** App Shortcuts (directions to a saved place, departures at a saved stop, directions home), Control Center buttons (Directions home, Search), saved places in Spotlight as `PlaceEntity`, and a `GetDirectionsIntent` donation when directions end at a saved place.
  - **Where intents live:** the App Shortcut intents are in the app target only. An intent the widget extension also declares is looked up there, where there's no shortcuts provider, and fails with *Unable to run App Shortcut*. The control intents are in `ParchmentKit` (controls need them in both) and hand their link to the app through `AppIntentLinks`.
  - **No `OpenURLIntent`:** it refuses the `parchment://` scheme, so intents that open the app set `openAppWhenRun` and route the link in the app.
  - Departures at a stop answers in place with a snippet. `StartGuidanceHomeIntent` is `DirectionsHomeIntent`: it opens directions, not guidance.
- **23f.** The AASA claims the root and every routed section (`UniversalLinks.sections` mirrors it, with a test). Sign-in, OAuth and assets stay in the browser. Apple Maps directions requests open directions; `routing/coverage.geojson` is for App Store Connect.
  - **`ParchmentShare`** reads a URL, vCard or text, resolves it with `GET /places/resolve-link`, and queues the save in `pending-shares.json`. The app commits it through `SavedPlaceActions` when it comes to the front or the Library publishes.
- **23h.**
  - **Quick actions:** Search and Directions are static in Info.plist (titles from `InfoPlist.xcstrings` keys `ShortcutSearch`/`ShortcutDirections`); `QuickActions` adds *Directions to {name}* for the first two frequents, rebuilt with the Spotlight index and cleared on sign-out. Each item carries its `parchment://` link; `ParchmentSceneDelegate` opens it (a cold launch waits for the scene to become active).
  - **Spotlight:** routes, canvases and the 20 newest recent searches join places and collections (`lib/platform/SpotlightEntries.kt`), each keyed by its path. The service now indexes when either the snapshot or those entries change.
  - **Map files:** `CFBundleDocumentTypes` and imported UTTypes for GPX, KML, KMZ and GeoJSON (viewer, alternate rank, copied to Inbox). `MapFileOpener` imports through `GeoImportService`/`GeoRead`, which now unzips a KMZ (`ZipRead`), into a new canvas named after the file, then deletes the Inbox copy. Signed out it says *Sign in to open map files in Parchment*.
  - **Handoff:** `PageHandoff` on the root view publishes `app.parchment.page` with `webpageURL` on the web origin for place, directions and canvas pages (`HandoffLinks`).
  - **Directions to a contact:** *Choose a contact* under Current location while the field is empty; `CNContactPickerViewController` limited to postal addresses (no permission), joined by `ContactAddress`, geocoded with autocomplete and named after the contact.
  - **Visual Intelligence:** `PlaceVisualSearch` (`IntentValueQuery` over `SemanticContentDescriptor`) returns saved places whose name or collection a label names (`VisualPlaceMatch`, tested). `VisualIntelligence` is only in the device SDK, so the query is behind `canImport` and isn't in Simulator builds.
  - **Icon:** `Parchment/AppIcon.icon` (Icon Composer format) from the web's brand mark: one glass layer of `strips.svg` on a near-black fill, black in dark. The app had no icon before. Dark, tinted and clear are the system's renderings of that one layer; a designer may want a light-appearance fill and separate strip layers for depth.
  - **Shots** (`/tmp/parchment-native/23h/`): quick actions and Spotlight finding a canvas, light and dark.
  - **Not run live:** Handoff (needs a second device), Visual Intelligence (device only), a map file importing signed in and directions to a contact (both need a session; signed out the app shows sign-in, where the error banner isn't drawn), dark, tinted and clear icon variants on the Home Screen.
- **23i.** Seven widgets in `ParchmentWidgets`: Leave by (small, medium and the three accessories), Nearby departures (small, medium, large), Line status (small, accessory rectangular and inline), Want to go (small, medium, large), Friends (small, medium, accessory rectangular), Around you (small, medium, large) and Your week (small, medium). Trip time, Directions home and Departures are gone, with their configuration intents.
  - **Pure logic** in `ParchmentKit/lib/widgets/` with tests: `LeaveBy`, `NearbyDepartures`, `LineStatus`, `WantToGo`, `FriendsNearby`, `MapFrame` and `YourWeek`.
  - **What the app works out** goes to `widget-feed.json` in the App Group (`WidgetFeedService`, on foreground and after the snapshot is published). It holds visit patterns and upcoming saved trips, the lines ridden, Want to go's places and photos, friends with pictures and neighbourhoods, Your week, and Around you's maps. Each part has its own age, and sign-out wipes it with its pictures.
  - **What widgets fetch themselves:** plans, nearby boards and alerts, through `ParchmentKit`. `BulletIndexService` keeps Portolan's indexes a day in the App Group, and `RouteType`, `PortolanBullets`, `LineBullet` and the service-alert model moved into the kit for it.
  - **Countdowns:** Leave by's *6 minutes* is `Text(.currentDate, format: .offset(to:))`, which ticks on its own; the circular accessory is `ProgressView(timerInterval:)`. Its timeline has entries only where the status changes (accent, leave now, gone). Nearby's rows keep one entry a minute, as a self-updating timer can't sit in a row.
  - **Around you:** the app draws the user's basemap with `MLNMapSnapshotter` at 170×170, 364×170 and 364×382 pt, light and dark. The widget lays out saved places, the position dot and friends with `MapFrame`, with the caption at the top.
  - **Map credit:** the snapshotter's own attribution runs the full text across the image, so it's off (`showsAttribution = false`). `MapAttribution.short` takes the linked providers from the style's sources in file order, OpenStreetMap first (`© OpenStreetMap / MapTiler / Mapterhorn`, the form Android's engine shortens to), and stores it with the snapshot. `MapCredit` draws it in 8 pt on a thin material capsule in the bottom-trailing corner, falling back to `© OpenStreetMap` where the whole line won't fit (the small size). Friends are kept above that strip and places under it are hidden. Snapshots without a stored credit are drawn again.
  - **Nearby departures large** shows the Around you medium map, inset with 12 pt corners, with the two stations as tram pins (the nearest in the accent), the position dot over them and the credit, above the nearest station's five rows. Without a map it shows two stations as before.
  - **Trip memory** (`TripMemory` in `ParchmentKit`, `trip-memory.json` in the App Group, wiped on sign-out): `TripMemoryService` notes each trip guidance starts, its destination with its mode as Directions selects it and the lines it rides, then reloads widgets. Leave by plans in the mode last taken to that destination (within 200 m), else the last selected mode. Line status watches the saved stops' and trips' lines plus those ridden in the last 14 days (`LineStatus.watched`).
  - **Tinted and clear home screens:** bullets become outlines with their label, and the badges are bare symbols. Photos and maps are desaturated, and the map moves out of the container background, which the system drops when tinted.
  - **Bullets:** departure rows, including the *Departures at* snippet, wear the stop page's bullet, not the train number.
  - **Fixtures:** `-platform-fixture YES` also writes a widget fixture (plans, stations, line problems, places, friends, a week) and draws Around you's maps at Grand Central. `PlatformScreenshots` takes gallery pages from `TEST_RUNNER_WIDGET_PAGES` and sets the home screen style with `TEST_RUNNER_HOME_STYLE`.
- **Shots** (`/tmp/parchment-native/23-ios/`): activities in both appearances, the widgets on the home screen in light and dark and signed out, the Shortcuts app page, and the departures snippet.
- **Not run live:**
  - **Live Activities:** the minimal island presentation (the Simulator has no Clock app, and two of one app's activities share one island slot), StandBy, Watch, CarPlay, and a real get-off alert.
  - **Widgets:** lock-screen accessories, and Trip time with a time: the Simulator gave the widget no last fix.
  - **Shortcuts and Spotlight:** Spotlight results in the system UI (the index is checked with `CSSearchQuery`), and Control Center buttons.
  - **Links and sharing:** universal links (the AASA isn't deployed), the routing-app list in Maps, and the share extension resolving a place (`resolve-link` isn't on production, and there was no local server).
  - **Signed-in flows:** none, as there was no session.

### 23i not run live
- **No server or session:** real plans, boards, alerts, place hours and photos, friends' positions and timeline weeks. Every widget was shot on fixtures, Around you on production's public tiles.
- **Lock-screen accessories** on iOS, and Leave by's *Leave now* and *late* states, are not shot. The status logic is covered by tests.
- **Not built:** live vehicles on Around you.
- **Trip memory:** recording a trip from guidance and Leave by and Line status reading it back are covered by tests only; no guided trip was run.
- **Android's Leave by redraw chain:** the words and the redraw timing are tested and shot; the chained jobs weren't watched tick over a full hour on a device.

## Decisions for the user

1. **APNs (and FCM) push for departure countdowns.** Needs an APNs auth key on the server, the Push Notifications capability, and a server poller per active countdown. Without it the countdown is accurate only to the last time the app ran.
2. **iOS share extension saving:** queue for the app (default in this spec) or share the identity key with the extension through the Keychain group so it saves at once.
3. **EU default navigation app** entitlement on iOS: request it from Apple or not.
4. **`ParchmentKit`:** approve the framework split (23w), which moves files out of the app target and touches `project.yml`.
