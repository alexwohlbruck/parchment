# 10e · Map tools

Three tools for asking the map a question about a spot: **Measure** (the length of a path, or the area it encloses), **Circle** (a radius, its circumference and area) and **Travel time** (how far you can get from a point, or to it, in so many minutes). They're reached from the map menu's **Measure** submenu, which 10d leaves hidden for this feature, and 14 and 17 defer them here.

This feature clones:

- `web/src/components/map/tools/` (all of it): `MeasureTool.vue`, `RadiusTool.vue`, `IsochroneTool.vue`, `MeasureToolPanel.vue`, `MeasureReadout.vue`, `MeasureDot.vue`, `UnitSystemToggle.vue`, `MeasureExportActions.vue`
- `stores/map/map-tools.store.ts` with `map-tools.store.test.ts` (tool state, measure history, radius state)
- `stores/directions/isochrone.store.ts` with `isochrone.store.test.ts` (inputs, debounce, superseding, errors)
- `composables/map/useMapTool.ts` (click capture, Escape, style reloads), `composables/map/useMeasureUnits.ts` with its test (unit choice and cycling), `composables/map/useAreaLayer.ts` (the circle and isochrone fills)
- `lib/measure/measure.ts` and `lib/measure/measure-click.ts` with their tests (formatting, lengths, areas, insert and close rules, `nextMeasurePoints`)
- `lib/directions/isochrone.ts` with `isochrone.test.ts` (durations, band opacities, cutting contours into bands)
- `services/directions/isochrone.service.ts` (`fetchIsochroneBands`, shared with 17d)
- `lib/canvas/measurement-annotations.ts` with its test (results as canvas marks)
- `lib/layers/tool-layers.ts` (layer ids and paint)
- the Measure submenu in `components/map/ContextMenu.vue` (`measureDistanceOnSelect`, `measureCircleOnSelect`, `isochroneOnSelect`)
- `views/Map.vue`'s tool slot and `toolLiftStyle` (map buttons ride above the tool's sheet)
- server: `controllers/directions/isochrone.controller.ts` and `types/isochrone.types.ts` (the contract; no server change)

## Scope

**In this feature:**

1. The Measure submenu in 10d's card and pointer menu.
2. One active tool at a time, its sheet, and closing it.
3. Measure: placing, inserting, moving and removing points; closing and reopening the loop; distance, perimeter and area; undo and redo.
4. Circle: centre, edge, moving and resizing; radius, circumference and area.
5. Travel time: origin, mode, direction, reach and rings; the request; bands on the map and their areas; loading, errors and retry.
6. Units: the panel's own metric / imperial switch and tap-to-cycle units.
7. **Save to canvas** and **Export** for each result.
8. A centre crosshair with a placing button, the Google Maps way, which is also the accessible path.

**Hidden until their feature lands.** Left out, not disabled, as 10d does:

| Item | Waits for | Why |
|---|---|---|
| **Save to canvas** | Canvas, 17b ([17-canvas](17-canvas.md)) | Needs `createCanvasWith`, `emptyCanvasBody` and the canvas editor route |
| **Export** | Canvas, 17b | Needs `canvasCollection` and the GeoJSON, KML and CSV writers (only GPX exists today, from 13e) |

When both are hidden the result has no action row at all.

**Not planned:**

| What | Why |
|---|---|
| Live rubber band under a mouse pointer for Measure | The web doesn't have one either; the crosshair's guide plays that part on touch |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Tools, their store, layers | built (see *iOS as built*) | none |
| Map menu | 10d built; the Measure submenu is turned on by this feature | 10d built; Measure row hidden |
| Haversine | `GeoLine.haversineMeters` | `lib/geo/GeoLine.kt` `haversineMeters` |
| Colour helpers | `adjustLightness` (`lib/directions/TravelMode.swift`) | `lib/color/ColorTint.kt` `adjustLightness` |
| Unit system | `lib/units/UnitSystem.swift`, `AppStore` | `UnitSystem` in `stores/AppStore.kt` |
| Distance formatting | `lib/units/DistanceFormat.swift` (route distances, not these rules) | `lib/units/Distance.kt` (same) |
| Geo files | `lib/geo-file/GeoWrite.swift`: GPX and `geoFilename` only (13e) | `lib/geofile/GeoWrite.kt`: same |
| Handles and map overlay | not built (17c specifies them) | not built (17c) |
| Isochrone client | not built (17d specifies `IsochroneService`) | not built (17d) |
| Undo | `BannerStore.undoable`, latest change only (18c adds the stack and scopes) | `HistoryStore`, same |

**New in both apps:** the tools store, the isochrone store, the measure and isochrone libraries with the web's tests as fixtures, the three tool sheets, the map layers, the dots, the crosshair, and the Measure submenu. **Shared with 17:** the handle overlay and gesture class (17c) and `IsochroneService` with `toIsochroneBands` (17d). Whichever feature ships first builds them; the other reuses them.

## Opening and closing

### From the map menu

10d's **Measure** row (`map.contextMenu.measure`, `ruler`) becomes visible. It's a submenu in both the card and the pointer menu:

| Row | Label | Icon (web / SF / Material) | Action |
|---|---|---|---|
| `measure-distance` | `measure.addMeasurement` while Measure is active, else `measure.distance` | `ruler` / `ruler` / `straighten` | Measure inactive: activate it and push `[point]` as its first point. Active: `nextMeasurePoints(points, { lngLat, point }, project, closed)` with the pressed screen point; push the result unless it's `null` (a closed path with the press off its edges) |
| `measure-circle` | `measure.circle` | `circle-dot` / `smallcircle.filled.circle` / `adjust` | activate Circle and set its centre to the point (radius not yet set) |
| `measure-isochrone` | `isochrone.title` | `radar` / `dot.radiowaves.left.and.right` / `radar` | activate Travel time, **then** set its origin. Activating clears the isochrone store, so the other order throws the origin away |

Choosing any of them closes the card and removes its pin (10d). This is the **only** way in, as on the web: no button, search command or shortcut opens a tool.

### One tool at a time (`setActiveTool`)

`activeTool` is `none`, `measure`, `radius` or `isochrone`. Setting it clears every other tool's state: measure points and history, the radius state, and the isochrone store's origin, bands, meta, status and error (`clear()`). The isochrone **inputs** (mode, reach, rings, direction) are not cleared; they last for the app session, in memory only.

### Closing

Any of these sets `activeTool` to `none`, which removes the tool's layers, dots and crosshair:

- the close button (`measure.close`, `radius.close`, `isochrone.close` as its accessibility label)
- swiping the sheet away (iOS) or dragging it down past its peek (Android); the web's sheet is `dismissable`
- back on Android (predictive)
- Escape on a hardware keyboard (`useMapTool`'s hotkey), unless something else has claimed Escape (the canvas editor's `escapeCapture`)
- **Save to canvas** succeeding

A closed tool doesn't come back; reopening starts empty, with the unit switch back on the app's setting.

### While a tool is open

