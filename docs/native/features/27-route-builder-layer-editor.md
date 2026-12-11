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

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Route insights: elevation and surface charts and the highlight on the line (`RouteInsights`) | Route insights | A chart feature of its own; the builder shows the totals only |
| Direction chevrons and the out-and-back arrows on the builder's line | Route insights | Symbol images along a line; the line, dashes and turnaround markers ship |
| Saving a route offline (the `route:create` and `route:update` queue) | Offline maps (21e) | 21e queues deletes only. A save without a connection says `library.routeBuilder.errors.saveFailed` |
| Flying to a new layer's data (`resolveSourceBounds`) | Layer editor follow-up | The preview draws where the camera is |
| The layer editor on a canvas (`?canvas=`, the canvas Add menu's *Design a layer*) and as a new imagery source (`?imagery=1`) | Canvas editor follow-up | The editor writes library layers only |
| Drawing custom library layers on the map outside the editor | Map style and layers follow-up | The apps draw template overlays and imagery only (09); a custom layer shows on the map only while it's open in the editor |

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
- **Not run live:** saving a route (the stand-in has no identity, so sealing has no seed); saving a layer; GPX/KML import through the picker (the logic is unit-tested; the dialog wasn't shot); undo and redo keys from a hardware keyboard; the iPad Import from a style shot (the test couldn't reach the button in the floating card).

## Open questions

1. The web's builder page and save dialog are English-only; this spec adds keys and the web now uses them. Spanish strings are machine-faithful drafts.
2. Image sources can't be given corner coordinates anywhere in the editor (the web has no control either), so a new image source can't pass validation. Left as on the web.
