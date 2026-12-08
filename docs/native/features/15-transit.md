# 15 · Transit

Transit is about 18,000 lines on the web across `lib/transit/**`, `services/transit/**`, `services/layers/features/portolan/**`, `stores/transit/**`, `components/transit/**` and `views/transit/**`. It covers four things:

- the line bullets that every other feature borrows
- the departure board on a stop's place page
- the line page at `/transit/route/:feedId/:routeId`
- the transit network drawn on the map (Portolan), with live vehicles

Other specs deferred their transit parts here:

- 09: drawing the Transit layer group, and `classVisibilityFor`
- 10 and 10b: the transit widget and the station bullets in the place header
- 12: bullets on search suggestions, and `osmForStop`
- 13a: the `transit:*` socket messages
- 13d: recording and opening transit lines
- 14: curated line colours and dimming the network around a trip
- 14c: highlighting your vehicle and dimming the network
- 14g: vehicles and bullets

It ships in seven phases. Each one ships on its own, in order, and each can move into its own file (the suggested name is in the table) when building starts. Until then this file holds all seven.

| Phase | Suggested file | What it adds | Needs | Why it's its own phase |
|---|---|---|---|---|
| **15** | `15-transit.md` | Route bullets, Portolan's curated bullet and stop indexes, and their use in search, recents and directions | 12, 13d, 14 | Every later phase and three earlier specs draw bullets. No map work and no live data. |
| **15b** | `15b-stop-departures.md` | The departures widget and tab on a stop's place page, the station bullets in its header, transfers and nearby lines, service alerts | 15, 10b | Its own data path (`/places/widgets/transit`) and the alerts store that 14c reuses |
| **15c** | `15c-line-page.md` | The line page: header, directions, stop timeline, which stops are served, alerts, following a run, and the line's shape and stops on the map | 15b | Its own route and store. It draws the line with the web's plain overlay, which the web also uses when the network layer is off. |
| **15d** | `15d-live-vehicles.md` | Live vehicles on the map and on the line page's timeline, with the motion model, and your vehicle on a transit trip | 15c (and 14c for trips) | A per-frame animation loop and a 5 s poller |
| **15e** | `15e-transit-network.md` | The transit network on the map: ribbons, ferries, stations, names and bullet strips, the Rail / Bus / Ferry / Other filters, Live vs Full service, and taps on stations | 15, 09 | The renderer. It needs nothing from 15b–15d. |
| **15f** | `15f-network-bullets-3d.md` | Line bullets riding the ribbons (and taps on them that open the line), and the network raised in 3D with the deck view | 15e, 15c | Needs `symbol-anchor-offset` and line elevation render-checked on Android's OpenGL ES first |
| **15g** | `15g-network-focus.md` | The network focusing on what you're looking at: a line page isolates its own ribbon and dims the rest, routes no pyramid covers are drawn, a trip dims or hides the network, and boards fade lines that aren't running | 15c, 15e (and 14c for trips) | Joins the line page and trips to the renderer. It replaces 15c's plain overlay where the network covers the line. |

## How to draw the network (decision)

Port Portolan as **runtime style layers that the app adds and edits, using style properties the Native fork already has**. Don't write a C++ custom layer. The layer and expression definitions come once from the web's own code through the style export, so they are written once, not three times.

### What the web actually does

- `portolan-transit.service.ts` is **not** a WebGL custom layer. It adds and edits ordinary MapLibre `line` and `symbol` layers built from expressions (`lib/transit/portolan/ribbon-layers.ts`, `symbol-layers.ts`, `expressions.ts`).
- **Ribbons** draw straight from Portolan's vector tiles.
- **Stations, markers and line bullets** are read from the tiles with `querySourceFeatures`, given properties computed on the client, and pushed into one GeoJSON source, `portolan-stations` (service:25-42, 1686-1718).
- Its 1,800 lines are **orchestration**:
  - choosing which feed pyramids to mount (`mounts.ts`)
  - hydrating symbols
  - drawing bullet images on a canvas (`images.ts`)
  - measuring glyphs for row wraps
  - isolating a route by rewriting paint
  - building the time and class filters
  - restyling for the theme
  - routing taps

### What the Native fork already has

From `maplibre-native/FORK.md`, *Features*:

| Web fork feature Portolan uses | Where | Native |
|---|---|---|
| Variable `line-offset` along `line-progress` | `TRANSITION_OFFSET` on junction ramps | done, iOS and Android |
| Eased offset on vector tiles, lines clipped rather than clamped | Ramps read straight off the MVT | done, iOS and Android (MVT only; MLT isn't clipped) |
| `symbol-anchor-offset` and `-alignment: map` | `portolan-cats`, `portolan-cat-text` (bullets on the ribbons) | **done on iOS only.** The GL ES shaders are written, but no Android render has been checked. |
| `line-elevation-profile`, `line-depth-occlusion-factor`, `line-pitch-alignment`, elevated draw order, run paths | Ribbons and ghosts in deck view (`elevateLines`) | **done on iOS only** |
| `symbol-height-offset`, per-feature `symbol-height-anchor` | Station symbols in deck view | **done on iOS only** |
| Horizon fade, distant label gamma | Every ribbon and label | done on iOS |
| Isolated collision layers | Not used by Portolan | done |

Every property Portolan writes already parses and draws on iOS.

### Options

| | A. Engine custom layer (C++ in the fork, shared) | B. App-side runtime style layers | **C. B, with layer specs exported from the web (recommended)** |
|---|---|---|---|
| Drawing | Re-implement line tessellation with joins and offset ramps, glyph shaping, symbol placement, elevation, horizon fade and occlusion ghosts inside a custom layer | The engine draws them, as for the basemap. FORK.md's render tests already compare these properties against the web's images. | Same as B |
| Collision with basemap labels | **Lost.** Custom layers don't take part in the symbol collision index, so station names would overprint street and POI labels. | Kept | Kept |
| Taps (`queryRenderedFeatures`) | Lost; you'd need a hit-test API of your own | Native queries on the layer ids | Same |
| Shared code | One renderer for both apps | Each app ports the layer builders (`expressions.ts` alone is 735 lines) | Expressions live once, in the web's TypeScript. Each app ports only the orchestration, which is calls into its own map API anyway. |
| FORK.md porting model | Breaks it: the web fork has no such layer, so there's nothing to port from or test against | Fits it | Fits it |
| Precedent | Decks and tunnels became engine layers (`parchment-decks`, `Map::setDecks`) because **the web draws them as a WebGL custom layer**. Portolan is the opposite case. | 10, 13, 14 draw runtime GeoJSON and style layers this way | 09 already ships basemap data through `export-map-styles.ts` |

### Recommendation: C

1. **Export.** `web/scripts/export-map-styles.ts` writes `portolan-layers.json`, generated by calling the web's own builders.
   - **Builders:** `ribbonLayers`, `symbolLayers` and the expressions they use.
   - **Placeholders** for the parts the app fills at runtime:
     - `{feed}`
     - the source ids
     - the per-class width and opacity `match` from the feed's `style.json`
     - the label ink, halo and font, which come from the basemap
   - **Also exported:** the constants:
     - `OCCLUDED_OPACITY` 0.28
     - `ISOLATION_WIDTH` 2.0, `ISOLATION_THIN` 0.65
     - `NETWORK_DIM_LIGHT` 0.25, `NETWORK_DIM_DARK` 0.42
     - `MAX_MOUNTED` 24, `MAX_KEPT` 40
     - the band steps
     - the `acts` stride (43)
   - **Pure expression functions** (`actsFilterExpr(hour, day)`, `routeFilterExpr(token, at)`, `isolatedPaint`) can't be static JSON. Export them as templates with `{hour}`, `{day}` and `{route}` holes, generated from the web functions at fixed sample values and checked by a test that the substitution reproduces the web output for 20 random inputs.
2. **Each app** ports the orchestration listed in 15e, 15f and 15g against its own map API.
   - **Adding the layers:** since `…-terrain.19` the engine takes style-spec JSON at runtime (native `FORK.md`, *Runtime style JSON*). Fill the placeholders in `portolan-layers.json`, then add the sources with `addSource(identifier:json:)` / `addSourceFromJson` and the ribbon and symbol layers with `addLayer(json:below:)` / `addLayerFromJson` below the network's slot anchor. No typed-layer port of the builders, and no splicing into the style JSON.
   - **Changing them:** isolation, the time and class filters and the theme go through `setLayerProperties(json:forLayerWithIdentifier:)` / `setLayerPropertiesFromJson` with the substituted expression templates, which merges `paint` and `layout` and replaces `filter` in place.
   - **Style reload:** runtime layers are gone after a style load, so re-add the mounted pyramids and the stations source from the style-loaded callback (*Theme*, Restyle).
   - Assert on the returned errors in debug builds: a failure means the exported JSON doesn't parse in Native.
3. **Fork work** is engine-level only. It goes in `maplibre-native` with FORK.md updated in the same pull request:
   - **Before 15f ships on Android:** render-check `symbol-anchor-offset`, line elevation and symbol height offsets on the emulator's OpenGL ES. FORK.md lists them as done on iOS only.
   - **Isolation repaints ramp `line-offset`, which Native treats as a layout change.** In the *Line ext buffer* section, `hasLayoutDifference` includes a changed `line-progress` offset, so every isolate and un-isolate re-lays-out the ramp tiles.
     - Measure it in 15g at the fixture line.
     - If the frame time over 16 ms lasts more than 2 frames on a mid-range Android, add a fork fix. The fix keeps the offset expression's `case` on a feature-state-free paint path, or treats a paint-only change of the outer `case` as a binder update.
     - Don't work around it in the app.
4. **Not in the fork:** a shared C++ "Portolan controller". It would need the app's HTTP auth, router, theme and i18n, and the web has nothing like it to port from.

**Native differences that stay** (see *Platform differences*):

- `getVersion().includes('transit')` is always true natively, so line bullets and eased ramps are always on.
- No engine glyph-advance API: row wraps are measured with the platform's text measurement, using the web's own fallback with its 12 % slack.
- The "tiles changed" check uses the map's idle and source callbacks plus a feature fingerprint, in place of GL JS's private `latestFeatureIndex`.

## What the apps have today

| | iOS | Android |
|---|---|---|
| Route | `AppRoute.transitRoute(feedId:routeId:)`, parsed and built by `RouteParser.swift`, rendered by `views/transit/TransitRouteDetailView.swift` (a placeholder) | `Route.TransitRoute`, `RoutePath.kt`, `views/transit/TransitRouteDetail.kt` (a placeholder titled with the hand-written `R.string.transit_route_title`, which 00b says to replace) |
| Bullets | none (`RouteBullet` appears only in `RecentEntries.swift`) | `components/transit/bullets/RouteBullet.kt` (circle or pill only), `lib/transit/TransitBullets.kt` (hex, luma, glyph colour); used by `TripBar` and `RecentsSection` |
| Recents | transit-line entries show with their bullet; `transitRouteToRecentPlace` not ported | `lib/recents/TransitRouteRecent.kt` |
| Layers | `lib/transit/TransitClassGroups.swift` (selector half), `MapTime.swift` (Monday-first, matching the masks), the Transit chips and appearances in the layers sheet, hidden by `OverlayLayers.drawableTemplates` | `lib/transit/TransitClassGroups.kt`, same |
| Realtime | `RealtimeEvents.swift` lists `transit:vehicles`; no consumer | `RealtimeFrame.kt` parses `transit:vehicles` frames; no consumer |
| Map | runtime GeoJSON, symbol and line layers (10, 14), isolated collision layers wired (`MapCanvas.swift`) | same (`MapCanvas.kt`) |

---

# Phase 15 · Route bullets

A line's bullet (the "B" in an orange circle, the "7" in a purple diamond) is how riders recognise it. This phase draws bullets the way the web does, with Portolan's curated shapes and colours, and puts them where earlier specs left placeholders.

It clones:

- `components/transit/bullets/RouteBullet.vue` (and its test), and `StationRouteBullet.vue`
- `lib/transit/transit-bullets.ts` (`bulletGeometry`, `SHAPE_PAD`, `bulletTextColor`, `orderBullets`), `lib/transit/route-type.ts` (`getRouteBulletLabel`, the mode class of a route type, `getGtfsVehicleIcon`), with their tests
- `services/transit/portolan/portolan-client.service.ts` (`proxyBase`, `ensureRegions`), `portolan-bullets.service.ts` (`feedsAt`, `ensureBulletsAt`, `bulletFor`, `stopBulletFor`, `stopBulletsFor`, `withCuratedLineColors`, `withCuratedTripColors`), `portolan-stops.service.ts` (`ensureStopIndexAt`, `osmForStop`), `lib/transit/portolan/portolan-class.ts`, with their tests
- `lib/recents/transit-route-recent.ts` (`recordTransitRoute`, `transitRouteToRecentPlace`)
- `types/portolan.types.ts` (`PortolanIndexEntry`, `PortolanBullet`)

## Scope

**In this phase:**

1. `RouteBullet` in three sizes and eight shapes, with the web's glyph-colour rule.
2. The curated bullet index (`routes.json`) and stop index (`stops.json`), per feed, chosen by the place's location.
3. Bullets on `transit_route` search suggestions and results, and stop results opening their OSM station (12's deferral).
4. Recording a line in Recents when it's opened (13d's deferral; the line page itself is 15c, so recording waits for it, but the entry builder and its test land here).
5. Curated line colours on planned trips (`withCuratedTripColors`, 14's deferral) and Android's curated outlines in `TripBar` (14's platform difference).

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Bullets drawn on the map | 15e, 15f | Map images, not views |
| Station bullets in the place header | 15b | They need the stop's board to know what's running |

## Bullet (`RouteBullet.vue`, `transit-bullets.ts`)

**Inputs:** `label`, `color` (hex without `#`), `textColor`, `shape`, `size`, `title` (accessibility label).

| Size | Height | Horizontal padding | Glyph |
|---|---|---|---|
| `sm` | 22 | 6 | 12 pt semibold |
| `md` | 26 | 8 | 14 pt semibold |
| `lg` | 34 | 10 | 18 pt semibold |

- **Compact or pill:** a label of 1 or 2 characters is compact (a square box: a circle for `circle`). A longer label is a pill that truncates.
- **Shape:** `circle | square | rounded | notch | diamond | triangle | hexagon | octagon`. Missing or unknown → `circle`.
- **Geometry** (`bulletGeometry`):
  - **Width multiplier** (`SHAPE_PAD`): hexagon 1.18, octagon 1.06, diamond 1.42, triangle 1.6, else 1.
  - **Triangle:** the box is 1.15× taller, and the glyph shifts down by `2.5/14 × h`.
  - **Corner radius:**
    - `rounded`: `4/14 × h`
    - `notch`: top-right corner only, `6/14 × h`
    - a circle that became a pill: `3.5/14 × h`
  - The angular shapes use the polygons at `transit-bullets.ts:244-251`. Port them as paths, not clip images.
- **Fill:** `#color`. With no colour, the theme's primary (see *Open questions* 9).
- **Glyph colour** (`bulletTextColor`):
  - A valid 6-hex `textColor` wins.
  - Otherwise luma `0.299R + 0.587G + 0.114B` > 160 → `#111111`, else `#ffffff`.
  - No colour at all → white.
- **When curated:** a curated colour always comes with `textColor: null`, so the luma rule decides.
- **Finish:** non-clipped shapes get a hairline `white/15%` border and the raised shadow. Clipped shapes get neither.
- **Label fallback** (`getRouteBulletLabel`, for `StationRouteBullet`):
  1. the curated label
  2. else the short name
  3. else a long name of 6 characters or fewer
  4. else the capitalised singular mode word from `place.transit.vehicleType.*`
- **Ordering** (`orderBullets`, default `color` policy):
  1. Group by hex (missing = `888888`), letter groups before number groups.
  2. Natural order inside a group.
  3. The id breaks ties.
  - The `feed` (`route_sort_order`) and `natural` policies port too.

## Curated bullets (`portolan-bullets.service.ts`)

- **Regions:** `GET <server>/proxy/portolan/index.json` → `[{feed, name?, bounds?, maxzoom}]`. Fetched once per session; a failure is an empty list.
- **Which feeds:** `feedsAt(lat, lng)` returns the feeds whose bounds contain the point, smallest area first. A city feed beats a continental one.
- **Index:** `GET <server>/proxy/portolan/<feed>/routes.json` → `{ <tileRouteId>: {label, color?, shape?, mode?} }`.
  - Once per feed per session, sharing in-flight requests.
  - A failure or non-object stores `null` for that feed.
- **`bulletFor(routeId, lat, lng, routeType, name)`:**
  1. Exact id in the covering feeds.
  2. Else the `:<id>` suffix, filtered by the mode class of `routeType`.
  3. Across agencies, the name must agree.
  4. More than one candidate left → `null`.
  - `null` means the GTFS short name and colour in a circle.
- **`ensureBulletsAt(lat, lng)`** must resolve before `bulletFor` answers for that point. Views show the GTFS bullet first and re-render when the index arrives. The web bumps a reactive generation; the apps publish a version counter from the service.
- **Stop index:** `GET .../<feed>/stops.json` → `{ "<feedOnestop>:<stopId>": "node/123" | "way/…" }`.
  - `osmForStop(feedOnestopId, stopId)` gives the OSM station a GTFS stop belongs to.
  - Search's `transit_stop` results and 15b/15c's stop links open `/place/<type>/<id>?complex=1` when it resolves. Otherwise they open `getStationRoute`'s name-and-coordinates route.
- **Curated trip colours** (`withCuratedTripColors`): after planning, each transit segment's `lineColor` is replaced by the curated colour when `bulletFor` resolves at its boarding stop. It runs before the trips reach the store, so the map line, `TripBar` and leg cards agree.
- **Memory only.** All of it resets on server change and sign-out.

## Where bullets appear in this phase

| Place | Size | From |
|---|---|---|
| Search suggestions and results, `transit_route` rows (12) | `md`, replacing `TrainFront` | `bulletFor` at the result's coordinate |
| Recents, transit-line entries (13d) | `md` | the entry's stored bullet (label, colour, shape) |
| Directions `TripBar` and list chips (14) | `sm` | the segment's line name, curated colour, and shape when resolved |

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /proxy/portolan/index.json` | None. Global `/proxy/` tile limiter. JSON is `no-cache`. | Regions |
| `GET /proxy/portolan/<feed>/routes.json` | None | Curated bullets |
| `GET /proxy/portolan/<feed>/stops.json` | None | GTFS stop → OSM station |

- **Server side:** `server/src/controllers/tiles/tile-proxy.controller.ts:223-236` → `portolan-tile-proxy.service.ts` → Barrelman `/tiles/portolan/*`, with Barrelman's key added on the server.
- **Path rule:** paths must match `^[\w\-.~/]+\.(json|mvt)$`.
- **No Barrelman:** without the Barrelman integration everything 501s, and bullets fall back to GTFS.

## Acceptance checks

1. **Shapes.** A debug gallery of all 8 shapes × 3 sizes × compact/pill matches the web's `RouteBullet.test.ts` cases and the web's rendering side by side.
2. **Glyph colour.** Yellow `FCCC0A` draws a `#111111` glyph, blue `0039A6` a white one, and an explicit `textColor` wins unless the colour is curated.
3. **Curated.** At a New York subway station the local 7 is a purple circle and the express 7 a purple diamond, as on the web. At Mexico City a numeral sits in a notched square. With Portolan unreachable, both fall back to GTFS circles without errors.
4. **Search.** Searching "Blue Line" in Charlotte shows the LYNX bullet on the `transit_route` result. A `transit_stop` result opens the OSM station with `?complex=1` when the stop index knows it.
5. **Directions.** A Charlotte transit trip's `TripBar` and map line use the curated LYNX colour on both platforms. On Android the bullet shape follows the curation, not just circles.
6. **Unit tests** port `transit-bullets.test.ts`, `route-type.test.ts`, `RouteBullet.test.ts`'s geometry cases, `portolan-bullets` and `portolan-stops` service tests, and `transit-route-recent`.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-transit-bullet-gallery` | debug gallery, all shapes and sizes | the web's `RouteBullet` story or a test page |
| `dark-transit-bullet-gallery` | same, dark | same |
| `light-search-transit-route` | "Blue Line" suggestions in Charlotte | `/search?q=Blue%20Line` |
| `light-directions-transit-curated` | a transit trip list with curated colours | `/directions?…` (14's fixture A → C) |

---

# Phase 15b · Stop departures

A stop's place page answers "when's the next one?": the lines here, the next runs per direction with live times, alerts, and the lines you can transfer to. It clones:

- `components/place/widgets/TransitWidget.vue`, `components/transit/departures/PlaceTransitCard.vue`, `StopDeparturesTab.vue`, `StationTransfers.vue`, `DepartureTimes.vue`, `RouteHeading.vue`, `RealtimeIndicator.vue`
- the station bullets in `components/place/header/PlaceHeader.vue` (`setPlaceTransitLines`, `:337-364`)
- `composables/transit/useStopBoard.ts`, `useOpenDeparture.ts`, `useTransitClock.ts`, `useTransitAlerts.ts`
- `lib/transit/transit-departures.ts` (`groupDepartures`, `resolveDayLabel`, `formatCountdown`, `DELAY_NOTICE_SEC`), `lib/transit/departure-time.ts`, `lib/transit/station-lines.ts`
- alerts: `components/transit/alerts/` (`ServiceAlerts.vue`, `ServiceAlertRow.vue`, `ServiceAlertNotice`, `ServiceAlertChip`, `ServiceAlertCard.vue`, `ServiceAlertBadge`), `stores/transit/transit-alerts.store.ts`, `lib/transit/transit-alerts.ts`, `alert-query.ts`, `alert-service-overrides.ts` (`filterSkippedDepartures`), with their tests
- types: `server/src/types/place-transit.types.ts` (`TransitStopInfo`, `TransitDeparture`), `transit.types.ts` (`ServiceAlert`, `InformedEntity`, `ServiceAlertsResponse`)

## Scope

**In this phase:**

1. The `transit` widget descriptor, which 10b skips today, renders the departures card in Overview.
2. The Departures tab (`?tab=transit`).
3. The station's lines as bullets in the place header, dimmed when not running.
4. Transfers and nearby lines, each opening their station or line.
5. Service alerts at the stop: disruptions, notices and scheduled changes.
6. Countdown, day labels, live and delay marks, refreshed on a 60 s clock.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Opening a line or a run from the board | 15c | The line page. Until then a heading or time isn't tappable. |
| Publishing the stop's running lines to the map (`portolan.setStopService('place', …)`) | 15g | Needs the network layer |
| Departures offline (`offlineDepartures`) and `offlineMaps.notice.departures` | Offline maps | Reads the offline package |

## Which places get a board

The server decides (`server/src/lib/place/widget-descriptors.ts:89-125`). A place gets a `transit` descriptor (ASYNC, listed first) when either is true:

- it has stored transit info (`onestopId`, `stopId` or `feedId`)
- its OSM tags make it a stop (`isTransitStop`)

**Descriptor params:**

- `lat`, `lng`
- optional `feedId` and `stopId`
- `routeTypes` from the tags
- `name`
- `complex=1` for a rail stop inside a station
- legacy `onestopIds`

The route's own `?complex=1` is added at request time, which 10b already passes through.

## Request (`useWidgets.ts`)

- **Call:** `GET /places/widgets/transit?<descriptor params>[&complex=1][&window=<min>]` → `WidgetResponse { type, data: { value: TransitStopInfo, sourceId: 'barrelman', timestamp }, sources }`.
- **When:** once per place, and again when the place or `complex` changes, cancelling the previous request.
- **No polling** on the web (see *Open questions* 6). The apps match it, but re-fetch when the app returns to the foreground after more than 60 s away.
- **"Show later departures"** re-fetches with `window=1440` and replaces the list.
- **Window defaults** (server, `lib/transit/departure-board.ts`):
  - 180 min, 1,440 expanded
  - `n` = clamp(1.5 × window, 150, 750)
  - at most 10 runs per route and direction, 30 expanded
  - if every stop is empty, the next 5 runs with no time bound

## Grouping (`groupDepartures`)

- **Dropped:** runs more than 1 min past.
- **Route key:** short name, else long name, else id. Routes are ordered by `orderBullets`, not by the soonest run.
- **Direction key:**
  1. `directionLabel` (the platform sign)
  2. else `headsign`
  3. else `direction`
  4. else `place.transit.unknownDirection`
- **Order in a direction:** soonest first, unknown times last. `hasRealtime` if any run is live.
- **Day labels** (`resolveDayLabel`), in the **stop's** time zone, only on the first run of each new day:
  - tomorrow's date → `place.transit.tonight` if the run's `serviceDate` is today, else `place.transit.tomorrow`
  - 2–6 days → short weekday
  - beyond → month and day
- **Countdown** (`formatCountdown`):
  - unknown → empty
  - with a day label → `{dayLabel} {time}`
  - ≤ 0 → `directions.departure.now`
  - < 60 min → `directions.departure.minutes`
  - < 120 → `directions.departure.hoursMinutes` / `.hours`
  - else the clock time
  - Minutes truncate, as the stop board does (see *Open questions* 5).
- **Alert filter:** runs an in-effect alert says skip this stop are removed (`filterSkippedDepartures`).

## Widget card (`PlaceTransitCard.vue`)

1. **Title:** `place.transit.departures` with a chevron. It selects the Departures tab.
2. **Per route:**
   - **Heading:** `StationRouteBullet` + long or short name.
   - **Per direction, one row:**
     - the headsign
     - then up to **3** times (`DepartureTimes`), comma-separated
     - the first time in green when it's within 1 min
     - each live run marked by a `RealtimeIndicator`
3. **Empty:** `place.transit.noUpcomingDepartures`.
4. **Below:** `StationTransfers`, then the attribution line (new key, see *Copy*).

## Departures tab (`StopDeparturesTab.vue`)

Registered as tab id `transit`, label `place.transit.departures`, order 10. Top to bottom:

1. **Stop code:** "Stop ID: {code}" when `stop.code` is set (new key).
2. **Closed for today:** `place.transit.noMoreToday` when every direction's first run has a day label.
3. **Alerts:** `ServiceAlerts` titled `place.transit.alerts.atThisStop`, with query `{feedId, stopIds:[stopId, parentStation?], routeIds: every route on the board, includeUpcoming: true}`.
4. **Per route:**
   - The heading, with a `ServiceAlertBadge` for the route's worst alert.
   - **Per direction:**
     - Row 1: the headsign plus the next 2 runs (countdown, else clock), the first green within 1 min.
     - Row 2: runs 3–8 as muted clock times, then "+{n} more" (new key).
5. **Show later departures:** `place.transit.showLaterDepartures`, or `place.transit.loadingMore` while fetching. Shown when `hasMore`.
6. **Empty:** a clock icon, `noUpcomingDepartures` and `checkBackLater`.
7. **Footer:**
   - `StationTransfers`
   - "Operated by {agency}" (new key), linked when the agency URL is safe
   - `place.transit.viewOnTransitland` opening `https://www.transit.land/stops/{onestopId}` in the in-app browser

## Transfers (`StationTransfers.vue`)

- **Transfers** (`place.transit.transfers`):
  - One block per `transferStations[]` entry: the station name (opens that station), then its own board at 2 runs per direction.
  - Then lines with `via: 'transfer'` that no board covers, as bullet rows without times.
- **Nearby** (`place.transit.nearby`): lines with `via: 'nearby'` by distance, with the distance formatted in the app's units (see *Platform differences*).
- **Bullets** are tappable only when `feedId` is known (15c).

## Header bullets (`PlaceHeader.vue`)

- **Which lines:** the station's own lines (`via: 'station'`), as `StationRouteBullet`s in `orderBullets` order under the name.
- **Dimmed** (40 % opacity, desaturated) when the board was read and the line has no run.
- **Accessibility label:**
  - dimmed: `place.transit.notInServiceNamed`, or `notInService` when there's no name
  - otherwise `place.transit.openRouteDetail`
- **Tap:** opens the line (15c) when `feedId` is known.

## Realtime indicator (`RealtimeIndicator.vue`)

- **Live mark:** a small broadcast mark beside a live time.
- **Delay:** "N min late" (`directions.departure.late`, red) or "N min early" (`.early`, sky). Shown when `|delay|` ≥ 60 s (`DELAY_NOTICE_SEC`).
- **Cancelled runs:** the place board can't show them, because the widget type drops `cancelled` (see *Open questions* 16).

## Service alerts (`ServiceAlerts.vue`, `transit-alerts.ts`)

**Fetching:**

- `GET /transit/alerts?feedId&routeIds&stopIds&tripIds&includeUpcoming=true`.
- **Cache** (`transit-alerts.store.ts`):
  - Cached by `alertQueryKey` (`feedId|routes|stops|trips|u`, ids sorted) for 60 s.
  - In-flight requests are shared, and failures are cached as empty.
  - A query with no route, stop or trip ids isn't sent.
  - 14c reuses this store.

**Ranking:**

- **Rank:** SEVERE 3, WARNING 2, INFO 1. With no severity, the effect decides:
  - NO_SERVICE → 3
  - SIGNIFICANT_DELAYS, REDUCED_SERVICE, DETOUR, STOP_MOVED → 2
  - else 1
- **Tone:** ≥ 3 severe (red), 2 warning (amber), else info.
- **Label:** `place.transit.alerts.effect.<EFFECT>`, else the severity word, else `alerts.title`.
- **In effect:** by active periods; none means in effect. **Unlike the web, re-evaluated on the 60 s clock** (see *Open questions* 7).
- **Sort:**
  - In effect: by rank, then newest posted.
  - Upcoming: soonest start, then rank.
- **Matching** (`alertsFor`): only the dimensions the caller supplies are checked. Pass `parentStation` with every stop, since alerts name stations.

**Three tiers** (nothing when there are no alerts):

1. **Disruptions** (in effect, not info): full-width tinted rows.
   - Icon, effect label and `when`, the header clamped to 2 lines.
   - Expand into the full card below.
2. **Notices** (in effect, info): one line each, "label · when — header".
   - After 3, the rest fold behind `alerts.moreNotices` / `alerts.showLess`.
3. **Scheduled:** a quiet toggle `alerts.scheduledCount` opening a horizontal row of 190 pt chips.
   - Each chip: icon, label, `when`, the header in 2 lines.
   - The chosen one's card opens under the row.

**Shared behaviour:**

- **One open at a time.**
- **`when`:**
  - in effect: `alerts.untilTime` only when it ends within an hour
  - upcoming: the clock time today, `alerts.tomorrow`, the short weekday within 7 days, else month and day
- **Card:**
  - the header in the tone colour, and the description with its line breaks kept
  - footer: category; `alerts.postedAt` (with the year if not this year), else `startsAt` / `inEffectSince` / `until`; then `alerts.moreInfo` opening the URL in the in-app browser

## Native design

**iOS** (Apple Maps transit station card; HIG [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls)):

- **Departures in Overview:** an inset-grouped section headed "Departures" (`.title3.bold()`, with a trailing chevron to the tab), one row per route and direction, as Maps lists them.
  - **Row:** leading `RouteBullet` (`md`), the headsign in `.body`, and the direction's line name in `.subheadline` secondary when it differs.
  - **Trailing:** the next time large (`.title3.monospacedDigit()`) with the following ones in `.subheadline` secondary.
  - **Live times** are green with a small `dot.radiowaves.up.forward` symbol, as Maps marks real-time.
  - **Motion:** times change with `.contentTransition(.numericText())`.
  - **Height:** rows are 44 pt minimum.
- **Departures tab:** the same rows, grouped by route under plain section headers, with row 2's later times as a secondary line. "Show later departures" is a borderless button at the end.
- **Alerts:**
  - Disruptions are rows with a tinted `exclamationmark.triangle.fill`, expanding in place with a `DisclosureGroup`.
  - Notices are compact secondary rows.
  - Scheduled changes are a horizontal `ScrollView` of rounded cards with `.scrollTargetBehavior(.viewAligned)`.
- **Header bullets:** a wrapping row under the name. Dimmed bullets use `.opacity(0.4)` + `.saturation(0.5)`.
- **Motion:** expansion uses `.animation(.smooth)`; "Show later departures" inserts rows with the list's own animation.

**Android** (Google Maps station sheet; M3 [Lists](https://m3.material.io/components/lists/overview), [Cards](https://m3.material.io/components/cards/overview)):

- **Departures in Overview:** a section with a `titleMedium` header and a `TextButton` "Departures" chevron to the tab.
  - **Row:** leading bullet, headsign in `bodyLarge`, trailing next time in `titleMedium` with later ones in `bodySmall`.
  - **Live times** are green (the palette's open colour) with a pulsing `sensors` mark, as Google Maps marks live times.
  - **Height:** rows 48 dp (parity step 4).
- **Departures tab:** route groups separated by `HorizontalDivider`s.
- **Alerts:** disruptions are `ListItem`s on `errorContainer` / a tertiary-container amber, expanding with `AnimatedVisibility`; scheduled changes are a `LazyRow` of `OutlinedCard`s.
- **Header bullets:** a `FlowRow` under the name.
- **Motion:** rows animate with `animateItem()`, and number changes use `AnimatedContent` with a vertical slide.
- **Colour:** every surface is a theme role. Line colours are data colours (00c).

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /places/widgets/transit?lat&lng[&feedId&stopId&routeTypes&name&complex&limit&window&onestopIds]` | Session optional (`getSession`), 300/min per client | The board. 400 for an unknown type, 500 on failure. |
| `GET /transit/alerts?feedId&routeIds&stopIds&tripIds&includeUpcoming` | `optionalAuth`; `transit` limiter 300/min; API tokens need `trips:read`. `Cache-Control: max-age=60` | Stop alerts |

**Types:**

- `TransitStopInfo`: `stop`, `routes[]` with `via` and `distanceM`, `departures`, `transferStations[]`, `windowMinutes`, `hasMore`, `parentStation`, `feedId`, `onestopId`, `agency`.
- `TransitDeparture`: `departureAt`, `arrivalAt`, `scheduled*`, `serviceDate`, `timezone`, `delay`, `realTime`, `headsign`, `direction`, `directionLabel?`, `trip{…}`, `route{…}`, `agency?`.
- `ServiceAlert`: `id`, `feedId`, `cause`, `effect`, `severity`, `header`, `description?`, `url?`, `category?`, `planned?`, `postedAt?`, `updatedAt?`, `activePeriods`, `informedEntities`.

Decode leniently.

**Stored state:** none. The alerts cache is memory only.

## Copy

All in both locales unless noted.

| Key | English |
|---|---|
| `place.transit.departures` | Departures (**missing in Spanish**) |
| `place.transit.unknownDirection` / `.noUpcomingDepartures` / `.checkBackLater` | Unknown direction / No upcoming departures available / Check back later or visit the transit provider's website |
| `place.transit.tonight` / `.tomorrow` / `.noMoreToday` | Tonight / Tomorrow / No more service today |
| `place.transit.showLaterDepartures` / `.loadingMore` | Show later departures / Loading… |
| `place.transit.transfers` / `.nearby` / `.transfer` / `.notRunning` | Transfers / Nearby / transfer / not running now |
| `place.transit.notInService` / `.notInServiceNamed` / `.openRouteDetail` | Not running now / {name} isn't running now / Show {name} |
| `place.transit.vehicleType.<tram\|subway\|rail\|bus\|ferry\|vehicle>` | tram \| trams, … (**missing in Spanish**) |
| `place.transit.viewOnTransitland` | View on Transitland |
| `place.transit.alerts.*` (`title`, `atThisStop`, `untilTime`, `tomorrow`, `scheduledCount`, `moreNotices`, `showLess`, `moreInfo`, `postedAt`, `inEffectSince`, `startsAt`, `until`, `effect.*`) | as the web |
| `directions.departure.now` / `.minutes` / `.hours` / `.hoursMinutes` / `.late` / `.early` | now / {n} min / {h}h / {h}h {m}m / {n} min late / {n} min early |
| **New:** `place.transit.stopCode` | Stop ID: {code} |
| **New:** `place.transit.moreRuns` | +{n} more |
| **New:** `place.transit.operatedBy` | Operated by {agency} |
| **New:** `place.transit.providedBy` | Transit information provided by {agency} |

The new keys replace the web's hard-coded English (`StopDeparturesTab.vue:153,216,258`, `PlaceTransitCard.vue:262`, `transit-departures.ts:248-253`). See *Dependencies*.

## Acceptance checks

1. **Board.** Charlotte Transportation Center (fixture `station`) shows the card in Overview with the LYNX and bus lines, up to 3 times per direction, live times marked, and countdowns that tick down each minute without a refetch.
2. **Tab.** The Departures tab shows two rows per direction, "+N more", and Show later departures loads the 24 h window.
3. **Night.** With the device clock injected at 01:30 local, a line whose next run is tomorrow morning shows "Tomorrow 05:12" and the closed-for-today banner when every direction is labelled.
4. **Alerts.** With a fixture alert response (NO_SERVICE in effect, an INFO notice, two scheduled changes), the tiers, tones, folding and one-open-at-a-time match the web. An alert that ends in 30 min shows "Until …".
5. **Header.** The station's own lines are bullets under the name. A line with no runs on the board is dimmed with the "isn't running now" label.
6. **Foreground.** Returning to the app after 2 minutes refetches the board.
7. **Unit tests** port `transit-departures.test.ts`, `transit-alerts.test.ts`, `alert-service-overrides.test.ts`, `transit-alerts.store.test.ts`, `ServiceAlerts.test.ts` and `ServiceAlertCard.test.ts`'s logic cases, with an injectable clock and zone.

## Screenshots

**Fixtures** (record ids at first build, shared with the web):

| Fixture | Needs | Id |
|---|---|---|
| `station` | a rail station with several lines and transfers | Charlotte Transportation Center / CTC-Arena (LYNX Blue Line + Gold Line + buses) |
| `bus-stop` | a single bus stop with a code | a CATS stop in uptown |
| `alerts` | a stop with alerts; use a recorded fixture response if none are live | NYC subway station (MTA feeds carry alerts) |

| Name | State | Web route |
|---|---|---|
| `light-stop-overview` | `station`, half, Overview | `/place/<type>/<id>?complex=1` |
| `dark-stop-overview` | same, dark | same |
| `light-stop-departures-tab` | `station`, full, Departures tab | `…?complex=1&tab=transit` |
| `light-stop-bus` | `bus-stop`, Departures tab with stop code | `/place/node/<id>?tab=transit` |
| `light-stop-alerts` | `alerts`, tiers, one disruption expanded | `/place/<type>/<id>?tab=transit` |
| `light-stop-empty` | a stop at night with nothing running | as recorded |

---

# Phase 15c · Line page

Tapping a line's bullet opens its page: the line's name and colour, its stops in order, which are served right now, alerts on the line, and, when you follow a run, that run's times at each stop. The map shows the line and frames it. It clones:

- `views/transit/TransitRouteDetail.vue` (query params)
- `components/transit/routes/TransitRouteDetailPanel.vue` (without the live-vehicle parts, which are 15d)
- `stores/transit/transit-route.store.ts` (route, directions, served stops, trip stop times; vehicle polling is 15d)
- `lib/transit/served-stops.ts`, `route-projection.ts` (`interpolateAlongStops`, `timetablePosition`), `alert-service-overrides.ts` (`alertServiceOverrides`, `alertStopSkips`), `station/station-walks.ts` (not used here; 14c), with their tests
- `server/src/lib/transit/service-window.ts` (constants only)
- the plain overlay branch of `services/layers/features/route-isolation.service.ts` (shape and stop circles, fit bounds)
- types: `RouteDetail`, `RouteDetailStop`, `StopTransferRoute` (`types/transit.types.ts`, from Barrelman `route-detail.service.ts:50`)

## Scope

**In this phase:**

1. The route `transit/route/:feedId/:routeId` with `?direction=`, `?trip=` (and `?vehicle=`, read here and acted on in 15d).
2. Opening it from: bullets on the place header, the board's route headings, transfer and nearby bullets, the line page's own transfer bullets, search results and recents.
3. Opening a run from the board (headsign or time → `?trip=`).
4. The page: header, direction switcher, alerts, stop timeline with transfer bullets, served-stop filtering, the followed run's times.
5. The map: the line's shape trimmed to the served span, stop circles, framing; cleared on close.
6. Recording the line in Recents.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Vehicle picker, vehicles on the timeline and the map | 15d | Live polling and motion |
| Drawing the line as the network's own ribbon, with the rest dimmed | 15g | Needs 15e |
| The Departures and headway section (`:579-594`) | — | Unreachable on the web (see *Open questions* 1). Not built until the web passes a departure context. |

## Opening (`TransitRouteDetail.vue`)

- **Keyed by** `feedId/routeId`. Tapping another line's bullet on the page pushes a new page; it doesn't replace this one.
- **`?direction=0|1`** is restored at once.
- **`?trip=<id>`:**
  - Waits for the route, then follows that run and turns the direction to match it (`tripDirection`).
  - The apps give up after 30 s, as the web's `?vehicle=` does (see *Open questions* 13).
  - It is ignored when `?vehicle=` is set.
- **Writing back:** choosing a direction or a run writes it back with a replace, not a push.
- **Sheet:** the content sheet, opening at half. Leaving the page clears the store and the map.

## Load (`openRoute`)

1. `GET /transit/route-detail?feedId&routeId` → `RouteDetail`.
   - Guarded by a generation counter so a stale response is dropped.
   - `Cache-Control: max-age=3600`.
2. Record in Recents (`recordTransitRoute`), with the curated bullet when known.
3. `ensureBulletsAt` and `ensureStopIndexAt` at the first stop.
4. `GET /transit/service-at-stops?feedId&stopIds=<every stop>` → `{ running: { <stopId>: routeId[] }, feedOnestopId? }`.
   - A missing stop means unknown; an empty array means nothing is running.
   - The server fans out to at most 120 stops with 8 workers.
5. `GET /transit/alerts?feedId&routeIds=<routeId>&includeUpcoming=true`.

**States:**

- **Loading:** a spinner, and skeleton rows in the timeline.
- **Not found:** a 404 shows "Route not found" (new key, see *Copy*).
- **Error:** any other failure shows the offline or unavailable state with **Try again**. The web shows "Route not found" for every error (see *Open questions* 2).

## Header

- **Bullet:** `RouteBullet` `lg`, from `bulletFor(routeId, firstStop, routeType, shortName)`, else the GTFS short name and colours.
- **Title:** the long name, else the short name, on one line.
- **Subtitle:**
  - the active direction, when there's at most one direction
  - otherwise the agency name; the web fetches it but never shows it (see *Open questions* 10)
- **Fallback colours:** route colour, else the foreground; text colour, else the background.

## Directions (`store.directions`)

- **Labels:** from the departure context when there are 2 or more headsigns (never on the web today). Otherwise "To {last stop}" / "To {first stop}" (new key `place.transit.toStop`).
- **Shown** only when there are 2 directions. The second reverses the stop list.

## Alerts

`ServiceAlerts` (15b) titled `place.transit.alerts.onThisLine`. The in-effect alerts also feed `alertServiceOverrides` and `alertStopSkips`, which change which stops are served (below).

## Stops (`servedRouteStops`, `served-stops.ts`)

**Which stops are listed:**

- A stop is **dropped** only when its board was read and doesn't name this line.
- An alert **"serve"** (`MODIFIED_SERVICE`, `ADDITIONAL_SERVICE`, from an entity naming both route and stop) adds a stop only when two conditions hold:
  - it's within 300 m of the shape
  - it's between stops the boards confirm
- An alert **"skip"** (`NO_SERVICE`, `DETOUR`) removes the stop anywhere.
- Matching uses the stop id or its parent.
- If nothing survives, the full list is shown.

**Timeline, titled `place.transit.stops`:**

- **Spine:** a 3 pt line in the route colour.
  - It runs from the first dot to the last, through every stop's dot centre (12 pt below each row's top).
  - In 15d, the part behind a selected vehicle turns muted.
- **Dots:** 9 pt, or 11 pt for the first and last stops. Passed stops get a muted fill and border.
- **Row:**
  - The stop name, first and last in bold. Tapping it opens the stop's place page (`osmForStop`, else `getStationRoute`, with `?complex=1`).
  - Then the transfer bullets (`stopBulletsFor(stop.routes, stop)`, `sm`), dimmed when that line isn't running there.
  - Each bullet's accessibility label is the name plus ` — ` `place.transit.transfer` and/or `place.transit.notRunning`.
  - Tapping a bullet opens that line.
- **Followed run:**
  - When a run is followed, `GET /transit/trip-stops?feedId&tripId` fills a time per stop, keyed by stop and parent.
  - Each row shows the time in the locale's short style; past times are muted.
  - The row `place.transit.followedRun` ("To {destination}") or `followedRunUnknown` sits above the list, with a close button (`place.transit.stopFollowing`) that clears `?trip=`.
- **Timetable marker:** with no live vehicle (15d), the run's estimated position is drawn on the spine from its timetable (`timetablePosition`), refreshed every 10 s.

## The map (plain overlay)

- **Where it's drawn:** in the `route` slot above the network, or below labels when there's none (14's slot anchor).
- **Shape:** source `transit-route-overlay` from `coordinates` (or the stops in order when `null`), cut to the span of served stops (`runningSlice`). Line layer in the route colour, width 4, round caps and joins, with a 2 pt case darker by 12 % lightness.
- **Stops:** circles, radius 4, white fill, 2 pt stroke in the route colour; the first and last stops radius 5.
- **Framing:** fit the served stops with padding 40 and max zoom 15 over 800 ms, against the content sheet at half (10's padding rule).
- **Cleanup:** cleared when the page closes, and re-added on a style reload.

## Native design

**iOS** (Apple Maps transit line card; HIG [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers)):

- **Navigation title:** the line's name, `.inlineLarge` like the place view, with the `lg` bullet as the leading header element.
- **Direction switcher:** a segmented `Picker` with the two labels when they fit. Otherwise a `Menu` button "To {stop}" with a `chevron.up.chevron.down`, as Maps switches a line's direction.
- **Stops:** a plain list with no separators: a leading 28 pt column with the spine and dots drawn in a `Canvas`, then the name in `.body`, transfer bullets in a trailing flow, and times trailing in `.subheadline.monospacedDigit()`.
- **Entry and exit:** opened from a bullet, it zooms out of the bullet (`.navigationTransition(.zoom(sourceID:in:))`). Opened from search or recents, it zooms from the row (00c). Back is the system pop.

**Android** (Google Maps transit line sheet; M3 [Lists](https://m3.material.io/components/lists/overview), [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview), [Menus](https://m3.material.io/components/menus/overview)):

- **Header:** a `TopAppBar`-style row with the `lg` bullet, the name in `titleLarge` and the subtitle in `bodyMedium` `onSurfaceVariant`.
- **Direction switcher:** a `SingleChoiceSegmentedButtonRow`, or an `ExposedDropdownMenuBox` when the labels are long.
- **Stops:** a `LazyColumn` with a spine drawn by `drawBehind`, 48 dp rows, and transfer bullets in a `FlowRow`.
- **Entry and exit:** shared axis X in and out, with predictive back (00c). From a search or recent row, a container transform.
- **Colour:** the spine and dots use the line's data colour; passed parts use `outlineVariant`.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /transit/route-detail?feedId&routeId` | `optionalAuth`, `transit` 300/min, `trips:read` for tokens. `max-age=3600` | The page |
| `GET /transit/service-at-stops?feedId&stopIds` | same, `no-cache`. 400 when either param is missing | Served stops |
| `GET /transit/trip-stops?feedId&tripId` | same, `no-cache` | The followed run's times |
| `GET /transit/alerts?…` | as 15b | Line alerts |

- **Barrelman:** every one passes through `requestBarrelman` to Barrelman's `/transit/*`, with a 10 s timeout.
- **Errors:** upstream errors keep their status as JSON. Without Barrelman, the server returns 501.

**Stored state:** the recents entry (13d). Everything else is memory only.

## Copy

| Key | English |
|---|---|
| `place.transit.stops` / `.transfer` / `.notRunning` | Stops / transfer / not running now (`stops` **missing in Spanish**) |
| `place.transit.followedRun` / `.followedRunUnknown` / `.stopFollowing` / `.followRun` | To {destination} / This {type} / Stop following / Follow this run (**missing in Spanish**) |
| `place.transit.alerts.onThisLine` | Alerts on this line |
| **New:** `place.transit.toStop` | To {stop} |
| **New:** `place.transit.routeNotFound` | Route not found |
| `place.unavailable.*`, `offline.*` | as 10 |

## Acceptance checks

1. **Open.** Tapping the LYNX Blue Line bullet on the `station` fixture opens its page. The bullet, name, two directions and all stops are shown, and the map draws the line and frames it above the sheet.
2. **Direction.** Switching direction reverses the stops and writes `?direction=1`. Reopening the URL restores it.
3. **Served stops.** With a fixture `service-at-stops` that leaves two stops unnamed, those stops are dropped. With a fixture NO_SERVICE alert at a stop, that stop is dropped, and the map's shape is trimmed when it was an end.
4. **Follow a run.** Tapping a time on the board opens the line with `?trip=`. The direction matches, every stop shows a time, past ones muted. Close clears it.
5. **Transfers.** A transfer bullet opens that line as a new page. Back returns to the first.
6. **Errors.** A 404 shows Route not found; network off shows Try again, which loads once back online.
7. **Recents.** The line appears in Recents with its bullet and reopens the page.
8. **Unit tests** port `served-stops.test.ts`, `route-projection.test.ts` (the parts used here), `transit-route.store.test.ts` (directions, served stops, trip direction, stop-time keying), and `TransitRouteDetailPanel.test.ts`'s logic.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-line-page` | Blue Line, half | `/transit/route/<feedId>/<routeId>` |
| `dark-line-page` | same, dark | same |
| `light-line-page-full` | full, transfer bullets visible | same |
| `light-line-direction` | direction 1 | `…?direction=1` |
| `light-line-followed-run` | following a run | `…?trip=<tripId>` |
| `light-line-not-found` | 404 | `/transit/route/x/y` |

---

# Phase 15d · Live vehicles

Trains and buses move on the map while you look at their line or ride them. It clones:

- `services/layers/features/transit-vehicles-layer.ts`, `components/map/markers/TransitVehicleMarker.vue`
- `lib/transit/vehicle-motion.ts`, `vehicle-tracks.ts`, `route-projection.ts` (`projectVehicleOnRoute`, `vehiclesOnRoute`), `transit-focus.ts` (`yourVehicleIds`), with their tests
- `stores/transit/transit-focus.store.ts`, `trip-focus.store.ts`, and the vehicle parts of `transit-route.store.ts` (poller, `selectVehicle`, `selectTrip`)
- `services/transit/transit-vehicles.service.ts`, `transit-shapes.service.ts`
- the vehicle parts of `TransitRouteDetailPanel.vue` (picker, vehicles on the spine, `RouteVehicleDot`)

## Scope

**In this phase:**

1. On the line page: poll the line's vehicles, list them in a picker, draw them on the timeline and the map, select and follow one.
2. On a transit trip (14c is built): poll each leg's lines and show only your vehicles, emphasised (14c's deferral, "highlighting your vehicle").
3. The motion model: snapping to the route shape, gliding between fixes, holding, jumping.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Vehicles in the whole viewport over the socket (`transit:subscribe` / `transit:viewport` / `transit:vehicles`) | A `transit-vehicles` layer template | No default layer defines it, so the web never subscribes for new users (see *Open questions* 19). The protocol is in 13a; the apps register the owner but don't subscribe. |
| Dimming the network around a trip | 15g | |

## Polling

- **Call:** `GET /transit/route-vehicles?routeIds=<routeId + relatedRouteIds>&feedId` → `{ vehicles: TransitVehiclePosition[] }`.
- **Interval:** every **5 s** (`VEHICLE_POLL_MS`), first poll immediately.
  - The web multiplies the interval by its power saver (×3 normal, ×6 extreme). The apps have no power saver, so they use **Low Power Mode** (iOS) or **Battery Saver** (Android) as the web's "normal" (×3).
  - Polling pauses in the background.
- **Followed trip:** each poll also refreshes its `trip-stops`.
- **Trip focus:** each transit leg's routes, grouped by feed, at the same cadence. Only while the trip page or guidance is showing; the web keeps polling whenever trips exist (see *Open questions* 18).
- **Ownership:** the line page wins over a trip (`transitFocus.source`).

## Picker (line page)

- **When:** shown when vehicles exist and no run is followed without a vehicle.
- **Placeholder:** `place.transit.activeVehicles` with `{count}` and `{type}` from `place.transit.vehicleType.*` (plural by count).
- **Items:**
  - "Near {stop}" (new key `place.transit.nearStop`), plus the distance from you when a fix exists, in the app's units.
  - The closest is tagged `place.transit.closestVehicle`.
  - Picking the selected one deselects it.
- **Writing back:** selecting writes `?vehicle=<id>`. Opening with `?vehicle=` waits up to 30 s for that vehicle.
- **Direction:** only vehicles in the viewed direction are listed (`vehiclesOnRoute`, by bearing within 90° of the segment; no bearing counts as forward; see *Open questions* 11).

## On the timeline

- **Marker:** a 22 pt white-ringed circle with the GTFS vehicle icon (`getGtfsVehicleIcon`: 0 tram, 1–2 train, 4 ship, else bus), at `interpolateAlongStops(dotCenters, distanceAlongRoute)` from `projectVehicleOnRoute`.
- **Selection:** tapping toggles it. The selected marker gets a ring and scales 1.1, and the spine behind it mutes.

## On the map

- **Marker:**
  - A 24 pt circle in the route colour with a 2 pt white border and the mode icon.
  - A bearing arrow, hidden when stale.
  - Stale (report > 2 min old) → 40 % opacity. Dimmed (not the selected one, or not yours) → 35 %. Selected → scale 1.3.
- **Drawn as** a GeoJSON source `transit-vehicles` with symbol layers, not view annotations:
  - `transit-vehicles-arrow`: rotated by `bearing`, `icon-rotation-alignment: map`.
  - `transit-vehicles`: the badge.
  - Images `veh-<hex>-<icon>`, drawn on demand through the missing-image callback.
  - Both allow overlap and ignore placement, above the network.
- **Animation:** positions update on the display refresh (`CADisplayLink` / `Choreographer`), capped at 30 updates a second, and only while a vehicle is moving. One `setData` per frame for all vehicles.
- **Tap:**
  - On the line page, a tap selects the vehicle. The apps toggle like the panel does; the web only selects (see *Open questions* 12).
  - On a trip, a tap does nothing, as on the web.
- **Accessibility label:** "{short name} · {mode}" and "Updated {ago}". Use `general.timeAgo.*` and `place.transit.vehicleType.*` singular (the web hard-codes English).

## Motion (`vehicle-motion.ts`, `vehicle-tracks.ts`)

Port both with their tests. They are pure, with an injectable clock.

- **Snapping:** each fix snaps to the route shape from `GET /transit/shapes?feedId&routeId` (`max-age=86400`; memory LRU of 100). Without a shape, a free-space track, with confidence capped at 0.5.
- **Speed:**
  - Blended from the arrival speed (α 0.6), else the measured speed (α 0.3 when the feed reports speed, 0.6 when not).
  - Capped by mode: tram 14, subway 36, rail 45, bus 25, ferry 14 m/s; default 25.
- **Coasting:** decays with a 20 s half-life and stops after 60 s. New fixes blend in over 2 s.
- **Confidence:** from the last 3 fixes (0.8 / 0.3).
- **Corrections:**
  - a fix ahead → glide
  - behind by ≤ 200 m (`MAX_HOLD_M`) → hold
  - further behind → jump
- **Stopped:** a fix within 2 m of the last one stops coasting.
- **Start-up:** the first sighting starts from `previousPosition` when it's under 120 s old.
- **Reduce Motion:** vehicles jump between fixes with a 200 ms fade, with no gliding.

## Your vehicle on a trip (`trip-focus.store.ts`, `transit-focus.ts`)

- **Which trip:** the focused trip is the guidance trip, else the selected or recommended directions trip.
- **Which vehicles:** `yourVehicleIds` matches vehicles by trip id. The ids come from the planner, overridden by the board's choice (`setLegTripIds`, called by 14c when a run is picked).
- **Display:** only your vehicles are drawn, full strength. Their leg's colour is the badge.

## Native design

- **iOS:**
  - The picker is a `Menu` with the vehicles as `Button`s, the closest first with a `location.fill` mark.
  - Markers follow Maps' transit vehicle look: a filled circle with a white glyph and a heading wedge.
  - A selected vehicle gets `.sensoryFeedback(.selection)`.
  - Times since update use `.contentTransition(.numericText())`.
- **Android:**
  - The picker is an `ExposedDropdownMenuBox`.
  - Selection uses the M3 menu's own motion, and the marker's scale animates with a spring from `MotionScheme.expressive()`.
- **Both:** markers are map content, so their colours are literal data colours (00c).

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /transit/route-vehicles?routeIds&feedId` | `optionalAuth`, `transit` 300/min, `no-cache`. `routeIds` up to 500 | Vehicles |
| `GET /transit/shapes?feedId&routeId` | same, `max-age=86400`, 404 when no shape | Snapping |
| `GET /transit/trip-stops?feedId&tripId` | as 15c | Followed run |

**`TransitVehiclePosition`:** `vehicleId`, `tripId?`, `routeId?`, `feedId`, `position{lat,lng}`, `bearing?`, `speed?`, `timestamp`, `routeColor?`, `routeTextColor?`, `routeShortName?`, `routeType?`, `nextStopId?`, `nextStopArrival?`, `previousPosition?`, `previousTimestamp?`.

**Stored state:** none.

## Copy

| Key | English |
|---|---|
| `place.transit.activeVehicles` / `.selectVehicle` / `.closestVehicle` | {count} {type} active / Select a {type} / Closest (**missing in Spanish**) |
| `place.transit.vehicleType.*` | as 15b |
| `general.timeAgo.justNow` / `.minutesAgo` / `.hoursAgo` | just now / {n}m ago / {n}h ago |
| **New:** `place.transit.nearStop` | Near {stop} |
| **New:** `place.transit.updatedAgo` | Updated {ago} |

## Acceptance checks

1. **Line page.** On the Blue Line at a weekday midday, vehicles appear within 5 s on the map and the timeline, and glide between fixes without jumping backwards. The picker lists them with the closest tagged.
2. **Select.** Choosing a vehicle in the picker, on the timeline or on the map selects it everywhere. The spine mutes behind it and `?vehicle=` is written. Selecting it again deselects it.
3. **Stale.** A fixture vehicle with a 3-minute-old report draws at 40 % without its arrow.
4. **Trip.** On a transit trip page (14c), only the vehicle running your run is drawn.
5. **Background.** Backgrounding the app stops the poller (no requests in the proxy log), and foregrounding resumes it.
6. **Reduce Motion.** Vehicles step between fixes.
7. **Unit tests** port `vehicle-motion.test.ts`, `vehicle-tracks.test.ts`, `transit-focus.test.ts`, `trip-focus.store.test.ts` and the vehicle cases of `route-projection.test.ts`.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-line-vehicles` | Blue Line with vehicles on map and timeline | `/transit/route/<feedId>/<routeId>` |
| `dark-line-vehicles` | same, dark | same |
| `light-line-vehicle-selected` | one selected | `…?vehicle=<id>` |
| `light-trip-your-vehicle` | a transit trip with your vehicle | the trip page of 14c's fixture |

## Android as built

- **Line page:** polls `route-vehicles` for the line and its related routes every 5 s (×3 under Battery Saver) while the screen is started, through `rememberLiveVehicles`. Vehicles in the shown direction (`vehiclesOnRoute`) draw on the map and the timeline. The picker is a 48 dp row under the direction picker: "{count} {type} active", then "Near {stop}" for the chosen one. Its menu lists each vehicle with its distance from you, the closest first and tagged. A chosen vehicle writes `?vehicle=`, grows to 1.3 with its heading wedge on the map and 1.1 with a primary ring on the timeline, and the others dim. Choosing it again, or tapping it on the map or timeline, lets it go.
- **Map:** one `transit-vehicles` GeoJSON source with the badge and `transit-vehicles-arrow` symbol layers, re-added on top with each poll so the line's stops never cover them. Badges are drawn per colour and mode (`veh-<hex>-<icon>`). `VehicleTrackSet` keeps the web's tracks across polls: it snaps to the line's own shape, fetches `/transit/shapes` for routes it lacks, starts from `previousPosition`, and holds a vehicle that stopped. Positions update on `withFrameMillis`, at most 30 a second, and only while one moves. Under Reduce Motion vehicles step between fixes with no fade.
- **Data colours:** Barrelman sends no `routeColor` or `routeType` on vehicles, so the line page fills them from the line.
- **Your vehicle:** the trip page and transit guidance poll each leg's lines by feed (`TripVehicles`) and draw only the run each leg rides (`yourVehicleIds`, following a run guidance moved the leg to), in the leg's colour. A run that hasn't left yet draws nothing. Not yet seen on a running run on the emulator.
- **Spine:** a selected vehicle mutes the spine and stops behind it by its place on the list, as the web's `isStopPassedBySelected`; without one, the followed run's timetable decides as before. Shot as `light-line-vehicle-selected-spine` in `/tmp/parchment-native/android-15e/shots/`.
- **TalkBack:** symbol layers have no semantics, so while touch exploration is on, an invisible 32 dp target sits over each badge at its last fix. It reads "Blue · train, Updated 3m ago" and selects like a tap. Not run with TalkBack on the emulator.
- **Screenshots** in `/tmp/pa2/shots/15d/`: `light-line-vehicles`, `light-line-vehicle-picker`, `light-line-vehicle-selected`, `dark-line-vehicles`, on the LYNX Blue Line from production.

## iOS as built

- **Line page:** polls `route-vehicles` for the line and its related routes every 5 s (×3 in Low Power Mode) while the page is on top and the app is active, from the page's own `.task`. Vehicles in the shown direction (`RouteProjection.onRoute`) draw on the map and the timeline. The picker is a 44 pt `Menu` row under the direction picker with the mode's glyph: "5 trams active", or "Near {stop}" for the chosen one. Its items are "Near {stop}" over "Closest · 0.4 mi · Updated just now", sorted by distance from you, the closest marked `location.fill` and the chosen one ticked. Choosing writes `?vehicle=` and gives `.sensoryFeedback(.selection)`; `?vehicle=` on open waits up to 30 s for it. On the timeline each vehicle is the line's `RouteVehicleDot` at its place between the displayed stops (44 pt hit area); tapping toggles it, the chosen one gets an accent ring and 1.1 scale, the rest 50 %. The timetable marker for a followed run hides while live vehicles show.
- **Map:** `TransitVehicleLayers`, one `transit-vehicles` shape source under the `transit-vehicles-arrow` and `transit-vehicles` symbol layers, on top of the style. Badges are drawn per colour and glyph (`veh-<hex>-<symbol>`, a 24 pt circle in the line's colour with a white ring and SF Symbol), the wedge per colour. Each vehicle keeps a track across polls in `VehicleTrackSet` (the web's `vehicle-tracks.ts` and `vehicle-motion.ts`, with their tests), snapped to the line's own shape, starting from `previousPosition`, holding when stopped. The layer runs its own `CADisplayLink` at up to 30 fps only while a vehicle moves; SwiftUI only hands it each poll. Under Reduce Motion vehicles step between fixes. Stale (over 2 min) draws at 40 % without its wedge; the chosen one at 1.3, the rest at 35 %.
- **Data colours:** the feed sends no `routeColor` or `routeType` on vehicles, so the page fills them from the line. The line itself takes its curated bullet colour wherever it draws (header, map, spine, vehicles), as Android does, so the LYNX Blue Line (no feed colour) is blue everywhere; only a line with neither colour falls back to the map's default blue and the label colour.
- **Taps:** a tap on a badge picks the vehicle, or lets it go, as the picker does (`TransitRouteStore.onVehicleTap`, checked before search results and stations). On a trip a tap does nothing.
- **Spine:** a chosen vehicle mutes the spine and stops behind it by its place on the list (`TransitLine.isPassed(selectedAt:)`, the web's `isStopPassedBySelected`); without one the followed run's timetable decides.
- **Shapes:** a related route the page has no shape for is fetched once from `/transit/shapes`, and its vehicles snap to it from their next fix.
- **VoiceOver:** symbol layers have no accessibility, so while VoiceOver runs `TransitVehicleTargets` lays a 32 pt element over each badge at its last fix, re-placed once a second. It reads "501 · tram, Updated 1m ago" (`VehicleLabel`, also used by the timeline) and picks like a tap. Not run with VoiceOver on.
- **Cost:** with the LYNX line's 4 trams gliding, the per-frame `setData` and feature build took a median 0.53 ms (p95 0.58, max 1.3) on the main thread in a debug simulator build, at 30 updates a second, so it stays on the GeoJSON path.
- **Your vehicle:** the trip page and guidance poll each leg's lines by feed (`TripVehiclesStore`, `TransitFocus`) and draw only the run each leg rides, in the leg's colour; the line page wins when both are open. Shot on a southbound LYNX run leaving Sugar Creek.
- **Vehicle question:** debug builds stage it with `-expand vehicle-question`, asking about the feed's next runs from the stop. Production has only one run in the default window off-peak, so the shot's proxy asked for 30 min either side (`WIDEN=1`). It was staged while waiting, not riding.
- **Screenshots** in `/tmp/ios-main/shots/15d/`, on the LYNX Blue Line from production through a no-auth proxy: `light-line-vehicles`, `dark-line-vehicles`, `light-line-vehicles-es`, `light-line-vehicle-selected` (`?vehicle=`), `light-line-vehicle-tapped` (picked by a tap on the map, from the `testTapAVehicleOnTheMap` UI test), `light-trip-your-vehicle` and `light-guidance-vehicle-question`.

---

# Phase 15e · Transit network on the map

Turning on the Transit layer draws every line as a coloured ribbon, parallel where lines share track, with station names and the lines that stop there. The Rail / Bus / Ferry / Other chips and Live vs Full service filter it. It clones, per *How to draw the network*:

- `services/layers/features/portolan/portolan-transit.service.ts`: mounting, ribbons, ferry, ghosts, station symbols, hydration, images, labels and theme, class and time filters, and station taps. Not isolation, drawn routes or trip legs (15g), and not cats or elevation (15f).
- `lib/transit/portolan/`:
  - through the export: `ribbon-layers.ts`, `symbol-layers.ts` (station markers and labels), `expressions.ts`, `isolation.ts` constants, `layer-ids.ts`
  - ported: `mounts.ts`, `station-symbols.ts`, `images.ts`, `glyphs.ts` (fallback only), `class-groups.ts` (`classVisibilityFor`, `stopTargetFor`)
  - `lib/transit/portolan-merged.ts`
  - with their tests
- `stores/transit/portolan-transit.store.ts`
- `lib/map-elevation/elevated-lines.ts` (`withElevationFormat` only)
- `maplibre-strategy.ts`: `setBasemapTransitPoisVisible`, and the ferry paint copy

## Scope

**In this phase:**

1. Drawing the network when `default:group:transit` is visible (09's row becomes drawable: add it to `drawableTemplates`).
2. Mounting the feeds in view, merged tiers first.
3. Ribbons, with junction ramps eased by the fork's `line-progress` offset, plus ferries and ghosts behind 3D buildings.
4. Station markers, names, and bullet strips under names.
5. Filters: the four class chips (`classVisibilityFor`), and Live (map time) vs Full service.
6. Theme: label ink, halo and font from the basemap, re-derived on restyle.
7. Hiding the basemap's own transit POIs while the network shows.
8. Tapping a station opens its place page.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Bullets riding the ribbons, and tapping a line | 15f | `symbol-anchor-offset`, unchecked on Android |
| The network raised in deck view (`elevateLines`) | 15f | Line elevation, unchecked on Android |
| Isolation, drawn routes, trip legs, network dim and hide, stop service from boards | 15g | |
| The `parchment.portolan-transit` dev override | Not planned | Dev-only localStorage (13a) |

## Sources and mounting

- **Regions:** `index.json` (15). **Merged tiers:** `_local` and `_intercity`.
  - Each has `GET /proxy/portolan/<tier>/tiles.json` and `/<tier>/style.json`.
  - Tiles are at `<server>/proxy/portolan/<tier>/{z}/{x}/{y}.mvt?v=<version>&elevation=7`.
  - Features carry `_feed`.
- **Other feeds:** feeds not in a merged tier get their own `/<feed>/{z}/{x}/{y}.mvt?elevation=7` and their `/<feed>/style.json` (`PortolanStyleSet`: per-class `width`, `opacity`).
- **Source spec:** `{ type: vector, tiles, minzoom: 0, maxzoom: r.maxzoom ?? 15, bounds }`, id `portolan-tiles-<feed|_local|_intercity>`.
- **Responses:**
  - Tiles are `public, max-age=3600`. A **204 is a valid empty tile**; the apps' tile loader must treat it as empty, not an error.
  - JSON is `no-cache`.
- **`planMounts`** (`mounts.ts`):
  - Pad the viewport by 25 %.
  - Mount up to `MAX_MOUNTED` 24 feeds that intersect it, and keep up to `MAX_KEPT` 40 before removing the least recently seen.
  - Re-plan 150 ms after the camera stops moving.

## Ribbons (`ribbon-layers.ts`, from the export)

Per mounted feed, `'source-layer': 'ribbons'`, round caps and joins.

| Id | Filter | `line-offset` |
|---|---|---|
| `portolan-ribbon-steady-<feed>` | band + not ferry + `kind == steady` | `STEADY_OFFSET` (`offset_px`, ×0.5 at z11 → ×1 at z14) |
| `portolan-ribbon-transition-<feed>` | `kind == transition` | `TRANSITION_OFFSET`: eased `cubic-bezier(0.4,0,0.6,1)` over `line-progress` from `off_from_px` to `off_to_px`, zoom-scaled |
| `portolan-ribbon-bridge-<feed>` | `kind == bridge` | `STEADY_OFFSET` |
| `portolan-ribbon-ferry-<feed>` | ferry | none. Colour, width and dasharray copied from the basemap's `Ferry line` (fallback `#4A9EDB`, `[2,2]`, opacity 0.5); width capped 0.45, opacity 0.4 |

**Shared paint:**

- **Colour:** `concat('#', route_color)`.
- **Width:** ×1 at z10, ×2 at z13, ×3 at z15, ×3.6 at z16, times the class width from `style.json`.
- **Band filter:** `band_min == step(zoom, 0, 13, 13, 14, 14, 15, 15)`, so exactly one copy of the network draws at each zoom.

**Order:**

- Steady ribbons insert below the lowest ramp, so ramps draw over them.
- **When the basemap has `building3d`:** each ribbon is added twice.
  - The solid copy goes before the buildings.
  - The **ghost** copy (`…-ghost`) goes before the first label above the buildings, at opacity × 0.28.
- **Without it:** one copy, before the first label layer (`firstLabelLayerId`, skipping symbols below the buildings, like one-way arrows).

## Station symbols (`symbol-layers.ts`, `station-symbols.ts`)

**Hydration:**

1. Each sweep reads the `stations`, `markers` (and in 15f `cat`) features from every mounted source with `querySourceFeatures`.
2. It adds the client properties:
   - `icon` (`dots-…` or `pill-…`)
   - `brow` (the bullet-strip image id)
   - `nrows`
   - `_feed`
3. It filters by class and time (`shownSymbols`).
4. It writes one GeoJSON source `portolan-stations`.

**When it runs:** after the map goes idle or a source finishes loading, never while the camera moves. It skips `setData` when the feature fingerprint (count plus a hash of ids and the filter inputs) hasn't changed (see *Platform differences*).

**Layers** (no `beforeId`, so above everything), bottom to top:

| Id | minzoom | Filter | Key layout |
|---|---|---|---|
| `portolan-station-markers` | 11 | `ftype == marker` | `icon-image: get icon`; `icon-size` 0.38 at z11, 0.5 at z12, 1 at z14; `icon-rotate: bearing`, map-aligned; overlap allowed, placement ignored |
| `portolan-station-labels` | 11 | stations; from z15 only where `nmarkers < 2` | Name above (`text-anchor: top`, offset `[0,0.5]`, line height 1.05, size 10 → 13 from z11 to z16 plus +2.5 / +1 by rank, `symbol-sort-key: -imp`, padding 34 → 2). The bullet strip below it from z13.5 (`icon-image: step(zoom, '', 13.5, brow)`, `icon-anchor: top`, offset by `nrows` × rank, `icon-optional`). |
| `portolan-station-labels-hi` | 15 | markers with `nmarkers >= 2` | same, one name per corridor |

## Images (`images.ts`)

Drawn on demand through the map's missing-image callback at pixel ratio 2. The id describes the content, so a cached image is never wrong.

- **`dots-<hex@off;…>`:** one 7 pt dot per line, at its ribbon slot. The offset is baked in, so `icon-rotate` carries it.
- **`pill-<span>`:** a white, stroked pill across a bundle.
- **`blt-<hex>-<shape>-<label>[~]`:**
  - 14 pt high, `600 9.5pt` system font.
  - A circle for 1–2 characters, else a pill. The shape geometry is 15's `bulletGeometry`.
  - Dark glyph when luma > 160.
  - `~` draws at alpha 0.4 (not running now).
- **`row-<blt|blt…>`:** a whole strip. Wraps past 8 bullets into balanced, centred rows, with a 3 pt gap and 2 pt between rows.
- **`nrows`:** `ceil(advance / (10 em × 24))`, capped at 4 and at the number of break points.
  - The advance is measured with the platform's text measurement of the label font plus 12 % slack (the web's fallback, `images.ts:354-367`).
  - Re-measured once the map is idle after a style load.

## Filters (`portolan-transit.store.ts`, `expressions.ts`)

**Class chips (09):**

- Stored as `portolan:class:{rail,bus,ferry,other}`.
- Expanded by `classVisibilityFor`:
  - rail = metro, tram, regional, monorail, funicular, cable
  - bus
  - ferry
  - other = everything else, including aerial
- Applied as `!in mode [off…]`.

**Time filter (`actsFilterExpr`):**

- When the appearance is `live`, the network follows the map time (09's `MapTime`, or now when none is set).
- It tests the hour bit of each route's weekly mask:
  - digit = `day × 6 + (5 − floor(hour / 4))`
  - bit = `hour % 4`
  - Monday-first days
  - stride 43
- `full-service` drops the time filter.

**Applying them:**

- **On ribbons:** both filters combine with each layer's own filter through `setFilter`.
- **On symbols:** filtered in the app while hydrating.
- **Clock:** with no map time set, the filters re-apply on the hour.

## Theme (`expressions.ts:490-696`)

- **Darkness:** from the basemap background's luminance, else a vote of its label colours.
- **Ink:** `#e9ebf2` on dark, `#283043` on light.
- **Halo:** the basemap's halo when it contrasts, else `rgba(13,16,22,0.9)` / `rgba(255,255,255,0.9)`, width 1.6.
- **Font:** the heaviest upright face the basemap uses, else Geist SemiBold. The apps draw labels with the style's glyphs, so this is the style's own font stack.
- **Restyle:** re-run on every style reload (theme, basemap, accent). The ferry paint is re-copied.

## Basemap transit POIs

While the network shows, the basemap's transit POI layers (rail stations, bus stops) are hidden with the fork's muted layers, not removed (`setBasemapTransitPoisVisible`). The layer ids come from the style export's layer groups.

## Station taps

- **Which layers:** a tap on `portolan-station-markers`, `-labels` or `-labels-hi`, using 10's 44 pt hit box and double-tap rule.
- **Target** (`stopTargetFor`):
  - `osm` set → `/place/<type>/<id>?complex=1`
  - else the first `gtfs_ids` pair → `/place/provider/transitland/<onestop>:<stopId>?complex=1`
- **Priority:** station taps win over basemap POIs under the same point.

## Native design

- **Both:** the network is map content, so line colours stay data colours (00c) and the label ink follows the web's rules above, not the app theme.
- **iOS** looks like Apple Maps' Transit map style, where lines run in parallel and stations are white pills with names. The layers sheet keeps 09's Transit row; turning it on animates the map with no transition other than the tiles fading in. HIG [Maps](https://developer.apple.com/design/human-interface-guidelines/maps).
- **Android** looks like Google Maps' Transit layer. The chips are 09's `FilterChip`s.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /proxy/portolan/index.json` | None. Global `/proxy/` limiter | Regions |
| `GET /proxy/portolan/<tier\|feed>/tiles.json`, `/style.json` | None, `no-cache` | Sources and class widths |
| `GET /proxy/portolan/<tier\|feed>/{z}/{x}/{y}.mvt?v&elevation=7` | None, `max-age=3600`; 204 = empty | Tiles |

**Tile properties read:**

- **`ribbons`:** `band_min`, `kind`, `mode`, `route_color`, `offset_px`, `off_from_px`, `off_to_px`, `routes`, `acts`, `ridx`, `elevation`, `_feed`.
- **`stations` / `markers`:** `ftype`, `name`, `routes`, `modes`, `acts`, `labels`, `route_colors`, `shapes`, `gtfs_ids`, `osm`, `rank`, `imp`, `nmarkers`, `dots`, `span_px`, `bearing`, `elevation`.

**Stored state:** the layer row and the four chips (09, already stored and synced). Mount state and images are memory only.

## Copy

None new: `layers.transit.*` and `layers.appearances.transit.*` are 09's. Station names come from the tiles.

## Acceptance checks

1. **Layer.** Turning Transit on in Charlotte draws the LYNX Blue and Gold lines and the buses. Turning it off removes every `portolan-*` layer and brings the basemap's transit POIs back.
2. **Parallel lines.** At z15 over a New York trunk (the 4/5/6 on Lexington), the lines run side by side and ease between slot positions at junctions without gaps or kinks. This matches the web side by side within the render test tolerance FORK.md uses.
3. **Bands.** Zooming from z12 to z16 never shows two copies of the network at once.
4. **Stations.** Station names show from z11 with bullet strips from z13.5. A strip of 12 bullets wraps into two balanced rows. Corridors with 2+ markers show one name each from z15.
5. **Filters.** Turning Bus off removes bus ribbons and the bus bullets from strips. With map time set to 03:00 on a weekday in Live, lines without night service disappear; Full service brings them back.
6. **Theme.** Switching dark mode re-inks labels and keeps the network. Switching basemap re-adds everything with no duplicate layers.
7. **3D buildings.** With buildings extruded, ribbons behind a tower show at 28 %.
8. **Taps.** Tapping a station opens its place page with `?complex=1`. A station known only by GTFS opens the Transitland place.
9. **Panning.** Panning across Charlotte → Raleigh mounts and unmounts feeds without more than 24 mounted, and with no `setData` while the camera moves.
10. **Unit tests** port `mounts`, `station-symbols`, `class-groups`, `labels`, `images` (ids and wrap counts), `portolan-merged`, `route-filter` and `expressions` (the export's substitution tests), and `portolan-transit.service.test.ts`'s orchestration cases.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-network-charlotte-z13` | uptown Charlotte z13, Transit on | `/?layers=transit` at the same camera |
| `dark-network-charlotte-z13` | same, dark | same |
| `light-network-nyc-z15` | Lexington Av trunk, parallel ribbons | same camera |
| `light-network-station-strips` | a big interchange at z15 with wrapped strips | Times Sq z16 |
| `light-network-bus-off` | NYC z13 with Bus off | same |
| `light-network-night` | Live at 03:00 | same, map time 03:00 |
| `light-network-3d-ghost` | extruded buildings over ribbons | same, pitched |

## Android as built

- **Export:** `web/scripts/export-map-styles.ts` writes `portolan-layers.json` from `lib/transit/portolan/portolan-export.ts`. It holds `feedRibbonLayers` and `symbolLayers` built with placeholders (`{feed}`, `{w}`, `{o}`, the ferry paint, the label font, colour and halo), the constants, and the POI clause that hides the basemap's transit stops. For each basemap variant it also holds a theme computed by the web's own `labelPaintFor`, `labelFontFor`, ferry lane and `firstLabelLayerId`; the 52 variants share 37 themes, listed once. A web test checks that filling the placeholders reproduces the builders' output for three feeds and three class styles. The file is optional in the manifest: a refreshed manifest without it falls back to the bundle's copy.
- **Hour filter:** ported as code (`actsFilter`), not a template, since its slice offsets are computed per route slot. `actsSamples` in the export holds the web's output for 8 weekday and hour pairs, and the Android test checks the port against them.
- **Mounting:** both merged tiers (`_local`, `_intercity`) and their `style.json`, then `planMounts` over the feeds left out of them, re-planned 150 ms after each camera idle. Sources and layers go in through the fork's `addSourceFromJson` and `addLayerFromJson`. Solid ribbons sit under `Building 3D` (steady runs under the lowest ramp), and ghosts sit under the first label above the buildings at opacity × 0.28. Filters change in place through `setLayerPropertiesFromJson`.
- **Stations:** the stations and markers of every mounted source, read with `querySourceFeatures`, deduplicated, filtered by class and hour, prepared (`prepareSymbol`), and written to `portolan-stations`. Images (`dots-`, `pill-`, `blt-`, `row-`) are drawn on an Android canvas at 2x and added before the data. With no "tiles changed" signal, the read repeats each second after an idle until it is unchanged twice, up to 12 times. Name wraps are measured with a 600-weight system face plus the web's 12 % slack.
- **Filters:** the four chips (`portolan:class:*`) and the Transit appearance. In Live, the hour is the map time's Monday-first day and hour; Full service drops it.
- **Basemap stops:** while the network shows, each `layerGroups.poi` layer's own filter gains `!isTransitPoi()`; the original returns when it goes.
- **Taps:** `MapCanvasState.onPriorityTap`, asked after a pick-on-map tap and before search results, saved places and basemap POIs, so stations win. It queries the three station layers, then the two bullet layers (15f), first in an 8 dp box under the finger and then in the 44 dp one, so a bullet beside a station's name still opens its line. A station opens `/place/…?complex=1` or the Transitland stop.
- **Copies across zooms:** Native's `querySourceFeatures` also returns the cached parent zoom's tiles, which GL JS's renderable-tile read doesn't, and each zoom puts a symbol's point up to a metre off. `SymbolDedup` folds copies of the same symbol within 2e-5° (about 2 m), so each station draws once. Before this, every station drew twice.
- **Fading under Full service:** as on the web, bullets for lines not running at the map's hour fade even when Full service keeps every station shown.
- **While moving:** the station re-reads after an idle stop as soon as the camera moves again, so nothing is written to `portolan-stations` mid-gesture.
- **Not built:** departure-board service on strips (15g), the hourly re-filter while no map time is set (the filter follows `MapTimeStore.time`, which ticks by the minute), and Mapbox.
- **Times Sq at z16:** after the duplicates were folded, the corridor's four "Times Sq-42 St" markers still sit within about 30 px of each other, so the N/Q/R/W and 1/2/3 strips collide with the neighbouring names and drop (`icon-optional`). The S and 7 strips show. The layout is the export's, unchanged from the web, so the web draws it the same way. The web couldn't be rendered side by side: `map.parchment.app` needs a sign-in, and no local web server was running.
- **Bus off:** production's `_local` tiles for Manhattan carry no bus ribbons (metro, regional, tram and ferry only), and Charlotte's carry none either, so turning Bus off changes nothing on screen. The filter itself is unit-tested.
- **Panning Charlotte → Raleigh** at z11: only the two merged tiers mounted (both cities' feeds are in them), no per-feed mounts, and every station write happened with the camera still.
- **TalkBack:** the Transit, Live / Full service and class chips are checkable with their state read, at 48 dp. Stations on the map aren't separate nodes, as in Google Maps.
- **Seen on the emulator (terrain.32, 3D objects on)** in `/tmp/parchment-native/android-15f/shots/`: `light-network-station-strips` (Times Sq z16), `light-station-tap` (Times Square–42nd Street with `?complex=1`), `nyc-z13-bus-on` / `light-network-bus-off`, `light-network-night` (03:00 Tuesday, Live: the ferry and Metro-North Hudson line drop out) and `light-network-night-full` (Full service brings them back), `light-network-3d-ghost` (the 7 shows at 28 % through Midtown's towers), `raleigh-after-pan`.
- **Earlier, seen on the emulator** with production tiles through the no-auth proxy, 3D objects off (the landmark shader fails to compile on the emulator's GL ES with them on): `light-network-charlotte-z13` (`keep-light-charlotte.png`), `dark-network-charlotte-z13`, `light-network-nyc-z15`, `light-network-station-strips` in `/tmp/parchment-native/android-15e/shots/`. Charlotte's `_local` tiles carry only the Blue and Gold lines, so there were no Charlotte buses to draw. 

## iOS as built

- **Export:** reads the same `portolan-layers.json` as Android (`BasemapStyleService.portolanLayers(variant:)`), refreshed with the styles. The pure port is in `lib/transit/portolan/` (`PortolanLayers`, `PortolanFilters`, `PortolanMounts`, `StationSymbols`), tested in `TransitNetworkTests` against the export's own file, including its `actsSamples`.
- **Mounting:** `TransitNetworkLayers` mounts both merged tiers and their `style.json`, then `planMounts` over the rest 150 ms after each camera rest, through the fork's `addSource(identifier:json:)` and `addLayer(json:below:)`. Solid ribbons sit under the buildings (steady runs under the lowest ramp), and ghosts under the first label above them at × 0.28. Filters change in place with `setLayerProperties(json:forLayerWithIdentifier:)`. A layer the engine refuses asserts in debug.
- **Stations:** the stations and markers of every mounted source, deduplicated across cached zooms (`SymbolDedup`), filtered by class and hour, prepared and written to `portolan-stations`. Images are drawn with UIKit at 2x (`PortolanImages`). The read repeats each second after a rest until it is unchanged twice (up to 12), and stops as soon as the camera moves. Name wraps are measured with a semibold system face plus the web's 12 % slack.
- **Filters:** the four chips and the Transit appearance. In Live the hour is the map time's; Full service drops it, and bullets of lines not running now still fade.
- **Basemap stops:** while the network shows, each POI layer's predicate is ANDed with the export's transit-POI clause, and restored when it goes.
- **Taps:** a tap on a station opens `/place/…?complex=1` or the Transitland stop; it's checked before basemap POIs and after vehicles, search results and pins.
- **Design:** the ribbons, names and strips come from the web's expressions, so they look like the web and Android rather than Apple Maps' transit view. Apple Maps draws thicker, fully opaque lines and white station pills with no bullet strips at network zooms; matching it would mean changing the shared export, so that's left for a decision.
- **Seen on the simulator**, with production tiles through the no-auth proxy (`TRANSIT_ON=1` turns the layer on), in `/tmp/ios-main/shots/15e/`: `light-network-charlotte-z13`, `dark-network-charlotte-z13`, `light-network-nyc-z15` (the E/F and the 4/5/6 in parallel, with strips) and `light-network-station-strips` (Times Sq z16).
- **Copies across zooms:** iOS's `features(sourceLayerIdentifiers:)` returns far fewer cached copies than Android's query (one Times Sq read: 388 features, 363 after the fold; later reads none), so stations never drew twice. The missing strips at Times Sq z16 are the corridor's markers colliding (`icon-optional`), as on Android after its fold; the S and 7 strips show.
- **Clock:** with no map time set, the network's hour follows the clock. `MapTimeStore.liveHour` changes only when the hour does, so the minute check re-renders nothing between hours; `now` itself ticks by the minute only while Day & night draws. Under Full service the clock still runs, for the bullets' fade.
- **Checks run** (`ParchmentUITests/TransitNetworkScreenshots`, shots in `/tmp/ios-main/shots/15f/`):
  - **Station tap:** "Times Sq-42 St" opens Times Square–42nd Street (`light-station-tap`).
  - **Bus off:** the chip switches off, but production's Manhattan and Raleigh tiles carry no bus ribbons, so the map doesn't change (`nyc-z13-bus-on`, `light-network-bus-off`), as on Android.
  - **Live at 03:00 Tuesday:** the 42 St shuttle, the 53 St line, Metro-North's Hudson line and a ferry drop out, and Full service brings them back (`light-network-night`, `light-network-night-full`).
  - **3D ghost:** the 7 shows faintly through Midtown's towers, pitched 60° (`light-network-3d-ghost`).
  - **Pan:** 13 drags east from Charlotte at z11 reached Carthage, not Raleigh: the map rotated slightly and drifted south. Only `_intercity` and `_local` were ever mounted, and every station write came after a rest, never mid-gesture. Raleigh at z12 draws the Amtrak line from the same tiers (`raleigh-z12`).
  - **VoiceOver:** the simulator can't run VoiceOver, so the check reads the accessibility tree and runs `performAccessibilityAudit` on the layer sheet. Transit reads as a switch with its value, Live and Full service as buttons with the selected trait, and Rail, Bus, Ferry and Other as switches with their state, 28 pt tall. The audit's only finding is "potentially inaccessible text" with no element, most likely the map's drawn labels behind the sheet; stations aren't accessibility nodes, as in Apple Maps. Not checked with VoiceOver running on a device.

---

# Phase 15f · Line bullets on the map, and 3D

Bullets ride along each ribbon so you can tell lines apart without opening anything, and tapping one opens the line. In the deck view, the network rises onto its bridges and dips into tunnels. It clones:

- `symbol-layers.ts`: `portolan-cats` and `portolan-cat-text`; `station-symbols.ts`: the cat hydration
- `portolan-transit.service.ts:928-964` (route taps), `route-ref.ts`, `route-token.ts`, `services/transit/portolan/portolan-routes.service.ts` (`resolveRouteRef`)
- `maplibre-strategy.ts:1108-1122` (`elevateLines` for `portolan-*`), `elevated-lines.ts` (`STATION_HEIGHT`, `STATION_ANCHOR`)

## Scope

1. Bullets on the ribbons from z12, one band copy at a time.
2. Tapping a bullet opens the line page (15c), resolving the tile's route id first.
3. In deck view (08), ribbons and station symbols follow `elevation`.

## Ribbon bullets

**Hydration:** `cat` features, read only on the fork (always, natively). Properties: `route`, `mode`, `band`, `label`, `hex`, `shape`, `vec` and `veclo` (JSON text), `text`, `ang`. The `routes` and `modes` properties are computed on the client.

| Id | minzoom | Key layout |
|---|---|---|
| `portolan-cats` | 12 | `icon-image: concat('blt-', hex, '-', shape, '-', label)`; `symbol-anchor-offset: interpolate(zoom, 11 → veclo, 14 → vec)`; `symbol-anchor-offset-alignment: map`; `icon-allow-overlap: false`, `icon-ignore-placement: true`; band step at 13 / 14 / 15 |
| `portolan-cat-text` | 12 | `text-field: label`, 10 → 13 pt, `text-rotate: ang` map-aligned, pitch `viewport`, same anchor offset, colour `#hex` |

- `vec` / `veclo` are parsed from JSON in the app before `setData`, as the web does.
- Class and time filters apply as in 15e.

## Route taps

1. A tap on `portolan-cats` or `portolan-cat-text`, unless a station symbol is under the same point.
2. **Route token:** `routeRefFor` strips the `fN:` prefix. `portolanRouteToken` scores the `fN:id` candidates by how many of the route's sample points they cover.
3. **Resolve:** `GET /transit/resolve-route?routeId&lat&lng[&mode&radius]` → `{feedId, routeId, routeShortName, routeLongName, routeType, distance}`.
   - Cached per ref.
   - The apps resolve when the tap begins (the web warms on hover).
4. Push `/transit/route/<feedId>/<routeId>`. If nothing resolves, nothing opens.

## Deck view (`elevateLines`)

While 08's deck layer is active:

- **Ribbons:** `line-elevation-profile: coalesce(get elevation, '')` and `line-pitch-alignment: viewport`.
- **Ghosts:** also `line-depth-occlusion-factor: 0`.
- **Station symbols:** `symbol-height-offset: STATION_HEIGHT` and a per-feature `symbol-height-anchor: STATION_ANCHOR`. A leading `~` in `elevation` means over terrain.
- **Tunnels:** ribbons are left out of flat-tunnel muting.

## Dependencies

- **Fork (Android):** render-check `symbol-anchor-offset`, `line-elevation-profile` / `line-pitch-alignment` / depth occlusion, and `symbol-height-offset` / `-anchor` on the emulator's OpenGL ES. Port the web's render images as tests, and change FORK.md's status to "done (iOS/Android)". **15f ships on Android only after this.** iOS can ship first.

## Native design

Bullets match Apple Maps / Google Maps line shields along routes. Taps give `.sensoryFeedback(.selection)` on iOS. Opening uses 15c's transitions; from a map tap, the iOS sheet rises to half with the system spring, and Android uses shared axis.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /transit/resolve-route?routeId&lat&lng[&mode&radius]` | `optionalAuth`, `transit` 300/min, `max-age=3600` | Tap → line |

## Acceptance checks

1. **Bullets.** At z14 over Lexington Av, 4/5/6 bullets sit on their own ribbons, rotate with the map, and keep their slot when the map rotates. They don't overprint each other.
2. **Tap.** Tapping the 6 bullet opens the 6's line page. Tapping where a station name overlaps a bullet opens the station.
3. **Deck.** In deck view over an elevated line (the 7 in Queens), the ribbon rides at deck height and station labels sit on it. In a tunnel stretch the ribbon dips, with ghosts unoccluded.
4. **Android gate.** The fork's render tests for the three features pass on OpenGL ES before this phase merges for Android.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-network-bullets-z14` | Lexington Av z14 | same camera |
| `dark-network-bullets-z14` | same, dark | same |
| `light-network-deck` | the 7 in Queens, deck view, pitched | same camera, deck on |

## Android as built

- **Export:** `portolan-layers.json`'s `symbols` now include `portolan-cats` and `portolan-cat-text` (`anchorOffsets: true`), plus `routeClickLayers` and `elevation` (`ELEVATION_PROFILE`, `STATION_HEIGHT`, `STATION_ANCHOR`). iOS adds every symbol layer it is given, so it gets the two bullet layers too; they stay empty until it hydrates `cat` features.
- **Hydration:** the `cat` source layer is read with the stations and markers. `vec` / `veclo` are parsed into arrays (`catAnchors`), and a bullet whose offsets can't be read is dropped. `routes` / `modes` come from `route` / `mode` before the class and hour filters, so a bullet goes with its line's class. Copies are folded on route, band, label and `vec`, within the same 2 m as stations. Each bullet's `blt-` image is drawn before `setData`.
- **Taps:** a bullet resolves through `TransitRoutesService.resolveRoute` (`/transit/resolve-route`). The answer is cached per pyramid and tile id; "no such route" stays cached, and a request with no answer is asked again next time. The line page then opens with 15c's transition.
- **Deck view:** while 08's decks are on (`deckPlan` non-null), ribbons get `line-elevation-profile` and `line-pitch-alignment: viewport`, ghosts `line-depth-occlusion-factor: 0`, and the station symbols `symbol-height-offset` / `-anchor`. Ribbons mounted later follow, and turning decks off resets each property with `null`.
- **Engine gate:** `symbol-anchor-offset` renders on the emulator's GL ES. Bullets sit on their own ribbons along Lexington and 53rd St, and the Metro-North "Hudson" text rides Park Av. Line elevation does not show: over the 7 on Queens Blvd in deck view, pitched 68°, the ribbon lies on the road, although the tile carries its heights. The fork's GL ES render tests haven't been run, and FORK.md's status stays "done (iOS)".
- **Shipped without deck heights (decision).** Bullets and line taps ship now; in deck view the network stays flat. Two causes were found on terrain.34. First, tiles below z13 carry no `elevation`, and Native's `querySourceFeatures` returns the cached z12 copies too, so the hydration kept height-less bullets and stations. It now keeps the copy that has heights (`preferRaised`). Second, with heights on every feature and all properties set, the engine agent replayed the style headless on GL ES and Metal and both draw flat; adding 80 m lifts the labels, so the engine works. The 7's heights ("23.5" to "32.2") sit only a few metres above Mapterhorn's terrain, and `bridge_decks` has no deck for its viaduct, so this is a Barrelman/Portolan heights question, not an engine one.
- **Hour while live:** the map time only ticks while a temporal layer shows, so with no map time set the network checks the clock once a minute and redraws only when the hour changes.
- **Basemap station badges in dark (checked on terrain.34):** not reproduced. Cold dark launches at three NYC z14 cameras and live light/dark switches all show the network's "51 St" and no basemap "51st Street" badge; the hide clause covers the same `poi` layers in all 52 variants. The earlier dark shot was taken on terrain.32, a minute before terrain.33 landed.
- **Seen** in `/tmp/parchment-native/android-15f/shots/`: `light-network-bullets-z14`, `dark-network-bullets-z14`, `light-bullet-tap` (the 6's line page, resolved to the subway's feed), `light-network-deck` (flat, as above) and `light-network-3d-ghost-deck` (Midtown pitched with station names on).

## iOS as built

- **Export:** reads `routeClickLayers` and adds `portolan-cats` and `portolan-cat-text` with the other symbol layers.
- **Hydration:** `cat` features are read with the stations and markers.
  - `catAnchors` parses `vec` / `veclo` from their JSON text into number pairs, and drops a bullet whose offsets can't be read.
  - `routes` / `modes` come from `route` / `mode` before the class and hour filters.
  - Copies fold on route, band, label and `vec` within the stations' 2 m.
  - A bullet the image layer letters (`text` not true) gets its `blt-` image before the write.
- **Taps:** `TransitNetworkLayers.open(at:)` asks an 8 pt box under the finger, then the 44 pt one, each for a station first and a bullet second, so a bullet beside a name still opens its line.
  - A bullet gives selection feedback and resolves through `TransitRoutesService.resolveRoute` (`/transit/resolve-route`), cached per pyramid and tile id. A 404 stays cached; a request with no answer is asked again.
  - The line page is then pushed. Route tokens are stripped of `fN:`, as on Android; `portolanRouteToken`'s scoring isn't ported.
- **Deck view isn't raised:** the network stays flat in deck view on iOS too, until the engine's line elevation is checked on both platforms.
- **Seen** in `/tmp/ios-main/shots/15f/`:
  - `light-network-bullets-z14` and `dark-network-bullets-z14`: 4/5/6 on Lexington, E/F on 53rd and the "Hudson" lettering on Park Av, with bullets for lines not running now faded.
  - `light-bullet-tap`: the 6 opens the Lexington Avenue Local.
- **Not checked:** rotating the map with bullets on screen, and a station name overlapping a bullet.

---

# Phase 15g · Network focus

When you look at one line, the map makes it stand out. When you plan a trip, the network steps back so your route is clear. It clones:

- `portolan-transit.service.ts`:
  - `setIsolatedRoute`, `applyRibbonDim`, `setIsolatedRouteGeometry`, `setIsolatedRouteStops`
  - `setDrawnRoutes`, `setTripLegs`, `setNetworkDim`, `setNetworkHidden`, `setStopService`
- `lib/transit/portolan/isolation.ts`, `drawn-routes.ts`, `expressions.ts` (`routeFilterExpr`), `station-symbols.ts` (path matching, the live service fade), `isolation-tuning.ts`, with their tests
- `services/layers/features/route-isolation.service.ts` (renderer choice and reconcile), `trip-isolation.service.ts`, `lib/transit/network-dim.ts` (the Portolan path only)
- the 14 deferral "dimming the transit network around a trip" and 14c's "dimming the rest of the network"

## Scope

1. **Line page:** draw the line as its own ribbon, wider and centred, with the rest dimmed. Fall back to drawing its shape through Portolan, then to 15c's plain overlay.
2. **Trips:** dim the network on a transit trip; hide it on a trip with no transit.
3. **Boards:** fade bullets for lines a board says aren't running.
4. **Stations:** narrow stations and bullets to the isolated line or the trip's legs.

## Line page

**Choosing a renderer** (`route-isolation.service.ts`). It settles within `RECONCILE_DEADLINE_MS` 2,500 ms or 6 hydration idles, and can upgrade for up to 20 idles:

1. **Portolan's ribbon**, when a mounted pyramid covers the route (`routeFilterExpr` finds it).
2. **Drawn by Portolan** (`setDrawnRoutes`):
   - Source `portolan-drawn-lines` (+ `-ghost`), `tolerance: 0`, `buffer: 128`, densified, styled like a ribbon.
   - Synthetic marker and station features go into `portolan-stations`.
3. **15c's plain overlay**, only when the network layer is off.

**Isolation** (`applyRibbonDim`, from each ribbon's stored original paint):

- **Opacity:** × `case(routeFilterExpr(route, at), 1, dim)`, with `dim` = 0.25 light / 0.42 dark.
- **Width:** × 2.0 for the line, × 0.65 for the rest.
- **Offset:** `case(route, 0, offset)` inside the zoom interpolate's outputs, so the line centres on its own track.
- **`routeFilterExpr`:** the token is in `,routes,`, and that route's own `acts` slot is awake at the hour. The slot is found through `ridx` (`index-of ';<id>='`, two digits, × stride 43). Tiles without `ridx` fall back to "any route here is awake".

**Geometry override:** when the timetable shape is wrong, `setIsolatedRouteGeometry` draws `portolan-isolated-line` (+ `-ghost`) from 15c's trimmed shape, and the tile ribbon dims with the rest.

**Stops:**

- `setIsolatedRouteStops(servedStops)` and `setStopService('route', runningAtStops)`.
- Stations within `PATH_MATCH_M` 160 m of the path stay, and bullets within `LEG_PATH_M` 400 m.
- Markers redraw as one dot `dots-HEX@0`.
- Station zoom gates drop to 0; the strip shows from z0; `icon-size` × 2.

**Exit:** leaving the page restores every stored paint and filter.

**Fork cost:** see *How to draw the network*, point 3. Measure the ramp relayout here.

## Trips (`trip-isolation.service.ts`, `transitFocus.networkMode`)

| Mode | When | Effect |
|---|---|---|
| `normal` | a line page is open, or there's no focused trip | as 15e |
| `dimmed` | the focused trip rides transit | every ribbon × dim, symbols at a flat `icon-opacity` / `text-opacity` of dim. `setTripLegs` narrows stations to the legs as above. |
| `hidden` | the focused trip has no transit | `visibility: none` on every `portolan-*` layer |

The trip's route band sits above the ribbons in the `route` slot (`aboveTransitBeforeId`). This replaces 14's static slot anchor once the network is drawn.

## Live service from boards (`setStopService`)

- **Sources:** 15b's board (source `place`) and the line page (source `route`) publish `Map<stopId, Set<route>>`.
- **Effect:** bullets in station strips whose stop is on a board that doesn't list them redraw with `~` (40 %), matched on `gtfs_ids`.
- **Clearing:** each source clears its entry when its view closes.

## Native design

The isolate and un-isolate change is a paint swap and isn't animated, as on the web. The camera fit stays 15c's.

## Data

No new endpoints. It reuses 15c's route detail and served stops, and 14's trips.

## Acceptance checks

1. **Isolate.** Opening the Blue Line with Transit on draws it double width, centred, with the rest at 25 % (42 % dark). Closing restores the network exactly (compare screenshots before and after).
2. **Uncovered route.** A route outside every pyramid is drawn from its shape by Portolan, with its stops.
3. **Trip.** A transit trip dims the network and keeps the trip's stations. A driving trip hides the network. Clearing the trip restores it.
4. **Board fade.** On a station page at night, bullets for lines not running are faded on the map strip and in the header alike.
5. **Performance.** Isolate and un-isolate at the fixture line cause no hitch over 2 frames on the reference Android device, or the fork fix lands first.
6. **Unit tests** port `isolation.test.ts`, `drawn-routes.test.ts`, `route-filter.test.ts`, the `station-symbols` path and service cases, and `portolan-trip-legs.test.ts`.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-network-isolated` | Blue Line page with Transit on | `/transit/route/<feedId>/<routeId>` with Transit visible |
| `dark-network-isolated` | same, dark | same |
| `light-network-trip-dimmed` | a transit trip | 14c fixture trip, Transit on |
| `light-network-drawn-route` | an uncovered route | as recorded |

## iOS as built

- **Pure port** (`lib/transit/portolan/Isolation.swift`, tested in `NetworkIsolationTests` from the web's `isolation.test.ts` and `route-token.test.ts`): `routeFilterExpr`, isolation opacity, width and offset over each ribbon's stored paint, the 0.25 light / 0.42 dark dim, and the route token's candidates and pick. A width that isn't a number or a top-level interpolate, like the ferry's legacy function copied from the basemap, is left unboosted; wrapping it made the engine refuse the layer.
- **Line page:**
  - `MapView` turns the open overlay's `feedId/routeId` and up to 8 of its stops into `NetworkIsolation`.
  - `TransitNetworkLayers` resolves the tiles' token from the mounted ribbons on each station read. Once found, it re-derives every ribbon's paint (the line double width and centred, the rest × 0.65 and dimmed), narrows stations and bullets to the line, and redraws markers as the line's own centred dot.
  - `TransitRouteStore.isDrawnByNetwork` then takes the plain overlay's line and stops off; leaving the page restores every paint.
  - Until a token is found, the network dims under the plain overlay.
- **Trips:** a focused trip (guidance, else the trip page) with a transit leg dims every ribbon and sets the station symbols to the dim; one without transit hides every `portolan-*` layer. A line page keeps the network normal.
- **Renderer choice:** while the network is on, it draws an open line page itself and 15c's overlay stands down (`TransitRouteStore.isDrawnByNetwork`), so nothing draws until the tiles claim the line or 2.5 s pass (`reconcileDeadline`, from the web's `RECONCILE_DEADLINE_MS`). Then an unclaimed line is drawn by Portolan: `portolan-drawn-lines` (+ `-ghost` over the buildings), `tolerance: 0`, `buffer: 128`, densified, at `widthExpr(2)`, with synthetic dots and stations whose strips come from the same `stopBulletsFor` as the stop list (`PortolanStore.stopBullets`, now shared). A later claim upgrades it; the web's 20-idle upgrade cap isn't ported, since resolution only runs on the bounded rereads after a rest.
- **Stations:** `StationSymbols.shown` takes a `View` (`SymbolView`): an isolated line keeps stations carrying it within `PATH_MATCH_M` 160 m of a stop on the running path (the overlay's served stops), a focused transit trip keeps its claimed legs' stations (`tripLegFor`, bullets within `LEG_PATH_M` 400 m of the leg's stops), and a drawn route takes the tiles' own stations off. Narrowed stops show from z0, with the bullet strip from z0 and marker `icon-size` × 2 (`Isolation.narrowedSymbol`), and keep full opacity while the ribbons dim.
- **Trip legs:** `TransitFocus.Leg` now carries the leg's stops and names. Each leg's lines resolve to tokens along up to 8 of its stops; a leg no pyramid claims within the deadline gets its stops lettered by Portolan with the line's curated bullet, and the trip's own line stays the line.
- **Board fade:** `StopServiceStore` keeps one answer per publisher: the place panel's board (`StopBoardModel.stopService`, the departures less the stop's skip alerts, keyed by place) and the line page's `runningAtStops` (keyed by `feedId/routeId`), each withdrawn when its page leaves. Bullets at a station whose `gtfs_ids` match a board fade by bare route id; elsewhere the timetable masks decide.
- **Trip line above the network:** `TripLayers` adds its lines through `RouteBandSlot`, which puts them just above the last `portolan-*` line layer (ghosts included) and lifts them back after ribbons or a drawn line mount (`aboveTransitBeforeId`, `routeBandLift`). Guidance's line stays in its own slot.
- **Not built yet:**
  - The geometry override (`setIsolatedRouteGeometry`): a line whose running path leaves the timetable's track keeps its tile ribbon.
  - The plain stop overlay for trip legs with the network off.
  - The 2-frame isolate performance check on a device.
- **Seen** in `/tmp/ios-main/shots/15g2/`:
  - `light-network-drawn-route`/`drawn-z0`: CATS 9 Central Avenue, which no pyramid draws, drawn in its blue with dots, names and bullet strips over the dimmed Blue Line.
  - `light-network-isolated`: the Blue Line at z13 with only its path's stations, strips showing below the usual z13.5; `isolated-after` restores the network.
  - `light-network-trip-legs`: 9th St to Atherton Mill on the 501, the trip line over the dimmed ribbons and only the ridden stations kept (CTC/Arena keeps its Gold bullet).
  - The board fade wasn't shot (no line was off its timetable during the check); it's covered by `StationNarrowingTests`.
- **Seen earlier** in `/tmp/ios-main/shots/15g/`:
  - `light-network-isolated`: the Blue Line wide and solid, Gold and Amtrak at 25 %, only Blue Line stations named.
  - `after`: closing restores the network.
  - `light-network-trip-dimmed`: a 501 transit trip.
  - `light-network-trip-hidden`: a driving trip, with no network.
  - The dark isolated shot missed the line and wasn't retaken.

---

## Data summary (all phases)

| Call | Auth | Phase |
|---|---|---|
| `GET /proxy/portolan/index.json`, `/<feed>/routes.json`, `/<feed>/stops.json` | None | 15 |
| `GET /proxy/portolan/<tier\|feed>/tiles.json`, `/style.json`, `/{z}/{x}/{y}.mvt` | None | 15e |
| `GET /places/widgets/transit` | Session optional | 15b |
| `GET /transit/alerts` | `optionalAuth`, 300/min, `trips:read` for tokens | 15b, 15c (and 14c) |
| `GET /transit/route-detail`, `/service-at-stops`, `/trip-stops` | same | 15c |
| `GET /transit/route-vehicles`, `/shapes` | same | 15d |
| `GET /transit/resolve-route` | same | 15f |
| `GET /transit/departures` | same | 14c (not used by these phases) |
| WS `transit:subscribe` / `transit:viewport` / `transit:unsubscribe`, inbound `transit:vehicles` | Session (socket ticket) | Deferred (15d) |

**Shared rules for these endpoints:**

- **Barrelman:** every `/transit/*` endpoint is `transit.controller.ts` → `requestBarrelman` → Barrelman `/transit/*`, with the key added on the server and a 10 s timeout.
- **No Barrelman:** 501 when Barrelman isn't configured. Each phase degrades:
  - bullets fall back to GTFS
  - the board shows its empty state
  - the line page shows the unavailable state
  - the network row stays hidden
- **Transitland:** the legacy integration isn't used.

## Platform differences

- **Times (both):** in the locale's short style (`DateFormatter` / `DateTimeFormatter.ofLocalizedTime(SHORT)`), everywhere. The web mixes a fixed 24-hour `HH:mm` on boards with locale times elsewhere (see *Open questions* 4).
- **Distances (both):** the device's measurement system, as 10. The web writes "{n} m" on nearby lines whatever the units.
- **Board refresh (both):** refetched on returning to the foreground after 60 s. The web never refetches an open board.
- **Alert tiers (both):** in effect vs upcoming is re-evaluated on the 60 s clock.
- **Vehicle taps (both):** a map tap toggles selection, like the panel.
- **Power saver (both):** the system's Low Power Mode / Battery Saver stands in for the web's power-saver setting (×3).
- **Network (both):**
  - The fork is always present, so ramps are eased and line bullets always draw. The web drops both on stock MapLibre.
  - Row wraps use platform text measurement with the web's 12 % slack, because Native has no glyph-advance API.
  - Hydration fires on map idle and source-loaded callbacks with a fingerprint check, in place of GL JS's private `latestFeatureIndex`.
- **Vehicles (both):** drawn as a symbol layer updated per frame, not as view markers. The web uses DOM markers.
- **iOS:** missing images come through `MLNMapViewDelegate.mapView(_:didFailToLoadImage:)`. Hydration uses `MLNVectorTileSource.features(sourceLayerIdentifiers:predicate:)` and `mapViewDidBecomeIdle`.
- **Android:** missing images come through `addOnStyleImageMissingListener`. Hydration uses `VectorSource.querySourceFeatures` and `addOnDidBecomeIdleListener` / `addOnSourceChangedListener`.
- **Android:** 15f waits for the fork's OpenGL ES render checks.
- **iOS (15): bullets keep the web's fixed point sizes** (22, 26 and 34 pt), as Apple Maps' line badges do, instead of scaling with Dynamic Type; the row text beside them scales ([HIG: Typography](https://developer.apple.com/design/human-interface-guidelines/typography)). Angular outlines are SwiftUI paths from the web's polygons, so the hairline border and raised shadow only finish the rectangles, as on the web.
- **iOS (15): trip lines carry their curated outline.** `withCuratedTripColors` also stores the bullet's `shape` on the segment (`lineShape`), so `TripBar`, the leg chips and the transit leg card draw the LYNX pill as the map does. The web's trip bullets stay circles.
- **iOS (15): curated bullets on search suggestions.** A `transit_route` suggestion wears `bulletFor` at the result's point, where the web's palette shows the feed's own short name and colour; a `transit_stop` suggestion opens the station from the stop index. The search results list still opens a GTFS-only stop by name and point.
- **iOS (15): the bullet gallery** is the Debug-only launch route `-route transit-bullets` (`light-`/`dark-transit-bullet-gallery`).
- **iOS (15b): Maps' station card layout.** Each Overview row carries its own bullet, the headsign and the line name, with the next run large and the following two small, as Maps lists departures ([HIG: Maps](https://developer.apple.com/design/human-interface-guidelines/maps)); the web puts a route heading over comma-separated times. Departures is a segment beside Overview, Reviews and About, and the tab's runs three to eight are a secondary line of clock times with a new day's name inline rather than in a pill.
- **iOS (15b): one alert query per stop.** The card, the tab and the header share the tab's query (the stop and its parent station, every route on the board, upcoming included), so one fetch serves all three (*Open questions* 15).
- **iOS (15b): "Now" is `place.transit.now`**, the web board's capitalised word, rather than `directions.departure.now`. The clock is `TimelineView(.everyMinute)`; the board refetches when the app returns after more than 60 s, as both apps do.
- **iOS (15b): nothing on the board opens a line or run yet** (15c), header bullets included; connecting station names open their station. An early run's delay is in system cyan, the web's sky.
- **iOS (15b) screenshots:** CTC/Arena and the Church & Trade stop, through a throwaway production proxy that served a fixture alert response (NO_SERVICE, a detour ending in 30 minutes, a notice, two scheduled changes) for `light-stop-alerts` and the bus stop. `light-stop-later` (Show later departures loaded) is extra. `light-stop-empty` isn't taken: the board always returns the next runs, so no live stop shows the empty state; the empty view is the system `ContentUnavailableView`. `ParchmentUITests/StopDeparturesScreenshots` takes the alert and overview shots.
- **Android (15): bullets keep the web's fixed sizes** (22, 26 and 34 dp, glyphs 12, 14 and 18 sp in the system font, semibold), as Google Maps' line badges do. Angular outlines are Compose `GenericShape`s from the web's polygons; the rectangles take a 1 dp shadow and the white 15 % hairline ([M3: Elevation](https://m3.material.io/styles/elevation/overview)). A word on a diamond or triangle is clipped by the outline, as on the web.
- **Android (15): the directions bar keeps its 20 dp bullets** and the leg card's rail its 28 dp ones, so they sit in the bar and rail 14 laid out; both now take the curated shape (`TimelineSegment.lineShape`, and `shape` on each interchangeable route) with the curated colour.
- **Android (15): a pill bullet in a search row is wider than the 32 dp icon slot**, so that row's text starts a little further in. Results take the same bullet at 40 dp.
- **Android (15): the bullet gallery** is the debug launch route `--es route route-bullets`. Search stops open through `osmForStop` after `ensureStopIndexAt`, so the suggestion tap waits for the stop index (one fetch per feed per session).
- **iOS (15), as Android:** each interchangeable route on a leg card takes its curated shape with its colour, and `transit_route` rows in the search results list wear the same `md` bullet as suggestions, so a pill there starts the row text a little further in.
- **Android (15b): Google Maps' station sheet layout.** Overview lists a row per route and direction with its `md` bullet, the headsign in `bodyLarge` and the line name under it, the next run in `titleMedium` and the next two in `bodySmall`; the Departures tab puts each route's bullet and name over its directions instead, under dividers. Live runs and runs within the minute are green (the header's open colour) with a pulsing `sensors` mark; times turn over with a vertical `AnimatedContent` slide, still under Reduce Motion ([M3: Lists](https://m3.material.io/components/lists/overview)).
- **Android (15b): alerts take theme containers.** Severe disruptions sit on `errorContainer`, warnings on `tertiaryContainer` (pink in the Parchment scheme, not amber), notices on the surface; an early run's delay is `tertiary` and a late one `error`. Scheduled changes are a `LazyRow` of 190 dp `OutlinedCard`s, the chosen one outlined in the primary ([M3: Cards](https://m3.material.io/components/cards/overview)).
- **Android (15b): two alert queries per stop, as the web.** The card filters skips with the stop's own query, and the tab asks with every route and upcoming work (*Open questions* 15); both go through the shared store, so the header's dimming follows the card's.
- **Android (15b): the board loads beside the other widgets**, kept through refetches: it refetches when the app returns after more than 60 s (checked on the emulator: one new `/places/widgets/transit` after 66 s away) and "Show later departures" replaces the tab's runs only. Nothing opens a line or run yet (15c); a connecting station's name opens its station.
- **Android (15b) screenshots:** CTC/Arena (`way/1186330002`) and the West Trade St at Church St stop (`node/9215059836`) at about 01:45 local, so most header bullets are dimmed and the next runs are at 05:00; `light-stop-alerts` used a fixture alert response from the throwaway proxy (NO_SERVICE posted 90 minutes ago, a detour ending in 30 minutes, a notice, two scheduled changes), with `light-stop-alerts-scheduled` and `light-stop-later` extra. `light-stop-empty` isn't taken: the board always returns the next runs. Check 3 (01:30 injected) is covered by the day-label unit tests; the device clock can't be set without root. The device runs used a local engine build without the landmark hold timer (07c), since `…-terrain.21` freezes the map wherever a landmark loads, Charlotte included.

- **iOS (15c): the overlay is the web's code, not this spec's numbers.** One uncased line in the route colour (`#007cbf` without one) at the ribbons' width curve (`widthExpr(1)`: 1, 2, 3, 3.6 at z10, 13, 15, 16), densified to 120 m with `tolerance: 0`; stops as white circles (radius 4, stroke 2.5; ends 6 and 3) with their names in Geist SemiBold 11 and the station label ink and halo; the camera fits the whole shape and every stop, not just the served ones. Both apps should draw it this way. The sources and layers go in as the web's own JSON through the engine's runtime `addSource(identifier:json:)` / `addLayer(json:below:)` (`…-terrain.19`), the line below the `route` slot anchor and the stops below the place pin.
- **iOS (15c): Maps' line card.** The `lg` bullet, the name in `.title2.bold()` and the direction switcher (segments while both labels fit, via `ViewThatFits`, else a menu with `chevron.up.chevron.down`) are pinned above the list with the followed run, as the web pins them ([HIG: Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls), [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons)). The spine and dots are drawn per row in a `Canvas`, so rows size to their bullets without measuring; transfer bullets wrap under the name rather than trailing it, and the timetable marker uses the line's vehicle symbol (`tram.fill`, `bus.fill`, …). With no GTFS colour the spine is the label colour, the web's foreground; CATS publishes none, so the Blue Line's spine is black while its curated bullet is blue (*Open questions* 9).
- **iOS (15c): opening a run from the board is the whole row.** A board row's bullet opens the line and the rest of the row follows its next run (`?trip=`), so every target is 44 pt; the web also lets each later time open its own run. The Departures tab's route heading opens the line, with a chevron. Header, transfer, nearby and line-page bullets open their line, each zooming out of the bullet (00c).
- **iOS (15c): the map follows the top of the stack.** Pushed pages stay mounted under the one on top, so a line page draws its overlay and frames the line whenever it becomes the top page (opened, or returned to with Back) and clears it when covered or closed. `?trip=` is followed as soon as the line loads, so it never waits. `/transit/route-detail` is cached by `URLCache` for its hour (`max-age=3600`), as the browser caches it.
- **iOS (15c): Recents stores the feed's own bullet,** as `transitRouteToRecentPlace` does, not the curated one *Load* asks for, so a CATS line shows "501" on the theme colour there. Storing the curated bullet would change the entry both apps and the web share.
- **iOS (15c, iOS only): a station's "Inside" list names each line once.** OSM maps a track per direction, so CTC/Arena's children listed "LYNX Blue Line" twice, and the web does too (`scoreAndRankChildren` doesn't dedupe). The app keeps the first child per name among the rail track presets (`railway/light_rail`, `subway`, `rail`, `tram`, `monorail`, `narrow_gauge`, `funicular`), in the preview, its count and the full list; paging still counts the server's rows.
- **iOS (15c) screenshots:** the Blue Line (`886/501`) at about 02:00 local through a throwaway production proxy serving fixtures for `service-at-stops` (every stop running the line but Old Concord Road and Sugar Creek), `alerts` (NO_SERVICE at I-485 Station, so the shape ends at Sharon Rd West) and `trip-stops` (a run calling every two minutes from 16 minutes ago), since production names a run's calls only once it is tracked live. `ParchmentUITests/TransitLineScreenshots` opens it from the CTC/Arena header bullet (`light-line-from-station`), a transfer bullet (`light-line-transfer`), Back (`light-line-back`), a board row (`light-line-board-run`), checks Try again against a server that fails for 20 s (`light-line-error`), and shows the station's children (`light-stop-inside-lines`). Check 7 (Recents) isn't run in the app: recording needs a signed-in account, and the production proxy has none; the unit tests cover the recording.
- **iOS (15c) design pass** (parity step 5; before in `/tmp/parchment-native/ios/15c-before/`, after beside it): the `lg` bullet now sits on the name's first baseline rather than 5 pt below its centre; the direction segments span the card, as the alerts and list below do, and fall back to the menu only when a label won't fit half the width (44 pt tall, the HIG minimum); the loading skeleton takes the page's own shape (bullet, name, switcher, stops down the spine) instead of a generic list; a line with no stops shows no empty Stops heading. Light, dark, loading, not found and unavailable were each shot again and looked at.
- **Android (15c): the overlay is the web's, as on iOS.** One uncased line at the ribbons' width curve with `tolerance: 0`, white stop circles (radius 4, ends 6) and their names; typed `LineLayer` / `CircleLayer` / `SymbolLayer`s rather than runtime JSON, the line in the `route` slot and the stops under the place pin. The line page frames from straight above (pitch levelled) over 800 ms, as Google Maps shows a whole line; a fit at the map's own steep pitch landed at zoom 8.
- **Android (15c): curated colour on the spine and map.** When the feed gives a line no colour (CATS), the spine, dots, vehicle marker and map line take its curated bullet colour, so the Blue Line is blue everywhere; iOS and the web fall back to the foreground (*Open questions* 9).
- **Android (15c): Google Maps' line sheet.** The `lg` bullet, the name in `titleLarge` (up to 2 lines) and the sheet controls head an opaque pinned header that lifts to `surfaceContainer` once stops scroll under it (M3 scrolled top app bar). Directions are a `SingleChoiceSegmentedButtonRow` while both labels are 16 characters or fewer, else an `ExposedDropdownMenuBox` on a 48 dp `surfaceContainerHigh` row. Stops are 48 dp `LazyColumn` rows with the spine drawn by `drawBehind`, transfer bullets in a `FlowRow` under the name, and times trailing on the name's baseline. Passed stops and spine take `outlineVariant` ([M3: Lists](https://m3.material.io/components/lists/overview), [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview)).
- **Android (15c): a board row opens the line following its next run,** in the card, the tab and the transfers; the tab's route heading, header bullets, transfer lines without times and the line page's transfer bullets open the line. `?direction=` holds the label, as the web writes it. Leaving and returning reloads the page (a popped entry isn't kept), and the HTTP cache serves the hour-long `route-detail`.
- **Android (15c): Spanish gained** `stops`, `followedRun`, `followedRunUnknown`, `stopFollowing`, `followRun` and `vehicleType`; the unavailable state uses 10's `place.unavailable.*` with Try again.
- **Android (15c) screenshots** (`/tmp/parchment-native/android-15c/shots/`): the Blue Line through the throwaway proxy with fixture alerts and a fixture run calling every 3 minutes from 12 minutes ago; error and loading by a proxy that fails or delays `route-detail`. Recents (check 7) wasn't run with a real account; served-stop fixtures (check 3) are covered by the unit tests.
- **Android (15c) design pass** (before: `before-*.png`, after: the unprefixed names): the map now frames from a pitched camera, the spine takes the curated colour instead of black, times sit on the stop name's baseline, the pinned header tones up when scrolled, the skeleton dots line up with the spine and the names, and the title wraps to 2 lines beside Back.

- **Android (15g): built, but for the ferry lanes.** A line page finds its route's token among the mounted ribbons on each camera idle (`probesAlong`, 8 stops) and isolates it from each ribbon's mounted paint. With no token after 2.5 s or 6 idles it draws the line through Portolan (`portolan-drawn-lines` plus a ghost, `routeLineLayer` JSON at `ISOLATION_WIDTH`, `tolerance: 0` rather than densified, as 15c's overlay). Its stops go into `portolan-stations` as `drawnStationSymbols`, with each stop's `stopBullets`, and the network dims. It keeps looking for a ribbon for 20 more idles. While the network draws the line, 15c's overlay draws nothing, its stop circles included (`MapCanvasState.networkDrawsLine`); before it settles the overlay stays, so the map is never blank. When `pathLeavesOwnTrack`, the running span is drawn as `portolan-isolated-line` in the ribbon's `route_color` and class (`modeStyle` read off a `mode` property on the line) and the tile ribbon dims with the rest (`IsolationView.overridden`). Stations narrow through `SymbolView`: within 160 m of a served stop for a line, on a leg's stops for a trip, with bullets within 400 m of the leg (`tripLegFor`); markers redraw as `dots-HEX@0`. Narrowed stops show from z0 with doubled dots (the layers' `minZoom`, `icon-size`, and the strip's `step` from 0) and keep full strength while the network dims. A trip leg no pyramid draws gets its stops drawn, its line staying the trip's own. Boards publish to `MapCanvasState.stopService` by source (`place` from the station sheet, `route` from the line page) and `serviceAt` fades their bullets by bare route id over the timetable. Route slot layers are tracked per style (Native layers carry no metadata) and go just above the last `portolan-*` line layer. After any mount, `routeBandLift` moves them back over ribbons that mounted later, by removing and re-adding the same layer object. Ferry lanes keep their legacy `{stops}` width unboosted (accepted). Checked through the throwaway proxy: the Blue Line isolates and narrows to its stations with strips from z10 (`light-`/`dark-network-isolated`), closing restores the network and its z11 / z13.5 gates (`light-network-restored`), CATS 22 (no bus ribbons in production) is drawn by Portolan with its stops and strips (`light-network-drawn-route`), and a 36th St → East/West transit trip dims the network and keeps only CTC/Arena and East/West Blvd (`light-network-trip-dimmed`). Shots in `/tmp/parchment-native/android-15gx/shots/final/`. Not checked on device: the board fade (CTC/Arena's map strip carries only Blue, which was running; unit-tested), the geometry override (no live detour), and check 5's frame timing on the reference device.

## Dependencies (outside the apps)

1. **Style export** (`web/scripts/export-map-styles.ts`):
   - `portolan-layers.json`: the ribbon and symbol layer templates, constants and expression templates (*How to draw the network*), with a substitution test.
   - The basemap's transit POI layer ids, in `layer-groups.json`.
2. **Web i18n** (both locales):
   - **New keys:** `place.transit.stopCode`, `.moreRuns`, `.operatedBy`, `.providedBy`, `.toStop`, `.routeNotFound`, `.nearStop`, `.updatedAgo`. The web should use them in place of its hard-coded English.
   - **Spanish translations** are missing for `place.transit.departures`, `vehicleType.*`, `activeVehicles`, `selectVehicle`, `closestVehicle`, `followedRun`, `followedRunUnknown`, `stopFollowing`, `followRun`, `everyNMin` and `stops`. The apps fall back to English until they're added.
3. **MapLibre Native fork:**
   - The OpenGL ES render checks before 15f on Android.
   - The isolation relayout fix if 15g's measurement calls for it.
4. **Server:** none required. *Open questions* 16 would add `cancelled` to `TransitDeparture`.
5. **Android:** replace `R.string.transit_route_title` with a web key (00b).

## Known gaps

- **Departures offline:** waits for Offline maps.
- **Viewport vehicles over the socket:** waits for a layer template.
- **Station-step focus** inside indoor venues: waits for Indoor maps (14c).
- **The line page's Departures and headway section:** not built until the web passes a departure context.

## Open questions

Web bugs found while writing this spec. The apps follow the web except where *Platform differences* says otherwise.

1. **The line page never gets a departure context.** The router passes only `feedId` and `routeId` (`router/routes/map-routes.ts:117`, `TransitRouteDetail.vue:91-96`), so `originStopName`, `headsign` and `routeDepartures` are never set (`TransitRouteDetailPanel.vue:49-54, 423-430`). As a result:
   - The Departures and headway section (`:579-594`) can never render.
   - Directions are always the hard-coded "To {last}/To {first}" (`transit-route.store.ts:174-191`).
2. **Every fetch error reads "Route not found"** (`transit-route.store.ts:294-296`, panel `:727-730`), with no retry. `isLoading` starts false, so the text can flash before the load starts.
3. **Hard-coded English on the web:**
   - `formatCountdown` (`transit-departures.ts:248-253`) and the panel's `nextLabel` (`:202`)
   - "Departures" (`:581`), "Near {stop}" (`:240`), "To {stop}" (store `:190`), "Route not found"
   - "Stop ID:", "+N more", "Operated by", "View on Transitland" (`StopDeparturesTab.vue:153, 216, 258, 274`); the last has an unused key
   - "Transit information provided by" (`PlaceTransitCard.vue:262`)
   - the vehicle tooltip (`TransitVehicleMarker.vue:50-77`)
4. **Mixed clocks:** stop boards use a fixed `HH:mm` (`departure-time.ts:18`), while the line page, alerts and trip boards use locale times.
5. **Two countdowns disagree:** the stop board truncates minutes with English text; the trip board rounds with `directions.departure.*` (`trip-display.ts:57-77`).
6. **Stop boards never refresh** (`useWidgets.ts` has no poller), though they show live times.
7. **Alert tiers don't track time:** `inEffect` and `upcoming` read `Date.now()` in computeds with no reactive clock (`useTransitAlerts.ts:66-67`). The same goes for `upcomingDepartures` (store `:239`).
8. **`ServiceAlertRow`'s doc says `when` can be "Now"**, but `when()` returns null in effect, and `alerts.now` is unused.
9. **Fallback colours disagree:**
   - `RouteBullet` uses `--primary`.
   - The line header, vehicle dot and marker use `--foreground` / `--background`.
   - Ordering and luma use `#888888`.
10. **The operator is fetched but not shown** on the line page (`agencyName`). The apps show it as the subtitle when the direction isn't shown. Should the web?
11. **Direction by bearing:** vehicles without a bearing always count as forward (`route-projection.ts:65`). In reverse, "Near X" names a stop the vehicle has passed (panel `:237-240`).
12. **A map tap only selects a vehicle**, while the panel toggles (`transit-focus.store.ts:117-119` vs panel `:243-245`).
13. **`?trip=` waits forever**, unlike `?vehicle=`'s 30 s (`TransitRouteDetail.vue:56-64`).
14. **Nearby distances ignore units** (`StationTransfers.vue:186`).
15. **Two alert fetches for one stop:** `PlaceTransitCard` and `StopDeparturesTab` build different query keys for the same stop.
16. **No `cancelled` on stop departures:** `adaptDeparture` (`server/src/services/transit/departures.service.ts:56-91`) drops it from `TransitDeparture`, so stop boards can't show a cancelled run though Barrelman reports it. There's also no platform or track field anywhere.
17. **`TransitLegCard` renders the legacy `transitDetails.alerts` block** (`:280-294`) beside the new alert rows, so an alert can show twice.
18. **Trip focus keeps polling vehicles** whenever `directionsStore.trips` exists (`trip-focus.store.ts:128-143`), even after leaving Directions.
19. **The viewport vehicle feed is unreachable:** no default layer template defines `transit-vehicles` (`transit-vehicles-layer.ts:78-95`).
    - The poller drops a subscribe past its caps without telling the client (100 total, 5 per user; `transit-poller.service.ts:23-25`).
    - The store subscribes twice on every reconnect (13a item 9).
    - Should the feed get a template or be removed?
20. **Barrelman's vehicle cache is 5 s** (`vehicles.service.ts:83-86`), while its route docs say 10 s.