- **Routes:** the tool stays open as the content sheet moves between pages, as on the web where it lives over the map rather than in a route. On an immersive or chrome-less route (guidance, route preview: the web's `!hideUI && !immersive` slot), its sheet, layers and dots are taken down but `activeTool` and its state are kept; leaving the route puts them back.
- **The canvas editor** (17) claims taps too. Opening a canvas closes the active tool. (The web doesn't arbitrate; see *Open questions*.)
- **The map menu still opens** on a long press or secondary click (10d), presented above the tool's sheet. That's how "Add measurement" reaches an existing measurement.
- **Style reloads** (basemap swap, light and dark) re-add the tool's sources and layers and redraw from state (`onStyleLoad`).
- **The accent colour** (09b) recolours the lines and fills live.
- **The map doesn't move under the points:** the sheet's height lifts the map buttons above it (`toolLiftStyle`) but is never added to the map's padding.

## Taps on the map

While a tool is active, it takes every single tap on the map before anything else:

- **Where it lands:** at the tapped coordinate (`convert(_:toCoordinateFrom:)` / `projection.fromScreenLocation`), with the tapped screen point. Nothing under the finger opens: not a POI, a saved place, a search result or a station. The web guarantees this only for Measure (`activeTool === 'measure'` in every POI handler); the apps extend it to all three tools (see *Platform differences*).
- **Double tap still zooms, and pans, pinches and rotations move the map.** A tap is counted only after the map's double tap fails (iOS `require(toFail:)`; Android's `OnMapClickListener` is already single-tap-confirmed).
- **Dots first:** a tap within a dot's hit area goes to the dot (see each tool), not to the map.
- **Gestures:** a touch that lands on a dot takes the gesture before the map can pan (17c's pattern: iOS a `UIPanGestureRecognizer` the map's pan `require(toFail:)`s, began only on a dot; Android `setOnTouchListener` consuming the stream and turning off scroll gestures until up or cancel). A cancelled touch puts the dot back where it was.

## The crosshair and the placing button

Google Maps' *Measure distance* places points with a fixed crosshair at the centre of the map and an **Add point** button: you move the map, not your finger. The apps add the same to all three tools, alongside tapping. It lets a point be placed precisely under a fingertip-sized target, and it's how VoiceOver and TalkBack users place points at all.

- **When it shows:** chosen by the input that opened the tool, not by screen size, so touchscreen laptops, iPads with a trackpad and Chromebooks get the right one. A touch or pen long-press opens it in crosshair mode; a mouse or trackpad secondary click opens it in tap mode, without the crosshair, the button or the guide. With no gesture behind it, it falls back to the device: no fine pointer attached means crosshair, otherwise a coarse primary pointer means crosshair. The first map input of the other kind switches the mode, and a tap places in either mode. Web: the `contextmenu` event's `pointerType` (`touch` and `pen` versus `mouse`), then `(any-pointer: fine)` and `(pointer: coarse)` (`placementModeFor`). iOS: `UITouch.type` `.direct` or `.pencil` versus `.indirectPointer`. Android: `MotionEvent.getToolType` `FINGER` or `STYLUS` versus `MOUSE`. Crosshair mode uses the finger thresholds below; tap mode the cursor ones.
- **Crosshair:** a 24 pt/dp `plus`-shaped mark (2 pt strokes, the label colour with a 1 pt halo in the background colour) centred on the **visible** map: the area above the tool's sheet and below the top bar. It isn't hit-testable. Hidden with the tool.
- **Button:** a single placing button at the bottom trailing corner of the visible map, above the sheet. Its label and action follow the tool's state:

| Tool and state | Label | Action |
|---|---|---|
| Measure, open path | `measure.addPoint` | as a map tap at the crosshair |
| Measure, closed loop | `measure.addPoint` | as a map tap at the crosshair: inserted if the crosshair lies on an edge, otherwise the button is disabled |
| Circle, no centre | `radius.setCenter` | set the centre at the crosshair |
| Circle, centre placed, radius not set | `radius.setRadius` | confirm the radius at the crosshair |
| Circle, radius set | hidden | |
| Travel time | `library.routeBuilder.point.startHere` | set the origin at the crosshair (a new request) |

- **Guide:** in Measure, with an open path of 1 or more points, a dashed line runs from the last point to the crosshair (17's guide: `#6b7280`, 2 pt, dash 6/5) on the overlay. It isn't counted in the readouts until the point is added.
- **Circle preview:** with a centre placed and no radius yet, the crosshair stands in for the web's mouse pointer: as the map moves, `radiusMeters` follows the haversine distance from the centre to the crosshair, so the circle and its readouts update live (the web's `mousemove` handler). Tapping the map or **Set radius** confirms it. With the crosshair on the centre (radius 0) nothing is drawn and the hint shows.

## Measure

### State (`map-tools.store.ts`)

- `measurePoints`: the points in order. A **closed** path repeats its first point at the end (`isMeasureClosed`: 3 or more points, last equal to first within `1e-9`).
- History: `measureHistory` (snapshots) and `measureHistoryIndex`. `pushMeasureState(next)`:
  - the first push records `[[], next]` and sets the index to 1, so undoing the first point returns to empty
  - later pushes drop everything after the index, append, and move the index to the end
- `measureUndo` / `measureRedo` step the index and restore that snapshot. `canUndo` is index > 0; `canRedo` is index < last.

### Placing (`handleMapClick`, `nextMeasurePoints`)

A tap at `{ lngLat, point }` with the projection of the current camera:

1. **Off screen** (the coordinate doesn't project): append it.
2. **On an edge:** the nearest segment within the **insert distance** gets a new point at the tap's projection onto it (`findSegmentToInsert`, interpolated linearly in lng/lat at `t`). Skipped when that point lies within the **vertex distance** of either end (it would duplicate a vertex); then fall through.
3. **Closed path:** nothing else happens.
4. **Near the first point** (3 or more points) within the **close distance**: append a copy of the first point, closing the loop.
5. Otherwise: append the tap.

| Threshold | Web (cursor) | Apps (finger) |
|---|---|---|
| Insert distance (`INSERT_THRESHOLD_PX`) | 12 px | 16 pt/dp, as 17's stroke pick-up |
| Close distance (`CLOSE_LOOP_THRESHOLD_PX`) | 12 px | 22 pt/dp, as 17's polygon closing |
| Vertex distance (`VERTEX_NEAR_PX`) | 8 px | 8 pt/dp |

Port `nextMeasurePoints` with the thresholds as parameters, and use it for map taps, the crosshair button and the menu's Add measurement alike. The web's `MeasureTool.vue` writes the same three-way decision out twice; the apps keep one copy.

### Dots (`MeasureDot.vue`, `syncMeasureMarkers`)

- One per point; a closed path doesn't draw its repeated last point.
- **Look:** 16 pt/dp across, a 1 pt drop shadow (`0 1 2 rgba(0,0,0,0.2)`):
  - first point: outer `primary-500`, inner 8 pt dot `primary-50` (dark: `primary-950`)
  - others: outer `primary-50` (dark: `primary-700`), inner `primary-500`
  - the `primary-*` steps are 09b's accent scale. While held, the dot scales to 1.25.
- **Hit area:** 44 pt/dp. Overlapping dots go to the nearest.
- **Tap a dot** (`removePointAt`):
  - first dot, open path, 3 or more points: close the loop
  - first dot, closed path: reopen it (drop the repeated last point)
  - any other dot: remove that point
  - each is one history step
- **Drag a dot:** the line, fill and readouts follow live (`effectiveMeasurePoints`); nothing is recorded until release, which pushes one step. Dragging the first dot of a closed path moves its repeat too.

### Drawing (`tool-layers.ts`)

All in the accent colour (`themePrimaryHex`), in the drawn-overlay position the trip line uses (above buildings, below labels, following the terrain), re-added on style load:

| Layer | Source | Paint |
|---|---|---|
| `measure-fill-layer` | `measure-fill`, the polygon once closed | fill, opacity 0.18 |
| `measure-line-case` | `measure-line` | line 6 wide, round join and cap, accent darkened by 22 lightness (`adjustLightness(primary, -22)`) |
| `measure-line-layer` | `measure-line` | line 3 wide, round join and cap, accent |

Segments are drawn straight on the map; lengths are great-circle (haversine with the app's `EARTH_RADIUS_M`).

### Readouts

| Points | Shown |
|---|---|
| fewer than 2 | `measure.empty` |
| 2 or more, open | **Distance** (`measure.distance`), prominent |
| closed | **Area** (`measure.area`), prominent; then **Perimeter** (`measure.perimeter`) as a row |

- Distance: `pathLengthMeters` over the points (a closed path includes its closing edge, since the repeat is in the list).
- Area: `polygonAreaSquareMeters`, turf's spherical ring area (`turf.area`). Port turf's formula exactly so the apps and the web give the same figure. The web runs turf 7, whose radius is 6 371 008.8 m (turf 6 used 6 378 137 m); `turf.circle` uses the same sphere.
- A value of 0 shows `—`.

## Circle

### State

`radiusCenter`, `radiusEdgePoint`, `radiusMeters`, `radiusConfirmed`. `setRadiusCenter(null)` resets all four.

### Gestures

| State | Map tap | Dots |
|---|---|---|
| no centre | sets the centre | none |
| centre, not confirmed | sets the edge at the tap, `radiusMeters` = haversine from the centre, confirmed | centre dot (tap: clear the circle) |
| confirmed | nothing | centre dot: tap clears, drag moves the circle; edge dot: drag resizes, tap does nothing |

- **Moving the centre** shifts the edge point by the same change in lat and lng; `radiusMeters` doesn't change (`syncRadiusMarkers`, `onDrag`).
- **Resizing:** the edge follows the finger and `radiusMeters` is the haversine distance to it, live.
- The edge dot sits where the user tapped or dragged it, not due east (17's canvas circle puts its handle due east; this tool doesn't).
- The circle has no history and no undo, as on the web.
- Dots use Measure's look: the centre as a first point, the edge as any other.

### Drawing

`turf.circle(centre, radiusMeters, 64 steps)` as one polygon in `radius-circle`, drawn by `radius-fill-layer` (fill, opacity 0.18) and `radius-line-layer` (line 3 wide, round join and cap), both in the accent colour, in the drawn-overlay position.

### Readouts

| State | Shown |
|---|---|
| no centre | `radius.empty` |
| centre, radius 0 | `radius.clickToConfirm` |
| radius > 0 | **Radius** (`radius.radius`), prominent; **Circumference** (`radius.circumference`, 2πr); **Area** (`measure.area`, πr²) |

## Travel time

### Inputs (`isochrone.store.ts`)

| Input | Values | Default |
|---|---|---|
| `mode` | `walk`, `bike`, `car`, `transit` | `walk` |
| `arriveBy` | false = **From here** (`isochrone.fromHere`), true = **To here** (`isochrone.toHere`): the area that can reach the point | false |
| `maxMinutes` | 5 to `maxMinutesForMode(mode)` (60 for every mode today: `min(60, floor(ceiling / 60))`), step 5 | 15 |
| `bandCount` | 1, 3, 5 (`BAND_COUNTS`) | 3 |

`durations` = `contourDurations(maxMinutes, bandCount)`: evenly spaced, in seconds, `round(maxMinutes / bands × (i + 1) × 60)`. 15 min and 3 rings ask for `300,600,900`.

`setMode` clamps `maxMinutes` to the new mode's ceiling.

### Origin

- **Tap the map** (or **Start here**, or the menu item): `setOrigin(point)` and request **at once**.
- **Origin dot:** Measure's first-point look. Tap removes it (`setOrigin(null)`: cancel anything pending, clear bands, back to empty). Drag moves it and requests **only on release**; the dot isn't re-placed mid-drag.

### Requesting

- **Control changes** (mode, direction, reach, rings) with an origin set: status becomes `loading` at once, and the request goes out 350 ms after the last change (`REQUEST_DEBOUNCE_MS`), so a slider drag is one request.
- **Every request** cancels the one before (task cancellation / coroutine `Job.cancel`), and a response for an older request id is dropped.
- **Call:** `GET /isochrone?lat&lng&mode&durations=<s,s,s>[&arriveBy=true]`, timeout **65 s** (`ISOCHRONE_TIMEOUT_MS`), no global error banner. `arriveBy` is sent only when true.
- **Result:** `toIsochroneBands(features)`:
  - drop features with no geometry, sort by `durationSeconds`
  - each band is its contour minus the one inside it (polygon difference), with `areaSquareMeters` (the ring) and `reachableAreaSquareMeters` (the whole contour)
  - opacity by `bandOpacities(count)`: 0.5 for one band; otherwise linear from 0.5 (innermost) to 0.16 (outermost)
  - if a difference throws, the band keeps the whole contour
- **Status:** bands → `ready`. No bands → `error` with `unreachable`. A failure → `error`.

### Drawing

`isochrone-bands`, one feature per band, **outermost first** so the innermost draws on top (`bandsToGeoJson`), each with `opacity`:

| Layer | Paint |
|---|---|
| `isochrone-fill-layer` | fill, opacity `['get', 'opacity']`, accent |
| `isochrone-line-layer` | line 1.5 wide, opacity 0.65, round join and cap, accent |

Bands stay drawn while a new request runs.

### Panel, top to bottom

1. **Mode:** four equal icon segments with labels for accessibility: `isochrone.modeWalk` (`footprints` / `figure.walk` / `directions_walk`), `.modeBike` (`bike` / `bicycle` / `directions_bike`), `.modeCar` (`car-front` / `car.fill` / `directions_car`), `.modeTransit` (`train` / `tram.fill` / `train`).
2. **Direction:** two segments, From here / To here.
3. **Reach:** `isochrone.reach` ("Within") with the value `isochrone.minutes` (`{count} min`) trailing, then the slider.
4. **Rings:** `isochrone.bands` with three segments, 1 / 3 / 5 (each labelled `isochrone.bandsCount` for accessibility).
5. A divider.
6. **Result:**

| Status | Shown |
|---|---|
| bands present (ready, or loading again) | a 3-column grid, one cell per band: a 12 pt swatch in the accent at the band's opacity, the band's minutes (`isochrone.minutes`, rounded), and below it `reachableAreaSquareMeters` formatted as an area. While loading, the grid is at 50 % opacity. Then, in transit mode with `meta.reachableStops`, `isochrone.stopsReachable`. Then the actions |
| error | the message, and **Try again** (`isochrone.retry`, `rotate-cw` / `arrow.clockwise` / `refresh`), which repeats the request |
| loading, no bands | `isochrone.loading` |
| empty | `isochrone.empty` |

- **Loading indicator:** a small spinner beside the title while `loading`.
- **Error message:** `isochrone.unreachable` when nothing was reachable; `isochrone.errorGeneric` for every other failure, including offline, a timeout and a 429 from the rate limit (see *Platform differences*).
- **Area units:** the header's unit switch sets the system for the band areas; they use the magnitude-chosen unit (`formatMeasureArea`) and don't cycle.

## Units (`useMeasureUnits`, `measure.ts`)

- **The switch:** a two-segment control in the header, short labels `measure.unitsMetricShort` ("km") and `measure.unitsImperialShort` ("mi"), accessibility labels `measure.unitsMetric` / `measure.unitsImperial`, group label `measure.units`. It's **local to the panel**: it starts on the app's unit system each time a tool opens and never changes the setting.
- **Automatic unit** until the user cycles (`formatMeasureDistance`, `formatMeasureArea`), numbers formatted for the locale:

| | Metric | Imperial |
|---|---|---|
| distance < 1 m | `0.42 m` (2 decimals) | below 1 ft: `0.3 m` (1 decimal) |
| short | `m`: 1 decimal below 100, 0 above | `ft`: 1 decimal below 100, 0 above |
| long | ≥ 1 km: `km`, 2 decimals below 10, 1 above | ≥ 1 mi: `mi`, 2 decimals below 10, 1 above |
| area < 1 m² | `m²`, 2 decimals | below 1 ft²: `m²`, 2 decimals |
| small area | `m²`: 1 decimal below 10 000, 0 above | `ft²`: 1 decimal below 1 000, 0 above |
| middle | | ≥ 1 acre: `ac`, 2 decimals below 10, 1 above |
| large area | ≥ 1 km²: `km²`, 4 decimals below 1, 2 above | ≥ 1 mi²: `mi²`, 4 decimals below 0.1, 2 above |

  Minimum fraction digits are 0 throughout except where a fixed count is given.
- **Cycling:** tapping a value steps its unit. The first tap adopts the unit being shown (`getSmartDistanceUnitIndex` / `getSmartAreaUnitIndex`) and advances one; later taps keep advancing, wrapping:
  - distance: metric `m → km`; imperial `ft → yd → mi`
  - area: metric `m² → km²`; imperial `ft² → ac → mi²`
  - in a fixed unit (`formatMeasureDistanceInUnit` / `…AreaInUnit`): mi and km 2 decimals below 10, else 1; ft, yd and m 1 decimal below 100, else 0; mi² and km² 4 below 1, else 2; ac 2 below 10, else 1; ft² and m² 1 below 1 000, else 0
- **One cycle per kind:** all distance readouts in a panel share one unit selection, and all area readouts share another (Circle's radius and circumference cycle together).
- **Resets:** switching the system, or reopening the tool, returns both to automatic.
- Unit symbols (`m`, `km`, `ft`, `yd`, `mi`, `m²`, `km²`, `ft²`, `ac`, `mi²`) are hard-coded on the web, not translated; the apps do the same.

## Results as canvas marks

### Marks (`measurement-annotations.ts`)

| Tool | Marks |
|---|---|
| Measure | closed with 3 or more corners: one `polygon` (the ring without its repeat); else 2 or more points: one `line` |
| Circle | one `circle` at the centre with `radiusMeters` |
| Travel time | one `isochrone` mark per band, **outermost first**; a band in several pieces gives one mark per piece. Each: positions `[origin]`, `fillOpacity` = the band's opacity, `isochrone: { geometry, mode, minutes }`, `label` = `isochrone.minutes`, `labelVisible` false |

Each is built with 17c's `createAnnotation` (new id, default style).

### Save to canvas (`MeasureExportActions.vue`)

- **Shown** signed in (always, until 13h) and once 17b has shipped. Primary button, `measure.saveToCanvas`, `layers` / `square.3.layers.3d` / `layers`.
- **Does:** `createCanvasWith({ name }, { ...emptyCanvasBody(), annotations })`, with the tool's title as the name (`measure.title`, `measure.circle` or `isochrone.title`). While saving, the button shows a spinner and ignores taps. On success: close the tool, then open the canvas editor at `/library/canvases/<id>` (17b's route). On failure: the button comes back; 17b's save error shows.

### Export

- **Shown** once 17b has shipped. A secondary button, `geoFile.export`, opening a menu titled `geoFile.export` with one row per format (`geoExportItems`): `geoFile.formats.geojson`, `.kml`, `.gpx`, `.csv`.
- **Does:** `canvasCollection({ annotations, layers: [] })` written in that format, named `geoFilename(name, format)` with the same name as above, and handed to the system share sheet (17b's hand-off).

## Native design

The web gives every tool the same panel: a card over the map on wide screens, a sheet sized to its content on phones. The apps keep one panel for all three, and present it the way each platform's maps app presents a tool.

### iOS

Apple Maps has no measuring tool, so the idiom comes from its own transient sheets (the Dropped Pin card, Look Around's controls) and the system Measure app's large readout.

- **Sheet:** presented over the content sheet, which keeps its detent underneath. Detents `.height(measured)` (fitting the content) and, for Travel time, `.medium` too. `presentationBackgroundInteraction(.enabled)` so the map stays usable, `presentationDragIndicator(.visible)`, interactive dismissal closes the tool. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Header:** the title in `.headline`, with the spinner (`ProgressView().controlSize(.small)`) after it while loading. Trailing: the unit switch as a segmented `Picker` (`.controlSize(.small)`), Undo (Measure only: `arrow.uturn.backward`, `.buttonStyle(.glass)`, disabled when `!canUndo`), and the glass close button, as 10's place card.
- **Readouts:** the prominent value in `.largeTitle` semibold with `.monospacedDigit()`, its label above in `.caption` secondary, as the Measure app. Other values are rows: label leading in `.subheadline` secondary, value trailing in `.subheadline` medium, monospaced digits. Each value is a plain button that cycles the unit.
- **Travel time controls:** segmented `Picker`s for mode (SF Symbols), direction and rings; `Slider` 5…60 step 5 with `.sensoryFeedback(.selection)` on each step; `LabeledContent` for Within.
- **Result grid:** `Grid` with 3 columns; the swatch a 12 pt `RoundedRectangle(cornerRadius: 3)`.
- **Actions:** **Save to canvas** `.borderedProminent`, **Export** `.bordered` as a `Menu`, sharing one row, `.controlSize(.large)`. Export's file goes to `ShareLink` / `UIActivityViewController`.
- **Placing button:** a `.glassProminent` capsule with `plus` (Measure) or `scope` (Circle, Travel time) and its label, at the bottom trailing edge above the sheet. The map controls lift with the sheet.
- **Pointer:** with a pointer, the map shows a crosshair cursor (`UIPointerStyle` with a `crosshair` shape) while a tool is active, and dots get a `.hoverEffect(.lift)`.

### Android: Google Maps' Measure distance

Google Maps opens *Measure distance* from a dropped pin: a crosshair in the middle of the map, a large total at the bottom, a round **Add point** button, and Undo in the top bar. The apps follow it:

- **Sheet:** a second instance of the app's `BottomSheet` (not `ModalBottomSheet`: no scrim), above the content sheet, sized to its content. Drag handle; dragging it down, back (predictive) or the close button closes the tool. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Header:** the title in `titleMedium` with a 16 dp `CircularProgressIndicator` after it while loading. Trailing: the unit switch as a two-segment `SingleChoiceSegmentedButtonRow` (compact height), Undo (Measure only: `undo` `IconButton`, disabled when `!canUndo`), and `close`.
- **Readouts:** the prominent value in `displaySmall` with tabular figures (`fontFeatureSettings = "tnum"`), its label above in `labelMedium` `onSurfaceVariant`, as Google Maps' total. Other values are 48 dp rows: label `bodyMedium` `onSurfaceVariant`, value `bodyMedium` `onSurface`. Each value is clickable and cycles its unit, with a ripple.
- **Travel time controls:** `SingleChoiceSegmentedButtonRow`s for mode (icons), direction and rings; an M3 `Slider` with `steps = 10` over 5…60 and a `SEGMENT_TICK` haptic per step. M3: [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview), [Sliders](https://m3.material.io/components/sliders/overview).
- **Result grid:** a 3-column `LazyVerticalGrid` (non-scrolling); swatches 12 dp with a 3 dp corner.
- **Actions:** **Save to canvas** as a filled `Button`, **Export** as an `OutlinedButton` opening a `DropdownMenu`. Export's file goes out through `ACTION_SEND` with a `FileProvider` URI.
- **Placing button:** an `ExtendedFloatingActionButton` (`add` or `my_location` icon, the label) at the bottom end above the sheet, as Google Maps' Add point. M3: [Extended FAB](https://m3.material.io/components/extended-fab/overview).
- **Colour:** the UI from theme roles (00c). The map content (lines, fills, dots, swatches) keeps the accent's literal colours, as on the web.

### Both

- **Stores:** `MapToolsStore` (`stores/map/`) and `IsochroneStore` (`stores/directions/`), ported from the web's two stores. The isochrone store's request goes through `IsochroneService`.
- **Pure libraries:** `Measure` (formatting, lengths, areas, insert and close tests), `MeasureClick` (`nextMeasurePoints`), `MeasureUnits` (the unit choice and cycling as a value type, so the panel holds it), `Isochrone` (`contourDurations`, `bandOpacities`, `maxMinutesForMode`, `toIsochroneBands`, `bandsToGeoJson`), `MeasurementAnnotations`. Each runs the web's test cases as fixtures.
- **Polygon difference** for `toIsochroneBands`: Android JTS (`org.locationtech.jts:jts-core`, `Geometry.difference`); iOS Clipper2 (Boost licence, vendored as a C++ SPM target with a small Swift wrapper; coordinates scaled by 10⁷). Both fall back to the whole contour on failure, as the web does with turf. Shared with 17d.
- **Dots and the guide** draw on 17c's overlay, not in the style, so a drag never round-trips through the map's worker. Lines and fills are style layers, as on the web.
- **Motion:** the sheet enters with the platform's sheet presentation (00c), the placing button and crosshair fade in with it. Reduce Motion / animator scale 0: no movement, fades only.
- **Dark mode, Dynamic Type and font scale** follow the system. At the largest sizes the prominent value may wrap; the header controls keep their size and the title truncates.

### Haptics

The web has none. The apps use 17's table:

| Moment | iOS | Android |
|---|---|---|
| A point placed or inserted, a centre or origin set | `.selection` | `CLOCK_TICK` |
| Loop closed, radius confirmed | `.success` | `CONFIRM` |
| A dot grabbed | `.selection` | `SEGMENT_TICK` |
| A point removed, loop reopened, circle cleared | `.impact(weight: .light)` | `CONFIRM` |

### Undo and redo

- **Measure only.** The panel's Undo button calls `measureUndo`.
- **Keyboard:** ⌘Z / ⇧⌘Z (iOS) and Ctrl+Z / Ctrl+Shift+Z (Android) undo and redo the measurement while the tool is open, claiming the keys from the app-wide history as `useUndoScope` does (18c's scopes). Until 18c lands, the tool binds them itself.
- **iOS:** the tool's sheet supplies its own `UndoManager`, registering each `pushMeasureState`, so the iPad Edit menu's Undo and Redo work. Shake and three-finger undo stay off, as 13b decided.

## Accessibility

- **Placing without seeing:** the crosshair button is the path. When a tool opens, VoiceOver and TalkBack focus move to its title; the hint (`measure.empty`, `radius.empty`, `isochrone.empty`) is read after it, and the placing button is the next element. Panning the map with the rotor or three-finger swipe moves the crosshair.
- **The crosshair** isn't an element. The placing button acts at the centre of the visible map, the same spot 10d's Drop a pin action uses.
- **Dots** are elements in order, labelled `library.routeBuilder.point.numbered` ("Point 3") with the coordinate as the value. Custom actions instead of a tap: `library.routeBuilder.point.remove` (Remove point), and on the first dot `library.routeBuilder.closeLoop` (Close loop) when it would close, or `measure.openLoop` when it would reopen. Circle's centre dot and Travel time's origin have Remove point, which clears the circle or the origin.
- **Readouts:** each value is a button labelled with its label and value ("Distance, 1.24 km"), hinted `measure.cycleUnit`, and adjustable (swipe up or down cycles, `accessibilityAdjustableAction` / TalkBack's custom action). Numbers read as numbers.
- **Announcements:** after a point is placed, removed or moved, the new prominent value is announced (`UIAccessibility.post(.announcement)` / a polite live region), debounced so a drag announces once on release. Travel time announces `isochrone.loading` when it starts and the first band's minutes and area when it's ready, or the error.
- **Segments and slider** use their visible or accessibility labels; the slider's value reads `isochrone.minutes`.
- **Close:** the close button's label is the tool's close key (`measure.close`, `radius.close`, `isochrone.close`). Closing returns focus to the map.
- **Keyboard:** Escape closes the tool; Tab reaches every control in the sheet.

## Data

### Endpoints

| Call | When |
|---|---|
| `GET /isochrone?lat&lng&mode&durations[&arriveBy=true]` → `IsochroneResponse` | Travel time: origin set, or a control changed (debounced) |
| 17b's canvas create and body save | **Save to canvas** |

The isochrone endpoint is `optionalAuth`, rate-limited to 60 per window per client, takes at most 8 durations, and caps street modes at 10 800 s and transit at 7 200 s; the client never exceeds either (at most 5 rings, at most 60 min). It forwards Barrelman's error body. No server change.

### Types

Port `IsochroneMode`, `IsochroneFeature`, `IsochroneResponse` and the ceilings from `server/types/isochrone.types.ts` (shared with 17d), and `IsochroneBand` from `lib/directions/isochrone.ts`. Canvas marks are 17's `CanvasAnnotation`.

### Stored state

None. Tool state lives in memory while the tool is open; the isochrone inputs live for the app session.

## Copy

All from the web's i18n files. Existing keys, present in `en-US.json` and `es-ES.json` unless noted:

| Key | English |
|---|---|
| `map.contextMenu.measure` | Measure |
| `measure.title` | Measure |
| `measure.distance` | Distance |
| `measure.circle` | Circle |
| `measure.addMeasurement` | Add measurement |
| `measure.close` | Close measure tool |
| `measure.perimeter` | Perimeter |
| `measure.area` | Area |
| `measure.empty` | Tap the map to start measuring |
| `measure.unitsMetric` / `measure.unitsImperial` | Metric / Imperial |
| `measure.unitsMetricShort` / `measure.unitsImperialShort` | km / mi |
| `measure.units` | Units (**missing from es-ES**, see *Dependencies*) |
| `measure.cycleUnit` | Change unit |
| `measure.saveToCanvas` | Save to canvas |
| `radius.close` | Close radius tool |
| `radius.radius` | Radius |
| `radius.circumference` | Circumference |
| `radius.empty` | Tap the map to place the center |
| `radius.clickToConfirm` | Tap again to set the radius |
| `isochrone.title` | Travel time |
| `isochrone.close` | Close travel time |
| `isochrone.empty` | Tap the map to pick a starting point |
| `isochrone.loading` | Computing reachable area… |
| `isochrone.errorGeneric` | Couldn't compute the reachable area. |
| `isochrone.unreachable` | Nothing is reachable from this point. |
| `isochrone.retry` | Try again |
| `isochrone.modeWalk` / `.modeBike` / `.modeCar` / `.modeTransit` | Walk / Bike / Drive / Transit |
| `isochrone.reach` | Within |
| `isochrone.minutes` | {count} min |
| `isochrone.bands` | Rings |
| `isochrone.bandsCount` | {count} rings |
| `isochrone.stopsReachable` | {count} transit stops reachable |
| `isochrone.fromHere` / `isochrone.toHere` | From here / To here |
| `geoFile.export` | Export |
| `geoFile.formats.geojson` / `.kml` / `.gpx` / `.csv` | GeoJSON / Google Earth (KML) / GPS device (GPX) / Spreadsheet (CSV) |
| `library.routeBuilder.point.numbered` | Point {n} (dot labels) |
| `library.routeBuilder.point.remove` | Remove point (dot action) |
| `library.routeBuilder.point.startHere` | Start here (Travel time's placing button) |
| `library.routeBuilder.closeLoop` | Close loop (first dot action) |
| `general.undo` | Undo (Measure's Undo button label) |

**New, added to both web locales by this feature:**

| Key | en-US | es-ES |
|---|---|---|
| `measure.addPoint` | Add point | Añadir punto |
| `measure.openLoop` | Open loop | Abrir circuito |
| `radius.setCenter` | Set center | Fijar centro |
| `radius.setRadius` | Set radius | Fijar radio |

**Fixes to existing es-ES strings:**

| Key | Now | Should be |
|---|---|---|
| `measure.units` | missing | Unidades |
| `measure.cycleUnit` | Clic para cambiar unidad | Cambiar unidad |

## Components

### iOS

| File | What |
|---|---|
| `stores/map/MapToolsStore.swift` | active tool, measure points and history, radius state |
| `stores/directions/IsochroneStore.swift` | inputs, debounce, superseding, status |
| `services/directions/IsochroneService.swift` | `fetchIsochroneBands` (shared with 17d) |
| `lib/measure/Measure.swift` | formatting, lengths, areas, insert and close tests |
| `lib/measure/MeasureClick.swift` | `nextMeasurePoints` |
| `lib/measure/MeasureUnits.swift` | unit choice and cycling |
| `lib/directions/Isochrone.swift` | durations, opacities, bands (shared with 17d) |
| `lib/geo/PolygonClip.swift` | the Clipper2 wrapper (difference) |
| `lib/canvas/MeasurementAnnotations.swift` | results as marks |
| `components/map/tools/MapToolSheet.swift` | the shared sheet, header and unit switch |
| `components/map/tools/MeasureReadout.swift` | one readout |
| `components/map/tools/MeasureToolView.swift`, `RadiusToolView.swift`, `IsochroneToolView.swift` | the three panels |
| `components/map/tools/MapToolLayers.swift` | sources and layers, recolour and style reload |
| `components/map/tools/MapToolCrosshair.swift` | crosshair, guide, placing button |
| `components/map/tools/MeasureExportActions.swift` | Save to canvas and Export |
| `lib/map/ContextMenuItems.swift` (10d) | the Measure submenu turned on |

### Android

| File | What |
|---|---|
| `stores/map/MapToolsStore.kt` | as iOS |
| `stores/directions/IsochroneStore.kt` | as iOS |
| `services/directions/IsochroneService.kt` | as iOS |
| `lib/measure/Measure.kt`, `MeasureClick.kt`, `MeasureUnits.kt` | as iOS |
| `lib/directions/Isochrone.kt` | as iOS, difference through JTS |
| `lib/canvas/MeasurementAnnotations.kt` | as iOS |
| `components/map/tools/MapToolSheet.kt` | as iOS |
| `components/map/tools/MeasureReadout.kt` | as iOS |
| `components/map/tools/MeasureTool.kt`, `RadiusTool.kt`, `IsochroneTool.kt` | as iOS |
| `components/map/tools/MapToolLayers.kt` | as iOS |
| `components/map/tools/MapToolCrosshair.kt` | as iOS |
| `components/map/tools/MeasureExportActions.kt` | as iOS |
| `lib/map/ContextMenuItems.kt` (10d) | the Measure submenu turned on |

## Dependencies (outside the apps)

1. **10d:** the map menu is the only way in. This feature ships after it.
2. **17b:** `createCanvasWith`, `emptyCanvasBody`, the editor route, `canvasCollection` and the GeoJSON, KML and CSV writers with the share hand-off. Until 17b, Save to canvas and Export are hidden.
3. **17c / 17d, or this feature:** the handle overlay and gesture class, `createAnnotation`, `IsochroneService` and `toIsochroneBands`. Built once by whichever lands first.
4. **Polygon difference libraries:** add JTS to Android's Gradle dependencies; vendor Clipper2 as an SPM target in `ios/Packages`. Check both licences into the apps' acknowledgements.
5. **Web i18n:** add the four new keys and the two es-ES fixes, then regenerate the platform strings (00b).
6. **09b:** the accent colour and its `primary-*` scale for lines and dots, done.
7. **18c:** the undo scope, for ⌘Z / Ctrl+Z to reach the measurement before the app-wide history. Not blocking: the panel's Undo works without it.

## Acceptance checks

1. **Menu.** Long-pressing the map shows Measure with Distance, Circle and Travel time. With Measure open, the first row reads Add measurement.
2. **Measure, open path.** Distance at the spot, then three taps elsewhere: four dots, the line in the accent colour, Distance shown large. Values match the web's for the same four points to the last shown digit.
3. **Insert.** Tapping on a segment adds a point in it (the total doesn't change by more than rounding); tapping right beside a dot hits the dot instead.
4. **Close and reopen.** Tapping the first dot with 3 or more points closes the loop: the fill appears, Area becomes large and Perimeter appears beneath. Tapping the first dot again reopens it.
5. **Remove and drag.** Tapping a middle dot removes it. Dragging a dot moves the line and the readout live; the map doesn't pan. Releasing is one undo step.
6. **Undo.** Undo steps back through every change to empty, and Redo (keyboard) forward again. The button disables at empty.
7. **Crosshair.** Panning the map and pressing Add point places a point under the crosshair; the dashed guide from the last point follows the crosshair and isn't counted.
8. **Units.** With the app in imperial, the switch starts on mi. Tapping Distance cycles ft → yd → mi; switching to km resets to automatic. Closing and reopening starts on mi again. The app setting doesn't change.
9. **Circle.** Circle at a spot: the hint asks for a second tap; panning shows the circle following the crosshair with live readouts; a tap confirms. Radius, Circumference and Area agree with πr² and 2πr. Dragging the centre moves the whole circle at the same radius; dragging the edge resizes; tapping the centre clears it.
10. **Travel time.** At uptown Charlotte, Travel time draws three walking bands (5, 10, 15 min) shaded innermost darkest, with a 3-column legend of areas. Changing to Bike and moving the slider to 30 sends one request after the drag ends; the old bands stay dimmed until the new ones arrive.
11. **Supersede.** Tapping a second origin while the first is loading shows only the second's bands.
12. **Transit.** Transit mode shows "N transit stops reachable".
13. **Errors.** Offline, Travel time shows Couldn't compute the reachable area with Try again; back online, Try again draws bands. An origin in the sea shows Nothing is reachable from this point.
14. **Taps go to the tool.** With any tool open, tapping a café's icon places a point there and doesn't open the café.
15. **One tool.** Opening Circle while measuring removes the measurement. Choosing Travel time from the menu keeps its origin.
16. **Closing.** Close, swipe down, back (Android) and Escape each close the tool and remove its layers and dots. Starting guidance with a tool open hides it; ending guidance brings it back.
17. **Style reload.** Switching to dark mode, or the satellite basemap, keeps the lines, fill and dots. Changing the accent colour recolours them.
18. **Save to canvas** (after 17b). A closed measurement saves a canvas named Measure with one polygon and opens it; the tool is closed. A travel time saves one mark per band. The canvas looks the same on the web.
19. **Export** (after 17b). Each format opens the share sheet with `Measure.geojson` (or `.kml`, `.gpx`, `.csv`), and the file opens in another app.
20. **Accessibility.** With VoiceOver and TalkBack: open Measure from the map menu's Drop a pin action, place two points with Add point, hear the distance announced, cycle units with swipe up, remove a point with the dot's action, close the tool and land back on the map.
21. **Unit tests:** `Measure` and `MeasureClick` with the web's `measure.test.ts` and `measure-click.test.ts` cases; `MeasureUnits` with `useMeasureUnits.test.ts`; `MapToolsStore` with `map-tools.store.test.ts`; `IsochroneStore` with `isochrone.store.test.ts` (debounce, superseding, unreachable, clear); `Isochrone` with `isochrone.test.ts` (including the difference fallback); `MeasurementAnnotations` with its test.

## Screenshots

Phone portrait unless noted, at uptown Charlotte (`35.2271, -80.8431`, z15) with the same account and accent. Web references at 390 × 844 (sheet) and 1440 × 900 (card), same spot and points. Open the map with `--url /`, and a tool with `--map-tool <measure|radius|isochrone> --points <lat,lng;lat,lng;…>` (a debug launch argument added by this feature: it activates the tool and applies the points as taps), since map taps can't be scripted reliably.

| Name | State |
|---|---|
| `light-measure-empty` | Measure open, no points: hint, crosshair, Add point |
| `light-measure-distance` | four points, open path, Distance |
| `dark-measure-distance` | as above, dark |
| `light-measure-area` | closed loop: fill, Area and Perimeter |
| `light-measure-imperial-cycled` | imperial, Distance cycled to yd |
| `light-circle-preview` | centre placed, crosshair preview with live readouts |
| `light-circle` | confirmed circle with three readouts |
| `light-isochrone-walk` | walk, 15 min, 3 rings, ready |
| `dark-isochrone-walk` | as above, dark |
| `light-isochrone-loading` | a control changed: dimmed legend, spinner |
| `light-isochrone-transit` | transit, 30 min, 5 rings, stops line |
| `light-isochrone-error` | offline: error and Try again |
| `light-measure-export-menu` | Export menu open (after 17b) |
| `light-measure-tablet` | tablet, Measure with a pointer |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Crosshair and placing button (both):** Google Maps' Measure distance places points from a fixed crosshair with an Add point button; the apps offer it in all three tools beside tapping, because a fingertip can't place a point precisely and VoiceOver and TalkBack users can't tap a map spot. The web has neither.
- **Circle preview from the crosshair (both):** the crosshair stands in for the web's mouse pointer, which drives the circle's radius until the second click. On phone web there's no preview at all.
- **Measure guide (both):** a dashed line from the last point to the crosshair, not counted. The web has no rubber band.
- **Touch thresholds (both):** insert 16 pt/dp (web 12 px), close 22 (12 px), dot hit area 44 (16 px).
- **Taps go to every tool (both):** while any tool is open, nothing under a tap opens. The web guarantees this only for Measure; Circle and Travel time can lose a tap on a POI to the place view.
- **Undo button (both):** Measure's header has Undo, as Google Maps' does. The web's measurement undoes only with ⌘Z / Ctrl+Z, which phones don't have.
- **Haptics (both):** on placing, closing, grabbing and removing. The web has none.
- **Translated isochrone errors (both):** every failure but unreachable shows `isochrone.errorGeneric`. The web shows Barrelman's English error text, or the HTTP client's message ("Network Error").
- **Opening a canvas closes the tool (both):** both claim map taps. The web leaves both active.
- **iOS:** Undo and Redo also reach the iPad Edit menu through the sheet's `UndoManager`.
- **Android:** the placing button is an extended FAB, as Google Maps'.

- **Android (10e): built.** The Measure submenu sits at the end of the menu's act section: in the dropped-pin sheet it's a row with a dropdown under the place's action buttons, and in the pointer menu it replaces the items under a back row, as the other submenus do. `MapToolsStore` and `IsochroneStore` live in `stores/map/`; the pure logic is in `lib/measure/` (`Measure`, `MeasureClick` with `removeMeasurePoint` and `moveMeasurePoint`, `MeasureUnits`), `lib/isochrone/Isochrone.kt` (JTS `Geometry.difference`, falling back to the whole contour when it throws) and `lib/map/interaction/PlacementMode.kt`; `IsochroneService` is in `services/isochrone/`. The input that starts each gesture (`MapInputView`'s tool type) sets the placement mode, and the menu's presentation sets it when a tool opens from the menu. Lines and fills are style layers in the route slot, set once per committed change; the lines carry a ground profile with no depth occlusion (the web's `drawnOverlayLayer`, ported as `lib/map/OverBuildings.kt`), so they draw over the 3D buildings. Everything that moves with a finger or the camera draws on a Compose overlay instead: a dot being dragged and its edges and fill, the circle while the crosshair sizes it or a dot moves it, the guide and the crosshair. So a drag or a pan never updates a GeoJSON source. The frame-stats hook shows no tool source updates while panning. Dots are Compose nodes over the map, so they take the touch before the map can pan. The tool's sheet is a second `BottomSheet` sized to its content; the map buttons rise above it and above the placing button, which is an `ExtendedFloatingActionButton`. Readouts and the circle's radius follow drags and the crosshair live. Debug builds take `--es map-tool measure|radius|isochrone --es points "<lat>,<lng>;…" [--es placement tap]`.
- **Android (10e): differences.** The dots' colours come from the theme: the first point is `primary` with an `onPrimary` centre, the others `primaryContainer` with a `primary` centre, in place of the web's `primary-50`, `-700` and `-950` steps, which Material You has no equivalent for. The swatches and fills use `primary`, as the place selection does. Save to canvas (signed in) and Export sit in an action row under the result since 17b.
- **Android (10e): checked** against production's tiles and `/isochrone` through the throwaway proxy (the imagery templates as a fixture): `light-measure-empty` (opened from the dropped-pin sheet's Measure, Distance, with the guide), `light-measure-distance`, `dark-measure-distance`, `light-measure-area`, a dot dragged with the readout and line following it and one undo step on release, `light-circle-preview` (the circle following the crosshair), `light-circle` (confirmed with Set radius), `light-isochrone-walk`, `dark-isochrone-walk`, `light-isochrone-loading` (Bike chosen: dimmed legend, spinner, old bands kept) and the bike bands. Not run: transit's stops line, the offline error, Escape and Ctrl+Z, TalkBack, and tablet with a mouse.

## iOS as built

- **Input rule:** the menu decides the mode. A long press or VoiceOver's Drop a pin (`MapContextMenuStore.Presentation.card`) means crosshair mode; a secondary click (`.pointer`, `UITouch.type` `.indirectPointer`) means tap mode. With no gesture behind it (the debug launch) `PlacementMode.for(nil, media:)` falls back to crosshair, because an iPhone's or iPad's primary input is always touch. `InputKindRecognizer`, a never-recognizing recognizer on the map, switches the mode on the first touch of the other kind.
- **Pure ports, with the web's tests as fixtures** (`ParchmentTests/MapToolsTests.swift`):
  - `lib/measure/Measure.swift`, `MeasureClick.swift`, `MeasureUnits.swift` and `lib/map/PlacementMode.swift`.
  - `lib/geo/GeoArea.swift` is turf's `area`, and `Measure.circle` is turf's `circle`.
  - `lib/directions/IsochroneBands.swift` holds the `Isochrone` enum and `IsochroneBand`. It isn't `Isochrone.swift` because `types/Isochrone.swift` holds the API types, and Xcode rejects two files with one name.
- **Clipper2:** 1.5.4's engine only, vendored as the local package `ios/Packages/Clipper2`, with its Boost `LICENSE`. A small C interface (`c2_difference`, even-odd, a `PolyTree64` flattened to polygons with holes) means Swift needs no C++ interop. `lib/geo/PolygonClip.swift` scales coordinates by 10⁷. The cut runs off the main actor, and a failure keeps the whole contour.
- **Stores:**
  - `MapToolsStore` holds the active tool, Measure's history, the Circle, the dots, the drag, the crosshair target, the placing button's state and the panel's `MeasureUnits`.
  - `IsochroneStore` takes its fetch and debounce as parameters for the tests. A request is a `Task` that the next one cancels, and an older request id is dropped.
  - Every failure but unreachable is `.generic`. Its tests replace the web's two Barrelman-message tests.
- **Map** (`components/map/tools/MapToolLayers.swift`):
  - Lines and fills are style layers in the `route` slot. The line layers carry the web's ground profile (`lib/map-elevation/GroundProfile.swift`, `line-elevation-profile` with occlusion 0), so they draw above the 3D buildings as `drawnOverlayLayer` does on the web.
  - The dots, the crosshair, Measure's guide and Circle's live preview are layers on `MapToolOverlay`, a non-interactive view over the map.
  - A camera move only repositions them and re-aims the crosshair. Nothing in the style changes per frame: the preview circle stays on the overlay until it's confirmed.
  - Dot drags use a `UIPanGestureRecognizer` that every map pan `require(toFail:)`s, and it begins only on a draggable dot. The pointer gets a plus-shaped `UIPointerStyle` while a tool shows.
  - `MapCanvas` gains six one-line hooks (install, attach, tap, two camera callbacks, the property). `MapStore` is unchanged.
- **Sheet:** `MapToolSheet` is presented over whichever sheet is on top, as the Dropped Pin card is. It presents the card itself, so the map menu opens above it.
  - Detents: its measured height, plus `.medium` for Travel time.
  - Undo is `⌘Z` and Redo `⇧⌘Z` as keyboard shortcuts, and Close is `.cancelAction` (Escape).
  - The map controls ride above it.
- **Placing button:** a compact `.glassProminent` capsule, centred above the sheet rather than at the trailing corner, where the lifted Locate and Layers buttons sit.
- **Menu:** `ContextMenuItem.measure(adding:)` ends the act section. It's a row menu in the card's list, below the Directions buttons, and a submenu in the pointer menu.
- **Debug:** `--map-tool <measure|radius|isochrone> --points <lat,lng;…>` (`-map-tool`, `-points`).
- **Seen** against production through a throwaway no-auth proxy (shots in `/tmp/parchment-native/10e/`, the first round under `before/`):
  - `light-measure-empty`, `light-measure-distance`, `dark-measure-distance` and `light-measure-area`.
  - `light-circle-preview` and `light-circle`.
  - `light-isochrone-walk` and `dark-isochrone-walk`: production bands, cut by Clipper2.
  - `light-isochrone-error`: server unreachable, Try again.
  - Design pass against Apple Maps: the placing button went from a body-size capsule to a subheadline one, and lines moved above the buildings.
- **Not checked:**
  - Real taps and drags on the map: simctl can't tap, so points came from the launch argument.
  - The pointer and its crosshair cursor, VoiceOver's dot elements and announcements on a device.
  - Hiding behind guidance, `light-measure-imperial-cycled`, `light-isochrone-transit` and `light-isochrone-loading`.
- **Save to canvas and Export (17b):** `lib/canvas/MeasurementAnnotations.swift` builds the marks; `MeasureExportActions` is a full-width `.borderedProminent` Save to canvas and an icon-only `.bordered` Export menu in one row, since both labels don't fit a phone's sheet. Save creates a shareable canvas named after the tool, closes the tool and opens the editor; Export writes through `CanvasGeo` and the share sheet.
- **Not built:**
  - The sheet's own `UndoManager` for the iPad Edit menu: the keyboard shortcuts stand in.
  - Restoring the edge when a resize is cancelled.

## Known gaps

- **No Clear:** Google Maps' overflow has Clear; the web doesn't, so neither do the apps. Closing and reopening, or Undo, empties a measurement.

## Open questions

1. **Server-side bands.** Cutting nested contours into rings needs a polygon-difference library in each client (turf on the web, JTS and Clipper2 in the apps). Barrelman has PostGIS; a `rings=true` option returning disjoint bands would leave one implementation. Worth adding before 17d ships?
2. **Web: taps during Circle and Travel time** can open a POI under the finger (only Measure is excluded in the POI handlers). Should the web check `activeTool !== 'none'` there?
3. **Web: error messages** show untranslated server text. Should the web use `isochrone.errorGeneric` as the apps do?
4. **Web: an Undo button.** Resolved: Measure's sheet shows Undo in crosshair mode.
5. **Web: the crosshair.** Resolved: the web now has it on mobile and other touch input, for all three tools. It picks the mode by input, as in *The crosshair and the placing button*, and keeps its placing button inside the tool's sheet rather than floating above it.
6. **Web: canvas editor and tools together.** Opening a canvas while a tool is active leaves both capturing taps on the web.
7. **es-ES:** `measure.units` is missing and `measure.cycleUnit` says "click"; fixed here as a dependency, but other locales added later should be checked for the same.
