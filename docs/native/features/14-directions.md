# 14 · Directions

Tapping Directions on a place, or opening a directions link, plans trips from where you are to that place. The sheet shows the stops, the travel modes and a time-scaled list of trips; the map draws the chosen trip. Tapping a trip opens its full timeline, and from there you can preview it or start turn-by-turn guidance.

The web's directions and guidance are about 40,000 lines across `views/directions`, `views/guidance`, `components/{directions,guidance}`, `lib/{directions,guidance}` and their stores and services. They ship in seven phases. Each phase ships on its own, in order:

| Phase | Spec | What it adds | Why it's its own phase |
|---|---|---|---|
| **14** | this file | Planning two-stop trips and the results list: stops, modes, time, sort, view, the trip line and markers on the map, travel times, links | The smallest slice a user can plan with. Everything else builds on its store, request and map layers. |
| 14b | [14b-trip-detail](14b-trip-detail.md) | The trip page for walking, cycling, driving and shared bikes: hero, timeline, leg cards, turns, hazards, colour by comfort or surface, share | Its own route and a large component tree, but no live data |
| 14c | [14c-transit-trips](14c-transit-trips.md) | Transit legs on the trip page, the departure board and picking another run, and the "Leave in 4 min / Hurry / Run" advice in the list and on the page | Needs the Transit feature's bullets and departures, and a live clock |
| 14d | [14d-stops-and-preferences](14d-stops-and-preferences.md) | Stops in between (planned a leg at a time), a time per stop, arrival points, routing preferences and Settings → Navigation's trip sections, and vehicles | Changes how a request is built, not what it shows |
| 14e | [14e-guidance](14e-guidance.md) | Route preview and turn-by-turn guidance for walking, cycling and driving: Start, the engine, banner, ETA, steps, camera, voice, rerouting, arrival, and guidance in the background with a lock-screen turn card | The first phase that needs continuous location and speech, in the background too |
| 14f | [14f-guidance-extras](14f-guidance-extras.md) | Lanes, speed, hazards, faster-route offers, search along the route, parking, bike-share dock watch, free roam, the vehicle marker | Each is an add-on to 14e's engine and sheet |
| 14g | [14g-transit-guidance](14g-transit-guidance.md) | Guidance through a transit trip: getting to the stop, waiting, riding, station steps, a missed vehicle | Needs 14c and 14e, and the most live data |

This phase clones:

- `web/src/views/directions/Directions.vue`
- `components/directions/`: `WaypointInput.vue` (two stops: no time, no arrival points, no leg rows), `ModeToggles.vue`, `TravelTimeLabel.vue`, `TripScheduleList.vue`, `TripScheduleRow.vue`, `TripList.vue`, `TripListRow.vue`, `TripSections.vue`, `TripMeta.vue` (without the advice line), `TripBar.vue`, `TripLegChips.vue`, `SegmentIcon.vue`, `DirectionsLoading.vue`, `travel-mode-icons.ts`, and `preferences/TripSortSelect.vue`
- `stores/directions/directions.store.ts`, without `legPlans`, `activeLeg` and `leavingNow` (14d)
- `services/directions/directions.service.ts` (planning, waypoints, URL state, current location), `plan-cache.ts` and `mode-estimates.service.ts`
- `composables/directions/useModeTravelTimes.ts`, `usePlaceTravelTime.ts`, `useEstimatePreferences.ts` and `useOpenTrip.ts`
- `lib/directions/`: `trip-request.ts`, `trip-response.ts`, `trips-response.ts`, `directions-url.ts`, `shared-link-waypoints.ts`, `current-location.ts`, `start-motion.ts`, `mode-selection.ts`, `mode-estimates.ts`, `trip-type.ts`, `trip-groups.ts`, `trip-chips.ts`, `trip-bar-scale.ts`, `trip-time-axis.ts`, `trip-signature.ts`, `trip-bounds.ts`, `segment-colors.ts`, `travel-mode-colors.ts`, `travel-mode.ts`, `timezone-warning.ts`, `waypoint-label.ts`, and from `trip-display.ts`: `formatClock`, `formatClockCompact`, `formatTimeRange`, `movingDuration` and `byRank`
- `lib/time-format.ts`: `formatDurationParts` and `formatDurationLong`
- on the map: `services/map/strategies/trip-group.ts` (mode colours only; colour-by is 14b), `setTrips` / `unsetTrips` / `showTrips` in `map-strategy.ts` and `map.service.ts`, `services/layers/markers/waypoints-layer.ts`, `components/map/markers/WaypointMarker.vue` and `lib/map/style/route-band.ts`
- the travel time on the place's Directions button (`components/place/header/PlaceActions.vue`, `PlacePanel.vue` `handleDirectionsClick` / `handleDirectionsFromClick`), which 10 deferred here
- types: `server/src/types/trip.types.ts`, `unified-routing.types.ts`, `directions-api.types.ts`, re-exported by `web/src/types/trip.types.ts` and `directions.types.ts`

## Scope

**In this phase:**

1. Opening Directions: from a place's Directions and Plan route, from the dashboard, and from `/directions` links with their query.
2. Two stops: From and To, with suggestions as you type, Current location, swap, clear and reorder. Tapping the map fills the next empty stop.
3. The modes row: All modes, or any mix of walking, cycling, transit and driving, with each mode's travel time for premium users.
4. When: leave now, leave at, or arrive by, for the whole trip.
5. Sort, the Timeline/List view, group by trip type, and refresh.
6. The results: the time-scaled timeline, the plain list, the loading, empty and offline states, and the time-zone notice.
7. The map: the chosen trip's line, the stop markers (draggable), and framing.
8. Tapping a trip opens its page (14b). Until 14b lands, the page is a placeholder.
9. The travel time on the place's Directions button.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The trip page | 14b | |
| The advice line under transit trips ("Leave in 4 min", "Hurry") and the crossover tip | 14c | Needs live departures and a 10 s clock |
| Stops in between, a time per stop, arrival points under a destination, the leg rows | 14d | Multi-stop trips are planned a leg at a time (`leg-planner.ts`) |
| The routing preferences popover (the sliders button) | 14d | 14 sends the stored defaults |
| Sending the user's vehicles (`availableVehicles`) | 14d, after Vehicles | |
| Home / Work / School suggestions in the stop fields | Library | Bookmarks are encrypted |
| Free roam ("Drive without a destination") | 14f | |
| Planning offline from a saved area | Offline maps | `planOffline` runs in a worker over the saved region's graph and timetable |
| Curated transit line colours (`withCuratedTripColors`) | Transit | Reads Portolan's `routes.json` through the transit proxy |
| Dimming the transit network around a trip (`trip-isolation.service.ts`) | Transit | Only Portolan's layers are dimmed |
| The right-click / long-press menu's Directions here, Plan route from here and Add stop | Map context menu, [10d](10d-map-context-menu.md) | `/directions` links already work |
| Isochrones (Measure → Travel time) | Map tools, [10e](10e-map-tools.md) | Reached only from the map menu (10d), not from Directions |
| Ask's trip card | Ask | |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Routes | `AppRoute.directions`, `.trip(id:)`, `.guidance`, `.routePreview`, parsed by `RouteParser.swift` | `Route.Directions`, `Trip`, `Guidance`, `RoutePreview`, parsed by `RoutePath.kt` |
| Views | `views/directions/DirectionsView.swift`, `TripDetailView.swift`: placeholders | `views/directions/Directions.kt`, `TripDetail.kt`: placeholders |
| Query strings | One value per name: the first wins (`RouteParser.swift` line 10) | `parseQuery` in `RoutePath.kt`, one value per name |
| Place actions | Directions and Plan route push `.directions` with nothing set | Same |
| Location | `MapCanvas` `showsUserLocation`, `engine.userLocation` | `locationComponent`, read for distance |
| Search suggestions | 12 (`GET /search?autocomplete=true`) | 12 |
| Runtime line layers, markers, fit-bounds | 10 (pin, outline, `fitBounds`) | 10 |
| `ItemIcon` | 09a | 09a |

