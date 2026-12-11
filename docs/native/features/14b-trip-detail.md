# 14b · Trip page

Tapping a trip in Directions opens its page: how long it takes and when you arrive, a strip of the whole trip, then a timeline of every leg with its streets, turns and warnings. The map recolours a cycling leg by how comfortable it is, or the whole trip by surface or incline. Second of seven Directions phases ([14](14-directions.md)); needs 14.

This phase is the trip as planned. Live transit (the departure board, picking another run, "Leave in 4 min") is [14c](14c-transit-trips.md); Start and Preview are [14e](14e-guidance.md).

It clones:

- `web/src/views/directions/TripDetail.vue`, without the departure board, rebooking, advice, alerts fetch and live-run watcher (14c) and without Start / Preview (14e)
- `components/directions/trip/`: `TripTimeline.vue`, `LegCard.vue`, `LegCardSurface.vue`, `WaypointNode.vue`, `HandoffPill.vue`, `TripStrip.vue`, `TripColorBySelect.vue`, `TripColorLegend.vue`
- `components/directions/ManeuverIcon.vue`, `SegmentIcon.vue`
- `components/transit/trip/TransitLegCard.vue`, static parts only (below)
- `composables/directions/useTripWaypoints.ts`, `useTripShare.ts`
- `services/directions/trip-snapshot.service.ts`
- `lib/directions/`: `trip-timeline.ts`, `trip-stops.ts`, `leg-stretches.ts`, `leg-heads-up.ts`, `maneuver.ts`, `maneuver-icon.ts`, `trip-strip.ts`, `route-profile-colors.ts`, `route-profile-stats.ts`, `route-gradient.ts`, `chart-geometry.ts`, `saved-trip.ts` (`savedTripKey`, the share title), and the rest of `trip-display.ts`
- on the map: colour-by in `trip-group.ts` (`setRouteProfile`, `setSegmentRouteProfile`), `services/layers/markers/trip-stops-layer.ts`, and `trip-instructions-layer.ts` / `InstructionPointMarker.vue` (instruction points)

## Scope

**In this phase:**

1. `/directions/trip/:id`: finding the trip from the list, a `pt` snapshot or a `sig` re-plan; loading, gone and redirect states.
2. The hero: duration, distance, times, cost, Share.
3. The strip: the time-scaled bar, the elevation silhouette, hazard marks, colour by and its legend.
4. The timeline: stops, pickups, place stops, and a card per leg.
5. Leg cards for walking, cycling, driving, shared bikes and scooters: title, context, streets, turns, warnings, hazard counts (premium), the shared-mobility box.
6. Transit leg cards as planned: bullet, direction, get on and off with platform and time, the stops in between, agency, bring-your-bike, the planner's alerts.
7. The map: the trip, its place stops, instruction points, and colour by comfort, infrastructure, surface or incline.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Departure board, picking another run, the advice line, "Moved to the…" note, live delay, "may not run", service alerts and detours, the boarding-position hint, station guidance rows and entrances, tight-change warnings, in-station walks on the map, highlighting your vehicle | 14c | Live data and a 10–30 s clock |
| Start / Go to / Preview | 14e | |
| The onward-leg card ("Then on to…") | 14d | Multi-stop trips |
| The offline-plan notice | Offline maps | |

## What the apps have after 14

- The directions store with the trips, the chosen trip, the request query and `sig`/`pt` on the route.
- The trip line, stop markers and framing.
- `TripOption` decoded with every field; `RouteBullet` (14 dependency 5).

**New in both apps:** the trip page and its components, the snapshot fetch, the share flow, colour-by on the map, place-stop and instruction-point markers, and the `lib/directions` ports above.

## Finding the trip

Route `/directions/trip/:id`, with the directions query (`wp`, `wpid`, `mode`, `sort`, `depart`) plus `sig`, `pt` and `st`.

In order (`TripDetail.vue` `trip`):

