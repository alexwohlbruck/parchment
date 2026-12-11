# 27 · Route builder and layer editor

Two editors that live in the sheet while the map stays in view.

- The **route builder** draws a route by tapping the map, snaps it to paths, and saves it to the library. It also edits a saved route and opens a GPX or KML track.
- The **layer editor** makes or edits a custom map layer: where its data comes from, how it's drawn, and its options. The draft draws on the map while you work.

Builds on [13e](13e-routes-trips.md) (routes, the route page, GPX export), [13f](13f-layers-canvases.md) (the Layers tab and its rows), [14](14-directions.md) (the `/directions/` client and modes), [17](17-canvas.md) (the canvas editor's route snapping, overlay handles, history and file reading) and [09](09-layers.md) (the layer library and imagery stack).

This feature clones:

- **Route builder:** `views/library/routes/RouteBuilder.vue`, `components/library/routes/RouteImportDialog.vue`, `stores/library/route-builder.store.ts`, `services/library/route-builder.service.ts`, `services/library/route-files.service.ts` (`readRouteFile`), `services/directions/route-snapping.service.ts` (`routeWaypointsToPath`), `services/layers/markers/route-builder-layer.ts` and `route-builder-line-editor.ts`, `components/map/markers/RouteBuilderPointMenu.vue`, `RouteBuilderWaypointMarker.vue`, `RouteBuilderTurnaroundMarker.vue`, the write half of `services/library/routes.service.ts` (`replayCreate`, `replayUpdate`, `buildContentPayload`), and `server/src/lib/directions/route-path.ts` (`pathFromTrip`).
- **Route libraries, with their tests:** `lib/library/route-waypoints.ts`, `route-turnarounds.ts`, `route-path-join.ts`, `route-legs.ts`, `route-import.ts`, `route-preferences.ts`.
- **Layer editor:** `views/library/layers/LayerEditor.vue`, `components/library/layers/editor/SourceForm.vue`, `StyleForm.vue`, `PropertyField.vue`, `JsonField.vue`, `EditorSection.vue`, `ImportStyleDialog.vue`, `composables/map/useLayerPreview.ts`.
- **Layer libraries, with their tests:** `lib/layers/editor/draft.ts`, `import.ts`, `style-spec-catalogue.ts`.

## Scope

**In this feature:**

1. The route builder: new and edit, modes, drawing options, shaping actions, the map's handles and line, the stats card, Save, Directions and GPX export.
2. Opening a GPX or KML file from the Routes tab.
3. The route page's **Edit** action, and the Routes tab's add menu and empty-state action.
4. The layer editor: new and edit for library layers, the Source, Style and Options tabs, Import from a style, the live preview and Save.
5. The Layers tab's **New layer** item and a custom layer's **Edit layer** action and row tap.

Built in 27b (below): insights, direction arrows, offline route saves, flying to a new layer's data, the editor on a canvas, and custom layers on the map. Built in 27c: the climb list, the turn list and the climb highlight (`RouteClimbList`, `RouteCueSheet`, `detectClimbs`), and the layer editor as a new imagery source (`?imagery=1`). Nothing in this spec is deferred.

## Route builder

### Opening

| Where | Goes to |
|---|---|
| Routes tab's add menu (`library.actions.newRoute`, a plus): **Draw a route** (`library.routeImport.draw`) | `/routes/new` |
| Routes tab's add menu: **Import GPX or KML** (`library.routeImport.action`) | the system file picker, then the import dialog |
| Routes tab's empty state: **Draw a route** | `/routes/new` |
| A route's page, More menu: **Edit** (`general.edit`) | `/routes/:id/edit` |

### State (`route-builder.store.ts`)

- **Intent** (journaled): `waypoints` (`{ lat, lng, name?, pathMode? }`, where `pathMode: 'straight'` marks the leg *arriving* at that point), `mode` (`walking`, `cycling`, `driving`), `preferences` (`avoidHills`, `preferPaved`, `bicycleType`).
- **Drawing setting** (not journaled): `followRoads`, default on. New legs are added with `pathMode: 'straight'` when it's off.
- **Derived** (never journaled): `geometry`, `elevation`, `segments`, `stats`, `isRouting`, `routeError`.
- **History:** past and future stacks of `{ waypoints, mode, preferences }` snapshots, at most 100. Every mutating action records first, which clears redo. No-op edits record nothing.
- **Session:** `editingRouteId`, `scheme` (`server-key` by default).
- **Derived flags:** `canRoute` (≥ 2 waypoints), `hasWaypoints`, `isClosedLoop` (≥ 3 points and the first equals the last), `turnarounds` (`routeTurnarounds`: inner points where the path bends back ≥ 150°).

### Waypoint edits (`route-waypoints.ts`)

| Action | Behaviour |
|---|---|
| Add (map tap) | Appended. With *Follow roads* off and at least one point already, `pathMode: 'straight'` |
| Insert (drag out of the line) | At the leg's index; both halves keep the split leg's mode. Inserting at 0 makes the old start a snapped leg |
| Move (drag a handle) | Keeps the point's `pathMode`. On a closed loop, moving the first or last point moves both |
| Remove (point menu) | The merged leg keeps the mode of the leg arriving at the next point. Removing either end of a loop moves its start to the next point and keeps it closed |
| Reverse | Start and finish swap; each leg keeps its own mode |
| Out & back | Appends the way back, each return leg drawn like its outbound twin |
| Close loop | Appends the first point (straight when *Follow roads* is off) |
| Start here (point menu, loop only) | Rotates the loop to start and end at that point |
| Straight line to here / Follow roads to here (point menu, not the start) | Sets that leg's `pathMode` |
| Remove last point, Clear all | As named |

A point added or moved gets a label from reverse geocoding (`GET /geocoding/reverse` as search, limit 1), applied only if the point hasn't moved since. A failure leaves it unnamed.

### Routing (`routeWaypointsToPath`)

- Runs whenever the waypoints, mode or routing preferences change, keyed by `mode | preferences | lat,lng(~ if straight);…` to 6 decimals. An unchanged key doesn't route again. A newer request cancels the one in flight.
- Fewer than 2 waypoints clears the path and cancels.
- **Runs** (`pathRuns`): consecutive legs with the same path mode. A snapped run is one `POST /directions/` through its waypoints:

  ```json
  { "waypoints": [{ "location": { "lat", "lng" }, "type": "origin|via|destination", "label": name ?? "" }],
    "selectedMode": "walking|biking|driving", "availableVehicles": [],
    "routingPreferences": routingPreferencesFor(mode, preferences), "requestId": "snap-<ms>" }
  ```

  An empty answer is asked again up to 4 times, 250 ms apart, with a 30 s timeout per request.
- **Routing preferences** (`routingPreferencesFor`): none for driving; `hills: 0` for *Avoid hills*; for cycling, `surfaceQuality: 1` for *Paved only* and `bicycleType` (`Road`, `Mountain`; absent for Hybrid).
- **A trip into a path** (`pathFromTrip`): the leaf legs (multimodal segments nest theirs under `details.multimodalSegments`), each `{ mode, geometry: [[lng, lat]], distance, duration, edges?, cues? }`; elevation per vertex when any vertex has one (missing values 0); stats from `tripStats.totalDistance`/`totalDuration` and the summed `totalElevationGain`/`Loss` of the top segments. Edges keep `startDistance`, `endDistance` and the set fields of `surface`, `roadClass`, `averageSlope`, `maxSlope`, `bikeSuitability`, `bikePriority`, `bikeFacility`, `getOffBike` (numbers to 1 decimal), with neighbours that read the same merged. Cues keep `type`, `text`, `coordinate`, `startDistance` (running sum of instruction distances) and `modifier`, `exitNumber`, `streetName` when set.
- **A straight run** (`straightPath`): the points themselves, each leg timed at 1.4 m/s walking, 5 m/s cycling, 11 m/s driving, with haversine distances.
- **Joining** (`joinPaths`): one path; a shared vertex kept once; elevation gaps filled linearly along the vertex index (ends held); when any part had no elevation and some did, gain and loss are recomputed from the filled profile, otherwise summed.
- **Failures:** no path keeps the last good line and says `library.routeBuilder.errors.noRoute`. A thrown error keeps the line, says `library.routeBuilder.errors.failed`, and lets the next change retry. A cancel says nothing.

### The sheet, top to bottom

1. **Title:** `library.routeBuilder.title.create` or `.title.edit`. Close returns to the Routes tab.
2. **Mode:** a segmented control of walking, cycling and driving glyphs, labelled `directions.modes.*`. Changing it is journaled.
3. **Drawing options:** toggles *Follow roads* (`library.routeBuilder.followRoads`, Route glyph), *Avoid hills* (`.avoidHills`, Mountain; not for driving), and for cycling *Paved only* (`.pavedOnly`, Square) and *Bike* (`.bike`, a menu of `.bikes.hybrid` (default), `.bikes.road`, `.bikes.gravel`).
4. **Shaping actions:** Undo (`general.undo`), Redo (`general.redo`), Reverse (`library.routeBuilder.reverse`), Out & back (`.outAndBack`), Close loop (`.closeLoop`). Reverse, Out & back and Close loop need 2 points; the last two are disabled on a loop and read `.alreadyLoop`. Then a More menu (`general.more`): *Export GPX* (`.exportGpx`, needs 2 points), *Remove last point* (`.removeLastPoint`), *Clear all* (`.clearAll`, destructive).
5. **Stats:** under 2 points, the hint `library.routeBuilder.hint`. Otherwise the distance large (or — until the first path), then time (`formatDurationLong`), climb and descent when known, and a spinner while routing; the error below in red.
6. **Actions:** *Directions* (`directions.title`, secondary) hands the waypoints to Directions as via stops in the builder's mode; *Save route* (`library.routeBuilder.save.route`) or *Save changes* (`.save.changes`), primary. Both need 2 points.

### Save

- A sheet titled as the button, described by `library.routeBuilder.save.description`, with the name (`.save.namePlaceholder`, prefilled with the draft name, else the first or last point's label), the description (`.save.descriptionPlaceholder`), and for a new route the *Private route* switch (`.save.private`, `.save.privateHint`). Save (`general.save`) needs a name.
- **Body** (`buildBody`): `{ waypoints, geometry, elevation?, segments, pathMode: every leg straight ? 'straight' : 'snap', preferences: preferencesFor(mode, preferences), stats }`. `preferencesFor` keeps `avoidHills` (and for cycling `preferPaved`, `bicycleType`), drops unset values, and is absent for driving or when empty.
- **Create:** `POST /library/routes { mode, scheme, isPublic: false }`, then `PUT /library/routes/:id { mode, metadataEncrypted, …content }`, where metadata `{ name, description?, icon: 'Route', iconColor: 'cobalt' }` is sealed with the route's metadata key (13). Content for `server-key` is `{ body, distance, duration, elevationGain, elevationLoss }` (missing ones `null`); for `user-e2ee` `{ bodyEncrypted, body: null, distance: null, duration: null, elevationGain: null, elevationLoss: null }`.
- **Update:** `PUT /library/routes/:id { mode, metadataEncrypted, …content }` in the route's own scheme, recorded in the history (`history.updated` / `history.changedBack`) with Undo and Redo.
- On success the store holds the route and the app opens its page. A failure says `library.routeBuilder.errors.saveFailed`.

### Leaving

Leaving the builder (Close, back, a saved route) resets it, which removes its line and handles from the map.

### Map

- **Line** (`route-builder-layer.ts`): the source `route-builder-line`, one feature per leg when segments are known (`straight` set from the arriving point's path mode), else the whole geometry. `route-builder-line-case` (case colour, 8) under `route-builder-line-main` (mode colour, 5, snapped legs) and `route-builder-line-straight` (mode colour, 5, dash `[1.2, 0.8]`), all round, in the `route` slot. Before the first path lands, the straight line through the points.
- **Handles** (`RouteBuilderWaypointMarker.vue`): the start a 20 pt cobalt 500 disc with a white ring and a white dot; the finish a 20 pt white disc with a 3 pt cobalt ring and a cobalt dot; inner points 18 pt cobalt discs with a white ring and their number. A closed loop shows only the start. Turnarounds (`RouteBuilderTurnaroundMarker.vue`) are a 24 pt white disc ringed in cobalt with a U-turn glyph.
- **Gestures:**
  - A tap on empty map adds a point.
  - A tap on a handle opens the point menu: the point's label (`library.routeBuilder.point.start`, `.finish` or `.numbered` when unnamed), *Start here* (loop, inner points), *Straight line to here* or *Follow roads to here* (not the start), *Remove point* (destructive).
  - Dragging a handle moves the point, released once (one record, one route).
  - Dragging the line, away from any handle (16 pt), pulls a new via-point out of the leg under the finger (`splitLegs`, `nearestLeg`), dropped on release.
  - Undo and redo through the app's history keys (⌘Z / Ctrl+Z) while the builder is open.

### Import (`RouteImportDialog.vue`, `route-import.ts`)

- Picks `.gpx` or `.kml` (KMZ too on the apps, as the canvas import reads it).
- The first `LineString` or `MultiLineString` feature (parts joined, repeated points dropped) is the track; its `name` property, else the file name without extension, names it. None: `library.routeImport.noTrack`. Unparseable: `.unreadable`. Other failures: `.failed`.
- The dialog: title `library.routeImport.title` with the name, description `.description`, two choices: *Keep the track as drawn* (`.keepTrack`, Spline glyph, default) and *Redraw it along roads* (`.followRoads`, Route glyph), and *Open in route builder* (`.open`).
- **Waypoints** (`trackWaypoints`): the track simplified (Douglas–Peucker, high quality, tolerance searched by bisection for 30 steps) to at most 25 points along roads or 120 as drawn. As drawn, every leg after the first point is straight.
- Opens the builder as a new route (`editingRouteId` null, walking, `server-key`) with the track's name as the draft name.

## Layer editor

### Opening

| Where | Goes to |
|---|---|
| Layers tab, New menu: *New layer* (`layers.actions.newLayer`) | `/layers/new` |
| A custom layer row: tap, or *Edit layer* (`layers.actions.editLayer`) | `/layers/:id/edit` |

### The draft (`draft.ts`)

The editor binds to a `LayerDraft`, not the stored configuration: library fields (`type`, `name`, `icon`, `showInLayerSelector`, `fadeBasemap`, `visible`, `engines`), the style layer (`layerId`, `kind`, `sourceLayer`, `minzoom`, `maxzoom`, `filter`, `paint`, `layout`, `extra`), and the source (`id`, `kind`, `mode`, `url`, `tiles`, `tileSize`, `minzoom`, `maxzoom`, `attribution`, `scheme`, `encoding`, `data`, `cluster`, `coordinates`, `extra`). Unmodelled keys ride in `extra` so a round trip loses nothing.

- **New:** a raster source in `tiles` mode with one empty URL and `tileSize: 256`, a `raster` layer, both engines, shown in the selector.
- **Source modes** (`SOURCE_MODES`): raster and raster-dem `tiles`, `tilejson`; vector `tilejson`, `tiles`; geojson `url`, `inline`; image `url`.
- **Layer kinds by source:** raster → raster; raster-dem → hillshade; vector → fill, line, symbol, circle, heatmap, fill-extrusion; geojson → circle, line, fill, symbol, heatmap, fill-extrusion; image → raster.
- **Changing the source kind** picks its first layer kind and first mode, empties paint and layout, keeps `tileSize` (256) for raster and `encoding` (`mapbox`) for raster-dem.
- **Pasting GeoJSON** picks the layer kind its geometries mostly are (`inferLayerKind`: polygons fill, lines line, points circle) while paint and layout are untouched.
- **Saving** fills ids from the name (`slugify`, 48 chars, fallback `layer-<ms>` or the edited id): `layerId` and `<slug>-source`. Tile URLs are trimmed, `{zoom}` becomes `{z}`, empties dropped.
- **Validation** (`validateDraft`), first issue first: `nameRequired`; for GeoJSON `invalidGeoJson` (inline) or `urlRequired`; for image `urlRequired` and `cornersRequired`; for TileJSON `urlRequired`; for tiles `tilesRequired` or `tileTemplate` (each needs `{z}`, `{quadkey}` or `{bbox-epsg-3857}`); `imageryNeedsRaster`; `sourceLayerRequired` (vector); `zoomRange`. Save with an issue switches to the issue's tab (`name` and `source*` to Source, else Options) and says `layers.editor.errors.<issue>`.

### The sheet

- **Title:** `layers.editor.editTitle` when editing, else `.newTitle`. Back returns to the Layers tab; with unsaved edits the platform asks to discard first.
- **Toolbar:** the preview toggle (eye, labelled `layers.editor.previewOn` / `.previewOff`) and Save (`general.save`, a spinner while saving).
- **Identity:** the icon picker (cobalt) and the name field (`layers.editor.namePlaceholder`).
- **Preview error:** `layers.editor.previewFailed` with the engine's message.
- **Tabs:** Source, Style, Options (`layers.editor.tabs.*`).

**Source tab (`SourceForm.vue`):**

1. *Data source* (`layers.editor.source.type`): the five kinds (`.kinds.*`) with their glyphs (Image, Mountain, Shapes, Braces, Frame) and the selected kind's hint (`.hints.*`).
2. *Address by* (`.address`) when the kind has two modes (`.modes.*`).
3. The address: tile URLs (`.tiles`, one field per URL, remove when more than one, *Add another URL* `.addTile`); the URL (`.urlLabel.<kind>`, placeholder `.urlPlaceholder.<kind>`); or pasted GeoJSON (`.geojsonData`).
4. Per kind: *Tile size* (`.tileSize`, 256 or 512) for raster; *Elevation encoding* (`.encoding`, mapbox or terrarium) for raster-dem; *Cluster points* (`.cluster`, `.clusterHint`) for GeoJSON; *Source layer* (`.sourceLayer`, `.sourceLayerPlaceholder`) for vector.
5. *Zoom range* (`.zoomRange`, min and max, 0–24) and *Attribution* (`.attribution`, `.attributionPlaceholder`).
6. *Draw as* (`layers.editor.layerType`) when the source allows more than one kind (`layers.meta.fields.type.values.*`).
7. A footer: `layers.editor.import.prompt` with *Import from a style* (`.import.trigger`).

**Style tab (`StyleForm.vue`, `PropertyField.vue`):** the layer kind's sections (`LAYER_SECTIONS`, titled `layers.editor.sections.*`, the first open, each with a count of set properties), and in each the catalogued properties. A control per `control`: colour, number, range (slider with its value), select, boolean, text, point (`x, y`), numbers and strings (comma-separated). A property holding an expression (an array, or a stops object) shows *Expression* (`layers.editor.expression`) and edits as JSON. Setting writes into `paint` or `layout`; *Reset to default* (`layers.editor.resetProperty`) removes the key. Property labels and hints are the catalogue's English, untranslated, as on the web.

**Options tab:**

- *Satellite imagery* (`layers.editor.options.imagery`, `.imageryHint`) for a raster source on a custom or imagery layer.
- *Show in layer selector* (`layers.meta.fields.showInLayerSelector`, `.showInSelectorHint`) and *Fade basemap* (`layers.meta.fields.fadeBasemap`, `.fadeBasemapHint`), unless imagery.
- *Compatible engines* (`layers.meta.fields.engine`): Mapbox and MapLibre checkboxes; clearing both keeps the one just cleared.
- *Filter* (`.filter`, `.filterHint`) and *Paint and layout JSON* (`.rawLayer`, `.rawLayerHint`) as JSON fields; invalid JSON says `layers.editor.errors.invalidJson` under the field and isn't applied.

### Import from a style (`import.ts`, `ImportStyleDialog.vue`)

- A sheet titled `layers.editor.import.title`, described by `.description`, with a monospaced field (`.placeholder`) and *Read style* (`.parse`).
- A whole style (`layers` array): every layer except `background`, each with its source inlined (`id` added). A bare layer object: one candidate. Otherwise `.errors.invalidJson`, `.errors.notAStyle`, or `.errors.noLayers`.
- The list: the style's name (`.untitledStyle`) and `.count`; each row the layer id and type, its warnings (`.warnings.*`: `mapboxProtocol`, `spriteImage`, `customFont`, `missingSource`, `unsupportedType`), disabled when it has no source or an unsupported type. *Paste a different style* (`.back`).
- Picking a row loads it as the draft, keeping a name already typed and the style's own layer id, and switches to Style.

### Preview (`useLayerPreview`)

- While the preview is on, the draft draws on the map under the id `layer-editor-preview` (source `layer-editor-preview-source`), with the edited layer itself hidden. A draft that fails validation draws nothing.
- Changes apply after 300 ms of quiet. A change the engine rejects shows `layers.editor.previewFailed` and leaves the last good preview.
- The preview goes when the editor closes or the toggle turns it off.

### Save

- **New:** `POST /library/layers` with `draftToLayerFields` plus `order` (the library's count) and `groupId: null`. A new imagery layer is put first in the satellite imagery stack.
- **Edit:** `PUT /library/layers/:id` with the fields.
- Says `layers.editor.saved` or `.created` with the name, then returns to the Layers tab. A failure says `.saveFailed`.

## 27b · Route extras and custom layers

### Custom layers on the map (`initializeLayers`, `isOverlayLayer`, maplibre `addLayer`)

- Every custom library layer that isn't a non-overlay type (friends, trackers, notes, imagery) and whose `engine` is empty or names `maplibre` draws as a style overlay, from its own `configuration` (the editor writes MapLibre layers with the source inlined). They go after the template overlays, in the library's order, each before its `slot`'s anchor or on top without one, as the web does. A layer naming a source the style lacks is skipped.
- Visibility is the layer's `visible` with the device override, switched from the Layers sheet like any row.
- **Layers sheet:** custom ungrouped layers are rows; a custom group is one row whose expanded options are its layers and groups, each with its own switch, by order then name (`groupNode`). The `drawableTemplates` filter applies to templates only.
- While a saved layer is open in the editor, the map hides it and draws the preview in its place.
- `fadeBasemap` does nothing on MapLibre (`setMapColorTheme` is a no-op there), so the apps don't fade either.

### Layer editor follow-ups

- **Fly to the data** (`useLayerPreview.fitToData`, `lib/layers/editor/bounds.ts`, `resolveSpecBounds`): once per distinct source (`sourceDataKey`: kind, mode, URL, tiles, pasted data, corners), the preview fits the source's bounds: declared `bounds`, else inline GeoJSON measured, a GeoJSON URL fetched and measured, image corners, or a TileJSON URL's `bounds`. Bare tile templates give nothing. Bounds spanning 340° or more are ignored. Skipped when the draft moved on or the preview went off while fetching. No max zoom.
- **On a canvas** (`?canvas=<id>`): the canvas Add menu's *Bring in data* group gains *Design a layer* (`canvases.add.options.style.title`, a pen), and a style layer's row menu gains *Edit* (`canvases.layers.edit`). Save writes `{ id: <cl id or the edited one>, kind: 'style', name, icon, visible, configuration, engine }` into `body.layers` (appended or replaced) through the canvas's body save, queued offline like any body save. Says `layers.editor.addedToCanvas` for a new one. The imagery option is hidden.

### Route insights (`RouteInsights.vue`, `ElevationChart.vue`, `RouteProfileStats.vue`, `useRouteInsightsLayer`)

- On a route's page (in the stats card) and in the builder, whenever the line has two points.
- **Data:** distances along the line (turf's radius), the profile from the vertices with an elevation, the legs' edges placed on the whole line (`routeEdges`: offset and stretched by measured over engine length).
- **Header** (when the profile has edges): the summary (`profileSummary`), up to four dots of `NN% category`, and the profile menu (`directions.colorBy.label`) when more than one fits the mode: incline, plus surface, comfort and infrastructure for cycling, surface for walking and driving. Without edges only incline. Opens on incline.
- **Chart:** 120 pt, the profile cut into runs by the covering edge, each a 2.5 pt line over a 20 % fill in the category's colour (unknown takes the accent); the domain padded 12 %. Chips: the highest elevation top left, `0` and the length along the bottom. A drag scrubs: a rule, a callout with distance, elevation and each profile's category (incline with its grade), and a point on the map.
- **Figures:** Highest, Lowest, Steepest (`library.routeInsights.*`, steepest over 100 m of the 150 m-smoothed profile), then the surface bar and legend: paved, unpaved, unknown (`library.routeInsights.surfaces.*`, `.share`). The web's card now reads these keys too.
- **Map:** `route-insights-profile` (line 5, `line-gradient` from `routeGradientStops`, under the line's arrows) whenever a profile is active, and `route-insights-hover` (white circle 6, stroke 3 in the mode colour).

## 27c · Climbs, turns and imagery sources

### Climbs (`lib/directions/climbs.ts`, `RouteClimbList.vue`)

- **Detection** (`detectClimbs`, ported as `Climbs.detect` / `detectClimbs` with the web's tests): the profile resampled every `clamp(total / 3000, 10, 50)` m and averaged over 150 m. A climb starts where the road rises and runs to the highest point before it falls below its start, drops more than `clamp(gain × 0.15, 10, 40)` m from the top, or goes `max(500, length × 0.25)` m without a new high. It counts at 300 m, 15 m gain and 3 % average or more. Max grade is the steepest 100 m within it.
- **Category** (Strava's score floors, length in m × average grade in %): HC 80 000, 1 64 000, 2 32 000, 3 16 000, 4 8 000; below that, none.
- **Chart:** each climb is a band across the chart (4 % of the foreground, 12 % when picked), labelled at the top with its category when the band is 18 pt / dp wide or more.
- **List:** a section of its own below the stats card (and, in the builder, below Directions and Save), titled `library.routeInsights.climbs`, in stock rows: `.climb` (`{distance} at {grade}`, grade to 1 decimal) as the title, `.climbDetail` (`+{gain} · up to {grade} · at {distance}`) as the subtitle, and the category (`.category`, `.categoryHC`) trailing. iOS: a `Section` of `LabeledContent` rows in the page's plain `List`, picked through the list's own selection (a second tap keeps it; a new line clears it). Android: M3 Expressive `SegmentedListItem`s under a subheader, `selected` on the pick (a second tap clears it).
- **Picking** a climb fits the map to it with no max zoom, shades its chart band, and draws `route-insights-highlight`: line 16, opacity 0.3, blur 1, in the mode colour, under the route line's casing.

### Turns (`route-track.ts` `routeCues`, `RouteCueSheet.vue`)

- **Cues** are the legs' `cues` placed on the whole line as edges are (offset by where the leg starts, scaled by measured over engine length), without a leg's `destination` before the last leg or a `start` after the first.
- **List:** a collapsed section after the climbs: a `Turns` row with the count (iOS a `DisclosureGroup`, Android a `SegmentedListItem` with an expand chevron). Each turn is a stock row: the maneuver glyph (`maneuverKind`, with the roundabout exit) leading, the cue text, and the distance since the previous turn trailing. The web's second figure, the distance from the start, is left out of the native rows.
- **Tapping** a turn centres the map on it at zoom 17 and pins the hover point there until the chart is scrubbed again or the line changes.

### Placing points with touch (`placement-mode.ts`, `useMapCrosshair.ts`)

The builder places its points as the map tools do, through the same shared components (iOS `components/map/placement/`: `PlacementCrosshairView`, `PlacementInputRecognizer`, `PlacementButton`, and `PlacementMode.crosshairPoint`; Android `components/map/placement/`: `drawPlacementCrosshair` / `PlacementCrosshair`, `PlacementButton`, and `crosshairPoint`). The measure tool uses the same components with its behaviour unchanged.

- **Touch or pencil** (`PlacementMode.Crosshair`, the default): a fixed crosshair at the centre of the map left visible, and *Add point* (`measure.addPoint`, a plus) above the sheet, which adds a point under the crosshair. Both hide while less than a quarter of the screen's map shows (a sheet at full height). A tap on the map still adds a point there, as the tools take one.
- **Mouse or trackpad** (`Tap`): a click adds the point; no crosshair or button. The mode follows the input that last touched the map.
- Dragging a point, a leg's handle and the point menu are unchanged.
- iOS debug builds take `-placement-input pointer` to report touches as a pointer, for screenshots on a simulator.
- The same placement runs everywhere a point goes on the map: the canvas editor's drawing tools (the crosshair sits above the tool bar, with a guide from the last point; the button reads *Close loop*, *Set center*, *Set radius* or *Start here* when that is what a tap would do, from `crosshairAction` in `annotation-tools`; not for Doodle or Erase) and a vehicle's location pick (*Set location*). iOS hosts each through `PlacementAim` and `MapPlacementButton`; Android through `placementAim`, `rememberAimable` and `MapCanvasState.placement`, the mode of the latest gesture. The web uses `usePlacementCrosshair` with `MapCrosshair.vue` (`components/map/placement/`) for these and its route builder.
- Not placement surfaces: the long-press drop pin (inspects, no fine-tuning), directions' map taps (pick a place to route to), offline areas (framed, not pointed) and OpenStreetMap's new note, new place and move (already a fixed centre pin the map pans under; on the web, a marker dragged as an existing point).

### New imagery source (`?imagery=1`)

- The Satellite imagery page's Add menu ends with *New source…* (`settings.mapSettings.style.imagery.create`), always enabled, after a divider when there are templates to add.
- It opens the layer editor on a new raster draft of type `imagery` (title `layers.editor.newImageryTitle`, the Options tab's imagery switch on). Saving puts the new layer first in the stack and returns to the Satellite imagery page.

### Direction arrows (`route-builder-layer.ts`)

- A `<prefix>-symbols` source of one piece per leg when there's a leg per pair of points (a leg retraced elsewhere in the route, by its 5-decimal waypoint pair either way round, is emitted once and marked `bidir`), else the whole line one way.
- `<prefix>-line-oneway` (Lucide `chevron-right`) and `<prefix>-line-bidir` (Lucide `move-horizontal`): line placement, spacing 85, icons map-aligned, never kept upright, overlapping. The images are 22 pt, white over a 30 % black halo (4 / 2.5 stroke).
- On the builder's line and on a saved route's line.

### Offline route saves (`route-mutations.ts`)

- **Create** offline or on a retriable failure: the route is kept under an `offline-` id with its body (a private route's body in memory only), and `route:create { tempId, params: { mode, scheme, isPublic, name, description, icon, iconColor, body } }` is queued (`offline.sync.labels.create`). Replay mints the row, seals and fills it, maps the id and swaps the row.
- **Update** offline: the edit shows at once; `route:update { id, updates, previous }` replays every field in the route's scheme; a refusal restores `previous`.
- Deleting a route that only exists offline cancels its queued create. A refresh keeps offline rows the server doesn't have yet.

## Data

### Endpoints

| Call | Use |
|---|---|
| `POST /directions/` | Snapping (as 17d), with routing preferences |
| `GET /geocoding/reverse?lat&lng&limit=1` | Waypoint labels |
| `POST /library/routes`, `PUT /library/routes/:id` | Save a route |
| `GET /library/routes/:id` | Edit a route |
| `POST /library/layers`, `PUT /library/layers/:id` | Save a layer |

### Stored state

None. The builder and the editor hold their drafts in memory; leaving discards them.

## Copy

New keys (the web's builder hard-coded these; it now reads them too):

| Key | en-US |
|---|---|
| `library.routeBuilder.title.create` | Create a route |
| `library.routeBuilder.title.edit` | Edit route |
| `library.routeBuilder.hint` | Tap the map to drop points. The route follows paths between them. |
| `library.routeBuilder.save.route` | Save route |
| `library.routeBuilder.save.changes` | Save changes |
| `library.routeBuilder.save.description` | Give your route a name so you can find it later. |
| `library.routeBuilder.save.namePlaceholder` | Route name |
| `library.routeBuilder.save.descriptionPlaceholder` | Description (optional) |
| `library.routeBuilder.save.private` | Private route |
| `library.routeBuilder.save.privateHint` | End-to-end encrypted. Can't be shared by link. |
| `library.routeBuilder.errors.noRoute` | Couldn't update the route. Try moving a point |
| `library.routeBuilder.errors.failed` | Couldn't find a route. Try again |
| `library.routeBuilder.errors.saveFailed` | Couldn't save the route |

Existing keys: `library.routeBuilder.*`, `library.routeImport.*`, `layers.editor.*`, `layers.meta.fields.*`, `directions.modes.*`, `directions.title`, `general.undo`, `.redo`, `.more`, `.save`, `.cancel`, `.close`, `.edit`, `.remove`, `history.updated`, `history.changedBack`.

The style property catalogue (labels, hints, ranges, options) is exported from `style-spec-catalogue.ts` by `scripts/export-native-style-catalogue.ts` into `ios/Parchment/Resources/style-spec-catalogue.json` and `android/app/src/main/assets/style-spec-catalogue.json`, so the apps never restate it.

## Components

### iOS

- `lib/library/RouteWaypoints.swift`, `RouteLegs.swift`, `RouteImport.swift`, `RoutePreferences.swift`, `lib/directions/RoutePathJoin.swift` (`RoutePath`, `pathFromTrip`, runs, straight paths, joining) — pure, tested.
- `services/directions/RouteSnappingService.swift`: `path(_:mode:preferences:)` beside the canvas's `snap`.
- `stores/library/RouteBuilderStore.swift`: state, history, routing, labels, save.
- `services/library/RoutesService.swift`: `create` and `update`.
- `views/library/routes/RouteBuilderView.swift`, `components/library/routes/RouteSaveSheet.swift`, `RouteImportSheet.swift`.
- `components/map/RouteBuilderMapLayers.swift`: the editable line, handles on `CanvasDrawOverlay`, and gestures.
- `lib/layers/LayerDraft.swift`, `StyleCatalogue.swift`, `StyleImport.swift` — pure, tested.
- `views/library/layers/LayerEditorView.swift`, `components/library/layers/editor/` (source, style, options, property row, JSON field, import sheet), `components/map/LayerPreviewLayers.swift`.

### Android

- `lib/library/RouteWaypoints.kt`, `RouteLegs.kt`, `RouteImport.kt`, `RoutePreferences.kt`, `lib/directions/RoutePathJoin.kt` — pure, tested.
- `services/directions/RouteSnappingService.kt`: `path(…)`.
- `stores/library/RouteBuilderStore.kt`; `services/library/RoutesService.kt` `create` and `update`.
- `views/library/routes/RouteBuilder.kt`, `components/library/routes/RouteSaveSheet.kt`, `RouteImportDialog.kt`, `components/map/RouteBuilderOverlay.kt`.
- `lib/layers/LayerDraft.kt`, `StyleCatalogue.kt`, `StyleImport.kt` — pure, tested.
- `views/library/layers/LayerEditor.kt`, `components/library/layers/editor/`, the preview in the map's layer hookups.

## Acceptance checks

1. **Draw.** Three taps in walking mode give a snapped line with distance and time; the hint gives way to the stats.
2. **Mode and options.** Switching to cycling re-routes; *Paved only* and a bike type re-route; *Avoid hills* is hidden for driving.
3. **Straight legs.** With *Follow roads* off, a new leg draws dashed and straight; the point menu switches it back.
4. **Shaping.** Reverse, Out & back and Close loop behave as the table says; Out & back shows a turnaround marker at the far end; on a loop both are disabled with *Already a loop*.
5. **History.** Undo walks back every edit above, including a mode change; Redo replays; a new edit clears Redo.
6. **Drag.** Dragging a handle re-routes once on release; dragging the line adds a via-point between the right two points.
7. **Save.** A new route saves, opens its page, and appears in the list; a private route's row reads private and its body is sealed. Editing it and saving changes it in place, with Undo in the history.
8. **Import.** A GPX track opens in the builder as drawn (straight legs) or along roads (≤ 25 points). A file with only points says *That file has no track to follow*.
9. **Directions.** From the builder, Directions opens with the waypoints as stops in the builder's mode.
10. **New layer.** A raster tile URL (`https://tile.openstreetmap.org/{z}/{x}/{y}.png`) previews on the map; Save adds it to the Layers tab.
11. **Validation.** Saving without a name jumps to Source and says *Give the layer a name.*; a tile URL without `{z}` says the template error.
12. **Style.** A GeoJSON line layer's colour and width change the preview; Reset removes the key; an expression edits as JSON.
13. **Import a style.** Pasting a style with three layers lists them with warnings; picking one loads it on the Style tab.
14. **Edit.** Editing a custom layer shows its values; saving keeps unknown keys.

## Screenshots

Under `/tmp/parchment-native/27/`, light and dark, phone and tablet, the same names on both platforms (`ios-` / `android-` prefixes):

- `builder-empty` — the hint
- `builder-route` — a snapped three-point route with stats
- `builder-cycling` — cycling options
- `builder-point-menu` — a point's menu
- `builder-loop` — an out-and-back with the turnaround marker
- `builder-save` — the save sheet
- `import-dialog` — the import choice
- `layer-source` — the Source tab of a new layer
- `layer-style` — the Style tab of a line layer
- `layer-options` — the Options tab
- `layer-import` — Import from a style with candidates
- `layer-preview` — a previewed raster layer on the map

27b, under `/tmp/parchment-native/27b/` with `ios-` / `android-` and `light`/`dark`, `phone`/`tablet` prefixes: `builder-arrows`, `builder-insights`, `route-page`, `route-insights` (iOS), `import-dialog`, `layer-saved`, `layer-preview` (Android), `layers-sheet-custom`.

## Platform differences

- **Mode control:** iOS a segmented `Picker`; Android a `SingleChoiceSegmentedButtonRow`. The web uses tabs.
- **Options:** iOS bordered toggle buttons in a scrolling row and a `Menu` for Bike; Android `FilterChip`s and a dropdown chip, as M3 does for filters.
- **Shaping actions:** iOS a row of borderless icon buttons; Android `IconButton`s. Tooltips are accessibility labels (and the pointer's hover title).
- **Point menu:** iOS an edit menu (`UIEditMenuInteraction`) at the handle; Android a `DropdownMenu` at the handle, headed by the point's label. The web uses a popover. iOS's edit menu has no title line, so the label isn't shown there.
- **Adding a via-point:** iOS drags the line itself, as the web does. Android shows a small handle at each leg's midpoint and drags that, since a Compose overlay can't take a drag that starts on the map without blocking the map's own pan.
- **Save:** a sheet with a form on iOS and an `AlertDialog`-style dialog on Android, in place of the web's dialog.
- **Import:** the system document picker (`.fileImporter` / `OpenDocument`) feeding a confirmation sheet or dialog.
- **Layer editor tabs:** iOS a segmented `Picker` under the header; Android `PrimaryTabRow`. Sections are `DisclosureGroup`s on iOS and expandable rows on Android.
- **Colour property:** the system colour picker (`ColorPicker`) on iOS; on Android a hex field with a swatch, since Compose has no system colour picker.
- **Unsaved changes:** iOS asks with a confirmation dialog on back; Android with an `AlertDialog`, through predictive back.
- **KMZ:** the apps read `.kmz` for route import as well, since the shared file reader does.

## As built

- **Shared:** `scripts/export-native-style-catalogue.ts` writes the web's style catalogue into both apps. The web's builder page and save dialog now read the new `library.routeBuilder.*` keys.
- **iOS: built.** Route logic in `lib/library/RouteWaypoints`, `RoutePathJoin`, `RouteLegs`, `RouteImport`, `RoutePreferences` and `lib/directions/TripPath`; `RouteSnappingService.path`; `RouteBuilderStore` (history, routing, labels, save, Directions); `RoutesService`/`RoutesStore` `create` and `update` with sealed metadata and the private body, Undo and Redo on update; `RouteBuilderView`, `RouteSaveSheet`, `RouteImportSheet`; `RouteBuilderMapLayers` (line, dashed straight legs, handles painted on an overlay view, point menu, handle and line drags). Entry points: the Routes tab's add menu and empty-state action, and *Edit* in a route's menu. Layer editor: `LayerDraft`, `StyleCatalogue`, `StyleImport`; `LayerEditorView` with Source, Style (catalogue sections, system colour picker, sliders, expressions as JSON) and Options; `LayerStyleImportSheet`; `LayerPreviewStore` with `LayerPreviewLayers` drawing the draft under the `route` slot and keeping the last good preview; *New layer*, a custom row's tap and *Edit layer*. 36 unit tests.
- **Android: built.** The same logic in `lib/library` and `lib/directions/TripPath.kt`, `RouteSnappingService.path`, `RouteBuilderStore`, `RoutesStore.create`/`update`, `RouteBuilder` with `RouteSaveDialog` and `RouteImportDialog`, `RouteBuilderLayer.kt` (line effect, handles with midpoint handles, layer preview effect), `LayerEditor` with `LayerEditorForms.kt`, the same entry points. 21 unit tests.
- **Seen live:** both apps against a throwaway stand-in that answered the session, routes and layers from memory and sent routing, geocoding and tiles to production with no session. A three-point walking route snapped in Charlotte; cycling re-routed; the point menu, Out & back with its turnaround marker, and the save sheet; a new raster layer's Source, Style and Options; Import from a style listing three layers with warnings; an existing layer (OpenTopoMap) previewed on the map. Light and dark, phone and tablet, in `/tmp/parchment-native/27/`.
- **Not run live:** saving a route (the stand-in has no identity, so sealing has no seed); saving a layer; GPX/KML import through the picker (the logic is unit-tested; the dialog wasn't shot); undo and redo keys from a hardware keyboard; the iPad Import from a style shot (the test couldn't reach the button in the floating card). Saves and the import dialog were run in 27b, below.
- **27b, iOS: built.** `OverlayLayers.custom` into the style with the templates; custom rows and groups in `SelectorNodes`; `LayerBounds` and `LayerBoundsService` with the preview's fly-to and the edited layer hidden; `.layerEditorNew(canvas:)` / `.layerEditor(id:canvas:)`, `CanvasStyleLayer`, `CanvasesStore.saveStyleLayer`, *Design a layer* and a style layer's *Edit*; `RouteTrack`, `ElevationProfile`, `SurfaceBreakdown`, `RouteInsightsView` (Swift Charts), `RouteInsightsStore` with an owner so a closing page leaves the next one's line, `RouteInsightsLayers`; `RouteArrows` and `RouteArrowLayers` on both lines; `RouteParams` with `route:create` and `route:update`. Debug launch options `-fixture-seed` and `-route-import`, and `RouteExtrasScreenshots`.
- **27b, Android: built.** The same in `customOverlays` and `rememberMapStyleSource`, `LayersMapTab` custom rows, `LayerBounds.kt` and `LayerBoundsService`, `Route.LayerEditorNew(canvas)` / `LayerEditor(id, canvas)`, `CanvasStyleLayer`, `RouteTrack.kt`, `ElevationProfile.kt`, `RouteInsights` (a Compose canvas), a stacked `RouteInsightsStore` (the page under a closing builder shows its line again), `RouteInsightsEffect`, `RouteArrowLayer`, `RouteParams` and the queue handlers. Fixed on the way: the GPX/KML reader threw on every device, since Android's XML parser has no `disallow-doctype-decl` feature; it now refuses doctypes itself, and `file://` URIs are read without a provider query. Debug extras `fixture-seed` and `route-import`.
- **27b, seen live:** both apps against a throwaway stand-in (not committed) that answered the session, routes, layers and canvases from memory, forwarded GETs and `POST /directions/` to production with no credentials, and answered every other write itself; a fixture seed sealed the writes. A cycling route drawn in Charlotte saved (`POST` then `PUT` with a sealed metadata envelope), reopened on its page with the chart, figures, surface bar, profile line and arrows; an edit saved in place (Android); a raster layer (`tile.openstreetmap.org`) saved, listed in the Layers sheet and drawn over the map; the GPX import confirmation opened. Screenshots in `/tmp/parchment-native/27b/`.
- **27b, not run live:** a save made offline and replayed (queue logic unit-tested); the canvas *Design a layer* save (no canvas on the stand-in); flying to data (TileJSON and GeoJSON URLs unit-tested; the shot layer used bare tiles); the iPad layer save (the test can't reach the editor's fields in the floating card); Android tablet shots are a phone emulator resized to 1600 × 2560, not a tablet AVD, and its taps missed the framed route.

## Open questions

1. The web's builder page and save dialog are English-only; this spec adds keys and the web now uses them. Spanish strings are machine-faithful drafts.
2. Image sources can't be given corner coordinates anywhere in the editor (the web has no control either), so a new image source can't pass validation. Left as on the web.