**New in both apps:** the directions store, service and request builder; the trip types and their decoder; the URL state with repeated `wp` and `wpid`; the stop fields; the modes row; the time sheet; the results views and the time-scaled bar; the trip and stop layers on the map; the estimates call; and the travel time on the place's Directions button.

## Opening Directions

| From | Does |
|---|---|
| Place → **Directions** | `directionsTo(place)`: if From is empty it becomes Current location (when there's a fix); the place becomes To. Then push `/directions`. Disabled while the place has no geometry (10). |
| Place → More → **Plan route** | `directionsFrom(place)`: the place becomes From; To stays empty. Push `/directions`. |
| Dashboard / nav | `/directions` with whatever the store already holds |
| A link, `--url /directions?wp=…` | `applyUrlState`, below |

The place's own coordinates win over its record: a POI's canonical centre can sit metres from the point the user picked.

**Leaving** Directions for anywhere but a trip page (`/directions/trip/:id`) clears the stops and the trips (`clearTrip`), which removes the line and the markers. Going to a trip page keeps both.

### Links (`lib/directions/directions-url.ts`)

The inputs live in the query so a link reproduces the search:

```
/directions?wp=35.217123,-80.820206,Current%20Location
           &wp=35.225773,-80.852785,Bank%20of%20America%20Stadium
           &wpid=&wpid=osm/way/12345
           &mode=multi&sort=cheapest&depart=2026-06-12T18:00:00Z
```

- `wp` repeats in order, first = From. Fields: lat, lng (6 decimals), then the label; the label may itself contain commas (everything after the second comma).
- `wpid` repeats alongside, one per `wp`, holding the stop's place id or an empty placeholder. The whole param is left out when no stop has a shareable id. An id is shareable only when it contains `/` and doesn't start with `shared-wp-` (`shareableWaypointId`): current location and local ids are never shared.
- `mode`, `sort`, `depart` are optional. `sort` is ignored unless it's one of the sort values; `mode` falls back to `multi` if unknown.
- Malformed `wp` (non-numeric, |lat| > 90, |lng| > 180) is skipped but still consumes its `wpid` slot.
- **Opening a link** builds stub places (`sharedLinkWaypoints`: id from `wpid` or `shared-wp-<i>`, the label as name, `placeType` `shared_location`), pads to two stops, and plans. Stubs with a real id are then looked up through the place service (10) and swapped in (`hydrateWaypointPlace`); the stop keeps its own coordinates.
- **Writing back:** every change to stops, mode, sort or time replaces the query (no history entry), only while the route is `/directions`. The apps keep the same query in their route so Share (14b) and state restoration produce the same link.
- Port `directions-url.ts` with `directions-url.test.ts`.

## Planning (`directions.service.ts` `getDirections`)

- **When:** immediately on open, and whenever the stops, the mode selection, the sort, the excluded modes, the time or the routing preferences change.
- **Fewer than two filled stops:** cancel any request in flight, clear the trips, stop loading.
- **More than two:** 14d. Until then the apps never hold more than two stops.
- **Same inputs** as the request in flight or the last answer (`tripRequestKey`: coordinates, `mode` joined with the picked modes, sort, excluded modes, time, preferences): do nothing.
- **Back from a trip page** with the same inputs: show the list as it was. If it was a leave-now plan older than 2 minutes, re-plan quietly (no spinner; on failure keep the list).
- **Otherwise:** cancel the request in flight, show loading, and send the request. A response that arrives after a newer request started is dropped.
- **Current location** stops move to the latest fix before each plan (`refreshCurrentLocation`).
- After a plan from Current location, reverse-geocode the planned origin and use that name for the planned From only (`nameCurrentLocationOrigin`). The field still reads Current location.

### Request (`lib/directions/trip-request.ts`, `POST /directions/`)

```
{
  waypoints: [{ location: {lat, lng}, type: origin|destination|via, label, address?, heading?, speed? }],
  selectedMode: multi|walking|biking|transit|driving,
  sortPreference?,            // left out for 'balanced'
  excludedModes: [...],       // excludedFor(selection, standing)
  availableVehicles: [],      // 14d
  routingPreferences: {...},  // general + the selected mode's slice; 'multi' sends biking's
  preferredDepartureTime?,    // ISO, when "Leave at" is set
  requestId: "frontend-<ms>-<random>"
}
```

- `label` is `getSearchResultName(place)` (12), else `''`. `address` is the place's `street1`, else `formatted`.
- **Origin motion** (`lib/directions/start-motion.ts`, port with its test): only when From is Current location, add `heading` and `speed`: the GPS course when speed ≥ 1 m/s, otherwise the compass heading when its accuracy is ≤ 30° (or unknown). The server uses them to start you off in the direction you're facing.
- **Arrive by** goes on the destination waypoint as `arriveBy` (`constraintRequestFields`, `lib/directions/waypoint-time.ts`), not as `preferredArrivalTime`.
- Timeout 30 s.
- **Routing preferences** come from the navigation preferences store's defaults (`lib/preferences/navigation-preferences.ts` `DEFAULT_ROUTING_PREFERENCES`), stored under `routingPreferences` so 14d can edit them. **Excluded modes** default to none (`excluded-modes`).

### Response (`lib/directions/trip-response.ts` `mapCandidate`, `trips-response.ts`)

The server's `MultimodalTripResponse` is mapped once into the client's `TripsResponse { trips: TripOption[], request, earliestStart, latestEnd, metadata }`. Port `mapCandidate` and `tripsResponse` with `trip-response.test.ts`: every later phase reads `TripOption` and its `segments` (`TimelineSegment`), never the server shape.

- Geometry arrives as `[{lng, lat, elevation?}]` arrays, not polylines.
- `trips` is kept in rank order (`byRank`). The **lead trip** is the recommended one, else the first.
- **Mode filter:** drop trips that don't fit a multi-mode pick (`fitsSelection`: with two or more modes picked and walking not among them, an all-walking trip is dropped).
- The chosen trip (`selectedTripId`) is the lead trip on a fresh plan. A quiet re-plan keeps the same trip when one with the same `tripSignature` is still there (port `trip-signature.ts` with its test).

### Plan cache (`services/directions/plan-cache.ts`)

One entry, the latest plan, keyed by the request without `requestId`, `availableVehicles` and the origin's heading and speed. Valid for 30 minutes when a time was set, 2 minutes for leave-now. A hit is shown with no request. The web keeps it in `sessionStorage`; the apps keep it in memory for the process's life. Port it with its test.

### Failures

Any error other than a cancel clears the trips (unless quiet) and allows the same inputs to be retried. The view then shows *No routes* or the offline state (below).

## Sheet

- **Container:** the content sheet (02). Android's `SheetMeta(half = null)` stays: Directions has peek and full only.
- **Peek** (`useSheetPeek`): the bottom of the pinned controls block (stop fields and the toolbar), so peek shows the inputs and no results. Measure it as 10 does for the place view.
- **Header:** the page heading `directions.title` ("Directions"; the web hard-codes the English string, see *Open questions*), then the modes row. Both scroll away.
- **Pinned block:** the stop fields and the toolbar stay pinned under the sheet's chrome while results scroll beneath. The timeline's time axis pins under them.

## Stops (`WaypointInput.vue`)

Two rows, From and To, each a text field with a leading marker. A thin connector line joins the markers.

- **Placeholder:** `directions.from` / `directions.to`. None while the field shows the Current location chip.
- **Leading marker:** the stop's place as an `ItemIcon` `xs`, solid, circle (09a), with the place's icon and category colour (`waypointMarks`). A stop with no place glyph (Current location as From, an empty field) shows a 16 pt hollow ring: background fill, 1.5 pt border in the foreground at 60 %.
- **Current location chip:** when the stop is Current location and the field holds no typed text, the field shows a compact chip (ghost locate icon, `directions.currentLocation`) instead of text. The first keystroke replaces it.
- **Name resolution animation:** when a dropped point's name arrives from reverse geocoding, the text blurs out over 100 ms and the name wipes in over 1.3 s. Optional on both apps; respect Reduce Motion.
- **Trailing actions** (the web's mobile layout, a `⋮` menu, always visible):
  - **Current location** (`directions.currentLocation`), when the field is empty.
  - **Clear** (the web hard-codes "Clear"; use `general.clear`). With two stops, clears the field; never removes the row in this phase.
  - The time items are 14d's.
- **Swap** (between the two rows, `ArrowUpDown`, rotates 180° on each tap): swaps From and To. On the web it shows on hover; the apps show it always (see *Platform differences*).
- **Reorder:** drag the leading marker. With two stops this is the same as swap.
- **Add stop** (`directions.addStop`, a full-width outlined button under the fields): 14d. Hide it until then.

### Suggestions

- **Request:** 12's autocomplete, `GET /search?q=&lat=&lng=&autocomplete=true`, centred on the map, 150 ms after the last keystroke, cancelling the one in flight. Focusing a field asks for its current text.
- **List**, as `PlaceCard` plain rows (12):
  1. **Current location** (`directions.currentLocation`, subtitle `directions.useCurrentLocation`), first, when no stop holds it yet and there's a fix: always with an empty query, and with a query only when it fuzzy-matches.
  2. The server's suggestions, minus presets (Library).
- **Loading:** a spinner when there are no rows yet. **Empty:** "No results found." (hard-coded on the web; see *Open questions*).
- **Picking a row** sets the stop to the result's place (`autocompleteResultToPlace`, 12) at its centre and shows its name.
- **Current location** with no fix: ask for location permission (once, in context), then fill when the first fix arrives. With permission denied, the row doesn't show.

### Tapping the map

While Directions is open, a single tap on the map does not open a place. It fills the first empty stop, or does nothing when both are filled (14d appends instead). A tap on a basemap POI (10's clickable layers and id decoding) carries its name and `osm/<type>/<id>`; a tap elsewhere is a bare point that is reverse-geocoded (`GET /geocoding/reverse?lat&lng&limit=1`) and named when the answer arrives.

## Modes (`ModeToggles.vue`, `lib/directions/mode-selection.ts`)

A segmented row in a muted capsule: **All modes**, a divider, then **Walking, Cycling, Transit, Driving**.

| Button | Lucide icon (`MODE_ICONS`, `travel-mode-icons.ts`) | Label (accessibility and tooltip) |
|---|---|---|
| All | `Shuffle` | `directions.tripModes.all` |
| Walking | `Footprints` | `directions.tripModes.walking` |
| Cycling | `Bike` | `directions.tripModes.cycling` |
| Transit | `Train` | `directions.tripModes.transit` |
| Driving | `CarFront` | `directions.tripModes.driving` |

Mode and trip-type icons are data-driven, so they draw through the Lucide font (09a), plain, not SF Symbols or Material Symbols. Port `travel-mode-icons.ts` as a name table: `getModeIcon`, `getSegmentIcon` (transit by route type: rail `TrainFront`, subway `TrainFrontTunnel`, tram `TramFront`, bus and trolleybus `BusFront`, ferry `Ship`, cable car, gondola and funicular `CableCar`, monorail `TrainFront`) and `getTripTypeIcon`.

- **Multi-select:** tapping a mode toggles it in the selection (`toggleMode`). An empty selection is All. All clears the selection. Selected buttons are raised on the background colour.
- **What's planned** (`plannedMode`): one mode is planned as itself; two or more, or none, as `multi`.
- **Excluded modes** for a mix (`excludedFor`): the standing exclusions minus the picked modes' tokens, plus every unpicked mode's tokens (`biking` → `biking`, `bikeshare`; `transit` → `transit`; `driving` → `driving`; walking has none).
- **Stored:** `selectedMode` (one of `multi|walking|driving|biking|transit`, anything else falls back to `multi`) and `modeMix` (the picked list when two or more). Both on the device only.
- Port `mode-selection.ts` with its test.

### Travel times (premium)

With `premium:navigation` and two filled stops, each button shows the mode's time under its icon (`TravelTimeLabel`: `formatDurationParts`, value then a smaller unit). States:

| State | Shows |
|---|---|
| `ready` | the time |
| `loading` | a pulsing 24 × 6 pt pill |
| `none` (no route) | nothing; the button at 40 % opacity |
| `unknown` | nothing |

- **Planned beats estimated.** The selected mode's time is the lead trip's duration from the plan. The other modes come from `POST /directions/estimates` (`useModeTravelTimes`), 400 ms after the stops, time or mode change, for modes with no time yet (`modesToEstimate`). All modes' time is the plan's when All is selected.
- **Request:** `{ waypoints: [{lat,lng}…], modes: [walking|biking|driving|transit…], routingPreferences: { <mode>: prefs }, departureTime? }`, 20 s timeout. Response `{ estimates: { <mode>: seconds | null } }`.
- **Cache:** both maps are keyed by `travelTimesKey` (coordinates to 4 decimals, time, preferences) and hold at most 30 keys, least recently written dropped. Memory only. Port `mode-estimates.ts` with its test.
- Without premium the row is icon-only and no estimate is requested.

### Travel time on the place's Directions button (from 10)

`usePlaceTravelTime`: with premium and a location fix, the place's Directions button shows the stored mode's icon and its time from the user to the place (`formatDurationLong`, "1 hr 5 min"), instead of the word Directions.

- **Mode:** the stored `selectedMode`. For `multi`, the quickest of the four estimates once all four are known (`fastestTravelTime`); its icon is the directions arrow.
- **Request:** the same estimates call, debounced 400 ms, for the modes without a time; it shares the cache above, so opening Directions shows the same time with no new request.
- **Fallback:** without premium, without a fix, or while loading, the button reads `directions.directions`.

## Toolbar

One row under the stop fields, small outlined controls (28 pt on the web):

1. **When** (`ClockIcon` + label): `directions.waypointTime.nowShort` ("Now"), `…leaveAtTime` ("Leave {time}") or `…arriveByTime` ("Arrive by {time}"). Today shows the time; another day shows "MMM D, time". Tinted with the primary colour when set. Opens the trip time sheet (below).
2. Flexible space.
3. **Sort** (`TripSortSelect`): the current sort's label; a menu of `directions.sort.<value>` for `balanced, shortest, earliest_arrival, cheapest, fewest_transfers, least_walking, greenest`. Picking the user's default (`trip-sort-preference`, else `balanced`) clears the per-search override; anything else overrides for this search only (and goes in the link's `sort`).
4. **View** (icon: Gantt chart for timeline, list for list; title `directions.view.title`): a menu with a radio pair `directions.view.timeline` / `directions.view.list`, a separator, and a checkbox `directions.view.group`. Stored as `tripView` and `groupTrips`.
5. **Refresh** (`RefreshCw`, title `directions.refresh`), shown when there are trips: a quiet re-plan, the icon spinning until it settles. Disabled while spinning.
6. **Preferences** (sliders icon): 14d. Hidden until then.

### Trip time sheet (`WaypointTimePopover.vue` in `trip` mode)

- **Heading:** `directions.waypointTime.when`.
- **Leave after / Arrive by** (`…leaveAfter` / `…arriveBy`), a two-way choice.
- **Day:** `…today`, `…tomorrow`, `…other` (a date picker; the chosen day then shows as "D MMM").
- **Time:** a time picker, never earlier than now for today.
- **Buttons:** `…now` ("Leave now") clears the time; `general.done` applies.
- **Leave after** sets `departureTime` (ISO) and clears any arrive-by. **Arrive by** sets an `arriveBy` constraint on the destination and clears `departureTime`. One or the other, never both.

## Results

Under the pinned block, one of, in order:

1. **Loading** (`DirectionsLoading.vue`): centred in the space below, an animated route (a track, a progress line, start and end dots and a moving vehicle) over `directions.findingTrips`. `role=status`. Respect Reduce Motion with a static track.
2. **Trips**, as the timeline or the list (below). With an offline-planned answer, the offline notice above them (Offline maps; never in this phase).
3. **Free roam** button: 14f.
4. **Offline** with a filled stop: `offline.emptyState.title` with Try again (`offline.retry`), which re-plans.
5. **No routes** with a filled stop: "No routes found" (hard-coded on the web; see *Open questions*), centred, secondary.
6. Nothing.

**Time-zone notice:** above the results when the destination's `timezone` differs from the device's (`getTimezoneWarning`): an amber row with a clock icon and `directions.timezoneOffset` ("Times at your destination are {offset}"). Port `timezone-warning.ts`.

### Trip types (`lib/directions/trip-type.ts`)

Each trip has a type, by the modes it combines, not the longest one. Port with its test:

- **No transit:** shared bike or scooter → `bikeshare` / `scootershare`; rideshare; driving; cycling; else walking.
- **With transit:** driving → `parkAndRide`; rideshare → `transitRideshare`; shared → `transitBikeShare` / `transitScooter`; cycling → `transitBike`; else `transitWalking` when walking in motion totals ≥ 15 min, otherwise `transit`.
- Label `directions.tripTypes.<key>`. Icon from `getTripTypeIcon`, coloured by the type's icon mode (`getTravelModeColor`).

**Grouped** (`groupTrips` on, and at least two types present): a full-width muted band per type, in `TYPE_ORDER` (transit, transitWalking, driving, walking, cycling, bikeshare, scootershare, rideshare, transitBikeShare, transitScooter, parkAndRide, transitBike, transitRideshare), each group in rank order. Rows in a section leave out their own type. Port `trip-groups.ts`.

**Empty after the mode filter:** `directions.noTrips`.

**Entrance:** rows fade and lift 10 pt in over 400 ms, each delayed 45 ms × its position (capped at 8). Reduce Motion: fade only, no delay.

### Row text (`TripMeta.vue`)

Under each row's bar (timeline) or chips (list), one line in 11 pt secondary:

- **Lead:** for a trip with a transit leg that has a headsign or direction label, that direction in 12 pt semibold primary text (`directionLabel`, else `directions.toward` "toward {headsign}"). Otherwise the type label in semibold. Preceded by the type icon.
- **Then**, dot-separated: the type label (when the lead was a direction and the type isn't plain transit), the distance (list only), and the cost (`$` + amount to 2 decimals; see *Open questions*).
- The advice line under it is 14c's.

### Timeline view (`TripScheduleList.vue`, `TripScheduleRow.vue`, `TripBar.vue`)

Every trip on one shared time axis, so you can compare when each leaves and arrives.

- **Axis:** pinned under the controls, 28 pt tall, opaque. Ticks from `timeAxisTicks` / `tickIntervalsFor` (`lib/directions/trip-time-axis.ts`, port with its test): labelled ticks 8 pt tall with the clock time in 10 pt monospaced digits, minor ticks 6 pt. A hairline under it.
- **Scale:**
  - Start = the earliest of the response's `earliestStart` and every segment's start; end = the latest of `latestEnd` and every segment's end.
  - Fit: if the longest trip is more than twice the second longest, fit 1.3 × the second longest (capped at the data range); otherwise the whole range.
  - Points per minute = bar width / (fit + max(2, fit × 10 %)), clamped to 1.5–50.
  - Content width covers the whole range plus the same margin. Wider than the sheet → the rows pan horizontally together (no scroll indicator), and the axis pans with them.
- **Row** (12 pt vertical padding, a hairline between rows inset 16 pt):
  - **Left column** (as wide as the widest, right-aligned, pinned while the rows pan): the duration in 16 pt semibold (`formatDurationParts`: value, then the unit in 11 pt), the arrival clock and the distance, each in 10 pt secondary.
  - **Bar** (`TripBar`, 28 pt tall, below):
    - A faint 1 pt baseline.
    - **Rides** (every non-walking segment, or the walk on an all-walking trip): a 6 pt capsule in the line colour (transit) or the mode colour, from its start for its duration, at least 4 pt wide. At its start, the line's bullet for a transit leg with a line name (Transit feature's `RouteBullet`), else a small `SegmentIcon` in the mode colour.
    - **Walks between rides:** a 2 pt dashed track (3 pt dashes, 3 pt gaps) in the secondary colour at 50 %, drawn under the rides. The wait folded onto a walk's end (≥ 30 s) is the bare baseline.
    - **Ends:** matching 10 pt rings, a 1.5 pt secondary stroke over the bar's background.
    - **Live marker** (the guidance strip): what lies past it is veiled at 55 % of the background, under the bullets, which stay full strength. A bullet the marker would cover slides along its ride to 9 pt past the marker (`badgeLeading`), or hides when the ride is too short. Native only; the web still draws ticks and lets the marker cover the bullet.
    - **Scale** (`trip-bar-scale.ts`, port with its test): time-proportional, except each ride is stretched to at least its badge's width (22 pt for one or two characters, else 10 + 8 × length) with 6 pt either side; the rest shrinks.
    - The row text (`TripMeta`) under the bar, pinned to the left edge while the rows pan.
  - **Tap** opens the trip (below).

### List view (`TripListRow.vue`, `TripLegChips.vue`)

- **Row** (16 pt sides, 12 pt vertical): the duration in 18 pt semibold with a 12 pt unit, then on the right the time range (`formatTimeRange`, "3:30 – 3:48 PM"; the first AM/PM is dropped when both share it).
- **Chips** (`tripChips`, port with its test), chevron-separated:
  - Walks: footprints in the walking colour + minutes, consecutive walks merged, walks under 1 min dropped.
  - Transit: the route-type icon, then the line name on a rounded badge in the line colour and text colour (default white; the transit mode colour when the line has none), truncated at 160 pt.
  - Other vehicles: the mode icon in its colour + minutes.
- The row text with the distance.

### Choosing and opening a trip

- **On the map** only the chosen trip is drawn: the lead trip when results arrive. The web also draws a row's trip on mouse hover and leaves it drawn; touch has no hover, so the apps draw the lead trip until a trip is opened (see *Platform differences*).
- **Tap** (`useOpenTrip`): push `/directions/trip/<trip.id>?<the directions query>&sig=<tripSignature>`, then make a snapshot (`POST /directions/snapshots` `{ request: query, trip }` → `{ id }`) and replace the route's query with `pt=<id>` added. 14b reads `sig` and `pt`; in this phase the page is a placeholder that keeps the trip drawn.

## The map

### Trip line (`trip-group.ts`)

One group per drawn trip, id `trip-<tripId>`. Rebuilt only when the set of drawn trips changes; removed with the trips.

**Per segment `i`:**

| Id | Type | Paint |
|---|---|---|
| source `trip-<id>-segment-<i>` | GeoJSON `LineString` from the segment's geometry | `lineMetrics` only with colour-by (14b) |
| `trip-<id>-segment-case-layer-<i>` | line | `line-color` = case colour, `line-width` 8 |
| `trip-<id>-segment-layer-<i>` | line, above the case | `line-color` = main colour, `line-width` 6 |

- Both round join and cap, opacity 1, a constant width at every zoom. Metadata `parchment:band` = `route`.
- **Walking is solid,** in cobalt like every other mode.
- **Colours** (`segment-colors.ts`, `travel-mode-colors.ts`, hex from `lib/color/palette.ts`):

  | Mode | Main | Case |
  |---|---|---|
  | walking | `#00a9ff` | `#0069c2` |
  | driving | `#9588ff` | `#5e48c8` |
  | cycling / biking | `#7ca06a` | `#426330` |
  | transit with no line colour | `#c1a57b` | `#80663e` |
  | motorcycle | `#f86f3b` | `#b12b00` |
  | truck | `#d96553` | `#922315` |
  | anything else | parchment 400 | parchment 600 |

  A transit segment with `lineColor` uses it (a `#` added when missing), and its case is the same colour 12 points darker in HSL lightness (`adjustLightness(main, -12)`).

**Connectors** between segment `i` and `i + 1`, a straight line from the end of one to the start of the next:

| Id | Paint |
|---|---|
| source `trip-<id>-connector-<i>` | two-point `LineString` |
| `trip-<id>-connector-case-layer-<i>` | `#654f2c`, width 6, `line-dasharray [1, 2]` |
| `trip-<id>-connector-layer-<i>` | `#a18559`, width 4, `line-dasharray [1, 2]` |

**In-station walks** (`trip-<id>-station-walks`) are 14c's.

**Position:** the `route` slot, which on the web is just above the transit network, or below the labels when there's none (`slotBeforeId`, `aboveTransitBeforeId`). The apps have no Portolan yet, so the `route` slot resolves to the first overlay or symbol layer. See *Dependencies* for the style export.

**Style reloads** (theme, basemap) re-add the group. With decks on (08), the web sets `line-elevation-profile` on route-band layers so they draw in order among raised lines; trips carry no elevation, so they stay on the ground. The 3D deck route overlay (04b P7) is used by 14e's guidance line; trip lines in this phase don't call it. See *Open questions* for the green deck routes the web draws here.

### Stop markers (`waypoints-layer.ts`, `WaypointMarker.vue`)

- One marker per filled stop, above the trip line.
- **From with no place of its own** (Current location, a dropped point before it's named): a 16 pt circle in the background colour with a 1.5 pt border in the foreground at 60 % and a soft shadow.
- **Every other stop:** a 19 pt plate (`MARKER_PLATE_SIZE`) with the place's icon in its category colour (`place-display.ts`); a point with no place gets `MapPin` on the default category colour.
- **Label** under each, the place's name: 13 pt medium, max 104 pt wide, 1 pt halo (`#FFFFFF` light, `#0D0D0D` dark), centred 23.8 pt below the marker's centre.
- **Dragging** a marker moves that stop (`moveWaypoint`): its place is cleared, the new point is reverse-geocoded and named when the answer arrives, and the trip re-plans.

### Framing (`showTrips`, `tripsBounds`)

When trips arrive, fit the drawn trip's geometry plus every stop:

- **Skip** when those bounds already sit inside the unobstructed map and fill at least half its height or width (`boundsFillView`).
- **Otherwise** fit over 1,000 ms with ease-out-quad, max zoom 19, padding from 10's `calculateFitPadding` with the content sheet at its **settled** height.
- Port `trip-bounds.ts` with its test.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `POST /directions/` | Optional (`optionalAuth`). Premium adds comfort hazards to the response; nothing else changes. Rate limit 60/min per user, or per IP signed out. | Planning |
| `POST /directions/estimates` | `premium:navigation`, else 403 `{message}` | Travel times. Cached 2 min server-side. Walks over 100 km and rides over 300 km are `null`; transit is only estimated between two stops. |
| `POST /directions/snapshots` | Optional; the 16-hex token is the only access control. 30 per hour signed in, 10 per hour per IP signed out; 413 over 384,000 bytes. Snapshots last 30 days. | Opening a trip |
| `GET /search?…&autocomplete=true` | Optional (12) | Stop suggestions |
| `GET /geocoding/reverse?lat&lng&limit=1` | Optional, 120/min | Naming a dropped or dragged stop, and the planned origin |
| `GET /places/details` | 10 | Filling in a stop restored from a link |

Errors are `{ message }`, localised by `Accept-Language`. The server plans each mode on its own: a mode with no engine configured, or that fails, simply returns no trips, so "No routes found" can mean the server has no routing integration (see *Open questions*).

### Types

Mirror `server/src/types/trip.types.ts` (`TripRequest`, `MultimodalTripResponse`, `TripCandidate`, `TripResponse`, `TripSegment`, `RouteInstruction`, `TransitDetails`, `SharedMobilityDetails`, `RouteHazard`, `DepartureProfile`, `SORT_PREFERENCES`), `unified-routing.types.ts` (`TripOption`, `TimelineSegment`), `directions-api.types.ts` (`RoutingPreferences`) and `departure-profile.types.ts` (`TripModeToken`), and the web-only `TripsResponse` in `web/src/types/directions.types.ts`. Decode leniently and keep every field, so 14b–14g don't change the decoder. Note the request's mode is `biking` while reroute (14e) says `cycling`.

### Stored state

| Key | Where | Holds |
|---|---|---|
| `selectedMode` | device | `multi\|walking\|driving\|biking\|transit` |
| `modeMix` | device | the picked modes when two or more |
| `tripView` | device | `timeline` \| `list` |
| `groupTrips` | device | boolean |
| `trip-sort-preference`, `excluded-modes`, `routingPreferences` | device; synced as `navigation.*` once 11b and 14d land | read-only defaults in this phase |

The plan cache, the estimates and the stops live in memory. The stops survive going to the trip page and back, and are cleared when Directions is left otherwise.

## Copy

Both apps reuse the web's keys (Android: `.` → `_`). Every key exists in `en-US.json` and `es-ES.json` unless noted.

| Key | English |
|---|---|
| `directions.title` / `.directions` / `.planRoute` | Directions / Directions / Plan route |
| `directions.from` / `.to` / `.addStop` | From / To / Add stop |
| `directions.currentLocation` / `.useCurrentLocation` | Current location / Use your current location |
| `directions.refresh` / `.findingTrips` / `.noTrips` | Refresh / Finding trips… / No trips found |
| `directions.timezoneOffset` | Times at your destination are {offset} |
| `directions.toward` | toward {headsign} |
| `directions.tripModes.all` / `.walking` / `.cycling` / `.transit` / `.driving` / `.filter` | All modes / Walking / Cycling / Transit / Driving / Modes |
| `directions.modes.*` | Walking / Cycling / Transit / Driving / Rideshare |
| `directions.tripTypes.*` | Bike share, Scooter share, Walking, Cycling, Driving, Rideshare, Transit, Transit and walking, Transit and bike, Transit and bike share, Transit and scooter, Transit and rideshare, Park and ride |
| `directions.sort.*` | Balanced / Shortest / Earliest arrival / Cheapest / Fewest transfers / Least walking / Greenest |
| `directions.view.title` / `.timeline` / `.list` / `.group` | View / Timeline / List / Group by trip type |
| `directions.waypointTime.when` / `.now` / `.nowShort` / `.leaveAtTime` / `.arriveByTime` / `.leaveAfter` / `.arriveBy` / `.today` / `.tomorrow` / `.other` | When / Leave now / Now / Leave {time} / Arrive by {time} / Leave after / Arrive by / Today / Tomorrow / Other |
| `general.clear` / `general.done` / `general.more` | Clear / Done / More |
| `offline.emptyState.title`, `offline.retry` | You're offline / Try again |

**New keys needed** (hard-coded English on the web): "No routes found", "No results found.", and the "Swap" and "Route preferences" titles. See *Dependencies*.

## Components

Files mirror the web's: `views/directions/`, `components/directions/`, `services/directions/`, `stores/directions/`, `lib/directions/`, and the map layers in `components/map/layers/` (iOS) / `components/map/` (Android) beside 10's place selection.

### iOS

- **Sheet:** the content sheet's `NavigationStack` page with a measured `.height(peek)` detent and `.large`. The heading and modes row scroll; the pinned block is a `safeAreaInset(edge: .top)` inside the scroll view, so results scroll beneath it. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Stop fields:** `TextField`s in a grouped container, `.submitLabel(.route)`; suggestions replace the results area while a field is focused (as Maps does), not a popover. The `⋮` is a `Menu`. Reorder with `.draggable` / `.dropDestination` on the marker, or `onMove` if built as a `List`. HIG: [Text fields](https://developer.apple.com/design/human-interface-guidelines/text-fields).
- **Modes:** a custom segmented control (multi-select, which `Picker(.segmented)` can't do) on a `.glassEffect` capsule, each button `.accessibilityAddTraits(.isSelected)` when on. HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Toolbar:** `.bordered` `.controlSize(.small)` buttons; Sort and View are `Menu`s (View with a `Picker(.inline)` and a `Toggle`). HIG: [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons).
- **Trip time:** a sheet with `.presentationDetents([.medium])`: a segmented Leave after / Arrive by, a day row, and `DatePicker(.wheel)` for the time. HIG: [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers).
- **Timeline:** one horizontal `ScrollView` holding every row's bar, with the duration column pinned outside it, and the axis offset by the same scroll position (`onScrollGeometryChange`). The bar is drawn with `Canvas` (ticks, capsules) plus bullet and icon views.
- **Map:** the trip as `MLNShapeSource`s with `MLNLineStyleLayer`s; stop markers as `MLNAnnotationView`s (`isDraggable = true`, drag states drive `moveWaypoint`), since they hold an `ItemIcon` and a label.
- **Location permission:** `CLLocationManager.requestWhenInUseAuthorization()` the first time Current location is needed; the existing `NSLocationWhenInUseUsageDescription` covers it.

### Android

- **Sheet:** the content sheet page; the pinned block is a sticky header in the `LazyColumn` (`stickyHeader`). M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Stop fields:** `OutlinedTextField`s; suggestions replace the results while focused. The `⋮` is an `IconButton` with a `DropdownMenu`. M3: [Text fields](https://m3.material.io/components/text-fields/overview).
- **Modes:** a `MultiChoiceSegmentedButtonRow` would put check marks in; use a connected button group (M3 Expressive [button groups](https://m3.material.io/components/button-groups/overview)) of toggle `IconButton`s so the time can sit under the icon, with All split off by a divider.
- **Toolbar:** `OutlinedButton` / `OutlinedIconButton` at the compact size; Sort and View open `DropdownMenu`s (View with radio items and a checkbox item). M3: [Menus](https://m3.material.io/components/menus/overview).
- **Trip time:** a `ModalBottomSheet` with a `SingleChoiceSegmentedButtonRow`, day chips and a `TimePicker`. M3: [Time pickers](https://m3.material.io/components/time-pickers/overview).
- **Timeline:** one `horizontalScroll` state shared by every row's bar (`Modifier.horizontalScroll(state)`), the axis drawn with the same offset; bars drawn in a `Canvas`.
- **Map:** `GeoJsonSource` + `LineLayer`s for the trip. Stop markers as a `SymbolLayer` with generated images (plate + icon) and `text-field` labels; dragging through a long-press on the marker followed by `OnMapLongClick`/move handling, since Android MapLibre has no draggable annotation view (see *Platform differences*).
- **Location permission:** request `ACCESS_FINE_LOCATION` with `rememberLauncherForActivityResult(RequestMultiplePermissions)` the first time Current location is needed.

## Dependencies (outside the apps)

1. **Router query arrays.** Both route parsers keep only the first value of a repeated query name. Directions needs ordered `wp` and `wpid` arrays; extend `RouteParser.swift` and `RoutePath.kt` (and their tests) so a route can carry `[String]` values, and serialise them back in order.
2. **Style export** (`web/scripts/export-map-styles.ts`): add the `route` slot's static anchor to `metadata["parchment:slots"]` (the first overlay or symbol layer, `belowLabelsBeforeId`), since the apps can't run `aboveTransitBeforeId` until Portolan is ported. Done: `slotAnchors` in `layer-slots.ts` now exports `route` too (`aboveTransitBeforeId`, which on a basemap with no transit resolves to `belowLabelsBeforeId`); `null` on aerial.
3. **Search (12)** for the suggestions and `autocompleteResultToPlace`, `getSearchResultName`.
4. **Place (10)** for the clickable POI layers, `parsePlanetilerOsmId`, `calculateFitPadding`, `fitBounds` and the place service.
5. **Transit bullets:** `RouteBullet` and `lib/transit/transit-bullets.ts` (shape, glyph colour). If the Transit feature hasn't ported them, port them here into `components/transit/bullets/`.
6. **Web i18n:** add keys for "No routes found", "No results found.", "Swap" and "Route preferences" (and use `general.clear` for the mobile Clear item) so the apps have nothing hard-coded. Done: `directions.noRoutes`, `directions.noResults`, `directions.swap`, `directions.preferences.title`; the heading uses `directions.title` and the Clear item `general.clear`.
7. **Location:** when-in-use permission only. Planning needs no background location; 14e extends the same grant into the background during guidance (still no "Always" or `ACCESS_BACKGROUND_LOCATION`).

## Acceptance checks

1. **From a place.** On a café (10), Directions opens Directions with Current location → the café, plans, shows trips and draws the lead trip framed above the sheet. Plan route instead puts the café in From and leaves To empty.
2. **Link.** `--url "/directions?wp=35.2271,-80.8431,Uptown&wp=35.2258,-80.8528,Stadium&mode=walking"` opens with both stops named, Walking selected, and a walking trip.
3. **Write-back.** Changing the mode, sort or time updates the route's query; swapping stops reverses `wp` (and `wpid`).
4. **Suggestions.** Typing "bank of" lists suggestions near the map centre; Current location is first while the field is empty. Picking a row names the stop and plans.
5. **Map tap.** With To empty, tapping a POI fills To with its name; tapping a street fills it with a point that is then named.
6. **Drag.** Dragging the To marker a block re-plans and renames the stop.
7. **Modes.** Walking + Transit plans `multi` with `driving`, `biking` and `bikeshare` excluded, and no all-walking trip is dropped. Transit + Driving drops all-walking trips. All clears the selection.
8. **Travel times.** Premium: each mode shows a time; the selected mode's matches the lead trip; a mode with no route is dimmed. Non-premium: icons only and no estimates request. The place's Directions button shows the same time as the Directions tab for the stored mode.
9. **Time.** Arrive by 9:00 tomorrow sends `arriveBy` on the destination and no `preferredDepartureTime`; the toolbar reads "Arrive by 9:00 AM" with the day; Leave now clears it.
10. **Sort and view.** Cheapest is sent as `sortPreference`; picking Balanced (the default) leaves it out. List and Timeline both render the same trips; Group by trip type adds headed sections only when two types are present.
11. **Timeline.** Trips sharing an axis line up by clock time; a much longer outlier doesn't squash the others; panning moves the bars and axis together while the duration column stays put.
12. **States.** No routing integration: "No routes found". Network off: You're offline with Try again. Destination in another zone: the time-zone notice.
13. **Back from a trip.** Opening a trip and going back shows the same list with no request when under 2 minutes old; after 2 minutes the list refreshes quietly.
14. **Leaving.** Closing Directions removes the line and markers.
15. **Unit tests** cover the ports of `directions-url`, `trip-request` (key and body), `trip-response`, `mode-selection`, `mode-estimates`, `start-motion`, `trip-type`, `trip-groups`, `trip-chips`, `trip-bar-scale`, `trip-time-axis`, `trip-signature`, `trip-bounds`, `plan-cache`, `timezone-warning` and `waypoint-label`, using the web's test cases as fixtures.

## Screenshots

Phone portrait. Web references at 390 × 844 with the same account. Fixed stops in uptown Charlotte: **A** = `35.2271,-80.8431` ("Trade & Tryon"), **B** = `35.2258,-80.8528` ("Bank of America Stadium"), **C** = a point about 8 km away with transit (record at first build). Recorded by the Android build: `35.1531,-80.8296` ("SouthPark"), reached by the CATS 19 bus.

| Name | State | Route |
|---|---|---|
| `light-directions-empty` | Directions with no stops, peek | `/directions` |
| `light-directions-suggestions` | To focused, "bank" typed | `/directions` |
| `light-directions-timeline` | A → C, All modes, half | `/directions?wp=…A&wp=…C` |
| `dark-directions-timeline` | as above, dark | same |
| `light-directions-list` | as above, List view | same, `tripView=list` |
| `light-directions-grouped` | as above, grouped | same |
| `light-directions-walking` | A → B, Walking, map framed | `…&mode=walking` |
| `light-directions-premium-times` | A → C, premium account, mode row with times | `/directions?wp=…A&wp=…C` |
| `light-directions-time-sheet` | trip time sheet open on Arrive by | same |
| `light-directions-loading` | loading (stall the request) | same |
| `light-directions-no-routes` | no routes (two points in the ocean) | `/directions?wp=30,-60&wp=30.1,-60.1` |
| `light-place-directions-time` | the café with the travel time on Directions (premium) | `/place/node/<cafe>` (10's fixture) |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Hover (both):** the web draws a trip on the map when the mouse passes over its row, and reveals swap, locate and clear on hover. Touch has no hover: the apps draw the lead trip until one is opened, show swap always, and put locate and clear in the `⋮` menu as the web's mobile layout does.
- **Suggestions (both):** the web opens a popover under the field; the apps replace the results with the suggestions while a field is focused, as Apple and Google Maps do.
- **Marker drag (Android):** MapLibre Android has no draggable annotation view. Start the drag with a long press on the marker's symbol (hit-tested by `queryRenderedFeatures`), follow the finger, and commit on release.
- **Times (both):** clock times follow the locale and 24-hour setting, as in 10. The web's `formatClock` already follows the locale, but its trip-time sheet and timeline ticks use fixed formats.
- **Distances (both):** follow the units setting from 11.
- **Sheet heights (Android):** Directions keeps peek and full only, so it opens full and the "half" screenshots are taken full. Writing the query back doesn't move the sheet: the content sheet keys its opening height on the view, not the route.
- **Motion (Android):** Directions and the trip page enter and leave on M3's shared axis X ([transitions](https://m3.material.io/styles/motion/transitions/transition-patterns)), with predictive back previewing the page beneath; trip rows and suggestions animate in place with `animateItem()`, and the entrance falls back to a fade with animations off (00c).
- **Colour (Android):** the time-zone notice sits on the tertiary container instead of the web's amber, and the Current location chip on the primary container, so both follow the Wallpaper scheme (00c). Mode, line and category colours stay data colours.
- **Duration units (both):** the web hard-codes "min", "h", "m" and "hr" in `time-format.ts`; the apps read them from the new `directions.duration.*` keys so they translate.
- **Empty answers (Android):** a plan with no trips at all shows "No routes found", as *Results* says; "No trips found" is kept for trips the mode filter removed. The web shows "No trips found" for both.
- **Heading at the origin (Android):** the compass is the rotation vector sensor (`CompassService`), its accuracy the sensor's heading estimate rounded to 5°, else its calibration status as degrees (high 10, medium 25, low 45, unreliable −1), so `compassReliable` drops an uncalibrated reading as the web does. It reads only while something holds the compass (the location dot, or guidance), so a plan made with the dot hidden sends the course alone.
- **Route bullets (Android):** circles and word pills only; curated outlines arrive with the Transit feature.
- **Timeline ticks (Android):** a label that would run into the one before it is left off, keeping its tick, since the 12-hour labels are wider than the gap at short trips.
- **Route band metadata (Android):** trip layers don't carry `parchment:band`, which MapLibre Android layers can't hold; trips carry no elevation, so they stay on the ground either way.
- **Sheet heights (iOS):** Directions has the measured peek (the stop fields under the title), half and full, and opens at half like every content sheet, so the map shows the trip beside the list ([Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets)).
- **Pinned block (iOS):** only the stop fields pin, as a `LazyVStack` section header under the sheet's title, the way Maps keeps its From and To fields; the modes, toolbar and the timeline's axis scroll with the trips. A `safeAreaBar` would also pin them, but text fields inside it never report focus to the view, so suggestions couldn't replace the trips.
- **Presentation (iOS):** the modes row is Maps' row of transport buttons, each mode's time under its icon, on one glass capsule; the toolbar is small bordered buttons with Sort and View as pull-down menus; the time sheet is a `Form` with segmented Leave after / Arrive by and Today / Tomorrow / Other, a date picker for Other and a wheel for the time, with Leave now and Done in its toolbar ([Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls), [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons), [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers)).
- **Reorder (iOS):** with two stops, reordering is the same as Swap, so there is no drag handle on the markers in the fields; 14d adds one with the stops in between.
- **Marker drag (iOS):** stop markers are a symbol layer (badge and name, drawn like the other map markers) rather than `MLNAnnotationView`s, so they sit in the map's own label order. A long press on a marker picks it up, it follows the finger and the stop moves where it's let go, as on Android.
- **Timeline (iOS):** one horizontal `ScrollView` holds the axis and every bar; the duration column, the row text and the type headers are offset by the scroll position so they stay put while the bars pan.
- **Route bullets (iOS):** a circle for one or two characters, else a pill, in the line's colours; curated outlines arrive with the Transit feature.
- **Time-zone notice (iOS):** the system orange on a tinted row, as Maps marks a caution.
- **Empty answers (iOS):** as Android, "No routes found" for a plan with no trips and "No trips found" when the mode filter removed them.
- **Motion (iOS):** Directions and the trip page use the sheet's system push with the edge swipe; trip rows fade and lift in one after another, numbers change with `.contentTransition(.numericText())`, Refresh turns its symbol, and Reduce Motion fades only (00c).

## Known gaps

- Stops in between, per-stop times and arrival points (14d).
- The advice line and crossover tip in the list (14c).
- Offline planning and curated line colours (Offline maps, Transit).
- **iOS: the trip page keeps the route it was pushed with**, so it doesn't see the `pt` token written back once the snapshot answers; 14b should read the query from the router.
- **iOS: a link's stop markers show a plain pin** until the stop's place is looked up.

## Open questions

1. **Hard-coded English.** "Directions" (the heading), "No routes found", "No results found.", "Route preferences", "Edit time", "Set time", "Clear" and "Swap" are literal strings in `Directions.vue` and `WaypointInput.vue`. The apps use keys; the web should too.
2. **"No routes found" hides a missing integration.** With no routing integration configured, `trip.service.ts` returns an empty list rather than an error, so the user sees "No routes found" with no hint that the server can't route. Should the server return an error or a warning?
3. **Hover leaves a trip drawn.** `showTripOnHover` has no mouse-leave reset, so the last trip the pointer crossed stays on the map instead of the lead trip.
4. **Green deck routes.** With decks on, trip lines that cross a bridge are re-drawn on the deck in the deck palette's route green (`deck-palette.ts`), whatever the mode. Guidance recolours them; directions results don't. Should results pass the segment colours too?
5. **Cost is always dollars.** `TripMeta.vue` prefixes `$` and `formatCurrency` forces `en-US`, whatever the currency. The apps format with the trip's currency and the locale.
6. **`multi` sends cycling preferences.** `routingPreferences` for All modes is the biking slice merged over general (`modeKeyForSelected`), so a mixed trip's walking and driving legs ignore their own preferences. Known server limitation per the code comment.
7. **Clock formats differ.** The time sheet uses `h:mm A` / `HH:mm` and the toolbar `MMM D, h:mm A`, fixed; `formatClock` follows the locale. Pick one rule.
