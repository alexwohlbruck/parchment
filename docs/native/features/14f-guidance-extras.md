# 14f · Guidance extras

Everything that makes 14e's guidance more than a turn list: which lane to be in, the speed limit, what's ahead on the road, a faster route when one appears, finding coffee or parking along the way, watching your bike-share dock, guidance with no destination, and the marker that shows you on the map. Sixth of seven Directions phases ([14](14-directions.md)); needs [14e](14e-guidance.md). Each part below can ship on its own, in the listed order.

It clones:

- `components/guidance/`: `LaneStrip.vue`, `SpeedPanel.vue`, `HazardChip.vue`, `GuidanceNotices.vue`, `AlternativeOffer.vue`, `ParkingOffer.vue`, `DockWatchCard.vue`, `SegmentHandoff.vue` (dock and unlock), `FreeRoamSummary.vue`, `VehiclePicker.vue`, `VehicleThumbnail.vue`, `MarkerSetting.vue`, `parking-display.ts`, `panels/{AheadSearch, RoutesPanel, DestinationSearch, ParkingPanel, DockPanel, PickList, PickNumber, AutoPickButton}.vue`
- `composables/guidance/`: `useLaneGuidance`, `useAlternativeRoutes`, `useAheadSearch`, `useResultMarkers`, `useParkingOffer`, `useParkingSearch`, `useDockWatch`, `useStartFreeRoam`, `useGuidanceVehicle`, `usePremiumNavigation`
- `services/guidance/`: `lane-guidance.service.ts`, `alternative-route-layer.ts`, `dock-watch.service.ts`, `vehicle-layer.ts`, `reroute.service.ts` (`alternatives`)
- `lib/guidance/`: `lanes`, `lane-glyph`, `speed-display`, `hazards`, `hazard-callouts`, `hazard-icon`, `hazard-signs`, `alternatives`, `along-route-filter`, `along-route-categories`, `parking`, `dock-watch`, `free-roam`, `vehicle-indicator`, `vehicle-models`, `vertical`, `instructions/` (rich text), `transit-announcement` (border prompts only)
- the free-roam entry in `views/directions/Directions.vue` and `views/my-location/MyLocation.vue`

## Parts

### 1. Lanes (`LaneStrip.vue`, `lib/guidance/lanes.ts`, `lane-glyph.ts`)

