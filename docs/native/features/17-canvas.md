# 17 · Canvas editor

A canvas is the user's own map: a stack of layers (saved places, routes, borrowed library layers, imported data) with marks drawn straight onto it (pins, lines, shapes, travel-time areas, freehand strokes, text and notes). The user opens one from the Library, arranges the stack in the sheet and draws on the map. A canvas saves itself. Any canvas can be switched on over the basemap, and a shareable one can be opened by anyone with its `/c/` link.

13f made the Canvases tab (list, create, rename, archive, delete). This feature fills in everything 13f deferred: opening `/canvases/:id`, drawing canvases on the map, the row's **Show on the map** switch, the layers sheet's Canvases tab, and the `/c/:token` links that 13h left to open in the browser.

On the web, drawing is designed for a mouse: hover previews, Shift constraints, double-click to delete a point, a 4 px band for picking a mark up. **Editing by touch is this spec's main design problem.** *Touch editing* lays out the gestures, and *Native design* lays out the editing controls for each platform.

Builds on [13](13-library.md) (canvas keys), [13a](13a-data-layer.md) (the data layer and the sync queue), [13b](13b-collections.md) (saved-place rendering, the icon and colour picker), [13e](13e-routes-trips.md) (route geometry), [13f](13f-layers-canvases.md) (the list and the Canvas details dialog) and [14](14-directions.md) (the `/directions/` client used for route snapping).

## Phases

