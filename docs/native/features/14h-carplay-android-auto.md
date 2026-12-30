# 14h · CarPlay and Android Auto *(native only)*

Parchment on the car's screen: our map, your places and a search, a route preview with alternatives, and turn-by-turn guidance in the car's own templates, with the next turn in the instrument cluster where the car has one. The car and the phone show **one** guidance session: start on either, end on either.

**Why the web can't:** a web page can't run on a car's head unit. CarPlay and Android Auto accept only native apps built on their template frameworks, granted a navigation entitlement or category.

Needs [14e](14e-guidance.md) (the background guidance session this phase builds on), [14f](14f-guidance-extras.md) (lanes, faster-route offers), [12](12-search.md), [13c](13c-saving-places.md), [13d](13d-recents.md) and [21](21-offline.md). Android Automotive OS (the car running Android itself) is out of scope (*Decisions for the user* 4).

It clones no web screens. It reuses the apps' ports of:

- `lib/guidance/`: `guidance-display` (headline, distance steps), `phrases`, `instructions/`, `lanes`, `lane-glyph`, `alternatives`, `camera-framing`, `handoff`
- `lib/directions/maneuver.ts`, `maneuver-icon.ts`
- `stores/guidance/guidance.store.ts` (as `GuidanceStore`), `route-preview.store.ts`, `stores/directions/directions.store.ts`, `stores/recents`, the Library's frequents and collections (13c)
- `services/search/search.service.ts`, `services/directions/directions.service.ts`

## Phases

| Phase | What | Ships alone? |
|---|---|---|
| **14h-a** | The car app shell, our map on the car screen, browsing, search, route preview with alternatives, Start | No. Both stores reject a navigation app without guidance; 14h-a and 14h-b ship together |
| **14h-b** | Guidance on the car: maneuvers, lanes, estimates, rerouting, alerts, arrival, the shared session, voice through the car, offline behaviour; Android's turn-by-turn notification, navigation intents and test drive | With 14h-a |
| **14h-c** | Instrument cluster (both) and the CarPlay Dashboard (iOS): navigation metadata, a second map, Dashboard shortcuts | Yes, after 14h-b |

## Shared rules

- **One guidance session.** The car never owns guidance. It reads `GuidanceStore` and calls the same `start` / `stop` / `continueToNextLeg` / mute as the phone's buttons. *The shared session* has the details.
- **Car trips only.** The car plans and guides drives, every part by car. It never guides walking, cycling, transit or a mixed trip, not even its driving part; it offers to plan the trip again as a drive (*Transit and other modes*).
- **The surface holds only the map.** Route line, puck, place markers and the 3D deck overlay are drawn on it. Banners, pills, chips and buttons are not: they come from the car's templates (Android `NF-2`; CarPlay's base view isn't interactive and its guide reserves it for the map). The road-name pill becomes the template's current road; the signal-lost chip becomes a status in the maneuver area.
- **The car decides light or dark.** The car surface follows the car's night mode, not the phone's theme or the app's appearance setting. The phone keeps its own.
- **Text from the formatters.** Distances use `bannerDistance` and the app's unit setting; maneuvers use the banner's instruction text. Nothing is re-derived for the car, so the car, the phone banner, the Live Activity and the notification read the same.
- **No dialogs in the car.** Permissions, sign-in and Library unlock happen on the phone. The car shows one line saying what to do there.
- **Strings** only in `web/src/lib/i18n/{en-US,es-ES}.json`, new ones under `guidance.car.*`, then `bun scripts/export-native-strings.ts`.

## 14h-a · Shell, map, browsing, preview

### The car app

**iOS.** A CarPlay scene beside the SwiftUI window scene: `UIApplicationSceneManifest` gains `UIApplicationSupportsMultipleScenes: true` and a `CPTemplateApplicationSceneSessionRoleApplication` configuration with `CarSceneDelegate` (`CPTemplateApplicationSceneDelegate`). On `templateApplicationScene(_:didConnect:to:)` it receives a `CPInterfaceController` and a `CPWindow`; the window's root view controller hosts the car's `MLNMapView`, and the root template is a `CPMapTemplate`. Entitlement `com.apple.developer.carplay-maps` (*Decisions for the user* 1). iOS 26 is the deployment target, so every API below is available unguarded.