- **Driving only.** Within 800 m of a turn, read the painted lane arrows near it from the detail tiles (`querySourceFeatures` on the detail source's road-glyph layer, `ROAD_GLYPH_TILES`), retrying every 2 s until a plan forms (`lanePlan`). Cached per maneuver.
- **Shown** in the banner under the maneuver, within max(500 m, speed × 30 s) of it.
- **Drawn** with `laneStrokes` (`lane-glyph.ts`): one glyph per lane, the lanes to use in the foreground colour, the rest dimmed.
- Port `lanes.ts` and `lane-glyph.ts` with their tests.

### 2. Speed (`SpeedPanel.vue`, `lib/guidance/speed-display.ts`)

- Bottom-left of the map. **Limit sign:** a white rectangle with `guidance.speed.limitSign` ("LIMIT") over the number for mph; a red-ringed circle for km/h. From the matched edge's posted limit (`postedLimit`).
- **Speedometer:** the filtered puck speed; amber over the limit, coral when more than 10 % over.
- **By mode:** driving both, cycling the speedometer only, walking and transit nothing.
- **Setting** `speedDisplay` (`both | limit | speedometer | none`, default `both`, `guidance.settings.speedDisplay` with `guidance.speed.displays.*`), in Settings and the menu (`guidance.speed.displaysShort.*`).

### 3. Hazards (`HazardChip.vue`, `lib/guidance/hazards.ts`, `hazard-callouts.ts`)

- **Chip** over the map for the next hazard on the route (`upcomingHazard`), with its icon (`hazard-icon.ts`) and `guidance.hazards.<kind>` and the distance.
- **Spoken** as hazard prompts; a high-severity hazard is urgent. In Alerts-only mode hazards are still spoken.
- Port `hazards.ts` and `hazard-callouts.ts` with their tests.

### 4. Rich guidance (premium)

With `premium:navigation` (`richGuidance`): the banner's landmark **cue** line, rich step text in the steps panel, and richer spoken text (`lib/guidance/instructions/rich-announcement.ts`, `guidance.rich.*`, 202 keys), plus **border** announcements when crossing into another region. Read once at the start of each route (see *Open questions* 1).

### 5. Faster routes (`useAlternativeRoutes.ts`, `lib/guidance/alternatives.ts`)

- **Check** every 120 s while at least 600 s of the segment remain and the next maneuver is at least 70 s away: `POST /directions/alternatives` (same body as reroute) → up to 3 `{ metrics: { duration, distance, turns, protectedShare, majorRoadShare, crossings, via } }`.
- **Offer** one that saves at least 120 s and 10 %, or wins on protected lanes, quieter streets or crossings (cycling): `AlternativeOffer` with `guidance.alternatives.faster` / `.protected` / `.quieter` and `.via`, a **Switch** button and a 10 s countdown ring. The faded line is drawn while it's offered.
- **Dismissed or timed out:** no offers for 10 min.
- **Routes panel** (menu → `guidance.menu.routes`, only when the mode can reroute): the current route and the candidates with time delta (`guidance.alternatives.sameTime` within ±30 s), via-street and protected share; tapping one takes it, pressing previews its line.
- **Faded line** (`alternative-route-layer.ts`): source and layer `guidance-alternative`, `#6b7280`, opacity 0.55, width `["interpolate", ["exponential", 1.5], ["zoom"], 12, 4, 18, 14]`, round, before `guidance-route-case`.

### 6. Search along the route (`AheadSearch.vue`, `useAheadSearch.ts`)

- Menu → `guidance.menu.searchAlongRoute`. A query field and category chips (`along-route-categories.ts`: fuel, charging, coffee, food, restrooms, parking, water, bike repair, filtered by mode).
- `POST /search/along-route` with the route ahead; each result reads "N ahead · detour" (`guidance.ahead.*`) and gets a numbered marker on the map (`useResultMarkers`).
- **Tap:** adds the place as a stop (`guidance.addStop`, which reroutes through it), or in free roam heads there (`headTo`).

### 7. Parking (`useParkingOffer.ts`, `lib/guidance/parking.ts`)

- **Offer** near the end of a driving or cycling segment: car `amenity/parking` within 1,500 m of the end, searching 600 m around it; bike `amenity/bicycle_parking` within 500 m, searching 300 m. `POST /search/category`. Only when no other offer is showing.
- **Park before arriving** (`useKnownParkingLocations`, 14d) plans the walk from a lot already, so the ride is no longer the trip's last segment and the offer never appears. That is intended: near the end of the drive, Find parking in the menu still opens the panel.
- **Panel** (`ParkingPanel` on `PickList`): the lots with distance and walk. Picking one replans to it and adds a walk from it to the destination (`parkAt`).

### 8. Bike-share dock watch (premium, `useDockWatch.ts`, `lib/guidance/dock-watch.ts`)

- While riding a shared bike, watch the drop-off dock's free docks; while walking to one, its bikes. `GET /gbfs/station` every 30 s within 1 km or 300 s, else every 60 s.
- **Risk:** a least-squares trend over the last 5 samples: at risk below 3 projected at arrival, gone at 0. Gone opens the **Other stations** panel (`DockPanel`) from `GET /gbfs/station/alternatives?lat&lng&need=dock|bike&min&toLat&toLng` (premium, server-guarded).
- **Auto-switch** (`autoSwitchDocks`, default on, premium-only setting): an auto-opened panel picks the best station after a 10 s countdown (`AutoPickButton`). `switchDock` replans both segments around it.
- **Card** `DockWatchCard` with `guidance.docks.*`; handoff variants "Dock the bike at {station}", "Unlock a bike at {station}" with "{n} docks free".

### 9. Free roam (`lib/guidance/free-roam.ts`, `guidance.store.ts` `roam`)

Guidance with no destination: the road ahead, its name, speed and hazards.

- **Entry:** in Directions when From is Current location and nothing else is set, a secondary capsule `guidance.free.withoutDestination.<mode>` (the selected mode; All → driving). On My location (when that feature ships), a split button `guidance.free.start.<mode>` with `guidance.free.otherModes`.
- **Horizon:** plan with `POST /directions/reroute` toward a point projected ahead (3,000 / 1,200 / 500 m for drive / cycle / walk); replan within 1,000 / 400 / 150 m of its end or when off it; at least 3 s between requests, 10 s after an error; a straight line when routing fails.
- **No turn prompts,** hazards only.
- **Summary** (`FreeRoamSummary`): elapsed time, distance, **Where to?** (`guidance.free.whereTo`, opens `DestinationSearch`: 200 ms autocomplete → `headTo`), End.
- **Menu:** Destination, Along the way, and the free mode (`guidance.free.mode`).
- **Arrival** at a free-roam destination offers `guidance.free.keepGoing.<mode>`.
- **Stored:** `free-roam-mode` (device).

### 10. The position marker (`VehiclePicker.vue`, `vehicle-indicator.ts`, `vehicle-models.ts`, `vehicle-layer.ts`)

- **Setting** `vehicle` per mode: indicator driving `arrow | hatchback | suv | pickup`, cycling `arrow | bike`, walking `arrow`; colour one of 8 (`vehicle-indicator.ts`), default arrow `#007aff`. In the menu and Settings (`guidance.vehicle.*`).
- **Arrow:** a 2D marker drawn as a symbol layer from a generated image in the chosen colour, rotated by the facing.
- **Models:** the web draws a 3D model as a WebGL custom layer (`guidance-vehicle`), posed every frame with the terrain elevation and the deck lift (`deck-lift.ts`). The native engine has no equivalent custom layer: see *Dependencies*. Until it exists, the model choices fall back to the arrow in the chosen colour.

## In the background

Every part runs on 14e's background session (*Background guidance*); none adds a permission. Spoken parts keep speaking with the screen off: hazards, faster-route and parking prompts, dock warnings, free roam. Offers that need a tap (faster route, parking, auto-switch docks) don't count down while the app is in the background: they wait, and show on return if still valid. Free roam keeps the Live Activity / notification with the road name in place of a maneuver. Search along the route only runs on screen.

## Data

| Call | Auth | Part |
|---|---|---|
| `POST /directions/alternatives` | Optional; premium adds comfort hazards | 5 |
| `POST /search/along-route` | Optional | 6 |
| `POST /search/category` | Optional (12) | 7 |
| `GET /gbfs/station` | Optional, 120/min | 8 |
| `GET /gbfs/station/alternatives` | `premium:navigation` | 8 |
| `POST /directions/reroute` | Optional | 6, 7, 8, 9 |

## Copy

`guidance.hazards.*` (31), `guidance.speed.*`, `guidance.lanes.*`, `guidance.alternatives.*`, `guidance.ahead.*` (17), `guidance.parking.*` (19), `guidance.docks.*` (15), `guidance.handoff.*`, `guidance.free.*` (22), `guidance.vehicle.*`, `guidance.pick.*`, `guidance.rich.*` (202), `guidance.roads.*`, `guidance.settings.{speedDisplay, autoSwitchDocks}` and descriptions, `guidance.menu.{searchAlongRoute, routes, parking, docks, destination, alongTheWay}`. All exist in both locales.

## Components

- **iOS:** offers and notices are glass cards stacked above the sheet with a circular countdown (`Gauge(.accessoryCircular)` style or a trimmed `Circle`); the speed sign is drawn, not an SF Symbol. Pick lists are `List` rows in the sheet's panel. The arrow marker is an `MLNSymbolStyleLayer` on a one-point source updated every frame.
- **Android:** offers are `ElevatedCard`s with a `CircularProgressIndicator` countdown; pick lists `LazyColumn` rows; the arrow a `SymbolLayer` updated every frame. M3: [Cards](https://m3.material.io/components/cards/overview), [Progress indicators](https://m3.material.io/components/progress-indicators/overview).

## Dependencies

1. **3D vehicle marker:** an engine-side model layer in the native fork (the web's is app-side WebGL). Spec it in `FORK.md` like decks (04b) before part 10's models; the arrow ships without it.
2. **Detail source road glyphs** (`ROAD_GLYPH_TILES`) present in the native style, for lanes.
3. **My location** feature for its free-roam split button.
4. **Search (12)** for `POST /search/category`.

## Acceptance checks

1. A motorway exit fixture shows the lane strip from 500 m with the right lanes lit.
2. Speed: a 30 mph sign and an amber speedometer at 34 mph; km/h shows the red ring; `none` hides both.
3. An alternatives fixture offers "4 min faster via Oak St", counts down 10 s, switches on tap, and offers nothing for 10 min after a dismissal.
4. Coffee along the route lists numbered results ahead; tapping one reroutes through it.
5. Nearing a downtown destination by car offers parking; picking a lot adds the walk.
6. Dock watch: a filling dock goes at-risk then gone and opens Other stations; auto-switch picks after 10 s.
7. Free roam from Directions drives with the road name and hazards, no turn prompts; Where to? starts a route.
8. The arrow marker takes the chosen colour per mode.
9. Unit tests port every `lib/guidance` file listed with the web's cases.

## Screenshots

| Name | State |
|---|---|
| `light-guidance-lanes` | lane strip before an exit |
| `light-guidance-speed` | speed panel, over the limit |
| `light-guidance-alternative` | faster-route offer with the faded line |
| `light-guidance-ahead` | search along the route, coffee |
| `light-guidance-parking` | parking offer |
| `light-guidance-docks` | dock at risk |
| `light-guidance-free-roam` | free roam driving |
| `dark-guidance-free-roam` | as above, dark |

## Platform differences

- **iOS: status.** All ten parts are built. The libraries are ported with the web's tests, including rich guidance (`lib/guidance/instructions/`, with `CountryCodes` in `lib/geo`).
- **iOS: offers wait while the app is away.** The faster-route offer's 10 s and the dock auto-pick run on an `OfferCountdown` that pauses when the app leaves the foreground and resumes on return. An offer that no longer applies on return (the traveller left that segment) is dropped. A faster route found in the background waits, paused, for the app.
- **iOS: lanes** sit in a strip under the banner's maneuver, white for the lanes to use and dimmed for the rest. The planner's `lanePlan` on a segment is read onto its steps (`NavStep.lanePlan`, which the iOS `NavRoute` lacked). Where the planner has no plan, painted arrows come from the engine's area query (terrain.31), `MLNVectorTileSource.features(sourceLayerIdentifiers: ["road_glyphs"], in:)` on the `detail` source over ±0.0015° lat and ±0.00225° lng around the turn, deduplicated by position. On a real production drive (South College Street, right onto MLK Boulevard in Charlotte) it read 4 lanes matching the planner's plan, at 0.1–7.3 ms per read on the main thread (`light-guidance-lanes-painted`, in `/tmp/ios-main/shots/next/`).
- **iOS: rich guidance** is read once when a leg starts (`Session.richGuidance`, from `premium:navigation`). It shows the rich title and the cue line ("At the light") under the road in the banner, rich step text in Steps, and rich speech. Border welcomes are spoken as guidance (not in Alerts only), once per border, with country names in the app's language.
- **iOS: the guidance menu** pulled up lists Search along route, Find parking (near the end of a drive), Other stations (while a dock is watched), Routes and Steps as 44 pt rows, then the Map view, Map faces and Sound pickers. In free roam it lists Destination, Along the way and the travel mode instead. The web's grid of round action buttons isn't copied.
- **iOS: Routes panel.** Each row's large text is what changes ("Same time", "2m faster", "3m slower"), with the duration, via and protected share under it. Holding a row shows its faded line; tapping it takes that route.
- **iOS: search along the route** has a search field, a scrolling row of category capsules with SF Symbols, then results showing "350 m ahead · +2m" and an Add stop capsule. Results are drawn on the map with the search results' badges and framed above the sheet. They aren't numbered (the web's `PickNumber`): Maps doesn't number them, so rows and badges are matched by icon and name. A tap on a badge adds the stop. The stop ends the leg there and the rest of the leg follows as the next one (`continuation`).
- **iOS: parking** is offered by a glass card under the banner ("Parking near {place}", a blue Find capsule and a close button), only when no faster-route offer is showing. The panel lists spots with walk minutes. Picking one replans the drive to the spot and walks on from it.
- **iOS: dock watch** is a glass card under the banner with the station and its count, or an orange warning with "Switch to {station}" and Keep. When the station runs out, the Other stations panel opens by itself, with a blue "Go to {station} 8" capsule that counts down 10 s (paused in the background). Touching the list stops the countdown. The Switch bike share stations toggle is in Settings → Navigation for premium accounts.
- **iOS: free roam** starts from a bordered capsule in Directions ("Drive without a destination") when From is Current location and nothing else is set, through guidance's permission flow. The banner is hidden while roaming. The sheet's peek shows the mode large, the elapsed time and distance, a round Where to? button and End. Where to? searches as you type (200 ms) and Go starts guidance there. Arriving at that place offers Keep driving. The Live Activity shows the road name and the elapsed time. My location's split button waits for that feature.
- **iOS: speed panel** is a glass rounded rectangle at the bottom left, above the sheet's peek: the LIMIT sign (mph) or red-ringed disc (km/h) over the speedometer, which turns orange over the limit and fills red more than 10 % over. The unit words are `guidance.units.mph` / `.kmh`, which the web now uses too.
- **iOS: hazard chip** is a glass capsule under the banner, tinted yellow for high severity, with an SF Symbol per kind (`HazardIcon.symbol`; no slashed bike or footprints exist, so `bike_lane_end` and `no_sidewalk` use the nearest symbol). It gives way to the signal-lost chip. Hazards and crosswalks after a turn are now spoken.
- **iOS: faster-route offer** is a glass card under the banner (the web puts it above the summary): the gain large ("2 min faster", rounded to the minute), "via {street}" small, a green Switch capsule and a close button whose ring runs out over 10 s. The faded line is drawn under the route's case.
- **iOS: position marker.** Settings → Navigation → Location marker has a row per mode (Driving, Cycling, Walking) showing the marker's name and a colour dot. Each opens a page with the mode's markers as a checkmark list and its own 8 colours, matching the web's per-mode `vehicle` setting that syncs. The arrow is the system course puck tinted in the mode's colour (`MLNMapView.tintColor` while guiding). The 3D models are drawn by the engine's vehicle puck (`MLNMapView.vehiclePuck`, FORK.md *Vehicle puck*), posed every frame. `lift` is always 0: native has no deck-height query yet, so `deckProfile` isn't ported. The guidance menu doesn't have the picker yet.
- **iOS screenshots:** before in `/tmp/ios-main/shots/after/` (the previous pass) and `/tmp/ios-main/shots/14f2/before/`; after in `/tmp/ios-main/shots/14f2/after/`. That set has `light-guidance-lanes`, `light-guidance-rich`, `light-guidance-routes`, `light-guidance-ahead`, `light-guidance-ahead-added`, `light-guidance-parking`, `light-guidance-parking-panel`, `light-guidance-parking-es` (Spanish), `light-guidance-parked`, `light-guidance-docks-walk`, `light-guidance-docks`, `light-guidance-docks-switched`, `light-directions-free-roam`, `light-guidance-free-roam`, `dark-guidance-free-roam`, `light-guidance-free-destination`, `light-guidance-free-headto`, `light-guidance-arrow-color`, `light-guidance-alternative-return` (the offer kept through 20 s in the background), and `{light,dark}-settings-navigation-marker`, `dark-settings-marker-driving`. They were driven with `xcrun simctl location` along fixture routes. The fixtures add lane plans, a traffic light, three alternatives, coffee along the route, parking lots, and a bike share trip whose dock fills.
- **iOS: loading, empty and error.** Search along the route shows a spinner, "Nothing found along the route" and "Search is unavailable right now"; Find parking shows three placeholder rows, "No public parking nearby" and "Parking search is unavailable right now", each as a `ContentUnavailableView`-style message. Shot on a real drive with the proxy stalling, emptying or failing the searches: `/tmp/ios-main/shots/14f-states/`.
- **Android: status.** All ten parts are built. Every part's library is ported with the web's tests, including rich guidance (`lib/guidance/instructions/`, with `CountryCodes` in `lib/geo`).
- **Android: lanes** sit in a strip under the banner's maneuver once the turn is within 500 m (or 30 s at speed): one arrow per lane, the lanes to use in the banner's text colour and the rest dimmed. Plans come from the planner's `lanePlan` on each step; where it has none, painted arrows are read with terrain.34's `querySourceFeaturesAsync` on the `detail` source's `road_glyphs` over ±0.0015° lat and ±0.00225° lng, off the main thread, every 2 s within 800 m of the turn. On a simulated Charlotte drive (uptown to the east side) it ran 50 reads on turns without a planner plan with no crash, finding 6 to 17 arrows per turn, answered in 2 ms to 1.4 s. None of those turns formed a plan, so no painted strip shows in a shot yet. Spoken turn prompts say which lanes to use.
- **Android: rich guidance** is read once when a leg starts, from `premium:navigation`. It puts the rich title and a cue line under the distance in the banner, rich step text in Steps, and rich speech, including blocks on foot and "Welcome home". Border welcomes are spoken as guidance, once per border, in the app's language. Debug builds take `--ez rich-guidance true`.
- **Android: the guidance menu** pulled up lists Search along route, Find parking (near the end of a drive or ride), Other stations (while a dock is watched), Routes, Steps and Location marker as 48 dp rows, then the Map view, Map faces and Sound segmented rows. Panels slide in with shared axis X and the predictive back gesture drags them back to the menu. While the sheet is up, the speed panel, map buttons and road-name pill step aside.
- **Android: Routes panel.** Each row's large text is what changes ("Same time", "2m faster", "<1m slower", or "Current route"), with the duration, via and protected share under it. Holding a row draws its faded line; tapping takes it.
- **Android: location marker in the menu** shows the mode's marker as a swatch and its name; tapping opens the same picker sheet as Settings.
- **Android: search along the route** has a search field, a scrolling row of category `FilterChip`s, then 48 dp rows reading "350 m ahead · +2m" (or "On the way") with an outlined Add stop. Results use the search results' badges, unnumbered, matched to rows by icon and name. A stop ends the leg there and the rest follows as the next one. In free roam the panel reads Along the way and its button Go, which heads there.
- **Android: parking** is offered by a card under the banner ("Parking near {place}", a filled Find and close) when no other offer shows, and from the menu near the end of a drive or ride. The panel lists spots with walk minutes, with shape placeholders while loading. Picking one replans the drive to the spot and walks on.
- **Android: dock watch** is a card under the banner with the station and its count, or a warning with a filled "Switch to {station}" and an outlined Keep. When the station runs out, the Other stations panel opens by itself with a full-width "Go to {station}" ringed by a 10 s countdown that pauses in the background and stops when the list is touched. The Switch bike share stations toggle is in Settings → Navigation for premium accounts. Station markers aren't drawn on the map yet. Debug builds take `--es dock-scenario fill`.
- **Android: free roam** starts from a pill in Directions ("Drive without a destination") when From is Current location and nothing else is set. The banner and route line are hidden while roaming, and points of interest, recents and saved places stand down as in guidance (14e, *a quieter map*); the peek shows the mode large, the elapsed time and distance, a round Where to? and End. The menu lists Destination, Along the way and a travel-mode row. Arriving at a place picked while roaming offers Keep driving. The notification shows the road name and elapsed time.
- **Android: speed panel** is a 64 dp `surfaceContainerHigh` card at the bottom left above the sheet: the LIMIT rectangle (mph) or red-ringed disc (km/h) in road-sign colours over the speedometer, which takes the error container over the limit and the error role more than 10 % over. The road-name pill keeps clear of it.
- **Android: hazard chip** is a pill under the banner with the web's warning triangle, the kind and the distance, filled with the tertiary role for high severity; it gives way to the signal-lost chip. Hazards are spoken (a high-severity one is urgent) and the turn prompt now mentions a crosswalk on the road being turned onto.
- **Android: faster-route offer** is an `ElevatedCard` under the banner with the gain ("4m faster", the web's compact duration), "via {street}", a filled Switch and a close button ringed by a `CircularProgressIndicator` that runs out over 10 s. The faded line is drawn under the route's case. Checks run only while `/navigate` is on screen, as the web's composable does, so nothing counts down in the background.
- **Android: position marker.** Settings → Navigation → Location marker has one 48 dp row per mode (a swatch of its model in its colour, the model's name); each opens a sheet with the models the mode offers and the 8 colours, so each mode keeps its own colour as on the web. The arrow is the location component's course arrow drawn in that colour, now drawn over buildings and trees (engine terrain.30); models are the engine's `VehiclePuck`, lifted onto bridge decks by the deck profile (`deckStandOn` less `getTerrainElevation`, sampled every 5 m along the bridge spans and rebuilt 400 ms after decks load). The camera isn't lifted with it: Android has no `liftCenter`.
- **Android screenshots:** earlier set in `/tmp/parchment-android-main/shots/14f/` (`light-guidance-speed`, `light-guidance-alternative`, `light-settings-navigation-marker`, `light-settings-marker-picker`). This pass in `/tmp/pa/shots/14f/`: `light-guidance-menu`, `light-guidance-routes`, `light-guidance-marker`, `light-guidance-lanes` (from the planner's plan), `light-guidance-ahead`, `light-guidance-parking`, `light-guidance-parking-panel`, `light-directions-free-roam`, `light-guidance-free-roam`, `light-guidance-free-destination`; route occlusion and the arrow over buildings in `/tmp/pa/shots/occlusion/`; bridge decks in `/tmp/pa/shots/decks/`. All on real production plans through a throwaway proxy, driven by the debug simulator. Then in `/tmp/pa2/shots/14f/`: `light-guidance-free-roam` and `dark-guidance-free-roam` (POIs, recents and saved places now stand down; the earlier free-roam shot showed recents), and `light-guidance-rich` / `dark-guidance-rich` ("At the third light" under the road; the dark banner now takes `primaryContainer`). Not shot: dock watch, because production returned no bike-share plan for the New York trip tried (only own-bike cycling).

## Open questions

1. **Premium read once.** `richGuidance` is read when a route starts (`guidance.store.ts` `follow`), so a permission change mid-route doesn't apply until the next one.
2. **3D vehicles on native.** Port the custom layer to the engine, or keep the arrow on native? The models are drawn from `vehicle-models.ts` geometry, so the data ports either way.
