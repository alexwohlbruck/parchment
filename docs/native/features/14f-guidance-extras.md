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

- **iOS: status.** Built: speed (2), hazards (3), faster routes (5) and the position marker (10). The libraries for every part are ported with the web's tests (`Lanes`, `LaneGlyph`, `SpeedDisplay`, `Hazards`, `HazardCallouts`, `HazardIcon`, `HazardSigns`, `Alternatives`, `Parking`, `DockWatch`, `FreeRoam`, `VehicleIndicator`, `AlongRouteCategories`). Not built yet: lanes (1, needs a `road_glyphs` query through `MLNVectorTileSource.features(sourceLayerIdentifiers:)`), rich guidance (4), search along the route (6), parking (7), dock watch (8), free roam (9) and the Routes panel in the menu (5).
- **iOS: speed panel** is a glass rounded rectangle at the bottom left, above the sheet's peek: the LIMIT sign (mph) or red-ringed disc (km/h) over the speedometer, which turns orange over the limit and fills red more than 10 % over. The unit words are the new `guidance.units.mph` / `.kmh` keys (the web hardcodes them).
- **iOS: hazard chip** is a glass capsule under the banner, tinted yellow for high severity, with an SF Symbol per kind (`HazardIcon.symbol`; no slashed bike or footprints exist, so `bike_lane_end` and `no_sidewalk` use the nearest symbol). It gives way to the signal-lost chip. Hazards and crosswalks after a turn are now spoken.
- **iOS: faster-route offer** is a glass card under the banner (the web puts it above the summary): the gain large ("2 min faster", rounded to the minute), "via {street}" small, a green Switch capsule and a close button whose ring runs out over 10 s. The faded line is drawn under the route's case. The offer's 10 s and the check interval keep running in the background; the spec's "wait while away" isn't built.
- **iOS: position marker.** The 3D models are drawn by the engine's vehicle puck (`MLNMapView.vehiclePuck`, FORK.md *Vehicle puck*), posed every frame from the engine's puck; the arrow is still the system course puck, hidden while a model shows. `lift` is always 0: native has no deck-height query yet, so `deckProfile` isn't ported. Settings → Navigation → Location marker has a model picker for Driving and Cycling and one colour row that applies to every mode (the web picks a colour per mode in a popover). The guidance menu doesn't have the picker yet.
- **iOS screenshots:** `/tmp/ios-main/shots/after/` (`{light,dark}-guidance-vehicle`, `light-guidance-speed-hazard`, `dark-guidance-speed-over`, `{light,dark}-guidance-hazard`, `{light,dark}-guidance-alternative`, `{light,dark}-settings-navigation-marker`), taken with `xcrun simctl location` driving a fixture route that has a 40 km/h limit, a rail crossing and an alternatives endpoint.
- **Android: status.** Built: speed (2), hazards (3), faster routes (5) and the position marker (10). Every part's library is ported with the web's tests, as on iOS. Not built yet: lanes (1), rich guidance (4), search along the route (6), parking (7), dock watch (8), free roam (9) and the Routes panel (5).
- **Android: speed panel** is a 64 dp `surfaceContainerHigh` card at the bottom left above the sheet: the LIMIT rectangle (mph) or red-ringed disc (km/h) in road-sign colours over the speedometer, which takes the error container over the limit and the error role more than 10 % over. The road-name pill keeps clear of it.
- **Android: hazard chip** is a pill under the banner with the web's warning triangle, the kind and the distance, filled with the tertiary role for high severity; it gives way to the signal-lost chip. Hazards are spoken (a high-severity one is urgent) and the turn prompt now mentions a crosswalk on the road being turned onto.
- **Android: faster-route offer** is an `ElevatedCard` under the banner with the gain ("4m faster", the web's compact duration), "via {street}", a filled Switch and a close button ringed by a `CircularProgressIndicator` that runs out over 10 s. The faded line is drawn under the route's case. Checks run only while `/navigate` is on screen, as the web's composable does, so nothing counts down in the background.
- **Android: position marker.** Settings → Navigation → Location marker has one 48 dp row per mode (a swatch of its model in its colour, the model's name); each opens a sheet with the models the mode offers and the 8 colours, so each mode keeps its own colour as on the web. The arrow is the location component's course arrow drawn in that colour; models are the engine's `VehiclePuck`. The guidance menu doesn't have the picker yet.
- **Android screenshots:** `/tmp/parchment-android-main/shots/14f/` (`light-guidance-speed`, `light-guidance-alternative`, `light-settings-navigation-marker`, `light-settings-marker-picker`), driven by the debug simulator through a throwaway proxy to production.

## Open questions

1. **Premium read once.** `richGuidance` is read when a route starts (`guidance.store.ts` `follow`), so a permission change mid-route doesn't apply until the next one.
2. **3D vehicles on native.** Port the custom layer to the engine, or keep the arrow on native? The models are drawn from `vehicle-models.ts` geometry, so the data ports either way.