1. The id in the store's current trips, else `?st=<id>`: the saved trip's `body.trip` (see *Save*).
2. `?pt=<token>`: `GET /directions/snapshots/<token>` → `{ id, request, trip, createdAt, expiresAt }`; use `trip` as is.
3. `?sig=<signature>`: the store plans from the query (14's `applyUrlState`), and the trip whose `tripSignature` matches is used. The route's `:id` is then replaced with that trip's id (no history entry).

**States:**

- **Loading** while recovering or planning: a skeleton of a 36 pt duration block, two text lines, then three rows of a circle and two lines.
- **Gone** when nothing matches and nothing is loading: `directions.tripPage.gone`, `directions.tripPage.goneBody`, and an outlined **Plan again** (`directions.tripPage.planAgain`, refresh icon) that goes to `/directions` with the same query.
- **Redirect:** if the trip isn't found but the store has trips (the list moved on), go back to `/directions` with the query.

**Leaving** to `/directions` keeps this trip drawn and the list's stops; leaving anywhere else clears the trip (14's `clearTrip`). Colour-by is reset on leave.

## Sheet

- Content sheet (02), opening at half.
- **Peek** is the hero (the web's `SheetStickyHeader` registers as the peek anchor). Measure it as 10 does.
- **Hero pins** at the top while the timeline scrolls.

## Hero

Left:

- **Duration:** under an hour, the minutes in a 36 pt display face then a 22 pt secondary unit; otherwise "`h`h `m`m" with no unit (hard-coded on the web; the apps use `formatDurationParts` units, see *Open questions*). Then the total distance in secondary text.
- **Second line:** `formatClock(start) – formatClock(end)`, then ` · <cost>` when the trip has one (`formatCurrency`, in the trip's currency; see 14 *Open questions* 5). 14c adds "no live times" and "may not run".
- 14c adds the advice line and the switched note beneath.

Right, in a row:

- *(Start / Preview: 14e.)*
- **Share** (ghost icon button, `general.share`): below.
- **Save** (see *Save*).

## Strip (`TripStrip.vue`, `lib/directions/trip-strip.ts`)

A full-width card under the hero:

1. **Silhouette** (44 pt), only when the self-powered legs (walking and cycling) of at least 180 s together climb ≥ 10 m. Built by `elevationSilhouette` from the segments' geometry elevations: 140 samples across the width, smoothing window 5, at least 15 m of vertical range. A fill from 30 % to 0 % opacity under a line, coloured by each leg's line or mode colour, or by the colour-by categories when one is set. Port with `trip-strip.test.ts` and `chart-geometry.test.ts`.
2. **Bar:** 14's `TripBar` across the card with a 22 pt inset each end, the stops drawn as `WaypointNode`s at their caps.
3. **Hazard marks:** small amber triangles at each heads-up hazard's position along the bar (below).
4. **Clock labels:** start on the left, end on the right, and between them the **Color by** menu.
5. **Legend** (`TripColorLegend.vue`) when a colour-by is set: a summary, then a dot and "NN% label" per category.

### Colour by (`TripColorBySelect.vue`, `route-profile-colors.ts`)

- **Menu:** `directions.colorBy.label` with the current value in bold. Options: `directions.colorBy.mode` ("Travel mode"), then each profile at least one leg supports, in this order:

  | Profile | Label | Legs |
  |---|---|---|
  | `stress` | Comfort | cycling |
  | `infrastructure` | Infrastructure | cycling |
  | `surface` | Surface | cycling, walking, driving (but see *Open questions*) |
  | `incline` | Incline | cycling, walking |

- A leg qualifies when it's walking or cycling and has `edgeSegments` (`canColorBy`). Hidden when nothing qualifies. Resets to Travel mode when the trip changes and the profile no longer applies.
- **Categories and colours:** port `route-profile-colors.ts` exactly, with its test. Surface: paved `#7ca06a`/`#426330`, rough `#e97f00`/`#a54100`, gravel or dirt `#f86f3b`/`#b12b00`, path or impassable `#b33c2c`/`#761408`, unknown `#c1a57b`/`#a18559`. Incline by grade: ≥ 8 steep up, ≥ 4 up, ≥ 1 gentle up, > −1 flat, > −4 gentle down, > −8 down, else steep down. Comfort from `bikeSuitabilityColor(score)` (case at 0.35), falling back to `bike_priority`. Infrastructure by facility group. An unknown edge takes the leg's mode colour.
- **Legend summary** (`route-profile-stats.ts`): top share ≥ 90 % → its label; ≥ 65 % → "Mostly x"; exactly two with the second ≥ 25 % → "A & b"; else "Mixed surfaces" / "Varied terrain" / "Mixed comfort" / "Mixed infrastructure". These labels are hard-coded English on the web (see *Dependencies*).
- **Opening a cycling leg** with `edgeSegments` colours that leg by `stress` on the map; closing it clears it. A trip-wide choice wins on the legs it covers.

### Colour by on the map (`trip-group.ts`)

For a coloured segment:

- Its source gets `lineMetrics: true` and both layers swap `line-color` for `line-gradient` (widths stay 8 and 6).
- Gradient: cumulative haversine distance along the geometry; each edge span `startDistance/total … endDistance/total`; gaps take the fallback colour. Each colour change becomes two stops at `boundary ± halfT`, `halfT = min(0.004, (10 m / total) / 2)`. Stops are forced strictly ascending (nudged by 1e-6). Fewer than two stops → a flat fallback colour.
- The case layer uses the categories' case colours.
- Only that segment is rebuilt (`setSegmentRouteProfile(tripId, i, profile)`).
- Port `route-gradient.ts` with its test; the gradient expression is `["interpolate", ["linear"], ["line-progress"], …]`.

## Timeline (`TripTimeline.vue`, `lib/directions/trip-timeline.ts`)

Guidance reuses this timeline and the strip in a live mode (the traveller's segment, progress and transit stage); see 14e's *Live timeline*. Build them so that mode is an input, not a copy.

`tripTimelineEntries` produces, in order: the origin; then for each segment an optional **pickup**, the **segment**, an optional **place stop**, and a **via** stop where `legIndex` changes; then the destination. Port it with its test.

**Rail:** a 2 pt vertical line down the left, each stretch coloured by its segment: the transit line colour, else the mode colour (walking cobalt-500, driving violet-500, cycling forest-500, transit parchment-500, truck compass-500), else the border colour (`railColorAt`, `railStyleAt`).

### Stop rows

- `WaypointNode` (28 pt) on the rail: the place's `ItemIcon`, or a hollow ring for an origin with no icon.
- A compact place row (10b's `PlaceCard`) with the time on the right: the origin shows the trip's start, the destination its end, vias none.
- Missing names fall back to `directions.leg.start` / `directions.leg.destination` (the web's `useTripWaypoints` also hard-codes "Origin", "Destination" and "Stop N"; see *Dependencies*).

### Place stops and pickups (`trip-stops.ts`)

- **Place stop** (a stop the planner added, `segment.end.place`): after a cycling leg, a `HandoffPill` with `directions.leg.handoff.lockUp`; after driving, `directions.leg.handoff.park`; each with the place's label, its summary or type, and the time. Otherwise a plain place row with the time.
- **Pickup** (a vehicle leg right after a walk): a `HandoffPill` with a car or bike icon, `directions.leg.handoff.getIn` ("Get in your {vehicle}") for driving, else `getOn`, the start label and the time.
- On the map, every place stop is drawn with 14's stop marker and its label (`trip-stops-layer.ts`).

### Leg card: walking, cycling, driving, shared (`LegCard.vue`)

For every segment except a transit ride with a line name.

**Header:**

- `SegmentIcon`: a 28 pt circle in the mode colour on the rail.
- **Title** (`legTitle`): `directions.leg.to.<walking|cycling|scooter|driving>` with `{place}` = the docking station, the next stop, `directions.leg.yourVehicle`, the next stop's name, or the next transit leg's boarding stop; without a target, `directions.leg.plain.*`.
- **Right:** the moving time (`formatDurationLong` of the duration minus `waitSeconds`).

**Context line**, dot-separated:

- the personal vehicle's name
- cycling: `directions.leg.comfortable` with the share of edges whose bike priority is `high` or `very_high`
- the climb (≥ 10 m) with a trending-up icon, except driving

**Body**, in order:

1. **Wait:** `directions.leg.wait` ("Wait {minutes} min") when `waitSeconds` ≥ 60, rounded.
2. **Shared mobility box** (bike or scooter share): the station name → the drop-off station; the provider, plus ` · ` `directions.leg.eBike` for electric assist; availability `directions.leg.available.bike` / `.scooter` (plural forms); the fare ("≈ $X" and "$U unlock + $R/min", hard-coded on the web); and **Unlock in {provider}** (`directions.leg.unlockIn`), which opens `unlockUri` when it's a safe link (`safeHref`). This is the only link out of the app on the page.
3. **Heads-up chips** (`leg-heads-up.ts`, port with its test): at most two, one per hazard kind, most severe first then nearest. Each: "N× " when repeated, `guidance.hazards.<kind>`, and ` · ` `directions.leg.hazardAt` ("in {distance}"). Low severity is muted, others amber. Kinds per mode:
   - walking: steps, no_sidewalk, unlit, uncontrolled_crossing, rail_crossing, ford, flood_prone, steep_grade, hazard
   - cycling: dismount (only when pushed ≥ `MIN_DISMOUNT_METERS`), steep_grade, rail_crossing, tram_tracks, tram_crossing, rough_surface, bike_lane_end, steps, ford, unlit, hazard
   - driving: toll, ferry, low_clearance, ford, movable_bridge, flood_prone, icy_bridge, school_zone, hazard

   Not premium-gated; the server already leaves premium comfort hazards out for non-premium users.
4. **Fold** (shown when the leg is ≥ 150 m and has more than one stretch or more than two turns): a footer with `directions.leg.via` ("via {streets}", the two longest named stretches) or the distance, and a chevron in a circle. Tapping expands the stretches.
5. **Stretches** (`legStretches`, port with `leg-stretches.test.ts`): turns grouped by street. Constants: `JOG_METERS` 30, `MIN_STRETCH_METERS` 75, a climb shown at ≥ 4 % over ≥ 100 m, and N/S/E/W prefixes ignored when matching names. Each row:
   - a dot, in the comfort colour on cycling legs
   - the name, else `directions.leg.unnamed.<steps|protected|lane|path|quiet|road|unknown>`
   - the distance
   - a tag: walking `directions.leg.surface.steps` / `.sidewalk`; cycling `directions.leg.surface.*`; driving none
   - `directions.leg.climb` ("{pct}% climb")
   - amber hazard warnings
   - up to two exit turns, each a `ManeuverIcon` and its text
6. **All turns** (`directions.leg.allTurns` / `.hideTurns`): the full instruction list, each a `ManeuverIcon`, its text and distance. A walk that ends at a transit stop replaces its last "arrive" with the station's sign text, else `directions.arriveAtStop`.
7. **Hazard counts** (premium only, `premium:navigation`): "{n} crosswalks · {n} lights" (`guidance.hazardCounts.*`). Walking counts crosswalk and traffic_signals; cycling traffic_signals, stop and crosswalk; driving traffic_signals.

**Maneuver icons** (`maneuver.ts`, `maneuver-icon.ts`, port with their tests): 24 × 24 paths, stroke 2.4, kinds straight, slight, sharp, keep, uturn, roundabout (the exit number in 5 pt), arrive and board; left kinds mirror the right ones; keep-right draws the faint branch at 30 %. Draw them as vector paths on both platforms from the same path data, not system symbols, so they match the web and 14e's banner.

**Instruction points:** each instruction with a coordinate has a point on the map (`trip-instructions-layer.ts`): a 6 pt white circle with a 1.5 pt border in the mode colour (walking `#0089e9`, cycling `#7ca06a`, driving `#7965f0`, transit `#a18559`, truck `#f86f3b`). On the web, hovering a turn or stretch row grows its point to 12 pt with a 2 pt border; the apps do it while the row is pressed (see *Platform differences*).

### Leg card: transit, as planned (`TransitLegCard.vue`)

- **Header:** a line name of 3 characters or fewer is a `RouteBullet` on the rail; longer, the route-type icon filled with the line colour on the rail and the bullet in the title. Interchangeable lines (`routeOptions`) show all their bullets, then an arrow.
- **Direction** (`rideDirection`): `directionLabel` (two lines max), plus `directions.toward` when the headsign differs; else the headsign or the long name. `directions.trainNumber` from the trip's short name.
- **Get on:** the boarding stop's name, `directions.leg.getOn`, ` · ` `directions.leg.platform` when there's a code, and the departure time.
- **Stops in between:** a collapsed row `directions.leg.stops` ("{n} stops") with the ride's duration; expanded, each stop with a small dot, its name and its arrival time.
- **Get off:** the stop, `directions.leg.getOff`, the platform and the arrival time.
- **Footer:** the duration (when there are no intermediate stops), the agency name, and `directions.leg.bringBike` when you carry a bike.
- **Planner alerts** (`transitDetails.alerts`): severe in the destructive colour, warning amber, else muted; header and a three-line description.

## Share (`useTripShare.ts`)

- **Prepare the link before the tap** (the web does this for Safari; the apps do it so the share sheet opens at once): whenever `savedTripKey` changes, `POST /directions/snapshots` `{ request, trip }` → `{ id }`, once per key.
- **Link:** `<web origin>/directions/trip/<trip.id>?<wp, wpid, mode, sort, depart, sig>&pt=<id>`. Also put `pt` on the app's current route.
- **Title:** `library.trips.fromTo` ("{from} to {to}"), else `library.trips.to`, else `library.entities.trips.untitled`.
- **Sheet:** the system share sheet with the link and the title. Cancelling does nothing. Failure: `directions.tripPage.shareFailed`.

## Save

This page owns saving a trip and opening `?st=` ([13e](13e-routes-trips.md) defers both to Directions).

- **Button:** a bookmark icon button after Share (`general.save` / `general.unsave`, filled when saved, selected trait), only with `library:write`. Disabled while saving.
- **Saved?** when a saved trip has the same `savedTripKey` (`lib/directions/saved-trip.ts`: the stops joined by `|`, `#` the signature, `#` the start time in ms).
- **Save:** `POST /library/trips` → id, then `PUT /library/trips/<id>` with `metadataEncrypted` (`{ name }`, the share title) and `bodyEncrypted` (`{ request, trip }`), sealed with 13's record crypto (`deriveCollectionKey(seed, 'trip:<id>' | 'trip-body:<id>')`, record types `trip-metadata` / `trip-body`). **Unsave:** `DELETE /library/trips/<id>`. Errors `library.trips.saveFailed` / `deleteFailed`.
- **`?st=<id>`:** load saved trips (13e's store) and open `body.trip` as is, before trying `pt` and `sig`.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /directions/snapshots/:id` (alias `/directions/trips/:id`, deprecated) | None; 404 when unknown or expired | Opening a shared trip |
| `POST /directions/snapshots` | As in 14 | Share |
| `POST /directions/` | As in 14 | The `sig` re-plan |

Snapshots aren't encrypted: anyone with the link can read the trip, including its stops. That's the web's design; note it in the share sheet's copy only if the web adds it.

**Stored state:** none new. The snapshot token lives in the route.

## Copy

| Key | English |
|---|---|
| `directions.tripPage.gone` / `.goneBody` / `.planAgain` / `.shareFailed` | This trip is no longer available / Departures have moved on since it was planned. / Plan again / Couldn't create a link to this trip |
| `directions.colorBy.label` / `.mode` | Color by / Travel mode |
| `directions.leg.to.*` / `.plain.*` | Walk to {place}, Ride to {place}, Drive to {place} / Walk, Ride, Drive |
| `directions.leg.yourVehicle` / `.comfortable` / `.wait` / `.via` / `.hazardAt` / `.climb` | your {vehicle} / {pct}% comfortable / Wait {minutes} min / via {streets} / in {distance} / {pct}% climb |
| `directions.leg.allTurns` / `.hideTurns` | All {n} turns / Hide turns |
| `directions.leg.surface.*` / `.unnamed.*` | Stairs, Protected bike lane, Bike lane, Path, Quiet street, Shared with traffic, Sidewalk / Stairs, Bike path, Bike lane, Path, Side street, Unnamed road, Unnamed path |
| `directions.leg.handoff.lockUp` / `.park` / `.getIn` / `.getOn` | Lock up your bike / Park / Get in your {vehicle} / Get on your {vehicle} |
| `directions.leg.unlockIn` / `.eBike` / `.available.bike` / `.available.scooter` | Unlock in {provider} / e-bike / {n} bike \| {n} bikes / {n} scooter \| {n} scooters |
| `directions.leg.getOn` / `.getOff` / `.platform` / `.stops` / `.bringBike` / `.start` / `.destination` | Get on / Get off / Platform {code} / {n} stops / Bring your bike on board / Start / Destination |
| `directions.toward` / `.trainNumber` / `.arriveAtStop` | toward {headsign} / Train {number} / Arrive at {stop} |
| `guidance.hazards.*`, `guidance.hazardCounts.*` | the hazard names and counts |
| `library.trips.fromTo` / `.to`, `library.entities.trips.untitled` | {from} to {to} / To {place} / Untitled |
| `general.share` | Share |

## Components

### iOS

- **Hero:** pinned with a `safeAreaInset(edge: .top)` inside the scroll view, glass background once content scrolls under it. Share is a `ShareLink` with a prepared URL (disabled until the snapshot returns, with a `ProgressView` in its place).
- **Strip:** `Canvas` for the silhouette and bar; Color by is a `Menu` with a `Picker(.inline)`.
- **Timeline:** a `LazyVStack` with the rail drawn as a background `Canvas` per row. Folds are `DisclosureGroup`s with a custom style (the footer is the label). HIG: [Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls).
- **Unlock in…** opens through `openURL`, which hands a universal link to the provider's app.
- **Map:** the gradient through `MLNLineStyleLayer.lineGradient` with `MLNShapeSource` option `.lineDistanceMetrics: true`.

### Android

- **Hero:** a sticky header in the `LazyColumn`. Share fires `Intent.ACTION_SEND` through `Intent.createChooser` once the snapshot URL is ready.
- **Strip:** `Canvas`; Color by is an `ExposedDropdownMenuBox` at the compact size or a `DropdownMenu` on a text button.
- **Timeline:** `LazyColumn` items with the rail drawn by `drawBehind`. Folds expand with `AnimatedVisibility`. M3: [Lists](https://m3.material.io/components/lists/overview).
- **Map:** `LineLayer.withProperties(lineGradient(...))` with `GeoJsonOptions().withLineMetrics(true)`.

## Dependencies

1. **14** for the store, the trip types and `RouteBullet`.
2. **10b's `PlaceCard`** for stop rows. If 10b hasn't shipped, a compact name-and-icon row stands in.
3. **Web i18n:** keys for the colour-by profile and category labels and the legend summaries (`route-profile-colors.ts`, `route-profile-stats.ts`), the fare strings in `trip-display.ts`, "Origin" / "Destination" / "Stop N" in `useTripWaypoints.ts`, and "Stop" in `trip-stops.ts`. Done: tabs `directions.colorBy.profiles.<profile>`; categories `directions.colorBy.<profile>.<category>` (`ProfileCategory.labelKey`, `ProfileTabDef.labelKey`) and `directions.colorBy.unknown`; summaries `directions.colorBy.mostly` / `pair` / `mixed.<profile>` (`profileSummary(stats, profile, t)`); fares `directions.fare.estimate` / `unlock` / `perMinute`; stop names `directions.waypointName.origin` / `destination` / `numbered` / `stop`.
4. **Pluralised keys:** `directions.leg.stops` and `directions.leg.allTurns` need plural forms (see *Open questions*). Done: `"{n} stop | {n} stops"` and `"{n} turn | All {n} turns"`, called as `t(key, n)`.

## Acceptance checks

1. **Open.** Tapping a cycling trip in Directions opens its page with the same duration and arrival; the map keeps it drawn.
2. **Link.** A shared link with `pt` opens the exact trip on another device, signed in or out of the same server. An expired `pt` with `sig` re-plans and lands on the matching trip, rewriting the id. With neither matching, Gone shows with Plan again.
3. **Legs.** A walk → bike share → walk trip shows "Walk to <station>", the share box with availability, fare and Unlock in <provider>, a Lock up/dock step, and "Walk to <destination>".
4. **Streets.** A 3 km cycling leg folds to "via Elm St and 5th St"; expanding lists stretches with surface tags and climbs; All turns lists every turn with icons.
5. **Hazards.** A walking leg with steps shows a "Stairs · in 200 m" chip and an amber mark on the strip. A premium account also sees "8 crosswalks · 3 lights"; a non-premium one doesn't.
6. **Colour by.** On a cycling trip, Surface recolours the line on the map by surface with soft 10 m transitions and shows the legend; Travel mode restores it. Opening a cycling leg's card shows comfort colours on that leg only.
7. **Silhouette.** A hilly walk shows the elevation silhouette; a flat drive doesn't.
8. **Transit as planned.** A bus trip shows the bullet, "toward …", Get on with platform and time, "12 stops" expandable, and Get off.
9. **Share.** Share opens the system sheet at once with "<from> to <to>" and a link that opens the same trip on the web.
10. **Unit tests** port `trip-timeline`, `trip-stops`, `leg-stretches`, `leg-heads-up`, `maneuver`, `maneuver-icon`, `trip-strip`, `chart-geometry`, `route-profile-colors`, `route-gradient`, `route-profile-stats` and `saved-trip` (`savedTripKey`) with the web's cases.

## Screenshots

Same stops as 14. Open each from the list, or with `--url` and the `pt` recorded at first build.

| Name | State |
|---|---|
| `light-trip-walk` | A → B walking, half |
| `light-trip-walk-peek` | as above, peek (hero only) |
| `light-trip-cycle-surface` | a cycling trip with Surface selected, legend, map recoloured |
| `dark-trip-cycle-surface` | as above, dark |
| `light-trip-cycle-expanded` | the cycling leg expanded to stretches and all turns |
| `light-trip-bikeshare` | a bike-share trip, the share box |
| `light-trip-transit-static` | a bus trip with stops expanded |
| `light-trip-gone` | an expired `pt` with no `sig` |

## Platform differences

- **Hover (both):** the web grows an instruction point while the mouse is over its row and has no tap action. The apps grow it while the row is pressed (the touch equivalent of hover) and do nothing else. Framing a leg on tap is *Open questions* 4, not built until decided.
- **Duration (both):** the hero uses `formatDurationParts` ("1 h 5 min") rather than the web's hard-coded "1h 5m".
- **Share and Save (iOS):** they sit in the sheet's bar beside Close, as Maps puts a route card's actions, rather than in the hero; the hero holds the duration, distance and times. Share is a `ShareLink` with the link prepared on open; it shows a spinner until the snapshot returns.
- **Turns (iOS):** each turn reads as a Maps route step: the arrow, the distance in bold, then the instruction.
- **Signature match (iOS):** the route keeps its id after a `sig` match instead of replacing it. The app shows no URL, and changing the id would push the page again; the share link still uses the trip's own id.
- **Chart geometry (iOS):** `chartGeometry` isn't ported; nothing on this page draws the elevation chart that uses it.
- **Stop rows (Android):** a compact row (name, type or address, time) stands in for `PlaceCard`, whose Android form is the rich outlined card; the place's icon sits on the rail.
- **Hazard marks (Android):** drawn above the bar whenever a self-powered leg has a heads-up hazard, as this spec lists them; the web draws them only over the elevation silhouette.
- **Walk into a ride (Android):** the closing turn reads `directions.arriveAtStop`; the station's sign text needs 14c's station guidance.
- **Leaving for Directions (Android):** the "list moved on" redirect and Plan again replace the trip page rather than push, so Back doesn't return to a trip that is gone.
- **Framing (Android):** opening the page frames the trip above the sheet with 14's framing when it doesn't already fill the view.
- **Colour by (Android):** Color by is a text button opening a `DropdownMenu` with a check on the current option. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Framing (iOS):** as Android's, opening the page frames the trip above the sheet with 14's framing when it doesn't already fill the view.

## Open questions

1. **Wrong instruction point highlighted.** `LegCard.vue` numbers every instruction, but `trip-instructions-layer.ts` numbers only those with a coordinate, so after one instruction without a coordinate every later row highlights the wrong point. The apps index by instruction and skip the ones without a coordinate.
2. **Plurals.** "{n} stops" and "All {n} turns" aren't pluralised ("1 stops", "All 1 turns"). The apps use plural forms; the web's keys need `|` variants.
3. **Surface never applies to driving.** `PROFILE_TABS` lists driving for Surface, but `canColorBy` only accepts walking and cycling legs, so driving trips never offer it.
4. **No way to frame a leg on touch.** On the web nothing frames a leg or a turn, and the highlight is hover-only, so a phone user can't find a turn on the map. Proposal for both web and apps: tapping a turn or stretch row eases the camera to its point. Not in the apps until the web agrees.
5. **Hard-coded English** in the hero duration, fares, colour-by labels and legend, and the stop fallbacks (see *Dependencies*).
6. **Snapshots are public.** A shared trip is readable by anyone with the token, and the server keeps it for 30 days. Fine for sharing; worth stating in the share UI?