| Phase | What ships | Clones (beyond the shared core below) | Needs |
|---|---|---|---|
| **17b** · Opening and drawing canvases on the map | The native canvas renderer for every layer kind except People; canvases on the main map (Show on the map, the layers sheet's Canvases tab); opening a canvas from the Library; the panel (header, stack, groups, visibility, reorder, rename, remove); the header menu (map appearance, starting view, Canvas details, export, archive, delete); tapping a feature or mark to inspect it; the legend; autosave with save status; the offline save queue for bodies | `CanvasEditor.vue` (minus the toolbar), `CanvasContextMenu.vue`, `CanvasStackList.vue`, `CanvasLayerRow.vue`, `CanvasGroupRow.vue`, `CanvasAnnotationRow.vue` (the collapsed row), `CanvasFeaturePopup.vue`, `CanvasLegend.vue`, `useCanvasRendering`, `useCanvasCamera`, `useCanvasMapSettings`, `useCanvasPicking`, `useCanvasInspection`, `lib/canvas/canvas-layers.ts`, `canvas-stack.ts`, `canvas-view.ts`, `render/*`, `annotation-features.ts`, `annotation-style.ts`, `annotation-text.ts`, `annotation-metrics.ts`, `feature-inspection.ts`, `data-presets.ts`, `data-style/*`, `canvas-geo.ts` (export) and `lib/geo-file/geo-write.ts` | 13f; the MapLibre Native fork's JSON layer API (*Dependencies*) |
| **17c** · Drawing and reshaping marks | The tool bar and tool options; Pin, Line, Polygon, Rectangle, Circle, Doodle, Text, Note and Erase; selecting, reshaping and moving marks; the mark page (name, measurements, style); undo and redo; choosing where new marks go | `CanvasToolbar.vue`, `CanvasToolOptions.vue`, `CanvasToolNumber.vue`, `MarkerShapePicker.vue`, `CanvasAnnotationRow.vue` (expanded), `CanvasAnnotationStyle.vue`, `CanvasTextEditor.vue`, `useCanvasAnnotations`, `useAnnotationEditing`, `useCanvasHistory`, `useCanvasDrawStyle`, `useDrawOverlay`, `useDrawingSurface`, `lib/canvas/annotation-tools.ts`, `annotation-geometry.ts`, `annotation-nodes.ts`, `canvas-draw-style.ts` | 17b |
| **17d** · Route and Travel time tools | The two tools that call an engine: a line snapped to the street network, and the area reachable in N minutes; re-snapping and re-fetching after a reshape | `useCanvasAnnotations` (route and isochrone halves), `useAnnotationEditing` (`resnap`, `refetchIsochrone`), `services/directions/route-snapping.service.ts`, `services/directions/isochrone.service.ts`, `lib/directions/isochrone.ts` | 17c; 14's directions client |
| **17e** · Adding layers and data | The Add menu (Saved places, Routes, Layers, Data sources, Open a file, From a link); importing GeoJSON, KML, GPX and CSV; data layer settings (draw as, colour by category or value, size, filter, clusters, zoom range); the attribute table | `AddCanvasLayerDialog.vue`, `CanvasDataSourcesDialog.vue`, `data-layer/*`, `CanvasAttributeTable.vue`, `CanvasAttributeGrid.vue`, `lib/canvas/data-source-catalogue.ts`, `canvas-layer-factory.ts`, `attribute-table.ts`, `canvas-geo.ts` (import), `lib/geo-file/geo-read.ts`, `services/library/geo-url-import.service.ts` | 17b |
| **17f** · Public canvas links | Opening `/c/:token` in the app, signed in or out; universal links and App Links for `/c/*` | `PublicCanvas.vue`, `canvasesService.fetchPublicCanvas` | 17b; 13h |

Ship them in order; 17e and 17f need only 17b. Each phase has its own acceptance checks and screenshots.

**Shared core** (17b, used by every phase): `types/canvas.types.ts` and `server/src/types/canvas.types.ts`, `lib/canvas/canvas-body.ts`, `services/library/canvases.service.ts` (`fetchCanvasById`, `saveBody`, `replaySaveBody`, `createCanvasWith`), `canvas-envelope.ts`, `canvas-mutations.ts` (`canvas:saveBody`), `stores/library/canvases.store.ts` (`activeCanvasIds`, `editingCanvasId`, `activeCanvases`).

## Scope

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| **Design a layer** in the Add menu, and **Edit layer** on a style layer (`/layers/new?canvas=`, `/layers/:id/edit?canvas=`) | Layer editor | A style and source editor of its own (13f defers it too). Until then, style layers draw and can be shown, hidden, renamed and removed, but not edited. |
| The **People** layer: drawing friends' live positions, and **People** in the Add menu | Friends | Positions come from the friends store, decrypted per device. Until then a People layer made on the web lists in the stack with its switch, and draws nothing. |
| The map's **Measure**, **Circle** and **Travel time** tools (`components/map/tools/**`), and their **Save to canvas** | Map tools, [10e](10e-map-tools.md) | They're reached only from the map menu ([10d](10d-map-context-menu.md) → Measure). 10e shares 17c's handles and overlay and 17d's `IsochroneService` and `toIsochroneBands` (whichever ships first builds them), and uses `createCanvasWith` and the export writers from 17b. |
| Switching a canvas between Shareable and Private, and its share link | 13g, 13h | They live in the Canvas details sheet, which this feature opens. |
| Creating, renaming and deleting canvases offline (`canvas:create`, `canvas:updateMetadata`, `canvas:delete`) | Offline maps | 13a defers every entity's offline handlers to Offline maps. Saving a body is the exception and ships in 17b (see *Saving*). |
| Opening a `.geojson`, `.kml` or `.gpx` file in Parchment from another app | Not planned yet | See *Open questions*. |

## Data model

The body is the JSON document in `server/src/types/canvas.types.ts`, cleartext on a shareable (`server-key`) canvas and inside `bodyEncrypted` on a private (`user-e2ee`) one. Port the types exactly:

- **`CanvasBody`:** `layers`, `annotations?`, `groups?`, `order?` (the one stack, bottom first: layer, mark and group ids interleaved), `camera?`, `mapSettings?`.
- **`CanvasLayer`**, a union on `kind`:
  - `style`: an inline style-spec `configuration`.
  - `library`: a `layerId` borrowed from the Layers tab, with an optional local `name`.
  - `collection`: a `collectionId`. The places stay under the collection's own encryption.
  - `data`: inline `FeatureCollection`, or a `url`, plus `render`, `origin` and `style`.
  - `route`: a `routeId` with an optional `color`.
  - `people`: `friendHandles`.
- **`CanvasAnnotation`:** `tool`, the clicked `positions` (geometry is derived at render time), `radiusMeters` (circle), `routed` (route), `isochrone` (travel time), `label`, `labelPosition`, `labelVisible`, `visible`, `color`, and the style fields.
- **`CanvasGroup`:** `name`, `visible`, `collapsed`, `children` (bottom first; may hold groups).

Rules:

- **Unknown fields survive.** Parse leniently and keep any field the app doesn't know when it writes the body back (13: "route and canvas bodies grow fields over time"). Hold the body as a JSON tree with typed accessors, or carry an `extra` map on every object. A round-trip test proves a body with unknown keys at every level comes back byte-equivalent apart from what was edited.
- **Ids:** `newCanvasId(kind)` is `<cl|cg|an>-` plus 8 base-36 characters.
- **Edits replace, never mutate.** Each edit produces a new body (port `patchAnnotation`, `removeAnnotation`, `patchLayer`, `removeLayer`, `addLayer`, `addAnnotation`, `addGroup`, `patchGroup`, `fileInDestination`, `setMapSettings`, `setCamera`). Dirtiness and undo both depend on comparing identity (*Saving*, *Undo and redo*).
- **The stack** comes from `canvas-stack.ts`. Port `canvasStack`, `stackDrawOrder`, `moveInStack`, `addToStack`, `removeFromStack`, `parentGroupId`, `dissolveGroup`, `groupOptions` and `appendToStack`, with the web's tests. A body with no `order` reads as every layer and then every mark.

## Opening a canvas (17b)

### Routes

| Route | iOS | Android | Sheet |
|---|---|---|---|
| `/canvases/:id` (`canvasEditor`) | `CanvasEditorView` (today a placeholder) | `CANVAS_EDITOR` | Content sheet, detents 160 pt/dp, 0.4, full; **not dismissable** by swipe (already in `RouteMeta`) |
| `/c/:token` (`canvasPublic`) | `PublicCanvasView` | `CANVAS_PUBLIC` | Content sheet, default detents (17f) |

- **From the Library:** tapping a canvas row (13f) pushes the editor. So do creating a canvas (13f step 4) and a deep link.
- **Loading:** fetch `GET /library/canvases/:id`, plus collections (13b) and routes (13e) in parallel, so stack rows have names. Show a spinner until all three settle. One failing still lets go of the spinner: a canvas whose routes didn't load can still be edited and saved.
  - The cached row (13f) paints first when there is one.
  - Fetching the canvas fails: `canvases.loadFailed`, as a banner or snackbar.
  - No canvas with this id: `canvases.notFound` with a layers icon.
- **A temporary id:** a canvas created offline is opened under its temporary id. Once the create replays (Offline maps), the route is replaced with the server id (`syncStore.resolveId`).
- **The working copy:** opening clones the body (`cloneCanvasBody`, which adds the `annotations` bucket to older bodies). Only a change of canvas id reloads it, never an autosave. Opening resets undo.
- **Claiming the map:** while the editor is open, `editingCanvasId` is this canvas. The main map's renderer skips it, and the editor draws its own working copy, so reorders and toggles show at once.
- **POIs stand down:** while the editor is open, tapping a basemap POI or a saved place doesn't open it (`useMapPoiClickSuppression`). A tap belongs to the canvas.

### Camera (`useCanvasCamera`, `canvas-view.ts`)

- **Opening:** fly to `body.camera` if it has one. Otherwise fit `canvasContentBounds`: visible marks and inline data, not remote data, collections or routes. A single point is framed at zoom `max(15, current)`. Wait for the map to be idle before fitting, so a cold launch doesn't lose the fit.
- **Set starting view** (`canvases.view.set`) saves `savedCamera(current)`, rounded to 6 places for the centre, 2 for zoom and 1 for bearing and pitch (bearing and pitch only when non-zero). It confirms with `canvases.view.saved`.
- **Reset starting view** (`canvases.view.clear`), shown only when a view is set, removes `camera` and confirms with `canvases.view.cleared`.
- **Zoom to** a mark frames `annotationBounds`. Adding a layer fits that layer once it has rendered (`fitToLayer`).

### Map appearance (`useCanvasMapSettings`)

- `mapSettings` overrides 8 of the app's map settings while the canvas is open: `objects3d`, `terrain3d`, `hdRoads`, `indoorMaps`, `poiLabels`, `roadLabels`, `transitLabels` and `placeLabels`.
- **Applying:** write the values into the app's own map settings, so every existing observer reacts, and park the user's values. Restore them on leaving.
- **Parking** goes to device storage, so a crash while a canvas is open still gives the user their settings back on the next launch.
- **Menu:** **Map appearance** (`canvases.mapSettings.title`) opens a submenu.
  - **Custom for this canvas** (`canvases.mapSettings.override`) is a switch. Turning it on copies the current settings in; turning it off removes `mapSettings`.
  - Then one switch per setting, labelled `settings.mapSettings.configuration.<3dObjects|3dTerrain|hdRoads|indoorMaps|poiLabels|roadLabels|transitLabels|placeLabels>`. They are disabled, showing the app's current values, while the override is off.
  - The menu stays open while switches change (`keepOpen`).

## The panel (17b)

### Header

- **Leading:** the canvas's `ItemIcon` (`sm`, default `Map` / `iris`), with a save-status badge at its bottom trailing corner:

  | State | Glyph | Accessible label (also read as a live update) |
  |---|---|---|
  | Saving or waiting on the debounce | cloud with an up arrow, pulsing | `canvases.saving` |
  | Saved on this device, queued for the server | cloud with a slash, amber | `canvases.savedLocally` |
  | Saved | cloud with a check | `canvases.saved` |

- **Title:** `displayName` (the name, else `canvases.untitled`), with a lock after it for a private canvas. The description, when there is one, sits under it on one line.
- **Trailing:** the More menu (`general.more`) and the sheet's close. Closing goes to `/library/canvases`. There is no "unsaved changes" prompt: by then the work is saved or queued.

### More menu (`CanvasContextMenu.vue`)

In order, with a divider after the first group:

1. **Map appearance** ▸ (above). Shows as active while overriding.
2. **Set starting view**, then **Reset starting view** when a view is set.
3. **Canvas details** (`canvases.dialog.editTitle`): 13f's dialog in edit mode, with 13g's privacy switch and 13h's link section when those ship.
4. **Export** (`geoFile.export`) ▸ GeoJSON / Google Earth (KML) / GPS device (GPX) / Spreadsheet (CSV) (`geoFile.formats.*`). See *Export*.
5. **Archive** / **Unarchive** (`general.archive` / `general.unarchive`).
6. **Delete** (`general.delete`, destructive). It asks first with 13f's `canvases.delete.title` / `.description`, then leaves for `/library/canvases`.

### The stack (`CanvasStackList`, rows)

- **Section:** titled `canvases.stack.title` ("Layers"), with one **Add a layer** button (`canvases.add.trigger`, plus) trailing it. Its menu holds **New group** (`canvases.groups.add`, folder-plus) and the Add menu.
- **Order:** rows are in draw order, as `canvasStack` returns them with no reversal. The first row draws first, underneath the rest, and new layers and marks appear at the end of their list. This matches the Layers tab, which also lists in draw order. (See *Open questions* on whether that's the order people expect.)
- **Empty:** `canvases.stack.empty` with `canvases.stack.emptyHint`. From 17e it also has an outlined **Add a layer**. Before 17c, the hint's "draw on the map with the toolbar" refers to a toolbar that isn't there yet, so show only the title.

**Layer row** (`CanvasLayerRow.vue`):

- A 44 pt / 48 dp row: a grip handle, the kind's icon, the name, a second line, a visibility button, and the More menu (a context menu on iOS).
- **Name:** the layer's own `name`. For borrowed kinds without one, the source's name (the library layer, collection or route). A source that no longer exists shows `canvases.layers.missing`.
- **Second line:** `canvases.layers.kinds.<kind>`. A data layer shows `canvases.layers.renders.<render>` · `canvases.layers.featureCount` instead.
- **Visibility:** an eye that flips `visible`. Its accessible label is `canvases.layers.hide` or `.show`.
- **Tap:** selects the row, which makes it the destination (below).
- **Menu:**
  1. **Rename layer** (`canvases.layers.rename`): rename in place. Renaming a borrowed layer never renames its source.
  2. *Edit layer* (`canvases.layers.edit`): a style layer opens the Layer editor (deferred); a data layer opens Layer settings (17e).
  3. **Show as table** (`canvases.table.open`): data layers with inline features (17e).
  4. **Remove from canvas** (`canvases.layers.remove`, destructive). No confirmation, because Undo takes it back (17c). Before 17c, removing shows a banner or snackbar with **Undo** (`general.undo`) that puts the body back.

**Group row** (`CanvasGroupRow.vue`):

- A disclosure chevron, the name, the visibility button and the More menu. Tapping the chevron folds the group (`collapsed`, saved with the body).
- **Visibility:** hides everything inside, whatever each item says.
- **Destination:** while the group, or anything inside it, is the selected row, it's marked `canvases.groups.drawingHere` ("New marks land here"), and new marks, layers and groups are filed in it.
- **Menu:** **Rename group** (`canvases.groups.rename`); **Ungroup** (`canvases.groups.remove`), which moves its contents up a level (`dissolveGroup`).
- **New group:** named `canvases.groups.untitled` and filed on top of the destination, so a group can go inside another without dragging.
- **Empty:** `canvases.groups.empty` ("Drag layers and marks in here").

**Mark row** (`CanvasAnnotationRow.vue`, collapsed):

- A grip handle, a 16 pt/dp swatch in the mark's colour with the tool's glyph in white, the name, and a second line.
- **Name:** the label, or the tool's name (`canvases.toolbar.tools.<tool>`).
- **Second line:** for a route, `directions.modes.<mode>`, then · and the measurement. For others, just the measurement (`annotationMeasurement` formatted in the user's unit system: length for lines, area for shapes, radius for circles).
- **Zoom to** (`canvases.annotations.zoomTo`, crosshair), in the row's menu rather than inline.
- **Menu:** **Rename mark** (`canvases.annotations.rename`), **Delete annotation** (`canvases.annotations.remove`, destructive).
- **Tap:** selects the mark. From 17c this opens its page (*The mark page*). In 17b it frames the mark and shows the selected halo.

**Reordering:** drag by the handle among siblings, and into or out of a group at any depth (`moveInStack({ groupId, index })`). Use the same list mechanics as 13f's Layers tab. On iOS, the row menu also gets **Move to group** (`canvases.groups.destination` as its title, then `canvases.groups.canvas` and each group indented), since dropping into a disclosure group is unreliable in SwiftUI.

### Inspecting (`useCanvasPicking`, `useCanvasInspection`, `CanvasFeaturePopup.vue`)

With no tool armed, a tap on the map:

1. **Over one of this canvas's marks** (topmost wins): selects it (opening any folded group it's in). Tapping an already-selected text mark or note opens it for typing (17c).
2. **Over a feature of an inspectable layer** (`INSPECTABLE_KINDS`): opens a callout at the feature with its properties. Rows are `propertyLabel` and `formatPropertyValue`; hidden properties are skipped (`isHiddenProperty`). Booleans read `canvases.inspect.yes` / `.no`, and saved places are titled `canvases.inspect.place`. A feature with no properties says `canvases.inspect.noDetails`. Close is `canvases.inspect.close`.
3. **Anywhere else:** clears the selection and closes the callout.

- **Hit box:** 44 pt / 48 dp around the touch, queried against this renderer's layer ids (`queryRenderedFeatures`), as 10 and 13b do.

### Legend (`CanvasLegend.vue`)

- **Shown when** any visible data layer is coloured or sized by a property, or drawn as a heatmap.
- **Placement:** a small card over the map, at the top leading corner under the safe area, titled `canvases.legend.title`.
- **Content:** each layer's `dataLegend`: category swatches with `canvases.legend.other`, value steps, or a gradient from `canvases.legend.fewer` to `.more`.
- **Folding:** it folds to a single chip, remembered on the device (`parchment-canvas-legend-collapsed`, 13a). It starts folded on a phone.

### Saving

A canvas saves itself; there is no Save button.

- **Debounce:** 900 ms after the last change (`SAVE_DEBOUNCE_MS`). A change made while a save is in flight queues one more save after it. Leaving the editor flushes a pending save at once.
- **Dirty** means `body !== saved`, by identity. Undoing back to the saved body therefore reads as saved.
- **The request:** `PUT /library/canvases/:id`.
  - Shareable: `{ body, bodyEncrypted: null }`.
  - Private: `{ bodyEncrypted, body: null }`, sealed with the canvas body key (13: `parchment-collection-canvas-body:<id>`, envelope `canvas-body`).
  - The response is a summary without the body, so keep the body that was sent.
  - `saved` becomes the body that was **sent**, not the working copy, which may have moved on.
- **Sealing off the main thread:** a body can carry up to 4 MB of imported GeoJSON. Serialise and seal it on a background queue or dispatcher, never on the main thread, and skip the save when nothing changed.
- **Offline, or a network error that can be retried:**
  - Write the body to the cached canvas (envelope only on disk, 13a).
  - Queue `canvas:saveBody` with `enqueueLatest`, keyed `canvas:saveBody:<id>`, so one queued save per canvas carries the latest body. Its label is `offline.sync.labels.update` with the name.
  - The header shows Saved on this device.
  - 13a's engine replays it on reconnect (`replaySaveBody`).
  - This handler ships here, ahead of Offline maps, because an editor that saves itself must never drop work.
- **Other failures:** an error banner or snackbar (`canvases.saveFailed`, new), and the body stays dirty so the next edit retries.

### Export (`canvasCollection`, `geo-write.ts`)

- **Contents:** every mark as a feature (`annotationExportFeature`), then every inline data layer's features.
  - Each mark keeps its record under `properties.parchment` (route and isochrone geometry stripped from the record, since it's the feature's geometry).
  - simplestyle keys (`stroke`, `fill`, `marker-color`…) are added for other tools.
- **Formats:** port `toKml`, `toGpx` and `toCsv` (WKT geometry column, `wkt.ts`) with the web's tests. The filename is `geoFilename(displayName, format)`.
- **Hand-off:** write the file to the cache directory and open the system share sheet, so it can be saved to Files or Drive, AirDropped or sent. Exporting the working copy includes unsaved edits.

## The map (17b)

### Canvases on the main map (`canvases.store`, `canvas-layers.ts`)

- **Which canvases draw:** `activeCanvases`. These are the switched-on canvases (`activeCanvasIds`), still existing and unarchived, minus the one open in the editor, **in activation order**: the last one switched on draws on top.
  - `activeCanvasIds` is per device, kept in account-scoped storage and cleared on sign-out (13a: `canvases-active`).
  - Deleting a canvas removes it from the list; a temporary id is swapped for the server id on replay.
- **Library row switch:** **Show on the map** (`canvases.showOnMap`), a trailing switch on each Canvases-tab row (13f). It's off for an `undecryptable` canvas, since there's nothing to draw.
- **Layers sheet → Canvases tab** (`buildCanvasesProjection`), replacing 09's empty state when the user has an unarchived canvas:
  - **Master row:** `layers.selector.showCanvases`, with `layers.selector.canvasItemCount` (plural, summed over rows), and a switch. The switch is a selector-only group override (`virtual:canvases`), on by default. Off, it hides every canvas without changing which are switched on.
  - **Rows:** one per canvas, newest `updatedAt` first, in its own icon and colour. The name falls back to `canvases.untitled`. A row's switch reads and writes `activeCanvasIds`, the same state as the Library switch. Each row's count is layers plus marks.
  - Tab count: the number of canvases.
- **Tapping a canvas mark on the main map** does nothing in 17b. The main map's canvases aren't inspectable on the web either.

### The renderer (`useCanvasRendering`)

One renderer class per platform: iOS `CanvasLayers` (in `components/map/layers/`, the shape of `SavedPlacesLayers`) and Android `CanvasLayersEffect` (in `components/map/`, the shape of `SavedPlacesEffect`). Each instance has a **key**: `map` for the main map, `canvas-editor`, and `public-canvas`. Two instances run at once, so every id is scoped as `canvas-<key>-<canvasId>-<itemId><suffix>` (`scopedId`).

**Planning** (pure, ported to `lib/canvas/` on each platform with the web's `useCanvasRendering.test.ts` cases): for each canvas, walk `stackDrawOrder(canvasStack(body))` bottom first. A group's visibility applies to everything in it.

- **Runs of marks:**
  - Consecutive marks are gathered into one *run*: one GeoJSON source and the style layers that run needs (`runLayers`, `annotationRunPlan`).
  - A run is named after the mark at its bottom in the stack, *before* hidden or reshaped marks are dropped, so hiding one never renames the run (`annotations:<firstMarkId>`).
  - Marks with `visible === false`, and the one being reshaped (`suppressedAnnotationId`), are left out of the source.
- **Run layers** (port exactly, with every constant):
  - `-fill`: polygons, `fillColor` and `fillOpacity` read from the feature.
  - One `-stroke-<style>-<cap>` per combination used. Dash arrays: solid none, dashed `[2, 1.5]`, dotted `[0.2, 1.8]`, in multiples of the line width.
  - `-selected`: a 14 px circle at 0.25 opacity under a selected point mark.
  - `-pins-<shape>` through `markerLayers`: a disc plate plus a glyph, or a baked square or glyph marker image.
  - `-labels`: the anchor and offset matched to `labelPosition`, offsets ±1.1 em.
  - `-note-anchors`: a 3.5 px dot with a 1.5 px white ring.
  - `-texts`, `-text-plates` and `-notes`: symbol layers with `text-allow-overlap` and `icon-text-fit` plates.
  - **Label colours** follow the theme: day `#1f2937` on a `#ffffff` halo of 1.2; night `#f9fafb` on a `#0b1220` halo of 1.5.
- **Feature properties** come from `annotationFeature` / `annotationsCollection`, as on the web:
  - Geometry: a circle has 64 steps; a rectangle's ring comes from 3 positions, or 2 for older rectangles. A route uses `routed.geometry` when it has one, otherwise the straight waypoints. A travel-time area uses `isochrone.geometry`.
  - Colours are resolved from the palette names (`themeColorToHex`); a CSS colour passes through.
- **Layers:**
  - `collection`: the 13b saved-places circles and glyphs, from the collection's places (decrypted points for a private collection).
  - `route`: a white `-case` (8 px, 0.8 opacity) under a `-line` (4 px, `color` or `#2563eb`), both round. Nothing draws until the route body has decrypted.
  - `data`: one GeoJSON source (`data`, or `url` handed straight to the engine) with `presetSource` (clustering), and the `presetLayers` for its `render` and `style`. Port `data-style/*` (`classify`, `color-ramps`, `style-expressions`, `data-style-builders`, `data-filter`) with the web's tests.
  - `style`: its `configuration`. An inline `source` object becomes a scoped source; a source name points at the basemap's own source.
  - `library`: the borrowed layer's configuration from 09's merged layers. A missing layer, or a non-overlay type, draws nothing.
  - `people`: nothing until Friends.
- **Images** go onto the style before the layers that name them:
  - pin glyphs (`annotationIconSpecs`, the 13b `bm-lucide-<icon>` images)
  - baked square and glyph markers (`annotationMarkerSpecs`, the 13b / 09a marker renderer)
  - stretchable text plates (`annotationPlateSpecs`, `text-plates.ts`): iOS `UIImage.resizableImage(withCapInsets:)`, Android `addImage(name, bitmap, stretchX, stretchY, content)`
  - collection glyphs

**Reconciling** (the expensive part on the web, and the same on native):

- Keep three maps of what is mounted: layer id → serialised configuration, layer id → visible, and source id → signature (`sourceSignature`: shape and data separately).
- **Data changed, shape the same:** set the new data on the live source (`MLNShapeSource.shape` / `GeoJsonSource.setGeoJson`). Never rebuild the source for this.
- **Source shape changed:** remove its layers, then the source, and add both back.
- **Visibility changed:** set `visible` / `visibility` only.
- **Configuration changed:** replace that layer.
- **Order changed:** move layers to match the planned order.
- **Gone:** remove layers, then sources.
- **Basemap style reload:** redraw everything (iOS `didFinishLoading`, Android `loadedStyle`), as the other overlays do.
- **Theme change:** re-plan, since label colours and marker paint follow it.

**Where canvases sit in the style:**

- Above the whole basemap, labels included (the web adds them with no anchor).
- Below the app's own live overlays: saved places, recents, search results, the trip, and the selected pin. Insert below the lowest of those that's present (the same chain `SavedPlacesLayers` uses), so the app's interactive markers stay on top and tappable.
- On the main map, canvases sit in activation order. In the editor, the working copy is the only canvas drawn.
- See *Platform differences*.

**Adding arbitrary style JSON at runtime:**

- `style` and `library` layers, data presets and the run layers are all style-spec JSON, and a canvas changes while the map is up.
- The engine takes that JSON directly since `…-terrain.19` (native `FORK.md`, *Runtime style JSON*):
  - **Add:** sources with `addSource(identifier:json:)` (iOS `MLNStyle`) / `addSourceFromJson` (Android `Style`), layers with `addLayer(json:below:)` / `addLayerFromJson(json, below)`. A layer whose `source` is an object adds that source too, under the layer's id.
  - **Configuration changed:** `setLayerProperties(json:forLayerWithIdentifier:)` / `setLayerPropertiesFromJson` merges `paint` and `layout` and replaces `filter`, `minzoom`, `maxzoom` and `metadata` in place. A changed `type`, `source` or `source-layer` still needs a remove and add.
  - **Errors** come back as values (a thrown `NSError` in Swift, `Style.JsonResult` / a nullable error string on Android), and nothing is changed on a failure. Assert on them in debug builds.
- Use these for every canvas layer, passing the planners' JSON unchanged, so the engine gets the same JSON the web hands MapLibre GL. The returned layers and sources are the typed objects, so setting new data on the live source works as above.
- Runtime layers are gone after a style reload: re-add them from the style-loaded callback, below the anchor in *Where canvases sit in the style*. No splicing into the style JSON and no style reload when a canvas changes.

## Touch editing (17c, 17d)

The web's interaction model, adapted to fingers. Behaviour (what a tool makes, when it commits, what history records) is the web's. Only the gestures change, and each change is listed under *Platform differences*.

### Modes

| Mode | Entered by | One finger | Two fingers |
|---|---|---|---|
| **Select** (no tool) | the Select tool, tapping the armed tool again, Done on an auto-committing tool, Esc, or system back | tap: select, inspect or clear (above). Drag: pans the map, unless it starts on a handle or lifts a mark (below) | pinch, rotate and tilt the map |
| **A drawing tool** | tapping it on the tool bar, or its keyboard shortcut | tap: places a point. Drag: pans, except with Doodle (draws) or when it starts on a placed point (moves it) | pinch, rotate and tilt the map |
| **Erase** | the Erase tool | tap a mark: removes it. Drag: pans | as above |

- **The map's double-tap zoom is off while a tool is armed**, so two quick taps place two points (the web turns off double-click zoom for the same reason). One-finger double-tap-and-drag zoom is off too. Pinch still zooms.
- **Tools stay armed** after a commit, as on the web: drop as many pins as you like.
- **Leaving a mode:** back (Android predictive back, the iOS sheet's back) and Esc work through what's open in this order: disarm the tool, close the callout, close the attribute table, deselect the mark, and only then leave the editor. This is the web's Esc order (`escapeCapture`).

### Drawing

Each tool's minimum (`TOOL_MINIMUM`) and whether it finishes itself (`TOOL_AUTOCOMPLETES`) come from the web.

| Tool | Gesture | Finishes |
|---|---|---|
| **Pin** | tap | on the tap |
| **Line** | tap each point | **Done** (≥ 2 points) |
| **Route** (17d) | tap each waypoint; the path snaps to the network after each one | **Done** (≥ 2) |
| **Polygon** | tap each corner; tap the first point to close | **Done** or closing tap (≥ 3) |
| **Rectangle** | tap a baseline (2 taps), then a third tap for its depth, at any angle | on the third tap |
| **Circle** | tap the centre, then tap the edge | on the second tap |
| **Travel time** (17d) | tap the origin | when the engine answers |
| **Doodle** | drag one finger; lift to finish | on lift (≥ 2 points after `smoothStroke`) |
| **Text** | tap where the words go, then type | when typing ends |
| **Note** | tap where it's pinned, then type | when typing ends |

- **Placing:** the point is where the finger lifts, unprojected from the map (`mapView.convert(_:toCoordinateFrom:)` / `projection.fromScreenLocation`).
- **Placed points are handles.** While a shape is being drawn, its points draw as vertex handles. A drag that starts on one moves it before the shape is committed. The web can't do this; it makes up for there being no hover preview on touch.
- **Closing a polygon:** a tap within **22 pt/dp** of the first point (the web uses 12 px for a cursor) closes and commits it. Once there are 3 points, the first handle is ringed to show it can close, and a selection haptic plays when a drag of the last point comes within range.
- **Preview:**
  - The draft (`draft`, `annotationFeature` with the tool's style) draws through the placed points.
  - A polygon with 2 or more points also shows its closing edge as the dashed guide.
  - A rectangle after its baseline, and a circle after its centre, show nothing more until the next tap. There's no cursor to follow, and the web's preview of the next point depends on hover.
- **Constraints:** the web's Shift constraints (round angles, squares, round radii, `constrainPosition`) apply only with a hardware keyboard's Shift held, as on the web.
- **Undo while drawing** takes off the last point (*Undo and redo*).
- **Doodle:**
  - One finger draws; two fingers pan and zoom the map as usual. The map's one-finger pan is turned off while Doodle is armed.
  - The stroke is sampled on every touch move, coalesced to one point per frame, and tidied with `smoothStroke` on lift.
  - A stroke cancelled by the system (a call, a second finger landing) is dropped.
  - **iPad with Apple Pencil:** when the Pencil is in use and `UIPencilInteraction.prefersPencilOnlyDrawing` is on, only the Pencil draws. Fingers keep panning and zooming, as in Freeform and Notes.
- **Text and notes:**
  - The tap commits the mark and opens a text field on the map at that point, with the keyboard up.
  - Text: Return finishes, and Shift-Return on a hardware keyboard adds a line. A note: Return adds a line, and **Done** on the keyboard toolbar (or tapping elsewhere) finishes.
  - Finishing with no words removes the mark (`commitText`).
  - Placeholders: `canvases.annotations.textPlaceholder` and `canvases.annotations.notePlaceholder`.
  - The map scrolls so the field sits above the keyboard.
- **Erase:**
  - A tap removes the topmost mark of this canvas within a **44 pt/dp box** (the web uses 12 px), checked against this renderer's run layers.
  - A tap on nothing does nothing.
  - Erasing is undoable like any other edit.
- **After a commit:**
  - The new mark becomes the selected row. Its row is the *fresh* one, which the stack scrolls to and highlights for a moment (`freshId`).
  - The tool stays armed.
  - Text and notes go straight into typing.
  - The mark page opens only when nothing is armed. While drawing, the sheet stays where it is so the map stays clear.

### Reshaping a selected mark (`useAnnotationEditing`)

With no tool armed and a mark selected:

- **Handles** sit on the clicked positions (`annotationNodes`). A circle has a centre handle and a radius handle due east.
  - **Vertex handles** are drawn 9 pt/dp across (white with a ring in the mark's colour), and grow to 14 while held. Their hit area is 44 pt/dp.
  - **Midpoint handles** sit on each edge of lines, routes and polygons (`annotationMidpoints`). They're drawn 6 across, hollow, and their hit area is 32, so they don't steal a vertex's grab. Overlapping handles go to the nearest; vertices are tried before midpoints (`hitTest`).
- **Drag a vertex:** a touch that lands on a handle takes the gesture before the map can pan, and the handle follows the finger (`moveNode`). Dragging the radius handle sets `radiusMeters`.
- **Drag a midpoint:** inserts a vertex there (`insertNode`), then drags it.
- **Tap a vertex:** shows a one-item menu at the handle, **Delete point** (`canvases.annotations.removePoint`, new). It's offered only when the shape can spare one (`removeNode`: more points than the tool's minimum) and never for a radius handle. This replaces the web's double-click.
- **Move the whole mark:** long-press on the selected mark. The stroke counts within 16 pt/dp (the web uses 4 px); a fill counts anywhere inside. The mark lifts with a haptic and follows the finger (`translateAnnotation`, which also shifts a route's path and a travel-time area). Lifting drops it.
- **Long-press without moving** opens the mark's menu instead. On iOS this is the edit menu above the mark, as in Freeform. On Android it's a dropdown menu at the touch point. The items:
  1. **Edit text** (`canvases.annotations.editText`): text and notes only.
  2. **Rename mark** (`canvases.annotations.rename`): opens the mark page with the name field focused.
  3. **Zoom to** (`canvases.annotations.zoomTo`).
  4. **Delete annotation** (`canvases.annotations.remove`, destructive).

  Long-pressing a mark that isn't selected selects it first, then shows the menu.
- **While a drag is in progress:**
  - The mark is held out of the style (`suppressedAnnotationId`) and drawn on the overlay, so the style changes only twice: when the drag starts and when it lands.
  - A travel-time area being moved carries its old shape along (`translateAnnotation` of the isochrone) until the engine answers for the new origin (17d).
- **On release:**
  - One patch is applied and recorded as one undo step.
  - A route re-snaps through its new waypoints (17d, `resnap`). Until the new path arrives, the old one stays. A new request supersedes the last (`useLatestRequest`).
  - A travel-time area re-fetches for its new origin with its mode and minutes (17d, `refetchIsochrone`). Until it arrives, the old shape stays.
- **Words have no joints:** text and notes show no handles. They are only lifted and moved whole.
- **A cancelled touch** (system gesture, call) puts the mark back unmoved and releases the map's gestures. Port the web's `endDrag` guarantees: the mark must never stay held out of the style.

### The overlay (`useDrawOverlay`)

- **Paints:** everything not yet committed, on a transparent view over the map. That's the draft shape, the dashed guide (`#6b7280`, 2 pt, dash 6/5), placed-point and selection handles, and a mark being dragged.
  - iOS: a SwiftUI `Canvas` (or a `CAShapeLayer`) above the `MLNMapView`, below the map controls.
  - Android: a Compose `Canvas` over the `AndroidView`.
- **Never in the style:** the overlay is never pushed into the map's style. On the web that round trip on every frame made drawing lag, and MapLibre Native's `setShape` goes through the same worker.
- **Projection:** project positions to the screen with the map's own projection on every camera change (iOS `regionIsChanging` / `cameraIsChanging`, Android `addOnCameraMoveListener`) and on every gesture frame.
- **Long edges:** split edges longer than the web's segment length with `mercatorLerp`, so edges that are straight in Mercator stay true under pitch.
- **Styling** matches the committed style (fill opacity 0.18, stroke 3, or the tool's style), so nothing jumps on commit.
- **While an engine answer is pending** (`pending`), the draft is drawn at reduced opacity, with a small spinner by the tool options.

### Gesture arbitration

- **iOS:**
  - **Taps:** one `UITapGestureRecognizer` on the map view, which already exists (`addTapRecognizer`), routes taps to the active mode first and falls back to the current POI and saved-place handling when no editor is open. It waits for the map's double tap to fail only when no tool is armed.
  - **Handles, lifting and doodles:** a `UIPanGestureRecognizer` for handle drags and lifted marks. Its `gestureRecognizerShouldBegin` returns true only when the touch began on a handle or a lifted mark. The map's pan recognizer is made to `require(toFail:)` it, and for Doodle the pan's `minimumNumberOfTouches` is raised to 2.
  - **Long press:** a `UILongPressGestureRecognizer` (0.4 s) for lift and menu.
  - **Edit menus:** `UIEditMenuInteraction`, both for the long-press menu and for Delete point.
- **Android:**
  - `MapView.setOnTouchListener` sees each `ACTION_DOWN` first. A down on a handle (or a lifted mark) consumes the stream and turns off `uiSettings.isScrollGesturesEnabled` until `ACTION_UP` or `ACTION_CANCEL`. That's 14's `StopDrag` pattern, generalised into one `CanvasGestures` class.
  - Taps go through `addOnMapClickListener` with the editor's handler first (`MapCanvasState.onMapTap`, already used by Directions). Long presses go through `addOnMapLongClickListener`.
  - Doodle sets `isScrollGesturesEnabled = false` and draws from the touch listener, so two-finger zoom and rotate still reach the map.
  - Double-tap zoom off: `uiSettings.isDoubleTapGesturesEnabled = false` while armed.
  - The long-press menu is a `DropdownMenu` anchored at the touch through a zero-size `Box` offset to the point.

### Haptics

| Moment | iOS | Android |
|---|---|---|
| A point placed, a mark committed | `.sensoryFeedback(.selection)` | `HapticFeedbackConstants.CLOCK_TICK` |
| Polygon close in range, handle grabbed | `.selection` | `SEGMENT_TICK` |
| Mark lifted | `.impact(weight: .medium)` | `LONG_PRESS` |
| Mark erased, point deleted | `.impact(weight: .light)` | `CONFIRM` |
| A shape finished with Done | `.success` | `CONFIRM` |

### Undo and redo (`useCanvasHistory`)

- **What's recorded:** one history over the whole editor: the body and the half-drawn state (`tool`, `positions`, `routed`, `isochrone`). Undoing can take back the last point of the shape in progress, re-arm the tool that made it, or bring back a deleted mark.
- **Coalescing:** a step closes 250 ms after the last change (`IDLE_MS`), so a slider drag or a handle drag is one step and two deliberate taps are two. Nothing is recorded while a doodle stroke is in progress (`busy`). Up to 100 steps (`LIMIT`).
- **Comparing:** a snapshot is the values themselves. Two snapshots are unchanged when every part is the same object (`Object.is`). Swift and Kotlin need reference-identity or version-counter equality here, not deep equality: deep-comparing a 4 MB body on every change is the cost the web designed out.
- **Scope:** opening a canvas resets history. History doesn't survive leaving the editor.
- **Controls:**
  - The tool bar's **Undo** (`canvases.toolbar.undoEdit`) and **Redo** (`canvases.toolbar.redoEdit`). While a shape is in progress, the second slot is **Done** (`general.done`) instead of Redo, and the pair never changes width.
  - **iOS:** bridge to the scene's `UndoManager` (register an undo action per recorded step) so ⌘Z, ⇧⌘Z, the three-finger undo and redo swipes, and shake to undo all work. The system's own undo and redo HUD is the confirmation.
  - **Android:** Ctrl+Z and Ctrl+Shift+Z through `onPreviewKeyEvent` on a hardware keyboard.
  - A focused text field keeps its own undo while it holds typed text.

### Keyboard (iPad, Chromebook, hardware keyboards)

The web's single-key shortcuts:

| Key | Action |
|---|---|
| P | Pin |
| L | Line |
| R | Route |
| O | Polygon |
| E | Rectangle |
| I | Circle |
| T | Travel time |
| D | Doodle |
| X | Erase |
| A | Text |
| N | Note |
| Return | Done |
| Esc | as back |
| Delete / Backspace | delete the selected mark (not while a tool is armed or typing) |

On iOS, declare them with `.keyboardShortcut(_, modifiers: [])` on the tool bar buttons, so they appear in the iPad shortcut overlay. On Android, use `onPreviewKeyEvent` on the editor.

## Tools and their options (17c, 17d)

### The tool bar (`CanvasToolbar.vue`)

On the web, 14 buttons sit in one strip: Select · Pin Line Route Polygon Rectangle Circle Travel time Doodle · Text Note · Erase · destination · Undo Redo/Done. That doesn't fit a phone at a 44 pt/dp touch size, so the apps **group related tools behind one button that remembers the last one used**, as Freeform's and Keynote's shape buttons do:

| Slot | Tools | Glyph (web Lucide → SF Symbol / Material Symbol) |
|---|---|---|
| Select | Select | `MousePointer2` → `cursorarrow` / `arrow_selector_tool` |
| Pin | Pin | `MapPin` → `mappin` / `location_on` |
| Line ▾ | Line, Route | `Minus` → `line.diagonal` / `pen_size_2`; `Waypoints` → `point.topleft.down.to.point.bottomright.curvepath` / `route` |
| Shape ▾ | Polygon, Rectangle, Circle, Travel time | `Pentagon` → `pentagon` / `pentagon`; `Square` → `square` / `crop_square`; `Circle` → `circle` / `circle`; `Timer` → `timer` / `timer` |
| Doodle | Doodle | `Pencil` → `scribble` / `gesture` |
| Text ▾ | Text, Note | `Type` → `textformat` / `title`; `StickyNote` → `note.text` / `sticky_note_2` |
| Erase | Erase | `Eraser` → `eraser` / `ink_eraser` |
| Style | the armed tool's | a swatch in its colour (`general.style`) |
| Done | | `Check` → `checkmark` / `check` (primary colour), beside the bar while a shape is in progress |

Undo (`arrow.uturn.backward` / `undo`) and Redo (`arrow.uturn.forward` / `redo`) sit in the editor sheet's header, not the bar.

- **A grouped slot:**
  - It shows the tool last used from it; tapping it arms that tool.
  - Tapping it again while it's armed, or long-pressing it, opens a menu of its tools, each with its name (`canvases.toolbar.tools.<tool>`) and glyph.
  - Its accessible name is the current tool's name, with the hint `canvases.toolbar.advanced` ("More tools").
- **Selected tool:** highlighted with the platform's selected style.
- **Route and Travel time:** disabled when no routing integration is active (`canRoute`), with a footnote in the menu (`canvases.toolbar.hints.routingUnavailable`; see *Open questions*). Hidden before 17d.
- **Hints:**
  - When a tool is armed and nothing is placed yet, a one-line hint sits above the bar (`canvases.toolbar.tapHints.<tool>`, new; touch wording of the web's tooltips).
  - It disappears at the first point, and is announced to VoiceOver and TalkBack.
  - Select, Pin and Erase have no hint.
- **Where new marks go** (`canvases.groups.destination`):
  - Shown only when the canvas has groups and no shape is in progress.
  - It sits in the tool options row: a folder (or `canvases.groups.canvas`'s layers glyph) with the destination's name.
  - Its menu lists `canvases.groups.canvas` and every group, indented by depth (`groupOptions`). Choosing one selects that group in the stack.
- **Placement:**
  - Floating over the map, centred horizontally, just above the content sheet. It follows the sheet's top edge, as the map controls already do (`setBottomPadding` / the controls' lift).
  - Hidden when the sheet is at the full detent, since there's no map to draw on.
  - On iPad and wide Android layouts, where the sheet is a sidebar, it's centred at the bottom of the map area.
  - Never over the map controls: on a phone they move to the top trailing corner while the bar shows.
- **Narrow phones:** on phones narrower than 375 pt / 360 dp, the bar scrolls horizontally rather than clipping.

### Tool options (`CanvasToolOptions.vue`, `canvas-draw-style.ts`)

- **Layout:** one swatch at the end of the tool bar, shown while a drawing tool with options is armed (`TOOL_STYLE_OPTIONS[tool]` not empty). It opens everything below in one popover (iOS) or sheet (Android).
- **Applies to the next mark:** each tool keeps its own settings (`useCanvasDrawStyle`). Selecting a mark copies its style onto its tool (`adoptStyle`). Changing an option never restyles a mark already drawn. Only fields actually set are written (`drawStylePatch`).
- **Inline**, in this order:
  - **Colour:** a swatch that opens 13b's palette colour picker, with a custom colour allowed. The default is `compass`; a note's is `citrine`.
  - **Route mode** (Route): walking, cycling or driving, with the footprints, bike and car glyphs.
  - **Travel time** (Travel time): the mode (walk, bike, car, transit; `isochrone.modeWalk` / `.modeBike` / `.modeCar` / `.modeTransit`) and the minutes. Minutes go from 5 to `maxMinutesForMode(mode)` in steps of 5, shown as `isochrone.minutes`; the default is walk, 15.
  - **Style:** a sliders button (`canvases.dataSettings.more`, "More options") that opens the full style list below.
  - **Where new marks go**, when there are groups.
- **Full style list:** the same rows as *The mark page*'s Style section, for the tool:

  | Option | Control | Range |
  |---|---|---|
  | `strokeWidth` (`canvases.annotations.strokeWidth`) | slider | 1–24, step 1 |
  | `strokeStyle` (`.strokeStyle`) | three segments drawn as the dash itself, labelled `.strokeStyles.*` | solid, dashed, dotted |
  | `strokeOpacity` (`.strokeOpacity`) | slider with `percentLabel` | 0–100 %, step 5 |
  | `strokeCap` (`.strokeCap`), open shapes only | segments `.strokeCaps.*` | round, flat, square |
  | `fillColor` (`.fillColor`), areas only | palette picker | |
  | `fillOpacity` (`.fillOpacity`), areas only | slider | 0–100 %, step 5 |
  | `icon` (`.icon`), pins only | 13b's icon picker (Lucide) | default `MapPin` |
  | `markerShape` (`.markerShape`), pins only | segments `.markerShapes.*` | Circle, Square, Icon only |
  | `markerSize` (`.markerSize`), pins only | slider | 4–20, step 0.5 |
  | `labelSize` (`.textSize` for text and notes) | slider | 8–32, step 1 |
  | `textBackground` (`.textBackground`), text only | segments `.textBackgrounds.*` | None, Outline, Card |

## The mark page (17c)

Selecting a mark (on the map or in the stack) pushes its page inside the editor sheet. Native lists don't expand inline; this replaces the web's expanded row (`CanvasAnnotationRow.vue`). Going back from it deselects the mark. Selecting another mark on the map replaces the page rather than stacking another.

- **Title:** the mark's name or tool name. Trailing it are **Zoom to** and a More menu with **Delete annotation**.
- **Sections:**
  1. **Name:**
     - Shapes and pins: **Name** (`canvases.annotations.name`), a text field with the placeholder `canvases.annotations.labelPlaceholder`. It commits on Return or when focus leaves.
     - Text and notes: **Text** (`canvases.annotations.text`), a multi-line field. Emptying it and leaving removes the mark.
  2. **Measurements** (`annotationMetrics`, read-only), in the user's units:
     - lines and routes: `canvases.annotations.metrics.length`
     - shapes: `.perimeter` and `.area`
     - circles: `.radius`, `.circumference` and `.area`
     - routes also show their mode (`directions.modes.<mode>`)
  3. **Colour** (`canvases.annotations.color`), and **Icon** (`canvases.annotations.icon`) for pins.
  4. **Style:** the rows for the tool, as in the table above. Changes apply at once and coalesce into one undo step per gesture.
  5. **Label** (shapes and pins with a name):
     - **Show label on the map** (`canvases.annotations.showLabel`), a switch for `labelVisible`.
     - When it's on, **Label position** (`canvases.annotations.labelPosition`): Above, Below, Left, Right, On the mark (`.positions.*`). The default is Below.
- **Sheet height:**
  - Selecting a mark from the map while the sheet is at full height lowers it to the middle detent, so the mark and its handles stay in view.
  - Selecting from the stack leaves the height alone.
  - The map frames the mark only on **Zoom to**.

## Engine-backed tools (17d)

### Route (`snapWaypointsToPath`)

- **Snapping:** after each waypoint, and after a mode change, snap through all the waypoints with `POST /directions/` (14's client).
  - The request has `selectedMode` = `walking` / `biking` / `driving`, and up to 4 attempts.
  - It returns `{ geometry, stats: { distance, duration } }`, kept as `routed` with the mode.
- **Fallback:** the straight line through the waypoints shows until a path lands. A failed snap leaves the last good path, and a superseded one is dropped.
- **Undo** below 2 points clears `routed`.
- **Mode:** a committed route keeps its mode; its waypoints re-snap in that mode after a reshape.

### Travel time (`fetchIsochroneBands`)

- **Request:** tapping the origin calls `GET /isochrone?lat&lng&mode&durations=<minutes·60>&arriveBy=false`, with one contour, a 65 s timeout, and no global error toast.
- **Server:** `optionalAuth`, a rate limit of 60, at most 8 durations, and per-mode ceilings of 10 800 s for street modes and 7 200 s for transit. Response:

  ```
  {
    mode, origin, arriveBy,
    isochrones: FeatureCollection<
      { durationSeconds, … },
      Polygon | MultiPolygon | null
    >,
    meta
  }
  ```

  The client turns it into bands (`toIsochroneBands`).
- **Commit:** the outermost band's geometry becomes `isochrone: { geometry, mode, minutes }` and the mark commits. Until then the origin draws as a pending point.
- **Changing the mode or minutes** while the origin is placed asks again; only the newest request counts.
- **Failure or nothing reachable:** the origin is dropped, with `isochrone.errorGeneric` or `isochrone.unreachable` as a banner or snackbar.
- **The mark** is filled at the tool's fill opacity (0.18 by default).
- **Moving the origin** of a committed area re-fetches with its mode and minutes. Until the answer arrives, the old shape follows the origin.
- **Native client:** this ships the native isochrone client (`IsochroneService`), which the map's Travel time tool will reuse.

## Adding layers and data (17e)

### The Add menu (`addMenuItems`)

Opened from **Add a layer** in the stack's header or empty state. A `Menu` on iOS, a `DropdownMenu` on Android, in two labelled sections:

- **From your library** (`canvases.add.groups.yours`):
  - **Saved places** (`canvases.add.options.collection.title`, bookmark)
  - **Routes** (`.route.title`, route)
  - **Layers** (`.library.title`, layers)
  - *People* (`.people.title`): hidden until Friends
- **Bring in data** (`canvases.add.groups.data`):
  - **Data sources** (`.sources.title`, database)
  - *Design a layer* (`.style.title`): hidden until the Layer editor

New layers are filed in the destination group and fitted once drawn.

### Pickers (`AddCanvasLayerDialog.vue`)

- **Layout:** a sheet with a searchable list (`general.search`), titled and described by `canvases.add.options.<step>.title` / `.description`. Rows use the source's own `ItemIcon` and name; tapping one adds it and closes the sheet.
- **Saved places:** the user's collections (13b). Adds `{ kind: 'collection', collectionId, visible: true }`. Empty: `canvases.add.noCollections`.
- **Routes:** saved routes (13e). Adds `{ kind: 'route', routeId, visible: true }`. Empty: `canvases.add.noRoutes`.
- **Layers:** the user's layers and added templates (09, 13f). Adds `{ kind: 'library', layerId, visible: true }`. Empty: `canvases.add.noLayers`.

### Data sources (`CanvasDataSourcesDialog.vue`, `data-source-catalogue.ts`)

- **Layout:** a sheet titled `canvases.sources.title` with `canvases.sources.description`, in two sections (`canvases.sources.sections.library` / `.new`).
- **Library:**
  - The curated `GLOBAL_LIBRARY` (Time zones, OSM raster, OpenTopoMap, Terrain DEM, OpenRailwayMap, OpenSeaMap), searchable (`canvases.sources.search`; nothing found: `canvases.sources.noResults`).
  - Each row shows its icon, name, description and provider. Tapping one adds it through `librarySourceLayer`: a `style` layer or a remote `data` layer with its default render.
  - The names and descriptions are hard-coded English on the web, so they need keys first (*Dependencies*).
- **Your data:**
  - **From a file or link** (`canvases.sources.uploadDirectly`):
    - **Open a file** (`canvases.add.options.import.title`, with `.description`) opens the system file picker for GeoJSON, KML, GPX and CSV.
      - iOS: `.fileImporter` with UTTypes for `public.geojson` (declared), `com.google.earth.kml`, `com.topografix.gpx`, `public.comma-separated-values-text` and `public.json`.
      - Android: `ActivityResultContracts.OpenDocument` with `application/geo+json`, `application/vnd.google-earth.kml+xml`, `application/gpx+xml`, `text/csv` and `application/json`, falling back to matching on the file extension.
    - **A link:** a URL field (placeholder `canvases.sources.urlPlaceholder`) with an add button. It fetches the URL directly; the format comes from the URL's extension (`importGeoUrl`).
    - The footnote `canvases.sources.formats` sits under both.
  - **Connect to a source** (`canvases.sources.connectToSource`): Postgres, BigQuery and Snowflake rows, each with a lock. Tapping one says `canvases.sources.connectorSoon`.
- **Busy:** a spinner on the row while reading. A second tap does nothing.

### Importing (`geo-read.ts`, `splitAnnotations`, `importedDataLayer`)

- **Parsing:** port `parseGeoData` (GeoJSON, KML, GPX, CSV with latitude and longitude columns or WKT, `parseDelimited`) and `MAX_IMPORT_BYTES` (4 MB) with the web's tests. Read the file on a background thread.
- **Errors:** each `GeoImportError` key maps to `canvases.import.errors.<key>`: `unsupportedFormat`, `notGeoJson`, `badKml`, `badGpx`, `csvEmpty`, `csvNoCoordinates`, `csvNoRows`, `noFeatures` and `tooLarge`. Anything else is `canvases.import.errors.failed`, or `.fetchFailed` for a link.
- **Marks exported from Parchment come back as marks:** features carrying a `parchment` record become annotations (`annotationFromFeature`) in the destination. The rest becomes one data layer named after the file without its extension, with `origin.format`, and its render inferred (`inferRender`).

### Layer settings (`CanvasDataLayerSettings.vue` and `data-layer/*`)

- **Layout:** a page pushed in the editor sheet, titled `canvases.dataSettings.title`. Changes apply live and coalesce into one undo step per gesture.
- **Rows:**
  - **Draw as** (`.render`): Points, Lines, Shapes, Heatmap (`canvases.layers.renders.*`), limited to what the geometry allows (`countGeometries`).
  - **Colour:**
    - **One colour** (`.colorModes.simple`) uses the palette picker.
    - **By category** (`.colorModes.category`): **Color by** (`.colorBy`) a property, a palette, and the category list with **Other** (`.other`) and **No value** (`.noValue`).
    - **By value** (`.colorModes.value`): **Colors** (`.ramp`, `.ramps.*`), **Steps** (`.classes`) and **Split** (`.method`: `.methods.quantile` / `.equal` / `.jenks`).
    - For a heatmap, the ramp only.
  - **Size** (`.size.<render>`) slider; for points, **Size by** (`.sizeBy`) a numeric property or **Same size** (`.sameSize`), with **Smallest to largest** (`.sizeRange`).
  - **Opacity** (`.opacity`).
  - **Label with** (`.label`): a property, or none.
  - **More options** (`.more`) discloses:
    - **Show** (`.filter`): **Everything** (`.filterAll`), **Between** (`.filterRange`) with **Min** and **Max**, or a category list with **Show all** (`.showAll`)
    - **Group nearby points** (`.cluster`), points only
    - **Visible at zoom** (`.zoom`), a range slider
- **Remote data:** for a layer with a `url`, the properties are read from the fetched data first, shown with `canvases.dataSettings.loading`.
- **Port with tests:** `property-profile`, `classify` (quantile, equal, jenks), `color-ramps`, `legend` and `style-expressions`.

### Attribute table (`CanvasAttributeTable.vue`, `attribute-table.ts`)

- **Opens** from **Show as table** on a data layer with inline features.
- **Header:** the layer name, `canvases.table.count` (or `canvases.table.matching` while searching), and a search field (`canvases.table.search`). Nothing matches: `canvases.table.empty`.
- **Phones:** a list of features. Each row is titled by the label property or the first text property; tapping it expands to the feature's properties.
- **iPad and wide Android:** a real table with columns from `attributeColumns`. On iOS, `Table`; on Android, a `LazyColumn` with a shared horizontal scroll.
- **Picking a feature** frames it (`featureAnchor`) and opens its callout.

## Public canvas links (17f)

- **Routing:** `/c/:token` opens without a session, like `/shared/:token` and `/r/:token` in 13h. It follows 13h's rules for being signed out, which server to call, and not ending the session on a 401.
- **Request:** `GET /public/canvases/:token` → `{ canvas: { id, userId, scheme, name, description, icon, iconColor, body, publicRole, createdAt, updatedAt } }`. Only shareable canvases resolve; 404 otherwise.
- **Header:**
  - The canvas's `ItemIcon`.
  - The name, falling back to `canvases.untitled` (the web falls back to the field placeholder; see 13f *Open questions*).
  - The description, or `canvases.public.subtitle`.
  - A recentre button (`canvases.public.recenter`) that re-runs the opening camera.
- **Loading:** a spinner.
- **Gone:** a link icon, `canvases.public.gone.title` and `.description`.
- **Body:**
  - **Marks** (`canvases.public.marks`): named, visible marks, each with its colour swatch, name and tool name. Tapping one frames it and, except for text and notes, opens its callout (`inspectMark`).
  - **Layers** (`canvases.public.layers`): read-only layer rows.
- **Map:** drawn by the renderer under the key `public-canvas`, with the opening camera. Taps inspect features and marks. **Basemap POIs still open** here, because the public view listens rather than overrides.
- **Legend:** as in 17b.
- **Collection and route layers** in a public canvas can't resolve for someone who isn't the owner, so they draw nothing (see *Open questions*).
- **Universal links:**
  - iOS: add `/c/*` to the `applinks` components in `/.well-known/apple-app-site-association` (13h's dependency).
  - Android: add the `/c/` path prefix to the verified `intent-filter`.
  - Cold start signed out opens the canvas.

## Native design

Clone the behaviour, not the look (parity.md step 4). Apple Maps and Google Maps don't draw, so the drawing idiom comes from each platform's own canvas apps: **Freeform and Notes** on iOS, **Google Keep's drawing and Material 3's floating toolbar** on Android.

### iOS

- **Editor sheet:**
  - The content sheet's `NavigationStack`, pushed from the Library with the system push.
  - The mark page, Layer settings and pickers push within it.
  - The header puts the icon and title in the toolbar's principal slot. Trailing are Undo and Redo, then More (`ellipsis`), in one glass group, and Close (`Button(role: .close)`). Undo lives here, as in Notes and Freeform, so it works at every detent.
- **Stack:**
  - A plain `List` with 44 pt rows under a stock section header, "Layers", whose one `plus` `Menu` holds **New group** and the Add menu.
  - Groups are `DisclosureGroup`s, so the system chevron is the only disclosure and only groups have one.
  - Rows carry at most one inline control: visibility, a trailing borderless `eye` / `eye.slash`, on layers and groups. Marks have none; tapping one opens its page.
  - Every other action (rename, edit, show as table, **Zoom to**, **Move to group**, remove) is in the row's `.contextMenu`, with trailing swipe-to-remove (destructive). There is no inline `ellipsis`.
  - Separators align with the row's title (`listRowSeparatorLeading`), at every depth.
  - Reordering uses `.onMove`.
  - HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls).
- **Tool bar:**
  - One floating Liquid Glass capsule holding the tools. While a tool with options is armed, a divider and the style swatch (below) close it.
  - While a shape is in progress, **Done** is a separate `.glassProminent` circle beside the capsule. It isn't in a shared `GlassEffectContainer` with the bar, since it comes and goes.
  - The armed tool is filled with the tint.
  - The tap hint is hidden while touch placement shows **Add point**, which is instruction enough.
  - On a phone, the map's street view, layers and locate buttons move to the top trailing corner under the compass while the bar shows, as Maps keeps its controls at the top. The attribution sits just above the bar's leading end.
  - Grouped slots are `Menu`s with `primaryAction` (tap arms; long-press, or tapping again, opens the menu).
  - HIG: [Toolbars](https://developer.apple.com/design/human-interface-guidelines/toolbars), [Materials (Liquid Glass)](https://developer.apple.com/design/human-interface-guidelines/materials), [Pop-up buttons](https://developer.apple.com/design/human-interface-guidelines/pop-up-buttons).
- **Tool options:**
  - One control: a swatch in the next mark's colour at the end of the tool bar (`general.style`), with a spinner in its place while an engine answers.
  - It opens a popover over the map, a `Form` holding, in order: Route's mode (segmented), Travel time's mode (segmented) and minutes, **Where new marks go** when there are groups, then the style rows (colour first, `Slider`s, segmented `Picker`s).
  - HIG: [Popovers](https://developer.apple.com/design/human-interface-guidelines/popovers).
- **Menus on the map:** `UIEditMenuInteraction` for a mark's long-press menu and for Delete point, as in Freeform. HIG: [Edit menus](https://developer.apple.com/design/human-interface-guidelines/edit-menus).
- **Callout:** a `.popover` anchored to the tapped point (an invisible anchor view positioned at the projected point). It closes on camera moves beyond a few points. HIG: [Popovers](https://developer.apple.com/design/human-interface-guidelines/popovers).
- **Text on the map:** a `TextField(axis: .vertical)` in a glass capsule positioned at the projected point, with `.toolbar(.keyboard)` holding **Done** for notes.
- **Legend:** a glass card with `.footnote` text and a chevron to fold.
- **Hints:** a `.footnote` glass capsule above the bar, `.accessibilityAddTraits(.updatesFrequently)`, posted as an announcement.
- **Motion:**
  - The editor uses a push; the mark page and settings push too.
  - The tool options capsule and hint use `.transition(.move(edge: .bottom).combined(with: .opacity))`.
  - The tool bar hides and shows with the sheet's detent, using a spring.
  - Reduce Motion: fades.

### Android

- **Editor sheet:**
  - A destination in the content sheet entered with shared axis X (00c), with predictive back.
  - The mark page, Layer settings and pickers are nested destinations with the same transition.
  - The top bar shows the icon and title, then `undo`, `redo`, a `more_vert` `IconButton` and `close`.
- **Stack:**
  - A `LazyColumn` of 48 dp rows built from `ListItem` slots at the web's density (13b's compact rows), under a "Layers" header with one `add` button whose menu holds the Add menu, then **New group**.
  - Every row's leading glyph sits in the same 32 dp slot after the grip; a group's glyph is its rotating `expand_more`. Children indent 36 dp a level.
  - Trailing, in this order: visibility (`IconToggleButton`, `visibility` / `visibility_off`) on layers and groups, then `more_vert` on every row. Long press is drag, so the menu stays inline. A mark's **Zoom to** is in its menu.
  - Long-press drag reorders, including into and out of groups, with the 13f reorder mechanics.
  - M3: [Lists](https://m3.material.io/components/lists/overview).
- **Tool bar:**
  - An M3 Expressive **`HorizontalFloatingToolbar`** (standard colours) holding `IconToggleButton`s for the tools, ending with the style swatch while a tool with options is armed.
  - While a shape is in progress, **Done** is the toolbar's attached `VibrantFloatingActionButton`. Undo and Redo are in the editor's top bar, as in Keep's drawing.
  - The tap hint is hidden while touch placement shows **Add point**. On a phone, the map's bottom control stack moves to the top trailing corner under the compass while the toolbar shows.
  - Grouped slots open a `DropdownMenu` on long-press or a second tap. A small corner triangle marks that they have more tools.
  - The toolbar is shown expanded while the editor is open, and isn't scrolled away.
  - M3: [Toolbars](https://m3.material.io/components/toolbars/overview), [Icon buttons](https://m3.material.io/components/icon-buttons/overview).
- **Tool options:** the swatch opens a `ModalBottomSheet` over the editor sheet, holding Route's mode (`SingleChoiceSegmentedButtonRow`), Travel time's mode and minutes, **Where new marks go**, then the style's `Slider`s, segmented rows and the palette. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview), [Sliders](https://m3.material.io/components/sliders/overview), [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview).
- **Menus on the map:** a `DropdownMenu` anchored at the touch point. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Callout:** a `Popup` holding an `ElevatedCard` (`surfaceContainerHigh`) anchored at the projected point, with a `close` icon.
- **Text on the map:** a `BasicTextField` in a `surfaceContainerHigh` card at the projected point, with `ImeAction.Done` for text and a Done `TextButton` for notes.
- **Legend:** an `ElevatedCard` with `labelSmall` text, folding to an `AssistChip`.
- **Hints:** a `PlainTooltip`-styled surface above the toolbar, announced with `LiveRegionMode.Polite`.
- **Colour:** every UI colour comes from the theme roles (00c). Map content (marks, handles in the mark's colour, legend swatches) keeps its literal colours.
- **Motion:** shared axis X between editor pages. The toolbars use the M3 Expressive spatial springs for entering and leaving. Reduce Motion follows the animator duration scale.

## Build status

- **Android (17b): built and checked** against production's basemap, tiles and `/isochrone` through the throwaway proxy, with the canvas rows served by the proxy from a fixture (the proxy never forwards a session, so real canvases can't be read; the fixture holds a mark of every 17c tool, a group, a category-coloured data layer and a raster style layer). Seen on emulator-5554: the editor's header with the save badge, the stack in draw order with the group, layer and mark rows, hiding a layer (saved within a second), the legend open and folded, a data feature's callout kept on screen, and a mark selected with its halo. Runtime style JSON draws everything below the app's own overlays, and a pass reconciles against what's mounted (visibility flips, new data on the live source, `setLayerPropertiesFromJson` for paint, layout and filter changes that drop no keys). Show on the map, the layers sheet's Canvases tab, Map appearance (parked on the device and restored at the next launch), starting view, Canvas details, export through `FileProvider` and the share sheet, archive and delete are built. The offline save queues `canvas:saveBody` with `enqueueLatest`. 10e's Save to canvas and Export are on. Not run: the private-canvas and offline-save checks, the style-reload check, and web side-by-side shots.
- **Android (17c): built.** On top of the tool bar, drawing, handles and history listed before: the mark page pushed in the editor sheet with shared axis X and predictive back (name or text, measurements in the user's units, a route's mode, colour, pin icon, the tool's style rows, the label switch and position); the tool options row (colour, Route's mode, Travel time's mode and minutes, the sliders button, where new marks go when there are groups, and a spinner while an engine answers) and the full style list in a `ModalBottomSheet`, both through `CanvasStyleRows`; long press on the selected mark lifts it with `LONG_PRESS` and carries it on the overlay, a press that doesn't move opens the mark menu at the touch point (Edit text, Rename mark, Zoom to, Delete annotation), and a long press on another mark selects it and opens the menu; the hardware keys (the tool letters, Ctrl+Z, Ctrl+Shift+Z and Ctrl+Y, Return for Done, Esc through the back order, Delete for the selected mark); a tap on a draft point other than the first adds a point there; selecting from the map at full height lowers the sheet to half. Seen on emulator-5554: the mark page for a polygon, its menu, lifting and dropping it (one save, the style changed only at the lift and the drop), Ctrl+Z taking the move back, Line armed by L with its options and hint, the Line style sheet, and the whole editor in dark mode.
- **Android (17d): built.** Route and Travel time sit in the Line and Shape slots, disabled with the footnote when `/integrations/configured` has no active routing capability (`RoutingEnginesStore`). `RouteSnappingService` posts `/directions/` with up to 4 attempts and keeps the path and totals (`lib/directions/RoutePath.kt`'s `snappedPath`); the draft draws the snapped path, or the straight line until one lands, and a newer ask supersedes the last. Travel time uses 10e's `IsochroneService` with one contour; the answer commits the mark (`canvasIsochrone`, parts flattened as on the web), and a failure drops the origin with `isochrone.errorGeneric` or `.unreachable`. A reshaped route re-snaps in its own mode, and a carried travel-time area asks again for its new origin, keeping its moved shape until then. Seen against production through the proxy: a walking route snapped through two waypoints and a 15-minute walk area committed.
- **Android (17e): built.** Add a layer in the stack's header and the empty state opens the Add menu; Saved places, Routes and Layers open a searchable picker page, and Data sources opens its page (the curated library, Open a file through `OpenDocument`, a link, and the connectors that say they're coming). `lib/geofile/GeoRead.kt` reads GeoJSON, KML, GPX, CSV and WKT on a background dispatcher with the 4 MB ceiling before and after converting; marks exported from Parchment come back as marks (`CanvasImport.kt`), and the rest becomes one data layer with its render inferred and an automatic style (`DataStyleBuilders.kt`: property profiles, quantile, equal and Jenks breaks, category and value colouring, size by a measure). Layer settings is a page with Draw as, colour by category or value with ramps, steps and split, size and size range, opacity, label, filter, clusters and the zoom range; a remote layer reads its properties from its URL first. The attribute table is a page: a list on phones and a table on wide windows; picking a row frames the feature and opens its callout. Seen: Charlotte's neighbourhood boundaries imported by link from a public GeoJSON (42 shapes, framed and saved), and Layer settings for the fixture's category-coloured points in dark mode.
- **Android (17f): built.** `/c/` is in the verified App Link filter and is a public route. `PublicCanvas` reads `GET /public/canvases/:token` without a session, draws under the `public-canvas` key with the opening camera, lists the named marks (tapping one frames it and, except words, opens its callout) and the layers, shows the legend, and leaves taps on nothing to the basemap so POIs still open. Seen signed out through the proxy: the fixture canvas with its marks, layers and legend, and the gone state.
- **Android checks run:** offline save (hiding a layer offline read "Saved on this device", stayed hidden after a relaunch, and the queued save replayed on reconnecting); style reload (switching the theme redraws the canvas once, with no duplicate-layer errors); frame stats (`--es frame-stats on`: a still map draws nothing, and a handle dragged for several seconds drew one window of 11 frames at the start and drop, so nothing updates map sources while a finger moves). **Not run:** the private-canvas check, which needs an identity to seal a body, and side-by-side shots with the web.
- **iOS (17b): built** and checked against production's basemap through the throwaway no-auth proxy, with the canvas row served by the proxy from a fixture (the Uptown walk: a category-coloured data layer, a group, and a polygon, dashed line, disc and square pins, circle, rectangle, text and note). The body is held as its JSON tree (`lib/canvas/CanvasBody.swift`) with typed accessors, so unknown fields survive at every level; `CanvasStack`, `AnnotationFeatures`, `CanvasRenderPlan` (runs, layer kinds, `SavedPlaceDots`), `DataPresets`, `ColorRamps`, `CanvasInspection`, `DataLegend`, `CanvasGeo` and `GeoWrite`'s KML, CSV and WKT are pure ports with the web's cases in `ParchmentTests/CanvasTests.swift`. `CanvasMapLayers` (in `components/map/canvas/`) draws the switched-on canvases under the `map` key and the editor's working copy under `canvas-editor` through runtime style JSON, below the lowest of the app's overlays, and reconciles each render against what is mounted: new data goes onto the live `MLNShapeSource`, a changed source shape is rebuilt, and only layers from the first change onwards are re-added. It re-plans through `withObservationTracking` over the canvases, collections, routes, library layers and the master switch. Text layers get `Geist Medium`, since the engine's default font isn't in the bundled glyphs. Square and glyph pins are drawn as 24 pt images, and text plates are `resizableImage` with 7 pt caps. `CanvasEditorStore` holds the working copy, the 900 ms autosave with one queued follow-up, `canvas:saveBody` with `enqueueLatest` on a retryable failure (registered in `MutationHandlers`), and Map appearance parked in `UserDefaults` and restored at launch. Seen: the editor at half and full (`light-canvas-editor`), the marks and data on the map fitted to their content, the legend (`light-canvas-legend`), the layers sheet's Canvases tab with the canvas drawn on the main map, and Save to canvas and Export under Measure.
- **iOS (17b): differences.** A tapped feature's properties show as a section at the top of the stack rather than a popover over the map, so they never cover what was tapped and stay readable at any sheet height. Removing a layer or mark records an entry in the shared undo history (18c) rather than a separate banner. Reordering uses `List.onMove` among siblings, with Move to group in the row menu for filing across groups. The MapCanvas hooks are three: the instance, its attach, and a tap that, while the editor is open, takes every tap (topmost mark, then an inspectable feature, then clearing the selection), so POIs stand down.
- **iOS (17b): not run.** The private-canvas, offline-save and style-reload checks, setting the starting view by hand, and side-by-side shots with the web. Shots are in `/tmp/ios-17/shots/`.
- **iOS (17c): built** and checked on the iPhone 17 Pro simulator against production's basemap through the throwaway proxy (`ParchmentUITests/CanvasDrawingScreenshots`). The tool bar floats over the map above the sheet (`CanvasToolbarOverlay`): Select, Pin, Line ▾, Shape ▾, Doodle, Text ▾ and Erase in one glass capsule, Undo and Redo or Done in a second; grouped slots are menus that remember their last tool, open on a long press or when tapped while armed, and the armed tool is a filled accent circle. It hides at the full detent, measures itself so the map controls rise above it (clamped so they stay on screen), and scrolls horizontally when too narrow. The hint and the options capsule (colour, route mode, travel time's mode and minutes, the style list, where new marks go) sit above it. The style list is a popover presented from the frontmost controller (`TopPopover`), since a SwiftUI popover from the map would dismiss the content sheet. `CanvasDrawingStore` holds the armed tool, the half-drawn points and each tool's style; `CanvasEditorStore` records one history over the body (compared by a version counter, never deeply) and the drawing, 250 ms coalescing and 100 steps, claimed through `HistoryStore.claim` so ⌘Z and ⇧⌘Z reach it. `CanvasDrawLayers` (in `components/map/canvas/`) owns the gestures: taps place points with the map's double tap and one-finger zoom off while a tool is armed, a pan that begins only on a handle, a placed point or with Doodle armed (the map's pan then needs 2 fingers, and a second finger drops the stroke), and a 0.4 s long press that lifts a mark or opens its edit menu (Edit text, Rename mark, Zoom to, Delete annotation). Tapping a vertex offers Delete point when the shape can spare it. Everything that follows a finger or the camera is painted on `CanvasDrawOverlay` (CAShapeLayers re-projected per frame, long edges split along their Mercator line); the style changes only when a drag starts and lands. Text and notes are typed in a glass field at the point, hosted in the window so VoiceOver reaches it. Input decides the hit sizes: a finger gets 44/32/22/44/32 pt, a pointer the web's sizes, and a pointer drag on the selected mark moves it. The mark page pushes in the editor sheet with name or words, measurements, colour, style rows, and the label switch and position. The single-key shortcuts, Return, Esc and Delete are keyboard shortcuts on hidden buttons. Seen: the tool bar with Line armed and its hint, the Shape menu, a polygon drawn and closed on its first point, two quick taps placing two line points, pins with undo and redo, the mark page with vertex and midpoint handles, a pin's mark menu, a note typed on the map, and the Line style popover.
- **iOS (17d): built.** Route snaps through `RouteSnappingService` (`POST /directions/`, 4 attempts) after each waypoint and mode change, the straight line showing until a path lands; Travel time asks `IsochroneService` for one contour and commits the outermost band. Both are disabled with the footnote when no routing capability is active (`IntegrationsStore.isRoutingActive`). After a reshape a route re-snaps in its own mode and a travel-time area re-fetches, the old shape staying until the answer lands. Seen: a walking route snapped through two waypoints (2,566 ft) and a 15-minute walk area (1.13 mi²).
- **iOS (17c, 17d): differences.** A new text mark or note commits when typing ends with words, rather than on the tap, so an empty one never enters the body or the history. The style list's choices (pin shape, ends, background) are menu pickers rather than segments, to keep 44 pt rows in the popover; the stroke style keeps its drawn segments. Undo isn't bridged to the scene's `UndoManager`, so shake and the three-finger gestures don't undo yet; ⌘Z does.
- **iOS (17e): built.** Add a layer sits in the stack's header (plus) and its empty state, a `Menu` in two sections; Saved places, Routes and Layers open a searchable picker sheet, and Data sources a sheet with the curated library (names and descriptions from the new `canvases.sources.catalogue.*` keys), Open a file through `.fileImporter`, a link field, and the connectors that say they're coming. `GeoRead` (in `lib/geo-file/`) reads GeoJSON, KML and GPX (an `XMLParser` tree read the way togeojson reads them), CSV with coordinate or WKT columns, with the 4 MB ceiling before and after converting, on a background task (`GeoImportService`). Marks exported from Parchment come back as marks and the rest becomes one data layer with its render inferred and an automatic style (`DataStyleBuilders`: property profiles, quantile, equal and Jenks breaks, the value ramps, category and value colouring, size by a measure). Layer settings and the attribute table push in the editor sheet from the layer row's menu (Edit layer, Show as table); the table is a list whose rows expand on a phone and a `Table` with room, and picking a row frames the feature. Seen: the Add menu, Data sources, a GeoJSON imported by link (six parks, sized by acres and coloured by kind, with the legend), its Layer settings, and its table with Marshall Park picked and framed.
- **iOS (17f): built.** `/c/` is a public link (`isPublicLink`), so signed out it opens in the public shell and signed in in the content sheet. `PublicCanvasView` reads `GET /public/canvases/:token` without a session, draws under the `public-canvas` key with the opening camera and the legend, lists named visible marks (a tap frames the mark and, except for words, shows its callout with the tool's name) and read-only layer rows, and its recentre button re-runs the camera. A tap on its marks or inspectable features shows their callout; anything else goes on to the map, so basemap POIs still open. `/c/*` is in the apple-app-site-association. Seen: a canvas signed out, a mark's callout, the same link signed in, and a revoked link's gone state.
- **iOS (17b fix): mark strokes above the buildings.** Native draws every 2D layer before the 3D buildings, so a canvas's strokes hid under them even with the camera flat. Mark features now carry `groundProfile` and their run's line layers take `line-elevation-profile` and `line-depth-occlusion-factor: 0`, as the map tools' lines do, so they draw over the buildings like the web's. Fills still draw under them.
- **iOS (17e, 17f): differences.** Attribute table columns are in key order, since the body's JSON objects don't keep property order; a row's title prefers name, title or label before the first text property. The public canvas lists its callout in the sheet, as the editor does, rather than as a popover over the map.
- **iOS: not run.** The private-canvas, offline-save and style-reload checks, opening a file from Files (the picker can't be driven from a UI test; the same reader is tested in `CanvasImportTests` and exercised by the link import), Pencil-only drawing on an iPad, the hardware keyboard shortcuts, and side-by-side shots with the web. Shots are in `/tmp/ios-17c/shots/`.
- **Android differences:** the saved badge is Lucide's `Cloud`, since the Android Lucide set has no `CloudCheck`. Colours are the theme palette only, with no custom colour yet. The keys are read at the activity (`KeyShortcuts`, from `dispatchKeyEvent`) and skipped while a text field takes input, since no Compose node holds focus while the map has the finger. The curated sources are listed by provider, without descriptions, until the catalogue keys exist (*Copy*). A borrowed collection, route or library layer is added without fitting the map to it; an import is fitted to its features. A category's colour is chosen from the category palette. Header and other UI colours are theme roles; map content keeps its literal colours.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/canvases/:id` → `Canvas` with body | `library:read`, owner | Opening (17b) |
| `PUT /library/canvases/:id { body, bodyEncrypted }` → `CanvasSummary` (no body) | `library:write`, owner | Autosave (17b) |
| `POST /library/canvases`, `PUT /library/canvases/:id` (metadata) | `library:write` | Canvas details (13f) |
| `PUT` / `DELETE /library/canvases/:id/archive`, `DELETE /library/canvases/:id` | `library:write`, owner | Header menu (13f calls) |
| `GET /library/collections`, `GET /library/routes` | `library:read` | Names and geometry for stack rows (13b, 13e) |
| `POST /directions/` | as 14 | Route snapping (17d) |
| `GET /isochrone?lat&lng&mode&durations&arriveBy` | optional auth, 60/window | Travel time (17d) |
| Any data URL the user enters, or a curated source's URL | none (fetched directly) | Link import and remote data layers (17e) |
| `GET /public/canvases/:token` | **none**, rate-limited | Public canvas (17f) |

- **No realtime:** there are no realtime events for canvases. The editor doesn't refetch while open; the list refetches on foreground (13f).
- **Validation:** the server validates the body against `canvasBodySchema` on write. A body the server rejects is surfaced as `canvases.saveFailed` and kept dirty.

### Stored state

| What | Where | Lifetime |
|---|---|---|
| Canvases, envelopes only for private ones | 13a's `canvases` table | replaced each fetch; sign-out |
| Switched-on canvases (`canvases-active`) | account-scoped settings | until changed; sign-out |
| The canvases master switch (`virtual:canvases`) | 09's group overrides | until changed |
| Parked map settings while a canvas overrides them | device | until restored |
| Legend folded (`parchment-canvas-legend-collapsed`) | device | forever |
| Last tool used in each grouped slot, and each tool's draw style | memory | the editor's lifetime (the web keeps them per session too) |
| Queued `canvas:saveBody` | 13a's queue, sealed by the local vault | until replayed |

## Copy

Existing keys (`web/src/lib/i18n/en-US.json`), by phase:

| Phase | Keys |
|---|---|
| 17b | `canvases.saving` / `.saved` / `.savedLocally` / `.notFound` / `.loadFailed` / `.untitled` / `.showOnMap`; `canvases.stack.title` / `.empty` / `.emptyHint`; `canvases.groups.add` / `.untitled` / `.rename` / `.remove` / `.empty` / `.drawingHere` / `.destination` / `.canvas`; `canvases.layers.missing` / `.show` / `.hide` / `.edit` / `.remove` / `.rename` / `.kinds.*` / `.renders.*` / `.featureCount`; `canvases.annotations.rename` / `.remove` / `.zoomTo`; `canvases.toolbar.tools.*` (row names); `canvases.mapSettings.title` / `.override`; `settings.mapSettings.configuration.*`; `canvases.view.set` / `.clear` / `.saved` / `.cleared`; `canvases.dialog.editTitle`; `canvases.inspect.*`; `canvases.legend.*`; `geoFile.export` / `geoFile.formats.*`; `general.archive` / `.unarchive` / `.delete` / `.more` / `.undo`; `canvases.delete.*`; `layers.selector.showCanvases` / `.canvasItemCount` / `.tabs.canvases`; `offline.sync.labels.update` |
| 17c | `canvases.toolbar.select` / `.undoEdit` / `.redoEdit` / `.advanced` / `.tools.*`; `general.done`; `canvases.annotations.name` / `.labelPlaceholder` / `.text` / `.textPlaceholder` / `.notePlaceholder` / `.editText` / `.color` / `.icon` / `.showLabel` / `.labelPosition` / `.positions.*` / `.metrics.*` / `.strokeWidth` / `.strokeStyle` / `.strokeStyles.*` / `.strokeOpacity` / `.strokeCap` / `.strokeCaps.*` / `.fillColor` / `.fillOpacity` / `.markerSize` / `.markerShape` / `.markerShapes.*` / `.labelSize` / `.textSize` / `.textBackground` / `.textBackgrounds.*`; `canvases.dataSettings.more` |
| 17d | `canvases.toolbar.hints.routingUnavailable`; `isochrone.modeWalk` / `.modeBike` / `.modeCar` / `.modeTransit` / `.minutes` / `.errorGeneric` / `.unreachable`; `directions.modes.*` |
| 17e | `canvases.add.*`; `canvases.sources.*`; `canvases.import.errors.*`; `canvases.dataSettings.*`; `canvases.table.*`; `general.search` |
| 17f | `canvases.public.*` |

**New keys** (add to `en-US.json` and `es-ES.json` first, 00b):

| Key | English | Why |
|---|---|---|
| `canvases.annotations.removePoint` | Delete point | Replaces the web's double-click on a vertex |
| `canvases.saveFailed` | Couldn't save this canvas | `canvasesService` hard-codes "Failed to save canvas" |
| `canvases.deleteFailed` | Couldn't delete this canvas | hard-coded "Failed to delete canvas" |
| `canvases.fetchFailed` | Couldn't load your canvases | hard-coded "Failed to load canvases" |
| `canvases.toolbar.tapHints.line` | Tap to add points | Touch wording; the web's hints say Click and Shift |
| `canvases.toolbar.tapHints.route` | Tap to add stops along the way | |
| `canvases.toolbar.tapHints.polygon` | Tap the corners, then the first one to close | |
| `canvases.toolbar.tapHints.rectangle` | Tap 2 corners, then tap again for the depth | |
| `canvases.toolbar.tapHints.circle` | Tap the center, then the edge | |
| `canvases.toolbar.tapHints.isochrone` | Tap to see how far you can get | |
| `canvases.toolbar.tapHints.doodle` | Drag to draw · 2 fingers move the map | |
| `canvases.toolbar.tapHints.text` | Tap to place text | |
| `canvases.toolbar.tapHints.note` | Tap to pin a note | |
| `canvases.sources.catalogue.<id>.name` / `.description` | (each `GLOBAL_LIBRARY` entry's current English) | The catalogue is hard-coded English |

The web should use the new error keys and catalogue keys itself in the same change (00b: the web is the source).

## Components

### iOS

- **`CanvasEditorView`:** replaces the placeholder. It holds a `CanvasEditorModel` (`@Observable`) with `body`, `saved`, `selectedId`, `freshId`, the autosave task, and the history.
- **Pure logic** in `lib/canvas/`: body ops, stack, planners, features, style, geometry, nodes, metrics, data style, geo read and write. Unit-tested against the web's fixtures.
- **Map:**
  - `components/map/layers/CanvasLayers.swift` (renderer).
  - `components/map/canvas/CanvasOverlay.swift` (SwiftUI `Canvas` overlay).
  - `CanvasGestures.swift` (recognizers and arbitration).
  - `MapEngine` gains `project(_:)`, `unproject(_:)`, `features(at:layers:)`, `setGesturesEnabled(pan:doubleTap:)` and `frame(bounds:)`, so the editor never reaches into the `MLNMapView`.
- **Services:**
  - `CanvasesService` gains `fetchCanvas(id:)`, `saveBody(_:_:)` and `fetchPublicCanvas(token:)`.
  - `IsochroneService` and `RouteSnappingService` (17d).
  - `GeoImportService` (17e).

### Android

- **`CanvasEditor` composable** with a `CanvasEditorViewModel` holding the same state, `StateFlow`s for the body and selection.
- **Pure logic** in `lib/canvas/`, with JVM unit tests on the web's fixtures.
- **Map:**
  - `components/map/CanvasLayersEffect.kt` (renderer).
  - `components/map/canvas/CanvasOverlay.kt` (Compose `Canvas` overlay).
  - `CanvasGestures.kt`, which generalises `StopDrag`.
  - `MapCanvasState` gains `canvases`, `canvasEditor` (selection, suppressed id, drawing mode) and the projection helpers.
- **Services:** as on iOS. File access goes through the Storage Access Framework, and export through `FileProvider` with `ACTION_SEND`.

## Dependencies (outside the apps)

1. **MapLibre Native fork (17b):** runtime style JSON (`addSourceFromJSON`, `addLayerFromJSON`, `setLayerPropertiesFromJSON`), done in `…-terrain.19`: iOS `MLNStyle` `addSource(identifier:json:)`, `addLayer(json:below:)`, `setLayerProperties(json:forLayerWithIdentifier:)`; Android `Style` `addSourceFromJson`, `addLayerFromJson`, `setLayerPropertiesFromJson`.
2. **Web i18n:** the new keys above. The web uses `canvases.saveFailed` / `.deleteFailed` / `.fetchFailed` and the catalogue keys in place of its hard-coded English, and gets Spanish for all of them.
3. **Universal links (17f):** `/c/*` added to the apple-app-site-association `applinks` components, and to the Android `intent-filter` (13h's dependency, listed there as "once the Canvas editor ships").
4. **Directions (14) (17d):** the `POST /directions/` client and route modes.
5. **13a:** the queue engine accepts `canvas:saveBody` with `enqueueLatest` semantics.

## Acceptance checks

**17b**

1. **Web canvas opens.** A canvas built on the web with a group, a collection, a route, an imported data layer coloured by category, a style layer and one mark of every tool opens in both apps. The stack has the same order, names and visibility. The map matches the web side by side: same colours, dashes, pin shapes, label positions, text plates, notes, and the same draw order.
2. **Private canvas.** The same as a private canvas opens on a device with the identity. On one without it, the row is locked and won't open.
3. **Camera.** A canvas with a starting view opens there. Without one, it's fitted to its marks and inline data. Set and reset starting view each confirm, and the web opens to the same place.
4. **Toggle and reorder.** Hiding a layer, folding a group, dragging a mark into a group and reordering two layers each show on the map at once. They're saved within about a second (the status goes Saving… → Saved) and are on the web after a refresh.
5. **Unknown fields.** A body with an extra field at the top level, on a layer and on a mark (added through the API) keeps all three after an edit in the app.
6. **Offline save.** With the network off, hiding a layer shows "Saved on this device…". Relaunching still shows it hidden; reconnecting saves it and the status becomes Saved.
7. **Show on the map.** Switching two canvases on in the Library draws both over the basemap, the second on top. The layers sheet's Canvases tab shows both switched on with their counts. The master switch hides both without changing their switches.
8. **Editor claims its canvas.** With a canvas switched on, opening it in the editor doesn't draw it twice. Edits show live, and closing returns the main map to the saved version.
9. **Inspect.** Tapping a data feature shows its properties; tapping a mark selects it with the halo.
10. **Map appearance.** Turning off road labels for a canvas hides them only while it's open; leaving restores them. Force-quitting while it's open restores them on the next launch.
11. **Export.** GeoJSON exported from the app imports on the web as the same marks.
12. **Style reload.** Switching the basemap with a canvas open redraws it without duplicate layers.
13. **Unit tests** port the web's `canvas-body`, `canvas-stack`, `canvas-layers`, `canvas-view`, `annotation-features`, `annotation-style`, `annotation-text`, `annotation-metrics`, `feature-inspection`, `data-presets`, `data-style/*`, `geo-write` and `useCanvasRendering` cases.

**17c**

1. **Every tool on touch.** Drop 3 pins in a row. Draw a 4-point line with Done; a polygon closed by tapping its first point; a rectangle at an angle in 3 taps; a circle in 2; a doodle; a text mark; a note. Each matches the web's rendering of the same body.
2. **Two quick taps** while drawing a line place two points and don't zoom the map.
3. **Reshape.** Drag a polygon corner; drag a midpoint to add a corner; tap a corner → Delete point; long-press-drag the whole polygon; drag a circle's radius. Each is one undo step and appears on the web.
4. **Can't break a shape.** Delete point isn't offered on a 3-corner polygon or a 2-point line.
5. **Undo across drawing.** Placing 3 polygon points, then Undo ×3, then Redo ×3 restores them. Undo after committing a pin removes it; Undo after Erase brings the mark back. ⌘Z (iPad) and Ctrl+Z (Android) do the same.
6. **Next mark's style.** Choosing red and dashed for Line, then drawing, gives a red dashed line. Selecting that line, then drawing another, matches it. Changing the colour on the bar doesn't recolour the selected line.
7. **Mark page.** Renaming a pin and turning on its label shows the name under it on the map. Label position Above moves it.
8. **Destination.** With a group selected, a new pin lands in it, and the bar names the group.
9. **Back order.** With a tool armed and a mark selected, back disarms first, then deselects, then leaves.
10. **Doodle with two fingers.** Pinching while Doodle is armed zooms without drawing. On iPad with Pencil-only drawing on, a finger pans and the Pencil draws.
11. **Unit tests** port `annotation-tools`, `annotation-geometry` (`constrainPosition`, `smoothStroke`, `rectangleRing`), `annotation-nodes`, `canvas-draw-style`, `useCanvasHistory` and `useAnnotationEditing` cases.

**17d**

1. **Route.** Three waypoints in walking mode snap to paths. Switching to driving re-snaps. Dragging a waypoint re-snaps once on release.
2. **Travel time.** Walk 15 minutes from a point gives the same area as the web. Changing to Bike 30 before committing asks again. Moving the origin re-fetches.
3. **No routing integration.** Route and Travel time are disabled with the explanation.

**17e**

1. **Import.** A GPX track, a KML with placemarks, a CSV with lat/lng columns and a GeoJSON exported from a Parchment canvas each import. The last brings its marks back as marks.
2. **Errors.** A 5 MB file shows `tooLarge`; a CSV without coordinates shows `csvNoCoordinates`.
3. **Settings.** Colour by category, then by value with natural breaks, matches the web's map and legend. Clustering groups points.
4. **Pickers.** Adding a collection, a route and a library layer each draws and fits.
5. **Table.** Searching the table narrows it, and picking a row frames the feature and opens its callout.
6. **Unit tests** port `geo-read`, `attribute-table`, `canvas-geo` (import), `data-source-catalogue` search and `classify`.

**17f**

1. **Signed out.** Opening a `/c/` link from Messages or Gmail, signed out, shows the canvas with its marks and layers. Close goes to sign-in.
2. **Gone.** A revoked link shows the gone state.
3. **Signed in.** The same link opens in the content sheet, and basemap POIs still open.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-canvas-editor` | A canvas with layers, a group and marks, the sheet at middle height | `/canvases/<id>` |
| `dark-canvas-editor` | as above, dark | same |
| `light-canvas-editor-full` | The stack at full height | same |
| `light-canvas-menu` | The More menu with Map appearance open | same → More → Map appearance |
| `light-canvas-map-marks` | Every tool's mark at peek, labels on | same |
| `dark-canvas-map-marks` | as above, dark (night label colours) | same |
| `light-canvas-inspect` | A data feature's callout | same → tap a feature |
| `light-canvas-legend` | Legend open for a category-coloured layer | same |
| `light-layers-canvases-tab` | Layers sheet, Canvases tab with two switched on | the Layers control → Canvases |
| `light-library-canvases-switch` | Canvases tab rows with Show on the map | `/library/canvases` |
| `light-canvas-toolbar` | Tool bar, Line armed, its options row and hint | `/canvases/<id>` → Line |
| `light-canvas-toolbar-shapes` | The Shape slot's menu open | same → Shape |
| `light-canvas-drawing-polygon` | A polygon with 3 points, first point ringed | same → Polygon |
| `light-canvas-reshape` | A selected polygon with vertex and midpoint handles | same → select a polygon |
| `light-canvas-mark-menu` | A mark's long-press menu | same → long-press a mark |
| `light-canvas-mark-page` | The mark page for a polygon | same → select a polygon |
| `light-canvas-style` | The full style list for Line | same → Line → Style |
| `light-canvas-text` | Typing a note on the map | same → Note → tap |
| `light-canvas-isochrone` | A Travel time area with its options | same → Travel time |
| `light-canvas-add-menu` | The Add menu | same → Add a layer |
| `light-canvas-sources` | Data sources | same → Data sources |
| `light-canvas-data-settings` | Layer settings, colour by value | same → a data layer → Edit layer |
| `light-canvas-table` | Attribute table | same → Show as table |
| `light-canvas-public` | A public canvas, signed out | `/c/<token>` |
| `light-canvas-public-gone` | A revoked link | `/c/<revoked>` |

The web's mobile layout (390 × 844) is the comparison for phone shots; the desktop layout is the comparison for iPad and wide Android.

## Platform differences

- **Grouped tools (both):** the tool bar groups Line/Route, the four shapes, and Text/Note behind buttons that remember the last tool, because 14 buttons at 44 pt/dp don't fit a phone. HIG: [Pop-up buttons](https://developer.apple.com/design/human-interface-guidelines/pop-up-buttons); M3: [Toolbars](https://m3.material.io/components/toolbars/overview).
- **Tool bar at the bottom (both):** above the sheet, where a thumb reaches and where Freeform and Keep put their tools, instead of the web's top-centre strip.
- **Full style in a popover or bottom sheet (both):** the options row keeps colour and the tool's behaviour inline; the rest is one tap away, instead of the web's wrapping second row.
- **Touch targets (both):**
  - handles 44 pt/dp (the web uses 8 px)
  - midpoints 32 (12 px)
  - polygon closing 22 radius (12 px)
  - eraser 44 box (12 px)
  - picking up a mark 16 from its stroke (4 px)
  - HIG: [Accessibility — hit targets](https://developer.apple.com/design/human-interface-guidelines/accessibility); M3: [Accessibility](https://m3.material.io/foundations/designing/structure).
- **Delete point by tap (both):** a tapped vertex offers Delete point, instead of the web's double-click, which a finger can't discover.
- **Moving a mark by long press (both):** a selected mark is lifted with a long press and dragged, because a one-finger drag pans the map. The web drags it directly with the mouse.
- **Long-press menu on marks (both):** Edit text, Rename, Zoom to, Delete, on the map. The web reaches these from the row only.
- **Points draggable while drawing (both):** makes up for there being no hover preview or rubber band on touch.
- **No preview of the next point (both):** a rectangle's depth and a circle's edge show only after the tap. The web previews them under the cursor.
- **Doodle uses one finger; two fingers move the map (both).** On iPad, Pencil-only drawing is honoured. The web draws with the pointer and pans otherwise.
- **The mark page (both):** selecting a mark pushes a page in the sheet instead of expanding the row in place, as native inspectors do. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables); M3: [Lists](https://m3.material.io/components/lists/overview).
- **Undo (iOS):** also bound to `UndoManager`, so shake, the three-finger gestures and ⌘Z work.
- **Move to group (iOS):** in the row menu, as 13f.
- **Hints (both):** shown above the bar while a tool is armed and empty, in touch wording. The web shows them only as hover tooltips.
- **Canvases under the app's overlays (both):** canvas layers draw above the basemap but below saved places, search results, the trip and the selected pin, so those stay tappable. The web adds them on top of everything.
- **Save failure (both):** a translated error, where the web toasts hard-coded English.
- **Removing a layer before 17c (both):** an Undo banner or snackbar, since the tool bar's Undo doesn't exist yet.

## Open questions

1. **Hints are desktop-only on the web.** `canvases.toolbar.hints.*` say Click and Shift, and appear only as `title` tooltips, so the web's own touch users never see them. Should the web show the new `tapHints` on touch devices?
2. **"Travel time needs a routing integration" also disables Route.** The key's wording names only Travel time, but `isDisabled` uses it for both. Reword it as "Route and Travel time need a routing integration — set one up in Settings"?
3. **A mark's `visible` has no control.** The renderer and `canvasContentBounds` honour `annotation.visible === false`, but no row offers an eye for marks (layers and groups have one). The apps match the web and offer none. Should mark rows get the same eye?
4. **The Library's layer count ignores marks.** The Canvases-tab row says `canvases.layerCount` from `body.layers.length`, so a canvas of only marks reads "No layers". The layers sheet counts layers plus marks. Count both, or name the marks separately?
5. **Last write wins.** `saveBody` sends the whole body with no version or `updatedAt` check, and there are no realtime events. Editing one canvas on two devices silently drops one side's work. Add an `If-Match` / version column and a conflict prompt?
6. **A multi-part travel-time area is flattened.** `requestIsochrone` and `refetchIsochrone` turn a `MultiPolygon` into one polygon's rings (`coordinates.flat()`), so a reachable island becomes a hole. The apps port it as-is for parity. Should `isochrone.geometry` hold every part?
7. **Polygon closing on touch (web).** `snapToStart` reads the cursor from `mousemove`, which on touch comes only from emulated mouse events, coalesced to the next frame. Tapping the first point on a phone may add a point instead of closing. Verify on the web's mobile layout.
8. **Double-click to remove a vertex** has no touch equivalent on the web, and a double tap on the map zooms. The web's mobile layout could take the apps' tap → Delete point.
9. **Picking a mark up needs 4 px.** `CARRY_PX` and the handle radii are fixed in pixels, while `useCanvasPicking` already widens to 12 px for coarse pointers. Should editing widen too?
10. **Dead keys.** `canvases.toolbar.advanced`, `canvases.annotations.editText` and `canvases.mapSettings.description` aren't used on the web. The apps use the first two; use or delete the third?
11. **Public canvases can't show collections or routes.** `GET /public/canvases/:token` returns the body only, and collection and route layers resolve from the owner's own data, so a reader sees nothing for them. Should the public resolver inline their geometry (for shareable sources only)?
12. **Hard-coded English.** `canvasesService` toasts "Failed to load canvases", "Failed to save canvas" and "Failed to delete canvas", and the data-source catalogue's names and descriptions are literal strings (new keys above).
13. **Opening geo files from other apps.** Neither app registers as a handler for `.gpx`, `.kml` or `.geojson`. Offering "Add to a canvas" from the share sheet would be a native-only entry. Wanted?
14. **Stack order reads bottom-up.** The canvas list puts the layer drawn underneath at the top and new marks at the end, the reverse of Felt, Figma and most layer panels, where the top row draws on top. The apps match the web. Flip both?
15. **Route layer colour.** A route layer draws in `color ?? '#2563eb'` under a white case, regardless of theme, and no UI sets `color`. Expose it, or follow the route's mode colour as 13e does?