**Android.** `androidx.car.app:app` and `app-projected` at 1.7.0 (Car App API level 7, the current stable), `androidx.car.app.minCarApiLevel` 7 in the manifest. A `ParchmentCarAppService` (`CarAppService`) exported with the `androidx.car.app.CarAppService` action and the `androidx.car.app.category.NAVIGATION` category; `createHostValidator` allows the production Android Auto hosts in release (`R.array.hosts_allowlist_sample`'s pattern) and all hosts in debug. Permissions `androidx.car.app.NAVIGATION_TEMPLATES` and `androidx.car.app.ACCESS_SURFACE`. `onCreateSession(SessionInfo)` returns `CarMainSession` for `DISPLAY_TYPE_MAIN` and `CarClusterSession` for `DISPLAY_TYPE_CLUSTER` (14h-c). The deprecated `PlaceListNavigationTemplate` and `RoutePreviewNavigationTemplate` aren't used; both are `MapWithContentTemplate` with a `ListTemplate`, as the library's migration guide says.

Code lives in a `car` module on both: `ios/Parchment/car/` and `android/app/src/main/java/app/parchment/car/`, split into `views/` (scenes, sessions, screens and templates), `map/` (the car map host) and `lib/` (pure builders from store state to `CPManeuver` / `Step` and friends, with tests). Builders take store state and return template models; nothing in `car/lib` touches a store.

### The car map

A second map instance, separate from the phone's, created when the car connects and released when it disconnects.

| | iOS | Android |
|---|---|---|
| Host | An `MLNMapView` in the `CPWindow`'s root view controller | An `MLNMapView` (`MapView`) in a `Presentation` on a `VirtualDisplay` built from `SurfaceContainer` (`width`, `height`, `dpi`) in `SurfaceCallback.onSurfaceAvailable`; released in `onSurfaceDestroyed` |
| Lifecycle | `templateApplicationScene(_:didConnect:)` / `didDisconnect` | `Session` lifecycle (`onStart` / `onStop` / `onDestroy`) forwarded to the `MapView` |
| Where content may go | The window's safe area and `CPMapTemplate`'s map-button guide (`CPWindow.mapButtonSafeAreaLayoutGuide`) | `onStableAreaChanged` for the camera's padding; `onVisibleAreaChanged` only to keep the puck clear when the action strip hides |
| Night | `CPTemplateApplicationScene.contentStyle` (`.dark`/`.light`), with `contentStyleDidChange` | `CarContext.isDarkMode`, re-read in `Session.onCarConfigurationChanged` |

- **Style:** the phone's map as the user left it: their basemap (standard, or satellite and hybrid over their imagery stack) in the car's light or dark (09), with their labels, layer groups and 3D (terrain, buildings, objects, decks, shading), through the phone's own `MapLook`. The phone's extras are left off: no canvases, friends, trackers, timeline, transit vehicles, offline-area outlines or tools. Saved places stay. While guiding, the basemap is quieted exactly as the phone's guidance quiets it (14e): POI and transit labels, saved places and fixture signs are hidden.
- **Tiles and offline:** the same ambient cache and offline packs as the phone (21b), so saved areas draw in the car with no network, and 21f's preload along the route serves both maps.
- **Camera:** idle, free roam as Google Maps and Apple Maps idle: the camera follows the car heading-up, flat, at the phone's Locate zoom, the car's arrow in the lower third; the view button steps through the phone's camera modes (3D tilts to 45°, north-up centres it). On Android a `RoamTracker` glides the arrow and camera between the 1 Hz fixes, which arrive gated, filtered and road-snapped (see *Car location*). Guidance runs the phone's loop (14e) through the shared guidance camera (Android `GuidanceFollowCamera`, iOS `GuidanceCamera`): `CameraFraming` with the user's camera and bearing settings, framing speed, facing pull, zoom hold and the phone's springs, closing in on each turn and opening out after, in the car's stable area, the puck at the framing's focal point. Zoom buttons and pinches keep following and offset the framed zoom (±4 levels on Android, the turn zoom-in still applies); only a pan leaves follow. Recenter resumes it, and it resumes by itself after the last pan as on the phone (8 s Android, 10 s iOS).
- **Puck and lines:** the phone's own. Idle, the phone's location dot in the theme's accent. Guiding, the vehicle the user picked (3D model, or the navigation disc in its colour) lifted onto bridge decks, the guided route with its travelled part greyed and laid over the decks, from the same code as the phone's guidance. Route previews draw the phone's trip line in its driving colours, in the route slot under labels, with alternatives faded grey under it.
- **Map buttons:** iOS `CPMapButton`s, four at most: the view button (`guidance.camera.modes.*`, the phone's camera-mode symbol), which reads Recenter (`guidance.camera.resume`) while the map is free, then pan (`guidance.car.pan`), zoom in, zoom out (`map.controls.zoomIn`, `.zoomOut`). Android a map `ActionStrip` through `MapController` with `Action.PAN`, zoom in, zoom out, and Recenter when not following; while following, Overview during guidance or, idle, the view button that steps through the phone's camera modes (3D, heading-up, north-up) as its camera button does.
- **Panning:** iOS touch screens drag the map directly: `didUpdatePanGestureWithTranslation` moves the camera's centre by each change of the running translation (`CarDrag`), measured from where the camera puts its centre (the guidance frame's top inset moves it off the view's middle). Some head units never call `mapTemplateDidBeginPanGesture` or `didEndPanGesture`, so an update with no begin still moves the map, and with neither, a pause of more than 0.25 s after which the translation has restarted near zero starts a new drag. `didEndPanGestureWithVelocity` coasts the map (`CarFling`): scroll-view deceleration (0.135 of the speed kept per second), capped at 5000 pt/s, stopping below 30 pt/s. Pinches (`didUpdateZoomGestureWithCenter`) zoom by the change in log2 of CarPlay's running scale (`CarPinch`). The pan button opens `showPanningInterface(animated:)` for knob and touchpad cars: a press moves a third of the view, a held arrow glides at 0.6 of the view per second; CarPlay adds no exit, so the nav bar shows Done (`general.done`) alone, which calls `dismissPanningInterface(animated:)`, and the map buttons drop to zoom in and out (the arrows leave room for two). `mapTemplateDidShowPanningInterface` / `DidDismissPanningInterface` refresh both. Android `SurfaceCallback.onScroll`, `onFling` and `onScale` (and `onClick` to recentre on a double tap where the host sends it).

### Car location

Free roam and guidance read the same filtered position on both platforms, from shared code: `FixGate` and `RoadMatcher` (`:core` `lib/location`, ParchmentKit `lib/location`), with the same constants and the same trace tests (`FixGateTest`/`RoadMatcherTest`, `CarLocationFidelityTests`).

- **Source.** Android asks the platform fused provider alone at `QUALITY_HIGH_ACCURACY`, 1 s, falling back to GPS. The network provider is never used, because its cell and Wi-Fi fixes land hundreds of metres off. Fixes are timed by `elapsedRealtimeNanos`. On iOS, `FilteredLocationManager` is the `MLNMapView.locationManager` of the CarPlay map and the phone's map, wrapping a best-accuracy `CLLocationManager`.
- **Gate.** Each fix must be physically possible before it moves the puck. It is refused when it is:
  - **stale**: not newer than the last fix;
  - **coarse**: accuracy worse than 65 m, unless it beats the last accepted fix (a rough first position gives way to better ones); or worse than 25 m after a gap of more than 8 s above 6 m/s, until three such fixes agree;
  - **implausible**: implies more than 70 m/s from the last accepted fix, after both accuracies; or lands outside 4σ + 8 m of the filter's prediction; or, above 6 m/s, turns faster than 7 m/s² of sideways grip allows (+40°).
- **Re-anchoring.** Three refused fixes that agree with each other re-seed the filter where they are, so a real jump still lands. After 90 s without an accepted fix, the next fix re-seeds it, unless it is coarse and the held position lies inside its circle.
- **Filter.** A constant-velocity Kalman filter in local metres (2.5 m/s² process noise) folds in each fix's position, with its accuracy as σ, and its speed and course as velocity. The car's speedometer, when there is one, sets the length of the velocity.
- **Dead reckoning.** Refused or missing fixes are carried on at the last speed and course for up to 90 s, then the puck holds. Below 12 m/s with no speedometer it is 10 s, since a slow car losing its fixes is likelier in a garage than a tunnel; the phone's map stops at 20 s, as the phone may be on a train. In free roam each estimate that snaps to a street moves the filter onto it (`FixGate.follow`), so the car follows a tunnel's bends. The filter starts afresh when the map comes back after updates stopped. Android's car map republishes the estimate each second once a fix is 1.5 s overdue. iOS does the same from `FilteredLocationManager`.
- **Road snap.** `RoadMatcher` scores every segment of the drivable `transportation` lines in the basemap's loaded `openmaptiles` tiles within about 250 m of the car, re-read every 120 m or 5 s. Parking aisles, driveways and drive-throughs are left out. A segment's score adds up:
  - −½(offset/σ)², with σ the larger of the filter's and the fix's accuracy, clamped to 5–20 m;
  - −½(course error/25°)², ruling out segments more than 60° off and one-ways driven against;
  - −½(jump from the predicted point/20 m)²;
  - +ln 4 for a road that passes within 4 m of the last snapped point.
  
  A candidate must lie within 1.5σ (12–30 m), or 30 m when it continues the last road. Below the snap speed the puck stays on its road only within 10 m, or the fixes' uncertainty up to 30 m. It never snaps fresh while stopped, so a car park or a fix far from every road shows the real position. The snap speed is 3 m/s on the car maps and 9 m/s on the phone's map, faster than a cyclist.
- **Guidance.** The same gate sits in front of `GuidanceEngine.pushFix` on both platforms while driving; walks, bike rides and transit skip it, because a subway ride's estimate uses station Wi-Fi fixes as rough as 1 km (14g). After the gate, the engine's route matching and off-route logic then run as before. Tunnels: while the estimate is on an edge with `roadEnvironment == "tunnel"`, `coastSpeed` holds the entry speed for up to 240 s, capped by the road's plausible speed and ignoring stillness, then decays as elsewhere. A fresh car speed (≤ 3 s old) overrides every coast speed. The maneuver limit still stops an estimate just past the next turn.
- **Car sensors (Android).** `CarSensorFeed` reads `CarHardwareManager` for the session's lifetime:
  - `CarInfo` speed (`CAR_SPEED`, declared) goes to the gate and to the guidance engine;
  - `CarSensors` compass sets the heading only while too slow for a course;
  - car hardware location goes through the same gate as the phone's fixes.
  
  A reading that is missing, unimplemented or refused is skipped. CarPlay has no car sensors.

### Frame rate and heat

A phone driving a car screen is usually on a dash mount, charging and in the sun, and may draw two maps. The car map's cap comes from `lib/map/FrameCap` with a new input, `surface: car`:

| Car map | Nominal | Warm | Hot or Low Power / Battery Saver |
|---|---|---|---|
| Pan, zoom, fling | 60 | 60 | 30 |
| Following during guidance | 60 | 30 | 30 |
| Still (no camera motion) | Draws on change only | Draws on change only | Draws on change only |
| Render tier (`RenderTier` / `mapRenderQuality`) | The phone's: High, Balanced on a low-end phone | Balanced | Battery |

- **Never the display's own rate** in the car: head units run 60 Hz or less, and CarPlay encodes the frame as video.
- **The phone's map while the car is connected:** guidance or browsing on the car caps the phone's map at 30 fps when no finger is on it, one render tier lower than it would be. With the phone locked it doesn't draw at all (14e).
- **3D terrain** is off in the car unless the user has it on; heavy 3D caps at 30 when warm.
- **Thermal tiers** come from the existing `ThermalTier` on each platform; the car map and the phone map read the same tier.
- `FrameCapTests` / `FrameCapTest` gain the car rows above.

**Engine check (iOS):** the fork's `MLNMapView` pauses on application-level notifications. With CarPlay connected the application stays active while the phone's own scene is in the background, so the phone map would keep drawing into a locked screen. Pause each map view on its own window scene's `didEnterBackground` / `willEnterForeground` instead. If that needs an engine change, it goes in the fork with a `FORK.md` note (CLAUDE.md).

### Root and browsing

**Root:** the map with two bar buttons.

| | iOS | Android |
|---|---|---|
| Root | `CPMapTemplate`; trailing `CPBarButton`s Search (`general.search`) and Places (`guidance.car.places`) | `NavigationTemplate` with no trip: the map, and one titled action Search (`general.search`) that the host fades while idle |
| Places | Pushes a `CPListTemplate` | Search pushes `CarSuggestionsScreen`: `MapWithContentTemplate` + `ListTemplate`, header Back (collapses to the map), title `general.search`, search icon opening `SearchTemplate` |

**Places list**, in this order, each section left out when empty. On Android, **Nearby** (`guidance.car.nearby`) follows Frequents, or the line standing in for them: the driving categories from `GET /search/along-route/categories` (`shortName` as the row title, Maki icon, Lucide ones mapped to the nearest Maki), each pushing its places from `POST /search/category` within 8 km, nearest first, with drive times. A `SectionedItemTemplate` with a `GridSection` (Car API 8) was tried; the Automotive emulator's host draws it blank inside `MapWithContentTemplate`, so it stays a `ListTemplate`.

1. **Frequents** (`layers.savedPlaces.frequents`): Home, Work, School, then custom frequents (13c), each with its item icon and the drive time from here when known (`guidance.car.driveTime`, "{duration}", fetched lazily, at most one route request per row per 5 min).
2. **Recents** (`general.recents`): places only, newest first (13d). Searches aren't listed.
3. **Saved places** (`layers.savedPlaces.group`): one row per collection, pushing that collection's places.

Rows show the name, the address or the category on the second line, and the straight-line distance. Tapping a place goes to *Route preview*. Lists are capped by the car: iOS `CPListTemplate.maximumItemCount` and `maximumSectionCount`, Android `ConstraintManager.getContentLimit(CONTENT_LIMIT_TYPE_LIST)`; read them, never hard-code them.

**States:**

- **Signed out:** no Frequents or Saved places; one row `guidance.car.browse.signedOut`. Recents and search still work.
- **Library locked** (identity key not loaded, 13): Frequents and Saved places replaced by one row `guidance.car.browse.libraryLocked`.
- **Nothing yet:** `guidance.car.browse.empty`.
- **Depth:** a collection's places are the deepest list (root, Places, collection, places), inside CarPlay's template depth limit and Android's five-step task limit. Choosing a place pops back to the root for the preview on both.

### Search

- **iOS:** `CPSearchTemplate`. `updatedSearchText` runs `SearchService` (12) with the car's map centre as the bias, debounced 300 ms, returning at most `CPListTemplate.maximumItemCount` `CPListItem`s; `searchTemplateSearchButtonPressed` takes the first result. The system keyboard is CarPlay's and the car locks it while moving; recent searches (13d) show as the empty-text list so a driver can pick without typing.
- **Android:** `SearchTemplate` with `setShowKeyboardByDefault(false)` while driving, `SearchCallback.onSearchTextChanged` / `onSearchSubmitted`, the same service and bias, and recent searches as the initial item list. The host locks the keyboard while driving.
- **Voice:** Android receives "Navigate to …" from the Assistant and Gemini as a navigation intent (*14h-b · Requests from other apps*); a search intent (`geo:0,0?q=…`) opens Search filled in. Voice in CarPlay's own search is *Decisions for the user* 3.
- **Offline:** search asks the server whenever the platform reports a network, even while connectivity reads `reconnecting`. Only without a network does it search the saved areas' place index (21c), with one row `guidance.car.offlineResults` above the results (`guidance.car.search.offlineEmpty` when nothing matches). When the server fails it says so (`guidance.car.search.failed`) above any saved-area results.
- **Submit:** typing autocompletes; submitting runs the full search and opens the preview for the result the server marks as `match`, otherwise it lists the results with drive times.
- **No results:** `palette.commands.search.noResults`.

### Route preview

From a place: plan **driving** from the current location with alternatives through `DirectionsStore` (the same request the phone makes with `selectedMode: driving`), up to 3 routes. The car's request turns off `useKnownParkingLocations` and `useKnownVehicleLocations` (`carRouting` / `CarTrips.routing`) so the drive goes to the door, and the list keeps only trips whose every segment is driving.

- **iOS:** `CPTrip` (origin, destination `MKMapItem`s) with up to 3 `CPRouteChoice`s; `showTripPreviews([trip], textConfiguration:)` with `startButtonTitle` `guidance.start`, `additionalRoutesButtonTitle` `guidance.alternatives.title`, `overviewButtonTitle` `guidance.preview.overview`. Each choice's `summaryVariants` is `guidance.alternatives.via` ("via {street}", the longest named road from 14f's `alternatives`), `additionalInformationVariants` is `guidance.car.preview.fastest` or `guidance.alternatives.slower`, and `selectionSummaryVariants` the duration · distance. `mapTemplate(_:selectedPreviewFor:using:)` highlights that route on our map; `startedTrip` starts guidance.
- **Android:** `MapWithContentTemplate` with a `ListTemplate`: one `Row` per route (title the duration, text distance and `guidance.alternatives.via`, `guidance.car.preview.fastest` or `guidance.alternatives.slower`), `ItemList.setOnSelectedListener` to highlight it, a primary `Action` `guidance.start` on the header, back to Places.
- **The map** draws every route, the selected one on top in the route colour and the others faded, framed in the stable area (`useRoutePreviewCamera`'s fit).
- **Loading:** iOS shows the template's loading state; Android `ListTemplate.setLoading(true)`. Copy `guidance.alternatives.loading`.
- **No route:** `directions.noRoutes`. **Offline:** the server plans driving and 21 plans no driving offline, so the preview says `guidance.car.preview.offline` and offers nothing to start.

### Starting

Start calls the phone's `GuidanceStarter` path: the permission flow, then `GuidanceStore.start(trip:legIndex:)`, which starts `GuidanceBackgroundSession` (iOS) or `GuidanceService` (Android) exactly as a tap on the phone does (*The shared session*). The phone moves to `/navigate` in the background so it opens there.

If location isn't usable, Start doesn't happen and the car shows one line, nothing to tap:

- Not granted: `guidance.car.permission.location`. iOS lets the system ask on the phone; Android calls `CarContext.requestPermissions`, which hands the prompt to the phone.
- Approximate: `guidance.car.permission.precise`.

## 14h-b · Guidance on the car

### Template

- **iOS:** the root `CPMapTemplate` hides trip previews and calls `startNavigationSession(for:)`; the returned `CPNavigationSession` lives as long as the guidance session. Trailing bar buttons during guidance: End (`guidance.exitShort`) and Mute / Unmute (`guidance.background.mute` / `.unmute`). `guidanceBackgroundColor` is the phone banner's fixed green (darker at night, as 14e); `tripEstimateStyle` follows the content style.
- **Android:** a `NavigationScreen` returning a `NavigationTemplate` with `RoutingInfo`, `TravelEstimate` for the destination, an `ActionStrip` with End and Mute / Unmute, and the map `ActionStrip`. `NavigationManager.navigationStarted()` when guidance starts; `updateTrip(Trip)` on every change; `navigationEnded()` only when guidance ends, never for a reroute.

### What the maneuver area shows

From the same `GuidanceStore` state the phone banner reads:

| Phone banner | iOS | Android |
|---|---|---|
| Maneuver arrow | `CPManeuver.symbolImage`: the 14b maneuver glyph rendered at the template's size, light and dark; roundabouts drawn to their exit angle and driving side with the exit number (`Roundabouts.shape`, shared with the phone banner) | `Step.setManeuver(Maneuver)` with the matching `Maneuver.TYPE_*`: roundabouts as `TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW/CW_WITH_ANGLE` with `setRoundaboutExitNumber` and `setRoundaboutExitAngle`, clockwise where traffic keeps left; U-turns toward the road's middle. Its icon is the phone's `ManeuverLook`: a roundabout drawn to its exit angle with the exit number in the ring |
| Instruction | `instructionVariants`, longest first: the banner text, then shorter cuts down to the road alone | `Step.setCue` |
| Road | `roadFollowingManeuverVariants`; `CPNavigationSession.currentRoadNameVariants` for the road you're on | `Step.setRoad`; `Trip.setCurrentRoad` |
| Distance | `CPNavigationSession.updateEstimates(_:for:)` with the distance and time to the maneuver | `RoutingInfo.setCurrentStep(step, Distance)` |
| Then | A second `upcomingManeuvers` entry, when the following maneuver is within the banner's Then distance | `RoutingInfo.setNextStep` |
| Exit number | `highwayExitLabel` | In the cue |
| Lanes (14f) | Within 800 m of a turn with a lane plan, a second maneuver card whose `symbolImage` is the lane strip drawn by `LaneGlyph` (lanes to use in the foreground colour, the rest dimmed) and no text, replacing Then; plus `linkedLaneGuidance` metadata (14h-c) | `Step.addLane(Lane)` with `LaneDirection`s and `isRecommended`, and `Step.setLanesImage` with the same `LaneGlyph` strip. The car's map reads the painted arrows ahead (`lookForLanes`) as the phone's does, so lanes show with the phone locked |
| Junction view | Not drawn: we have no junction imagery. `junctionImage` stays nil; `junctionType`, `junctionExitAngle` and `junctionElementAngles` come from the route geometry for the metadata | `RoutingInfo.setJunctionImage` not used |
| Speed limit, speedometer | The phone's `SpeedSigns` drawn on the map window, top trailing corner of the stable area (bottom leading put it over the low guidance puck in CarPlay's narrow map area), as the phone's speed display setting says; idle, the car's GPS speed alone | The phone's `SpeedPanel` drawn on the map surface (a `ComposeView` over the map), bottom-left of the visible area where Google Maps puts it, following Settings → Navigation → Speed display; idle it shows the speedometer from the car's own fixes |
| Hazard chips | Not shown; hazards are spoken as on the phone | Same |

**Statuses** replace the maneuver, as the phone banner's headline does:

| Status | iOS | Android |
|---|---|---|
| Waiting for location | `CPNavigationSession.pauseTrip(for: .locating, description: guidance.waitingForLocation)` | `NavigationTemplate.setNavigationInfo(MessageInfo(guidance.waitingForLocation))` |
| Rerouting | `pauseTrip(for: .rerouting, description: guidance.banner.rerouting)`, then new maneuvers | `Trip.setLoading(true)` and `RoutingInfo.setLoading(true)` |
| Off route, can't reroute | `pauseTrip(for: .proceedToRoute, description: guidance.banner.offRouteHint)` | `MessageInfo(guidance.banner.offRoute)` with `.offRouteHint` |
| Away from the route | `pauseTrip(for: .proceedToRoute, description: guidance.banner.awayHint)` | `MessageInfo(guidance.banner.away)` with `.awayHint` |
| Signal lost | Maneuvers keep updating from dead reckoning; `currentRoadNameVariants` reads `guidance.signalLost` | `Trip.setCurrentRoad(guidance.signalLost)` |
| Location off | `pauseTrip(for: .locating, description: guidance.background.locationOff)` | `MessageInfo(guidance.background.locationOff)` with `.locationOffHint` |
| Turn around | The maneuver card reads `guidance.banner.turnAround` with the U-turn glyph | `Maneuver.TYPE_U_TURN_*`, cue `guidance.banner.turnAround` |
| Arrived | `pauseTrip(for: .arrived, description: guidance.banner.arrived)`; then *Arrival* | `MessageInfo(guidance.banner.arrived)`; then *Arrival* |

### Trip estimates

- Arrival time, time left and distance left for the destination: iOS `mapTemplate.update(_:for:with:)` with a `CPTimeRemainingColor` (green on time, orange 5 min or more over the plan, red 15 min, as the phone's summary colours), Android `TravelEstimate` with `setRemainingTimeColor` the same way.
- Multi-leg trips (14d stops) show the next stop's estimate, as the phone's summary does; Android also adds each stop as a `Destination` in the `Trip`.
- Updated on the engine's 1 s background tick, and only when the rounded minute or the distance step changes, so the template isn't rebuilt every second (Android template refreshes of the same type don't count against the step quota).

### Rerouting and offers

- **Rerouting** is the store's (14e). The car shows the rerouting status, then replaces the maneuvers. iOS calls `CPNavigationSession.resumeTrip(updatedRouteInformation:)` with a `CPRouteInformation` (maneuvers, lane guidance, current maneuvers, estimates) so the cluster gets the new route; Android sends a fresh `Trip`.
- **Faster route** (14f): iOS a `CPNavigationAlert` (title `guidance.alternatives.faster`, subtitle `guidance.alternatives.via`, primary `guidance.alternatives.switch`, dismiss after 10 s), Android an `Alert` through `AppManager.showAlert` with the same text, one action `guidance.alternatives.switch` and a 10 000 ms duration. Taking it on either screen takes it on both; the phone's offer and the car's are dismissed together.
- **Parking offer, along-route search, dock watch** (14f): phone only. They need lists and choices that aren't safe at speed.

### Arrival and leg ends

- **Final arrival:** the arrived status for 8 s (the store's auto-end), then guidance ends and the car returns to the root map. iOS `finishTrip()`, Android `navigationEnded()`.
- **Stop with a next leg:** the car shows `guidance.arrival.at` with the stop's name and one action, `guidance.arrival.continue` (iOS a `CPNavigationAlert`, Android an `Alert`), which calls `continueToNextLeg`. Ignoring it keeps the store's 15 min rule.

### The shared session

| Event | Phone | Car |
|---|---|---|
| Start on the phone, car connected | Guidance as 14e | Switches to guidance at once |
| Start on the car | Opens on `/navigate` next time it's shown; its Live Activity / notification as 14e | Guidance |
| Car connects mid-guidance | Unchanged | Opens straight into guidance |
| Car disconnects mid-guidance | Keeps guiding in the background, as with the screen off | Gone |
| End on either | Back to the place or trip page (14e's End) | Back to the root map |
| Mute on either | Mutes this mode's sound (14e) | Same state, same button label |
| Another app starts navigating (Android `NavigationManagerCallback.onStopNavigation`) | Guidance ends; the phone shows `guidance.car.stoppedForOther` once on its next open | Root map |

- **iOS:** the CarPlay scene being foreground counts as the app in use, so starting from the car meets 14e's foreground rule for `CLServiceSession` and `CLBackgroundActivitySession`. Acceptance check 6 confirms it with the phone locked.
- **Android:** a car session in front of the user lets the app start the `location` foreground service; `GuidanceService` starts from the car's Start as it does from the phone. Acceptance check 6 confirms it with the phone locked. Catch `ForegroundServiceStartNotAllowedException` as 14e does; in the car that shows `guidance.background.unavailable`.
- **Voice** stays the phone's `GuidanceVoiceController` / speech service. The audio session (14e) is already the navigation-prompt kind, so both systems route prompts to the car's speakers and duck the car's media. No car-specific audio code.
- **Live Activity and notification:** iOS keeps the Live Activity; when the CarPlay app isn't in front, CarPlay shows it (iOS 26). Android's `GuidanceNotification` gains a `CarAppExtender` (`setContentTitle` the distance, `setContentText` the road, `setSmallIcon` / `setLargeIcon` the maneuver glyph, `setContentIntent` opening the car app, importance `IMPORTANCE_HIGH` with `setOnlyAlertOnce(true)` so it shows as a heads-up once per maneuver when Parchment isn't on the car screen). Android Auto suppresses it while our guidance is on screen. This meets `NF-3`.

### Transit and other modes

- The car never plans, shows or guides transit, walking, cycling or a trip that mixes modes (14g park and ride, a walk to the car). A **car trip** is one whose every segment is driving (`isCarTrip`, `CarTrips.isCarTrip`).
- **The phone's trip** is, in order: the guided leg, the leg in the step preview, or the trip Directions draws (route options or a trip page). When it isn't a car trip, whether the car connects with it already there or it starts while connected, the car offers driving directions to its destination (the last segment's end point, named by its label, else `guidance.car.replan.unnamed`):
  - **Android:** `CarReplanScreen`, a `MessageTemplate` in a `MapWithContentTemplate` over the map: header back plus the destination's name, the car icon, `guidance.car.replan.title` ("Get driving directions to {place}") and one primary action, `guidance.car.replan.accept` ("Drive there"). Back dismisses it.
  - **iOS:** a `CPAlertTemplate` with `guidance.car.replan.title`, `guidance.car.replan.accept` (`.default`) and `guidance.car.replan.dismiss` ("Not now", `.cancel`).
  - **Drive there** runs the car's preview for that place (the phone's planner with `selectedMode: driving`) and starts the fastest route at once through the car's Start. Starting ends the phone's non-car session (`GuidanceStore.start` stops the one running), so only the drive is guided.
  - **Dismissing** leaves the car on its free-roam map. The non-car trip is never drawn or guided there: no route, no maneuvers, no navigation session, no speed limit from it. The dismissal holds for that destination and source (a plan, or guidance), so starting guidance on a dismissed plan asks once more.
  - The offer goes away by itself when the phone's trip ends or becomes a car trip.
- Free roam is shown on the car only by car; walking and cycling roams leave it idle.

### Requests from other apps (Android `NF-6`, `VC-1`)

- Handle `androidx.car.app.action.NAVIGATE` with a `geo:` URI (`geo:lat,lng`, `geo:0,0?q=…`) in `Session.onCreateScreen` and `onNewIntent`: coordinates go straight to *Route preview*, a query to Search filled in. Parsing reuses 23f's `geo:` parser.
- iOS has no equivalent for third-party navigation; Siri requests go through 23e's App Intents and open the app.

### Test drive (Android `NF-7`)

`NavigationManagerCallback.onAutoDriveEnabled` switches the next guidance in this car session to the existing route simulator (`SimulatedLocation` at 15 m/s with the realistic fix model) until the session's `ON_DESTROY`. Today the simulator is reachable only from debug launch arguments; 14h-b makes it reachable from this callback in release builds too, and from nothing else. Check with `adb shell dumpsys activity service app.parchment/.car.ParchmentCarAppService AUTO_DRIVE`.

### Offline (21)

- The map draws saved areas and the ambient cache with no network.
- Guidance on a route already planned keeps going: matching, voice and arrival are on the device.
- **Rerouting while driving offline** uses the trip's corridor ([14i](14i-corridor-reroute.md)): a missed turn inside it gets a local route at once, with maneuvers, and the car's trip goes straight back from loading to the next step. Only outside the corridor, or when the corridor never downloaded, does the car show the off-route status with `guidance.car.offline.reroute` ("Can't reroute without a connection") until the network returns or the driver rejoins the route; the reroute retries as 14e's do, without speaking "Rerouting" each time.
- Preview and Start need the network (see *Route preview*).

## 14h-c · Cluster and Dashboard

### Instrument cluster

- **iOS:** `CPSupportsInstrumentClusterNavigationScene` in the CarPlay scene manifest and a `CPTemplateApplicationInstrumentClusterScene` configuration with `ClusterSceneDelegate`. On connect, a `CPInstrumentClusterController` gives the cluster's `CPWindow`: a third `MLNMapView`, map only, following the puck, north-up or heading-up as the phone's camera setting, zoomed with `instrumentClusterControllerDidZoomIn` / `DidZoomOut`. `compassSetting` and `speedLimitSetting` are the car's; we draw neither. Respect `inactiveDescriptionVariants` (shown when another app owns the cluster).
- **Navigation metadata** (both clusters and head-up displays): iOS `mapTemplateShouldProvideNavigationMetadata` returns true; each `CPManeuver` carries `maneuverType`, `junctionType`, `junctionExitAngle`, `junctionElementAngles`, `trafficSide`, `roadFollowingManeuverVariants`, `highwayExitLabel` and `linkedLaneGuidance` (`CPLaneGuidance` with `CPLane`s: angles and status preferred / not preferred), and `CPNavigationSession.add(_:)` adds maneuvers and lane guidances ahead of time. Android sends the same through `updateTrip` (steps with maneuvers, lanes, cue, road and estimates), which meets `NF-4`.
- **Android cluster session:** the `androidx.car.app.category.FEATURE_CLUSTER` category; `CarClusterSession` returns a `NavigationTemplate` and draws its own `SurfaceCallback` map, map tiles and the route only (`NF-9`). It may arrive with no guidance running, or be the only session; idle, it draws the map on the puck. The main and cluster sessions read the same app-scoped store; they never talk to each other.
- **Cluster frame rate:** 30 fps while following, on-change when still, battery render tier, always.

### CarPlay Dashboard (iOS)

- `CPSupportsDashboardNavigationScene` and a `CPTemplateApplicationDashboardScene` configuration with `DashboardSceneDelegate`. A fourth map view, small, follows the puck, 2D.
- **Not guiding:** `CPDashboardController.shortcutButtons`: up to two `CPDashboardButton`s, Home and Work (or the first two frequents), titled with the name and subtitled with the drive time (`guidance.car.driveTime`); tapping one opens the CarPlay app on that place's route preview.
- **Guiding:** the dashboard card comes from each `CPManeuver`'s `dashboardSymbolImage`, `dashboardInstructionVariants` and `dashboardJunctionImage` (nil); the shortcuts go.
- Android Auto has no dashboard scene: its split screen shows our turn-by-turn notification in the rail (14h-b).

## Data

No new server calls.

| Call | Auth | Used for |
|---|---|---|
| `GET /search` (12) | Optional | Car search |
| `POST /directions/` (14), `selectedMode: driving` | Optional | Preview, drive times on frequents (at most one per row per 5 min) |
| `POST /directions/reroute` (14e) | Optional | Rerouting |
| `POST /speech` (14e) | Signed in | Voice, when the server voice is in use |

## Copy

**Reused:** `general.search`, `general.recents`, `layers.savedPlaces.frequents`, `layers.savedPlaces.group`, `palette.commands.search.noResults`, `directions.noRoutes`, `map.controls.zoomIn`, `.zoomOut`, `guidance.start`, `.exitShort`, `.waitingForLocation`, `.signalLost`, `guidance.camera.resume`, `guidance.preview.overview`, `guidance.alternatives.{title, via, slower, faster, switch, loading}`, `guidance.banner.*`, `guidance.arrival.{at, continue, done}`, `guidance.background.{mute, unmute, locationOff, locationOffHint, unavailable}`, `guidance.units.*`, and the spoken phrases (`guidance.voice.*`).

**New** (`guidance.car.*`, English; Spanish written with them at build time):

| Key | English |
|---|---|
| `guidance.car.places` | Places |
| `guidance.car.pan` | Move map |
| `guidance.car.driveTime` | {duration} drive |
| `guidance.car.browse.empty` | Places you save and open show up here |
| `guidance.car.browse.signedOut` | Sign in on your phone to see your places |
| `guidance.car.browse.libraryLocked` | Unlock your library on your phone to see your places |
| `guidance.car.offlineResults` | Showing places from your saved areas |
| `guidance.car.search.failed` | Can't search right now |
| `guidance.car.search.offlineEmpty` | No matches in your saved areas |
| `guidance.car.nearby` | Nearby |
| `guidance.car.preview.fastest` | Fastest |
| `guidance.car.preview.offline` | Driving directions need a connection |
| `guidance.car.permission.location` | Allow location on your phone to start |
| `guidance.car.permission.precise` | Turn on precise location on your phone to start |
| `guidance.car.replan.title` | Get driving directions to {place} |
| `guidance.car.replan.unnamed` | your destination |
| `guidance.car.replan.accept` | Drive there |
| `guidance.car.replan.dismiss` | Not now |
| `guidance.car.offline.reroute` | Can't reroute without a connection |
| `guidance.car.stoppedForOther` | Directions stopped when another app started navigating |

## Dependencies

1. **Entitlement and Play setup** (*Decisions for the user* 1, 2) before anything runs on a real car. The simulator and the DHU work without them.
2. **`FrameCap` car input** (both platforms, with tests) before the car map lands.
3. **iOS scene manifest:** the app moves from a single implicit SwiftUI scene to a manifest with the CarPlay roles. `ParchmentApp`'s `WindowGroup` stays; check that `scenePhase` handling in 14e (*Returning to the app*) reads the phone scene's phase, not the app's, once a second scene exists.
4. **Engine:** per-scene pause on iOS (*Frame rate and heat*); on Android, confirm the fork's `MapView` draws into a `Presentation` on a `VirtualDisplay` (GL ES; the Vulkan backend if it's on) with no extra work, else a fork change with `FORK.md`.
5. **14f lanes** for the lane cards; until then the car shows none.
6. **Android release builds** keep `SimulatedLocation` for `NF-7`.

## Acceptance checks

Run on the iOS Simulator's CarPlay window and on the Android DHU; the cluster and dashboard checks on the CarPlay Simulator app and the DHU's cluster configuration.

1. **Connect:** the car shows the map on the puck within 2 s of connecting, light by day and dark at night; toggling night mode switches the car map and leaves the phone's theme alone.
2. **Browse:** Frequents, Recents and Saved places list as on the phone, capped by the car's limits. Signed out and locked show their one line.
3. **Search:** typing while parked lists results biased to the car map; while driving the keyboard is locked and recent searches are still pickable. Offline, saved-area results show with their notice.
4. **Preview:** a place shows up to 3 driving routes with via and time difference; selecting one highlights it on the map; Start begins guidance. Offline says driving needs a connection.
5. **Guidance:** on a simulated drive, the maneuver, distance, road, Then and estimates match the phone banner and summary at the same moment, in both units.
6. **Shared session:** start on the car with the phone locked and guidance runs (iOS blue indicator, Android notification); End on the phone ends the car's; End on the car ends the phone's; connecting mid-guidance opens straight into guidance; disconnecting keeps the phone guiding.
7. **Statuses:** a scripted drive (Android `--es simulate-script pause:15-35,deviate:50-70,end:90`, the iOS replay with a deviation) shows waiting, rerouting, off route, the new route and arrival on the car, each with the phone's wording.
8. **Lanes:** at a turn with a lane plan, the lane strip shows within 800 m and goes after the turn.
9. **Faster route:** the offer appears on both screens; Switch on the car takes it on the phone.
10. **Voice:** prompts play through the car audio and duck its media; Mute on the car silences the phone.
11. **Other modes:** a walking, cycling, transit or park-and-ride trip on the phone (guided, previewed or in route options) makes the car offer driving directions to its destination, on connecting and when started while connected. Drive there plans and starts a drive and ends the phone's session; dismissing leaves the free-roam map with nothing of the trip drawn. Route options in the car only ever list drives.
12. **Offline:** with the network off mid-drive, guidance continues; a wrong turn inside the corridor gets a new route within a few seconds with one "Rerouting"; leaving the corridor shows the can't-reroute line without repeated "Rerouting".
13. **Android only:** the turn-by-turn notification shows as a heads-up when another app is on the car screen; `AUTO_DRIVE` drives the next trip; a `geo:` navigation intent opens the preview; `onStopNavigation` ends guidance and silences voice.
14. **Cluster:** with the cluster connected, it shows the map and, during guidance, the next maneuver and lanes from metadata; idle it shows the map only.
15. **Dashboard (iOS):** Home and Work buttons with drive times; tapping one opens its preview; during guidance the dashboard shows the maneuver.
16. **Frame rate:** with the car connected and guiding, the car map holds 60 fps nominal and drops to 30 under a simulated warm state; the phone's map, unlocked and untouched, holds 30; locked, it draws nothing.

### Test setup

- **iOS:** the Simulator's *I/O → External Displays → CarPlay* window for 14h-a and 14h-b. The **CarPlay Simulator** app (Additional Tools for Xcode) with a cabled iPhone for real devices, the instrument cluster and the dashboard; it needs the entitlement in the provisioning profile. Drive with `xcrun simctl location` on the fixture route, as 14e's screenshots did.
- **Android:** the **Desktop Head Unit** (`desktop-head-unit`, SDK Manager → Android Auto Desktop Head Unit Emulator) against the phone or the emulator: enable Android Auto developer settings, *Start head unit server*, `adb forward tcp:5277 tcp:5277`, then run the DHU. `day` / `night` in its console switch night mode; a cluster `.ini` (`-c config/default_cluster.ini`) adds the cluster display. Drive with the debug simulator or `AUTO_DRIVE`.
- Agents build and check this on simulators and emulators only; a real car or head unit is a device check for the user.

## Screenshots

Same file names on both platforms, light and dark unless noted:

`car-browse`, `car-browse-signed-out`, `car-search`, `car-search-driving` (keyboard locked), `car-preview`, `car-preview-offline`, `car-guidance`, `car-guidance-then`, `car-guidance-lanes`, `car-rerouting`, `car-off-route-offline`, `car-faster-route`, `car-arrived`, `car-continue-leg`, `car-replan`, `car-replan-guidance`, `car-permission`, `car-cluster`, `car-dashboard` (iOS only), `car-notification` (Android only).

## Platform differences

- **Templates:** iOS draws preview and guidance on the root `CPMapTemplate` (trip previews, navigation session); Android uses `MapWithContentTemplate` for browse and preview and `NavigationTemplate` for guidance, not the deprecated place-list and route-preview templates.
- **Lanes:** iOS has no lane field on the screen, so lanes are a second maneuver card with the lane strip as its image; Android has `Step` lanes and a lanes image. Both send lane metadata to the cluster.
- **Statuses:** iOS pauses the trip with a reason; Android shows a `MessageInfo` or sets the trip loading.
- **Turn-by-turn outside our screen:** iOS shows the Live Activity in CarPlay; Android posts the navigation notification with a `CarAppExtender` (heads-up and rail).
- **Dashboard:** iOS only. Android Auto's split screen uses the notification.
- **Requests from other apps and test drive:** Android only (`NF-6`, `NF-7`); iOS relies on 23e's App Intents.
- **Another app navigating:** Android's host tells us to stop and we end guidance; iOS has no such signal and both apps may guide.
- **Car map host:** an `MLNMapView` in the CarPlay window on iOS; a `MapView` in a `Presentation` on a `VirtualDisplay` on Android.

## Decisions for the user

1. **CarPlay navigation entitlement.** `com.apple.developer.carplay-maps` must be requested by the Account Holder or an Admin through Apple's CarPlay entitlement form, agreeing to the CarPlay Entitlement Addendum. Until it's granted the app runs only in the Simulator; a device, the CarPlay Simulator app with a phone, TestFlight and the App Store all need it in the provisioning profile. Request it at the start of 14h-a so review overlaps the build.
2. **Google Play for Android Auto.** Opt the app into Android Auto in the Play Console, accept its terms, and pass the car app quality review (`NF-1` to `NF-9`, `MR-1`, `VC-1`, `DD-1`, `ST-1`). Two consequences to approve: the route simulator ships in release builds, reachable only from `onAutoDriveEnabled` (`NF-7`); and releases go through car review, which can delay phone releases if both ship in one bundle.
3. **Voice search in CarPlay.** Default: the CarPlay keyboard while parked and recent searches while driving; Siri reaches Parchment only through 23e's intents. Alternative: a voice button with `CPVoiceControlTemplate` and on-device `SFSpeechRecognizer`, which adds a Speech Recognition permission prompt on the phone.
4. **Android Automotive OS** (cars running Android, Polestar, Volvo, GM): out of 14h. Shipping there means a separate build target, sign-in in the car and its own Play review.
5. **The phone while the car shows guidance.** Default: the phone keeps the full guidance screen, as Apple Maps and Google Maps do, capped at 30 fps. Alternative: a still "Showing on your car" screen that stops the phone's map entirely while the car is connected, cooler but less useful to a passenger.

## As built

14h-a and 14h-b on both platforms, on `feature/native-car`; 14h-c and the gaps below on `feature/native-car-2`.

**Where it lives.** The repo's module rule wins over *The car app*'s `car/` folder: iOS `components/car/` (scene delegate, `CarApp`, `CarMapController`, `CarGuidance`, `CarGlyphs`, `CarPreviewLayers`), `services/car/CarPlanner`, `stores/car/CarStore`, `lib/car/` (`CarManeuvers`, `CarEstimates`, `CarPlaces`, `CarRoutes`); Android `services/car/` (`ParchmentCarAppService`, `CarPlanner`, `CarNotification`), `components/car/` (`CarMainSession`, `CarMapSurface`, the screens, `CarGlyphs`) and `lib/car/` (the same builders plus `CarNavigateRequest`). The car reads `GuidanceStore` and calls its existing start, stop/end, continue and mute; the only edits to shared code are the phone map's frame-cap hook, the notification's extender line and, on iOS, `MLNMapCamera.pitched` made internal.

**Frame cap.** `FrameCap.carFps` / `carFrameCap` and `RenderTier.car` / `carRenderQuality` implement *Frame rate and heat*'s table; the phone's `fps(… carConnected:)` / `mapFrameCap(… carConnected =)` holds 30 without a finger and `lowered()` drops one render tier while `CarStore.isConnected` (iOS) or `AppContainer.carConnected` (Android) is set. Tests: `FrameCapTests`, `FrameCapTest`.

**iOS engine check: no engine change.** `-[MLNMapView setHidden:]` already pauses the display link, so `MapScenePause` hides the phone's map on its own window scene's `didEnterBackground` and shows it on `willEnterForeground`. The car map needs nothing: the fork's `supportsBackgroundRendering` is true for a view on a screen other than the main one.

**iOS.**
- Scene manifest in `project.yml`: `UIApplicationSupportsMultipleScenes: true` plus the CarPlay role with `CarSceneDelegate`. SwiftUI keeps its own window scene, and `scenePhase` in `AppView` is that scene's. Side effect: iPad now allows more than one Parchment window.
- **Entitlement:** `com.apple.developer.carplay-maps` is in `Parchment/CarPlaySimulator.entitlements`, used only for `sdk=iphonesimulator*` (`CODE_SIGN_ENTITLEMENTS[sdk=iphonesimulator*]`), so device builds still sign without it. Once Apple grants it, move the key into `project.yml`'s entitlement properties and delete the file.
- **Map:** the user's basemap in the car's light or dark (`contentStyle`, `contentStyleDidChange`), Mercator, no decks or overlays; guidance declutters symbols as the phone does; the route uses `GuidanceRouteLayers`, the preview `CarPreviewLayers` (selected route on top, others faded); the arrow is the phone's `NavigationMarkerView`; following uses `FollowCamera` (follow-3d) in the map-button safe area. The preview fit leaves 45% of the width for CarPlay's trip card.
- **Places:** `CarPlaces.sections` (signed out, locked, empty lines); drive times fill in per frequent through `CarPlanner.driveTime` (5 min cache). Saved places aren't drawn on the car map yet.
- **Search:** `CPSearchTemplate` with autocomplete biased to the car map's centre (debounced 300 ms), recent searches while empty, saved-area search offline with its line. Transit lines are left out of results.
- **Preview:** `CPTrip` with up to three `CPRouteChoice`s (`CarRoutes.choices`: drives, a final walk allowed, fastest first, "Fastest" / "{duration} slower", via the longest named road). No loading trip is shown: CarPlay rejects a trip with no choices. Failures show a `CPNavigationAlert` that stays until Done.
- **Guidance:** `CarGuidance` mirrors `GuidanceStore` into `CPNavigationSession`: maneuver type, symbol, instruction variants, exit label, lanes (a second card with the `LaneGlyph` strip and `CPLaneGuidance`), statuses through `pauseTrip`, banner-rounded distances in the app's units (passed as both `distanceRemaining` and `distanceRemainingToDisplay`: CarPlay shows the former), time colour against the planned arrival. After a pause the maneuvers are replaced, not resumed with `resumeTrip(updatedRouteInformation:)`: CarPlay throws "Attempted to resume trip without pausing first" because a pause applies asynchronously. Faster-route offers and the leg Continue use `CPNavigationAlert`s; the offer to drive instead is a `CPAlertTemplate`. End calls `GuidanceStore.stop()`.
- **Debug launch options** for screenshots: `-car-destination lat,lng,name` opens the preview on connect, `-car-start YES` starts its first route.

**Android.**
- `androidx.car.app:app` and `app-projected` 1.7.0, `minCarApiLevel` 7, navigation category, `NAVIGATION_TEMPLATES` and `ACCESS_SURFACE`, `automotive_app_desc.xml`; host validator allows all hosts in debuggable builds and the library's allowlist otherwise.
- **Map:** `CarMapSurface` puts a `MapView` (texture mode) in a `Presentation` on a `VirtualDisplay` over the host surface; no engine change was needed to compile, and drawing on the head unit is unverified (no DHU here). The guidance route and the preview routes are GeoJSON line layers; the puck is a circle layer; following uses `frameCamera` (follow-3d, look-ahead) with padding placing the puck at the focal line of the stable area. Pan, fling, scale and click come from `SurfaceCallback`.
- **Screens:** `CarHomeScreen` (`NavigationTemplate` with Search), `CarSuggestionsScreen` (`MapWithContentTemplate` + sectioned `ListTemplate`), `CarCategoryScreen`, `CarCollectionScreen`, `CarSearchScreen` (`SearchTemplate`, keyboard not shown by default), `CarPreviewScreen` (`MapWithContentTemplate`, rows with `setOnSelectedListener`, Start as the primary header action), `CarNavigationScreen` (`NavigationTemplate` from the phone's `bannerContent`, `RoutingInfo` with lanes and lanes image, `MessageInfo` statuses, End, Mute, Continue). `NavigationManager` gets `navigationStarted`, `updateTrip` when the step or shown estimate changes, and `navigationEnded`; `onStopNavigation` ends guidance; `onAutoDriveEnabled` makes the next Start drive at 15 m/s through `SimulatedLocation`, cleared when the session is destroyed.
- **Requests from other apps:** `androidx.car.app.action.NAVIGATE` with `geo:` in `onCreateScreen` and `onNewIntent`, parsed by 23f's `geoTarget` (`carNavigateRequest`).
- **Notification:** `GuidanceNotification` adds `carNotificationExtras`: a `CarAppExtender` with title, text, glyph, the car app as content intent and `IMPORTANCE_HIGH` for the car only (the phone's channel is unchanged).

**14h-c and follow-ups (`feature/native-car-2`).**
- **iOS cluster:** `ClusterSceneDelegate` (`CPTemplateApplicationInstrumentClusterScene` role, `CPSupportsInstrumentClusterNavigationScene`) puts a `CarMapController` with role `.cluster` in the cluster window: route and puck only, flat, north-up when the phone's camera setting is north-up and heading-up otherwise (`CarManeuvers.flatMode`), `FrameCap.carSecondaryFps` (30) at the battery tier, and the car's zoom in/out as a ±3 offset on the follow zoom. It follows `GuidanceStore` itself. `inactiveDescriptionVariants` is left empty, so the cluster keeps the map when not guiding.
- **iOS metadata:** each `CPManeuver` now also carries `junctionExitAngle` (the route's turn 25 m either side of the maneuver, 0° straight, positive right, `CarManeuvers.exitAngle`), `junctionElementAngles` (only the road in, at 180°: the route has no other junction roads) and `trafficSide` from the route's driving side instead of always right.
- **iOS Dashboard:** `DashboardSceneDelegate` (`CPTemplateApplicationDashboardScene` role, `CPSupportsDashboardNavigationScene`) shows a `.dashboard` map (as the cluster's) and `CarDashboard.shortcuts`: the first two frequents (Home, Work, then the rest) with their SF Symbol and "{duration} drive" once `CarPlanner.driveTime` answers, refreshed every 5 min, every 15 s while one is missing (no location yet). A tap stores the place in `CarStore.pendingPreview` and opens `parchment:///car` from the dashboard scene, which brings the CarPlay app forward; `CarApp` takes the pending place into its preview, and `PlatformLinks` ignores that link on the phone. During guidance CarPlay hides the shortcuts and shows each maneuver's `dashboardSymbolImage` / `dashboardInstructionVariants`. In the Simulator's compact CarPlay layout the Dashboard shows the button titles only, not the drive-time subtitles.
- **Unnamed roads (iOS):** a step whose road has no name or number (the banner's generic `guidance.roads.*`) reads as the action alone ("Keep right"), as the step list does, not "Keep right onto Unnamed road". Android already used `bannerRoad`, which does the same.
- **App icon:** the CarPlay home screen shows the 23h Icon Composer icon; the earlier placeholder came from a car build made before 23h merged. Nothing car-specific is needed: `AppIcon.icon` compiles to the universal layered icon CarPlay renders.
- **Saved places on the car map:** iOS `SavedPlacesLayers` on the main car map with `SavedPlacesStore().places`; Android `drawSavedPlaces`, split out of the phone's `SavedPlacesEffect` with `savedPlacesVisibility` and `savedPlaces`, redrawn when the library or the layer switches change. Not on the cluster or Dashboard.
- **Android cluster:** `ParchmentCarAppService` returns `CarClusterSession` for `DISPLAY_TYPE_CLUSTER` (`FEATURE_CLUSTER` category in the manifest). It draws a `CarMapSurface(cluster = true)`: route and puck, flat in the phone's orientation (`clusterCameraMode`), `CLUSTER_FPS` (30) at the battery tier, following `GuidanceStore` itself. Its `NavigationTemplate` has one action, the app mark, because the template requires an action strip.
- **Android trip metadata:** `updateTrip` now sends the next step with its lanes when the lane strip is up, and its own estimate (`carStepSeconds`: at the current speed, else the trip's pace) instead of the destination's.
- **Faster-route offers on Android Auto:** `GuidanceStore.routeOffer` / `publishOffer` carry the phone's offer as a `RouteOfferEvent` with its accept and dismiss; `AlternativeRoutes.show` publishes it, and leaving the guidance screen or ending guidance withdraws it. `CarNavigationScreen` shows it as an `Alert` (headline from the shared `offerHeadline`, via line, Switch, 10 s); Switch takes it on the phone, a driver's dismissal dismisses it there, and the phone taking or dismissing it dismisses the car's. The offer is still found by the phone's guidance screen, so a session started from the car gets offers once the phone shows `/navigate`.
- **Phone after a car Start (Android):** Start bumps `guidanceOpenRequests`, so the phone opens on `/navigate` the next time it's shown, as the notification's way back in does.
- **Another app navigating (Android):** `onStopNavigation` during guidance sets `carStoppedForOther`; `GuidanceSession` shows `guidance.car.stoppedForOther` in the app's snackbar once, when the phone is next in front.
- **Car map after guidance (iOS):** back to flat on End; it used to keep the follow camera's tilt.

**Drive fixes (`t3/car-drive-fixes-carplay`, iOS).** From a real drive:
- Zoom buttons and pinch keep following (`CarCamera` zoom steps on the follow camera); only a pan frees the map.
- The guidance camera is the phone's `GuidanceCamera` (modes, budget, 10 s resume, facing), not a copy of its loop.
- Roundabouts: `Roundabouts.shape` reads the exit angle off the route (bearing in against the bearing once the line runs straight past the circle), and `ManeuverIcon.glyph(_:roundabout:drivingSide:)` draws the circle driven with the traffic, the exit arm and the number; the phone banner, step list, return bar and preview use it through `ManeuverIconView(step:on:)`. `junctionExitAngle` takes the same angle. U-turns mirror on left-hand roads.
- Lanes: the router's `lanePlan` comes only where OSM tags `turn:lanes` (one maneuver in twelve on a Charlotte test drive), so the phone also reads painted arrows off its map. That only ran while the phone showed guidance; the car map now calls `GuidanceStore.lookForLanes` with its own tiles (`MLNMapView.roadGlyphs(near:)`). The turn's `CPManeuver` links the `CPLaneGuidance` too.
- Speed limit and speedometer on the map window (`CarSpeedPanel`), following the phone's speed display setting.
- Off route (ParchmentKit `OffRouteDetector`): a diverging state lets the puck show the fix and its course after two fixes off the line on a disagreeing course, before any reroute (also inside the departure grace); leaving now also counts metres driven off on a wrong course (30 m) and metres held on a parallel road (150 m at 25 m or 2.5× accuracy); strikes decay instead of resetting; rejoining needs the course to agree. The web's `off-route.ts` hasn't had the same change.
- Idle is free roam: heading-up follow, north-up through the view button.
- CarPlay Dashboard: an empty `shortcutButtons` list (signed out, no frequents) made `CarPlayTemplateUIHost` abort in `-[CPSDashboardGuidanceViewController setShortCutButtons:]`; the list is only set when it has a shortcut.
- Checked in the CarPlay window of Xcode 26.2's Simulator on an iOS 26.2 iPhone (Xcode 27.1's DeviceHub has no CarPlay display, and 26.2's Simulator draws the iOS 27.0 CarPlay screen black), signed out against production for tiles and planning: guidance on the Carmel, Indiana roundabouts with the drawn exit and number, the speed limit and speed, the free-roam heading cone. Zoom during guidance, the lane strip and the detour weren't driven by hand; tests cover them.

**Not built yet.**
- Android: the 8 s auto-resume of panning while guiding; drive times on the Frequents screen refresh by re-request only; the offline line on search is the same one row.
- iOS: `guidance.car.stoppedForOther` has no iOS trigger (CarPlay sends no such signal).

**Checked.**
- iOS, in the Simulator's CarPlay window (opened from the command line through System Events: I/O → External Displays → CarPlay), against the production API for tiles, search and planning, with the in-app `-simulate 3` replay: connect and map, Places signed out, live search, preview with framing, Start into guidance with maneuver, distance, estimates, End and Mute. Only the dark appearance was shot: switching CarPlay's appearance means driving CarPlay's own Settings, which scripted clicks didn't reach reliably.
- Android: compiled and unit-tested only. On `feature/native-car-2` the Desktop Head Unit installed (`extras;google;auto` through a temporary cmdline-tools), but no emulator image carries a working Android Auto: the Play Store image has only `AndroidAutoStubPrebuilt` (1.2.542030-stub), and the real app needs a Google sign-in in Play, so the DHU has no head unit server to connect to. The DHU checks (including the cluster `.ini`) are a device check on a phone with Android Auto.
- iOS 14h-c, in the Simulator's CarPlay window against the production API: the app icon on the CarPlay home screen, the Dashboard map on the puck with Home and Work, a Home tap opening the car app on its preview, Start into guidance, the Dashboard's maneuver card and ETA during guidance, End back to a flat root map. The instrument cluster needs the CarPlay Simulator app with a cabled iPhone and the entitlement, so it isn't run. Only dark: CarPlay's Appearance offers Automatic or Always Dark, and it was night at the simulator's clock.
- Tests on `feature/native-car-2`: `CarTests.swift` adds unnamed-road wording, `namesRoad`, exit angles and wrapping, flat cluster modes, traffic side and `CarDashboardTests`; Android `CarClusterTest` (cluster camera, `carStepSeconds`), `AlternativesTest` (`offerHeadline`) and `GuidanceStoreTest` (an offer is answerable through the store and withdrawn when guidance ends).
- Tests: `CarTests.swift` (maneuver types, exit labels, instruction variants, lanes, estimates and colours, frequents order, recents, library states, routes), `CarTest.kt` (the same on Android plus navigate intents), and the frame-cap rows on both.

## References

- [CarPlay Developer Guide (PDF)](https://developer.apple.com/download/files/CarPlay-Developer-Guide.pdf): templates per category, navigation app requirements, dashboard and instrument cluster, maneuver metadata (iOS 17.4)
- [CarPlay framework](https://developer.apple.com/documentation/carplay), [`CPMapTemplate`](https://developer.apple.com/documentation/carplay/cpmaptemplate), [`CPNavigationSession`](https://developer.apple.com/documentation/carplay/cpnavigationsession), [`CPManeuver`](https://developer.apple.com/documentation/carplay/cpmaneuver), [`CPLaneGuidance`](https://developer.apple.com/documentation/carplay/cplaneguidance), [`CPSearchTemplate`](https://developer.apple.com/documentation/carplay/cpsearchtemplate), [`CPListTemplate`](https://developer.apple.com/documentation/carplay/cplisttemplate), [`CPTemplateApplicationDashboardScene`](https://developer.apple.com/documentation/carplay/cptemplateapplicationdashboardscene), [`CPTemplateApplicationInstrumentClusterScene`](https://developer.apple.com/documentation/carplay/cptemplateapplicationinstrumentclusterscene)
- [Requesting CarPlay entitlements](https://developer.apple.com/documentation/carplay/requesting-carplay-entitlements), [HIG: CarPlay](https://developer.apple.com/design/human-interface-guidelines/carplay)
- [Android for Cars App Library](https://developer.android.com/training/cars/apps), [Build a navigation app](https://developer.android.com/training/cars/apps/navigation), [Draw maps](https://developer.android.com/training/cars/apps/library/draw-maps), [Car App release notes](https://developer.android.com/jetpack/androidx/releases/car-app)
- [`NavigationTemplate`](https://developer.android.com/reference/androidx/car/app/navigation/model/NavigationTemplate), [`MapWithContentTemplate`](https://developer.android.com/reference/androidx/car/app/navigation/model/MapWithContentTemplate), [`PlaceListNavigationTemplate`](https://developer.android.com/reference/androidx/car/app/navigation/model/PlaceListNavigationTemplate) and [`RoutePreviewNavigationTemplate`](https://developer.android.com/reference/androidx/car/app/navigation/model/RoutePreviewNavigationTemplate) (deprecated), [`NavigationManager`](https://developer.android.com/reference/androidx/car/app/navigation/NavigationManager), [`Trip`](https://developer.android.com/reference/androidx/car/app/navigation/model/Trip)
- [Car app quality guidelines](https://developer.android.com/docs/quality-guidelines/car-app-quality?category=navigation), [Design for driving: navigation apps](https://developer.android.com/design/ui/cars/guides/app-types/navigation-apps)
- [Test with the Desktop Head Unit](https://developer.android.com/training/cars/testing/dhu)
