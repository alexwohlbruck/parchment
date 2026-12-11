# 09 · Map style and layers

The Layers control opens the web's layer selector: a sheet with **Map**, **Collections** and **Canvases** tabs. Settings → Appearance gains the map options that the apps can already draw. This spec clones:

- `web/src/components/map/controls/LayerControl.vue`
- `components/map/layers/`: `LayerSelector.vue`, `LayerSelectorRow.vue`, `LayerAppearancePicker.vue`, `MapTimeControl.vue`, `basemap-options.ts` and `layer-selector.types.ts`
- `stores/layers/layers.store.ts` (the merge and visibility parts) and `layer-appearance.store.ts`
- `stores/map/map.store.ts` and `map-time.store.ts`
- `services/layers/layers.service.ts` and `core/layer-visibility.service.ts`
- `services/layers/features/daynight-layer.service.ts`
- `lib/layers/`: `layer-templates.ts`, `default-layer-state.ts`, `layer-archive.ts`, `layer-tree.ts` and `layer-appearances.ts`
- `lib/map-time/`, `lib/map-daynight/` and `lib/transit/portolan/class-groups.ts` (the selector half only)
- `views/settings/pages/AppearancePage.vue` (the Map configuration and Style sections)
- in `services/map/strategies/maplibre-strategy.ts`: `setBasemap`, `buildCurrentStyle`, `addLayer`, `toggleLayerVisibility` and `setBasemapGroup`

## Scope

**In this feature:**

1. The layers sheet and all three of its tabs.
2. The Map tab in full:
   - the base map picker
   - the overlays list: POIs, Labels, and the built-in layer groups with their appearances and the transit filters
   - the Time section, while a time-aware layer is on
3. Drawing:
   - all three basemaps: Standard, Hybrid and Aerial
   - the label and POI groups
   - Cycling, in both appearances
   - Day & night
   - Street imagery coverage
   - every other built-in group whose layers are plain style layers, when the user's library has it: Loom transit, Terrain, Time zones and Air quality
4. The Appearance settings page: the Map configuration and Style options that the apps can draw today.

**Deferred.** The UI for each of these is in this spec wherever it's part of the sheet; only its content or its drawing waits.

| What | Waits for | Why |
|---|---|---|
| Collections tab content, Canvases tab content, the Recent places row | Library | Collections, canvases and recents are encrypted user data. For now both tabs show their real empty states. |
| Drawing Transit (Portolan) | Transit layer feature | `portolan-transit.service.ts` is a runtime renderer (about 1,800 lines plus `lib/transit/portolan`), not style layers |
| OSM notes, Friends, Trackers and Wildfires rows | Notes, Lookout and Environment features | Each one is drawn by its own service: notes fetch, encrypted locations, or the FIRMS fetch |
| User-owned layers and groups; adding, removing, reordering and archiving library items | Library | Rows come only from the default templates for now |
| Satellite imagery stack editor and Photorealistic 3D | Later | The stack is fixed at its default |
| Seasons, shadows, the controls section, and UI theme, accent, radius and scale | Later | The engine doesn't draw shadows (B6) or seasonal objects (B9) yet |
| Syncing map settings and appearances to the account (`/users/me/preferences`) | Preferences sync | The apps have no account sync yet. Keep the stores shaped so an `adopt(remote)` can be added. |

**Rows the app can't draw are hidden.** Each app keeps a `drawableTemplates` set of the group and ungrouped-layer template ids it can draw. A row outside that set is left out of the list, so a switch never does nothing. In debug builds, the `--all-layers` launch argument shows the hidden rows (Transit with its filters, OSM notes and the others), so their UI can be checked against the web now.

## What the apps have today

| | iOS | Android |
|---|---|---|
| Layers control | `components/map/controls/LayerControl.swift` pushes `/library/layers` | `MapScreen.kt` navigates to `Route.Library(Layers)` |
| Map settings | `stores/map/MapSettingsStore.swift`: stores `mapStyle`, `poiStyle`, `hdRoads`, `projection`, `terrain3d` and `objects3d`; the label toggles and `indoorMaps` are in memory only | `stores/MapStore.kt`: one JSON under `map-settings`, read-only (no setters) |
| `layer-groups.json` | `LayerGroups.swift` applies labels, basemap groups and indoor (`cycling` fixed off) | `LayerGroups.kt` applies labels and indoor only; **basemap groups aren't applied** |
| Layer APIs and integrations | none | none |
| Lucide | `lib/icons/LucideIcon.swift`, but `components/ui/ItemIcon.swift` takes SF Symbols only | `lib/icons/LucideNames.kt` |
| Appearance page | Theme only | Theme only |

**New in both apps:**

- the layers sheet
- the layer template store and service
- the appearance and map-time stores
- the basemap switch
- the overlay and day/night drawing
- the new map settings, and setters for all of them
- the extra Appearance sections
- `ItemIcon` support for Lucide names, on iOS

## Layers sheet

- **Trigger:** the Layers control (bottom right, above Locate). It opens the sheet instead of the library tab. Label: `layers.title`.
- **Container:** a non-modal sheet stacked over whatever sheet is showing. The map stays usable behind it, and closing it returns to exactly what was there. It isn't a route.
- **Heights:** two.
  - **Fitted** (it opens here): the tab row plus the active tab's content, with at least 260 pt of content. It re-fits as rows expand and collapse, and never goes above full.
  - **Full.**
- **Closing:** swipe it down or use the close button (the web's `showCloseButton`).
- **Tabs:** Map, Collections and Canvases (`layers.selector.tabs.*`). They pin at the top while the content scrolls.
  - The sheet opens on **Map** every time.
  - A tab shows its item count only when it's non-zero. That's always the case until Library lands.

### Map tab

Its sections, in order:

1. **Base map** (`layers.selector.baseMap`).
   - Three equal tiles, each an icon over a name:

     | Tile | Stored value |
     |---|---|
     | Standard | `standard` |
     | Hybrid | `hybrid` |
     | Aerial | `satellite` |

   - Single selection: tapping the selected tile does nothing. The selected tile is tinted with the primary colour.
   - Accessibility label: `layers.selector.switchBasemap` with `{name}`.
   - Choosing a tile writes the `basemap` setting and reloads the style (see *Drawing*).
   - Hybrid and Aerial are disabled while no imagery source resolves (see *Imagery stack*).
2. **Overlays** (`layers.selector.overlays`). One grouped list, in this order (`mapLayerNodes`):
   1. **POIs** (`layers.selector.pois`, Lucide `MapPin`). Bound to the `poiLabels` map setting, the same one Settings shows.
   2. **Labels** (`layers.selector.labels`, Lucide `Type`).
      - It's on while `roadLabels` **or** `placeLabels` is on.
      - Switching it sets both. It doesn't touch `transitLabels`.
   3. *(Recent places, signed in only, waits for Library.)*
   4. **Then each top-level item** from `mainReorderableItems` (top-level groups and ungrouped layers, by `order`). An item is skipped if:
      - it's the Saved places or Canvases virtual group (they have their own tabs)
      - `showInLayerSelector` is false
      - it's a group with no layers once the integration filter has run (`getGroupTotalLayerCount` is 0)
      - its template isn't in `drawableTemplates`
3. **Time** (`layers.time.title`). Shown only while map time is active (see *Map time*).

**Signed out**, the defaults hold only the imagery templates, which never show in the selector, so Overlays holds only POIs and Labels, as on the web.

### Rows (`LayerSelectorRow.vue`)

- **Layout:** a disclosure chevron (or a same-width spacer) · icon · name · secondary text · switch.
- **Icons** are the template's Lucide name with any `Icon` suffix dropped (`BikeIcon` → `Bike`). They're drawn plain, with no tinted plate, through the ported Lucide font. The POIs and Labels rows use Lucide too, so the column stays one icon family.
- **Names** are the template's `name` as the server sends it.
- **A built-in group is one switch** (`builtInLayerNode`). Its child groups never show as rows. They become its appearances and filters.
- **Expanding.** A row expands when it has options: more than one appearance, or filters.
  - Tapping anywhere on the row except the switch expands or collapses it. The chevron rotates to point down.
  - Turning on a collapsed row that has options also expands it.
  - Options show only while the row is both on and expanded.
  - Expansion isn't stored, so a fresh launch starts collapsed.
- **Secondary text:** while a row with options is on and collapsed, it shows the current appearance's name in small secondary text.
- **The switch** writes visibility (see *Visibility*) and never expands the row.

### Appearances (`LayerAppearancePicker.vue`, `lib/layers/layer-appearances.ts`)

- **Picker:** one tile per appearance, side by side, as a radio group.
  - Each tile is a 100 × 42 preview with the appearance's swatch strokes drawn along the shared preview paths, and its name underneath.
  - The selected tile has a primary outline.
- **Legend:** under the tiles, when the selected appearance has one: `from` label · a gradient bar of `legend.colors` · `to` label.
- **Choosing:** stores the choice per group, then applies it: only the chosen appearance's child groups are on, and only while the parent is on (`appearanceGroupVisibility`).
- **Fallback:** a stored id that no longer exists falls back to the first appearance (`resolveAppearance`).

| Group | Appearance | Key | Child groups it shows |
|---|---|---|---|
| `default:group:cycling` | `infrastructure` | `layers.appearances.cycling.infrastructure` | `…:cycling:cycleways`, `…:bicycle-paths`, `…:proposed-bikeways`, `…:bike-routes` |
| | `suitability` | `layers.appearances.cycling.comfort` | `default:group:bike-suitability`, with legend `…stressful` → `…comfortable` |
| `default:group:transit` | `live` | `layers.appearances.transit.live` | — (filters the network to the map time) |
| | `full-service` | `layers.appearances.transit.fullService` | — |

Swatches, legend colours and the preview paths come from the export (see *Dependencies*), not from app constants.

### Transit filters (`TRANSIT_CLASS_GROUPS`)

- **Shape:** a row of four toggle chips under the Transit appearances, all on by default:

  | Chip | Key | Lucide icon (web) |
  |---|---|---|
  | Rail | `layers.transit.rail` | `TrainFront` |
  | Bus | `layers.transit.bus` | `Bus` |
  | Ferry | `layers.transit.ferry` | `Ship` |
  | Other | `layers.transit.other` | `CableCar` |

- **Storage:** each chip stores `portolan:class:<group>` in the layer visibility map.
- **Drawing:** the chips' state is kept now. The Transit layer feature turns it into `classVisibilityFor`.

### Map time (`MapTimeControl.vue`, `map-time.store.ts`)

- **When it's active:** while a temporal layer is on and drawing in a way that reads the time (`activeTemporalLayerIds`):
  - Day & night (`default:group:daynight`) whenever it's on
  - Transit only in its `live` appearance
- **Card, top line:**
  - the shown time, in the locale's short weekday and time format (`weekday: short, hour: numeric, minute: 2-digit`)
  - a **Now** chip (`layers.time.now`), filled while the time is live
- **Day strip:** seven narrow weekday letters in the user's locale, starting Monday. The current day is filled. Each button's accessibility label is the full weekday name.
- **Slider:** minutes of the day, 0 to 1435 in steps of 5. Its accessibility label is `layers.time.title`.
- **Behaviour:**
  - **Live** follows the clock and ticks once a minute while the time is active.
  - Touching the day strip or the slider fixes the time to the next occurrence of that weekday at that minute, counted from now (`dateAtDaySlot`).
  - **Now** goes back to live.
- **Storage:** session only, never stored. A fixed time must not come back on the next launch.

### Collections and Canvases tabs

Each tab shows its empty state, with the icon, title and description inline:

| Tab | Title | Description | Icon (iOS / Android) |
|---|---|---|---|
| Collections | `layers.selector.emptyCollections.title` | `layers.selector.emptyCollections.description` | `bookmark` / `bookmark` |
| Canvases | `canvases.empty.title` | `canvases.empty.description` | `paintbrush.pointed` / `brush` |

The Library feature fills both tabs: a master row (`layers.selector.savedPlaces` with `placeCount`, or `layers.selector.showCanvases` with `canvasItemCount`) over one row per collection or canvas, in each collection's own icon and colour.

## Data

### Layer templates

**Fetching.** At launch and after sign-in, with the same order as `App.vue` and `loadLayers`, fetch:

| Call | Auth | Returns |
|---|---|---|
| `GET /integrations/configured` | public | the integrations configured on this server, plus the user's own when signed in |
| `GET /library/layers/defaults` | public | `{ layers, groups }`, with tile URLs already resolved for the server. Signed out, only the `imagery` templates and their group. |
| `GET /library/layers/default-state` | `layers:read`, signed in only | the user's sidecar rows: `hidden`, `order`, `enabled`, `groupId`, `parentGroupId`, `showInLayerSelector` and `archivedAt` |

Don't use `/integrations/available` for layers. It lists what a user may *see in Settings*, which leaves system integrations out for most roles.

**Caching.** Cache all three responses and serve from the cache first, then refresh in the background (`loadLayers`):

- Re-fetch the defaults when the server changes, because their proxy URLs name it.
- On sign-out, clear the cache, then fetch the signed-out defaults.

**Building the list.** Port these pure functions, each with its web tests as fixtures:

1. **Membership:** `isTemplateAdded`, `resolveAddedGroupIds` and `isLayerTemplateAdded`, from `layer-templates.ts`. `installedByDefault` decides whether a template is in the library until the user's own `hidden` overrides it.
2. **Projection:** `projectTemplateLayer` and `projectTemplateGroup`, from `default-layer-state.ts`, with `visible` = override ?? state ?? template.
3. **Integration filter:** drop every layer and group whose `integrationId` isn't the `integrationId` of a record from `/integrations/configured`. Compare case-insensitively.
4. **Archive:** `partitionArchived` (`layer-archive.ts`); archived items leave the list.
5. **Tree:** `buildGroupTree`, `buildGroupLayerCounts` and `mainReorderableItems` (`layer-tree.ts`).

### Visibility (`layer-visibility.service.ts`)

- **Storage:** visibility lives only on the device, in two maps keyed by template id: `parchment-layer-visibility` and `parchment-group-visibility`. It never goes to the server.
- **Group switch.** It writes the override for the group, every descendant group, and every layer inside them (the web's cascade). Then:
  - It shows or hides each of those layers on the map.
  - It calls the basemap group for any affected group with a `basemapGroup`: Cycleways → `cycling` in `layer-groups.json`.
  - For a group with appearances, it then re-applies the appearance (`layer-appearance.store.ts` `setLayerVisible` → `apply`).
- **Map setting rows** (POIs, Labels) write the map settings, not these maps.

### Map settings

Stored under the web's names, so the account sync can adopt them later. **New** marks fields this feature adds.

| Field | Default | Notes |
|---|---|---|
| `basemap` | `standard` | **New.** `standard`, `hybrid` or `satellite`. Synced on the web. |
| `mapStyle` | `charlotte` | `charlotte`, `chart`, `cupertino` or `mountain-view`. Synced on the web. |
| `poiStyle` | `badge` | `badge` or `glyph`. Synced on the web. |
| `hdRoads` | on | Synced on the web. |
| `terrain3d` | on | Device only on the web. |
| `buildings3d` | on | **New.** Device only. |
| `objects3d` | on | Device only. |
| `poiLabels`, `roadLabels`, `transitLabels`, `placeLabels` | on | Now persisted on iOS too. Synced on the web. |
| `indoorMaps` | on | Now persisted on iOS too. Synced on the web. |
| `satelliteImagery` | `DEFAULT_IMAGERY_STACK`: `default:imagery-usgs-naip`, `default:imagery-esri` | **New.** Read-only until the editor lands. Synced on the web. |

The other device-local state:

- `layer-appearances`: `{ groupId: appearanceId }`, stored
- the two visibility maps (above), stored
- map time: session only

**Coupling** (`map.service.ts` `toggle3dTerrain` and `toggle3dBuildings`):

- Turning terrain on also turns 3D buildings on.
- Turning 3D buildings off also turns terrain off.

## Drawing

### Basemaps (`buildCurrentStyle`)

| Basemap | Style |
|---|---|
| Standard | The exported `<style>-<flavor>-<poi>-<roads>` variant, as today |
| Hybrid | The exported `<style>-hybrid-<poi>-<roads>` variant (**new**, see *Dependencies*). Its labels always use the dark flavour and its sky the light one, whatever the app theme, because the ground is daytime photography. |
| Aerial | The exported `<style>-aerial` variant (**new**): sky, glyphs and sprite, with no vector layers |

For Hybrid and Aerial:

- Insert the imagery stack's raster layers **at the bottom** of the style before `setStyle`. The stack's bottom source draws first, so each source shows through wherever the ones above it have no tile (`imageryStyle`).
- 3D bridge decks and tunnels are off. `decksWanted` also requires `basemap == standard`, as the web's `objectsShown` does.
- Terrain and the projection still apply.
- Label groups apply to Hybrid's labels as they do on Standard. Indoor maps don't, since there are no indoor layers.

### Imagery stack

- `resolveImageryStack(satelliteImagery, availableImagery(layers, photorealistic: false))`.
- Imagery templates are layers of type `imagery`, with their tile URLs already resolved by the API.
- Photorealistic 3D sources are skipped.
- **Signed out**, the public defaults carry the imagery templates, so the default stack resolves to NAIP, plus Esri when the server has it configured.
- **When the stack resolves to nothing** (no defaults fetched yet and none cached, or no source available), Hybrid and Aerial are disabled in the picker. If either one is the stored basemap, the map draws Standard until a source resolves. The stored choice is never overwritten.

### Overlays

- **Source:** for every template layer in a drawn group, take its draw-ready configuration from the exported `overlays.json`, for the current flavour, keyed by template id. Don't use the API's Mapbox-format configuration. That keeps `mapboxLayerToMaplibreLayer` and the street-view paint in one place.
- **Placeholders:** substitute `{PROXY_URL}` (`<server>/proxy`), `{SERVER_URL}` and `{YESTERDAY}` the way `resolveProxyUrls` does.
- **Position:** insert each layer before the style's anchor for its `slot`. The anchors come from the variant's `metadata["parchment:slots"]`, which is new. A layer with no slot goes on top.
- **Order:** add the layers in the order the API lists the templates.
- **Visibility:** set to the layer's effective visibility when added. Toggling sets the layout `visibility` (`toggleLayerVisibility`).
- **Sources:** two layers can share one source, for example the time zones. Add the source only if it's missing.
- **When to re-apply:** after every style load (theme, basemap, style or server change).

### Day & night (`daynight-layer.service.ts`, `lib/map-daynight`, `lib/map/lighting/sun-position.ts`)

- **Port** `subSolarPoint` and `renderDayNightCanvas` (720 × 360, Web Mercator rows, the same colour bands) as pure functions. Test them against the web's `daynight-canvas.test.ts` and `sun-position` cases.
- **Draw** the image as an `image` source `daynight`, with corners at ±180° and ±85.0511287798066°. It's a raster layer `daynight-overlay` with `raster-fade-duration` 0 and `raster-opacity` from `dayNightOpacity`.
  - The web passes `globe: true` when the globe sky lights the dark side. The apps have no globe sky yet (B7), so they pass `false`.
  - Attribution: `NIGHT_LIGHTS_ATTRIBUTION`.
- **Redraws:**
  - once a minute while the time is live
  - when the map time changes, debounced by 80 ms
  - never while the layer is hidden or the map is moving: mark the image stale and redraw on the next show or when the map comes to rest

### Labels, POIs, 3D buildings and indoor

These already apply after style load, from `layer-groups.json` and `controls.json`. Each one now also follows its setting at runtime, without a style reload:

- **Labels and indoor:** set `visibility` on the group's layers.
- **3D buildings:** set the `controls.buildings3d` on/off paint on `controls.buildings3d.layer`.
- **Android:** apply `layer-groups.json` → `basemap` groups too, as iOS does, driven by the group's `basemapGroup`.

## Settings → Appearance

Below the existing Theme section, in the web's order:

**Map configuration** (`settings.mapSettings.configuration.title`). One switch per row:

| Key | Setting |
|---|---|
| `…3dBuildings` | `buildings3d` |
| `…3dObjects` | `objects3d` |
| `…3dTerrain` | `terrain3d`, with an `…experimental` tag |
| `…hdRoads` | `hdRoads`, with an `…experimental` tag |
| `…indoorMaps` | `indoorMaps`, with `…indoorMapsDescription` as its description |
| `…poiLabels` | `poiLabels` |
| `…roadLabels` | `roadLabels` |
| `…transitLabels` | `transitLabels` |
| `…placeLabels` | `placeLabels` |

**Style** (`settings.mapSettings.style.title`):

- **Map style** (`…style.mapStyle`): a menu of the four styles by their proper names: Charlotte, Parchment (`chart`), Cupertino and Mountain View. These are `MAP_STYLE_NAMES` and aren't translated.
- **Place icons** (`…style.poiStyle`): `…poiStyleBadge` or `…poiStyleGlyph`.

Every change reloads or restyles the map as the layers sheet does. The POIs and Labels rows and these switches stay in step, because they read the same settings.

**Row icons** (chrome):

| Row | iOS | Android |
|---|---|---|
| 3D buildings | `building.2` | `domain` |
| 3D trees and street furniture | `tree` | `park` |
| 3D terrain | `mountain.2` | `landscape` |
| Lanes and crosswalks | `road.lanes` | `add_road` |
| Indoor maps | `door.left.hand.open` | `door_open` |
| POI labels | `info.circle` | `info` |
| Road labels | `signpost.right` | `signpost` |
| Transit labels | `tram` | `train` |
| Place labels | `mappin` | `location_on` |
| Map style | `map` | `map` |
| Place icons | `mappin.and.ellipse` | `pin_drop` |

## Copy

Both apps reuse the web's keys. iOS uses them verbatim in `Localizable.xcstrings`. Android names a new string after its key, with `.` → `_` (`layers.selector.tabs.map` → `layers_selector_tabs_map`), and keeps the strings that already exist: `map_layers` = `layers.title`, and `appearance_theme_*`. English and Spanish come from `web/src/lib/i18n/en-US.json` and `es-ES.json`. All keys below exist in both, except the three marked new.

| Key | English |
|---|---|
| `layers.title` | Layers |
| `layers.selector.tabs.map` / `.collections` / `.canvases` | Map / Collections / Canvases |
| `layers.selector.baseMap` | Base map |
| `layers.selector.basemaps.standard` / `.hybrid` / `.aerial` | Standard / Hybrid / Aerial: **new keys**, see *Dependencies* |
| `layers.selector.switchBasemap` | Switch to {name} |
| `layers.selector.overlays` | Overlays |
| `layers.selector.pois` | Points of interest |
| `layers.selector.labels` | Labels |
| `layers.selector.emptyCollections.title` / `.description` | No saved places yet / Collections with saved places will appear here. |
| `canvases.empty.title` / `.description` | No canvases yet / A canvas is your own map — stack imagery, data and saved places, then switch it on over the basemap. |
| `layers.appearances.cycling.infrastructure` / `.comfort` / `.stressful` / `.comfortable` | Infrastructure / Comfort / Stressful / Comfortable |
| `layers.appearances.transit.live` / `.fullService` | Live / Full service |
| `layers.transit.rail` / `.bus` / `.ferry` / `.other` | Rail / Bus / Ferry / Other |
| `layers.time.title` / `.now` | Time / Now |
| `settings.mapSettings.configuration.title` | Map configuration |
| `…configuration.3dBuildings` / `.3dObjects` / `.3dTerrain` | 3D buildings / 3D trees and street furniture / 3D terrain |
| `…configuration.hdRoads` / `.experimental` | Lanes and crosswalks / Experimental |
| `…configuration.indoorMaps` / `.indoorMapsDescription` | Indoor maps / Show floor plans for airports, malls and stadiums, with a floor selector. Requires the standard basemap. |
| `…configuration.poiLabels` / `.roadLabels` / `.transitLabels` / `.placeLabels` | POI labels / Road labels / Transit labels / Place labels |
| `settings.mapSettings.style.title` / `.mapStyle` / `.poiStyle` | Style / Map style / Place icons |
| `…style.poiStyleBadge` / `.poiStyleGlyph` | Colored badges / Icons only |

These are used by the deferred Library content and aren't needed yet: `layers.selector.recentPlaces`, `.savedPlaces`, `.showCanvases`, `.placeCount` and `.canvasItemCount`.

## Components

### iOS

- **Sheet:** a native sheet with `presentationDetents([.height(fitted), .large])`.
  - Use `presentationBackgroundInteraction(.enabled(upThrough: fitted))` so the map stays live, as the content sheet does in 02.
  - The sheet has its own Liquid Glass background; don't add a material.
  - Close is the system close button in the toolbar.
  - HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials).
- **Tabs:** a segmented `Picker` pinned under the grabber. Three short labels fit a phone. Counts are left off the segments (see *Platform differences*). HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Base map:** three equal tiles in a `Grid`, using `.isSelected` and a button trait. This is the same pattern as Maps' own map-mode picker.
  - Icons: Standard `map`, Hybrid `square.2.layers.3d`, Aerial `globe.americas.fill`.
  - HIG: [Maps](https://developer.apple.com/design/human-interface-guidelines/maps).
- **Overlays:** an inset grouped `List` section.
  - Each row has a trailing `Toggle`. The row's tap target expands it.
  - Options are an indented row under it, revealed with the system disclosure animation.
  - HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles), [Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls).
- **Appearance tiles:** like the base map tiles, with the preview drawn by a SwiftUI `Canvas`.
- **Transit chips:** `Toggle` with `.toggleStyle(.button)` and `.buttonBorderShape(.capsule)`. HIG: [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons).
- **Map time:**
  - The day strip is a segmented `Picker` of seven letters.
  - A `Slider` with `step: 5`.
  - **Now** is a capsule toggle button with `dot.radiowaves.left.and.right`.
  - HIG: [Sliders](https://developer.apple.com/design/human-interface-guidelines/sliders).
- **Empty states:** `ContentUnavailableView`.
- **Settings:** `Form` sections with `Toggle` rows. Map style and Place icons are `Picker`s in `.menu` style. HIG: [Settings](https://developer.apple.com/design/human-interface-guidelines/settings), [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers).
- **Icons:** chrome icons are [SF Symbols](https://developer.apple.com/design/human-interface-guidelines/sf-symbols); layer icons are ported Lucide.
  - Extend `ItemIcon` to take a Lucide name, through `LucideIcon`, rather than adding a second icon view.

### Android

- **Sheet:** a standard (non-modal) bottom sheet stacked like `ContentSheet`, with a drag handle. It has two detents, fitted and expanded, plus a close icon button.
  - Back closes it, with predictive back.
  - M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Tabs:** `PrimaryTabRow` with three fixed tabs. A count shows as a `Badge` when non-zero. M3: [Tabs](https://m3.material.io/components/tabs/overview), [Badges](https://m3.material.io/components/badges/overview).
- **Base map:** three equal `OutlinedCard`s with `selectable(role = Role.RadioButton)`.
  - The selected card uses `secondaryContainer` with a primary outline.
  - Icons: `map`, `layers` and `satellite_alt`.
  - M3: [Cards](https://m3.material.io/components/cards/overview).
- **Overlays:** `ListItem`s in a rounded surface.
  - Leading: an expand chevron (`chevron_right`, rotating), then the icon.
  - Trailing: `Switch`.
  - M3: [Lists](https://m3.material.io/components/lists/overview), [Switch](https://m3.material.io/components/switch/overview).
- **Appearance tiles:** the same selectable cards as the base map, with the preview drawn on a `Canvas`.
- **Transit chips:** `FilterChip`s in a `FlowRow`. M3: [Chips](https://m3.material.io/components/chips/overview).
- **Map time:**
  - The day strip is a connected single-select `ButtonGroup` of seven (M3 Expressive).
  - A `Slider` with `steps` for 5-minute stops.
  - **Now** is a `FilterChip` with `sensors`.
  - M3: [Button groups](https://m3.material.io/components/button-groups/overview), [Sliders](https://m3.material.io/components/sliders/overview).
- **Settings:** `SettingsSection` rows with a trailing `Switch`. Map style and Place icons use an exposed dropdown menu. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Icons:** chrome icons are [Material Symbols](https://fonts.google.com/icons); layer icons are ported Lucide.

## Dependencies (outside the apps)

1. **Style export** (`web/scripts/export-map-styles.ts`). None of these exist today: `manifest.json` lists only the 32 Standard variants, and `controls.json` has none of the keys below.
   - **Hybrid variants:** `<style>-hybrid-<poi>-<roads>`, from `buildSatelliteStyle({ hybrid: true, imagery: [] })`, with the `<style>-dark` sprite.
   - **Aerial variants:** `<style>-aerial`, from `buildSatelliteStyle({ hybrid: false, imagery: [] })`.
   - **`overlays.<hash>.json`:**
     - Every default template layer, converted with `mapboxLayerToMaplibreLayer` and `themedStreetViewLayer`, under `{ light: {…}, dark: {…} }` and keyed by template id.
     - `{PROXY_URL}`, `{SERVER_URL}` and `{YESTERDAY}` stay as placeholders.
     - Street imagery is painted with each flavour's default primary.
     - The overlays' images are baked into the sprites.
   - **`metadata["parchment:slots"]` in every variant:** the before-layer id for each slot that `layer-slots.ts` resolves (`bottom`, `middle`, `top`, `poi`, `grade`, `bridge` and `tunnel`).
   - **New keys in `controls.json`:**
     - `layerAppearances`: `LAYER_APPEARANCES` with the colours resolved, plus the preview `paths`. Move `PATHS` out of `LayerAppearancePicker.vue` into `lib/layers/layer-appearances.ts` so it can be exported.
     - `temporalLayers`: `TEMPORAL_LAYERS`.
   - **Style names in the manifest:** `styleNames`, from `MAP_STYLE_NAMES`, so the apps don't keep their own table.
2. **Web i18n:** add `layers.selector.basemaps.standard`, `.hybrid` and `.aerial` to `en-US.json` and `es-ES.json`. Use them in `basemap-options.ts`, which hard-codes English today.
3. **Rebuild the app bundles** after the export changes: the iOS pre-build script and the Android `mergeAssets` task.

## Acceptance checks

1. **Signed out:** the Map tab shows the base map picker and only POIs and Labels. Hybrid and Aerial draw the public imagery. Collections and Canvases show their empty states.
2. **Signed in as admin** (`bun run dev:sign-in`): the Overlays list matches the web's at the same account, in the same order. It leaves out only the rows this spec defers. With `--all-layers`, it matches exactly.
3. **Cycling:**
   - Turning Cycling on expands it, shows Infrastructure selected, and draws the green lane surface and the cycle network.
   - Choosing Comfort swaps the network for the suitability colours and shows the legend.
   - Collapsing it shows "Comfort" beside the name.
   - Turning it off removes both appearances, and the green surface goes with them.
   - Relaunching restores the appearance and the switch.
4. **Day & night:**
   - Turning it on draws the terminator at the current time and shows the Time section.
   - Dragging the slider moves the terminator.
   - Now returns to live.
   - Turning the layer off hides Time.
   - Relaunching starts live.
5. **Basemaps:** at Charlotte uptown, z15:
   - Hybrid shows NAIP imagery with dark-flavour labels, in both themes.
   - Aerial shows the imagery only.
   - Standard comes back with decks, tunnels and 3D buildings.
   - Each one matches the web reference.
6. **Labels row:** it turns road and place labels off together, leaves transit labels alone, and stays in step with the Settings switches.
7. **Settings:**
   - Map style and Place icons swap the variant.
   - Lanes and crosswalks swaps `hd` and `sd`.
   - 3D buildings off also turns terrain off. Terrain on also turns buildings on.
   - Indoor maps hides the indoor layers.
   - None of these lose the overlays that are on.
8. **Server switch:** overlays re-fetch and draw from the new server's proxy.
9. **Offline launch with a warm cache:** the overlays list and the chosen overlays come back without the network.
10. **Unit tests** cover:
    - template membership, projection, the integration filter, archive and tree (ported web fixtures)
    - `resolveAppearance` and `appearanceGroupVisibility`
    - `activeTemporalLayerIds` and `dateAtDaySlot`
    - `classVisibilityFor`
    - the imagery stack and the empty-stack fallback
    - placeholder substitution in overlays
    - slot anchoring
    - `subSolarPoint` and the day/night bands

## Screenshots

Phone portrait, the sheet at its fitted height unless noted. For the web references, use mobile width (390 × 844) and the same account, and open the sheet by tapping the Layers control on `/`. iOS opens it at launch with `--layers <tab>`, and `--expand <groupId>` expands a row. Android takes the same launch arguments.

| Name | State | Web reference |
|---|---|---|
| `light-layers-map-signed-out` | Map tab, signed out | `/` |
| `light-layers-map` | Map tab, admin, everything off | `/` |
| `dark-layers-map` | as above, dark | `/` |
| `light-layers-cycling-infrastructure` | Cycling on and expanded, Infrastructure, map visible above | `/` |
| `light-layers-cycling-comfort` | Cycling expanded, Comfort with legend | `/` |
| `dark-layers-cycling-comfort` | as above, dark | `/` |
| `light-layers-time` | Day & night on, Time section, fixed time | `/` |
| `light-layers-transit-expanded` | `--all-layers`, Transit expanded with Live and filter chips | `/` |
| `light-layers-collections` | Collections tab, empty | `/` |
| `light-layers-canvases` | Canvases tab, empty | `/` |
| `light-layers-full` | Map tab at full height | `/` |
| `light-basemap-hybrid` / `dark-basemap-hybrid` | Hybrid, uptown (apps: `--camera 35.2271,-80.8431,15`) | `/`, camera moved to the same spot |
| `light-basemap-aerial` | Aerial, uptown | as above |
| `light-appearance-map` / `dark-appearance-map` | Settings → Appearance, scrolled to Map configuration and Style | `/settings/appearance` |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Tab counts (iOS):** segmented controls hold short text, so a count isn't added to the segment. It doesn't matter until Library fills the tabs; then the counts show in each tab's master row. Android shows them as badges, as the web does.
- **Sheet close (both):** the web's sheet has a close button and a drag handle. iOS uses the system close button and the grabber. Android uses the drag handle, a close icon button and predictive back.
- **Day strip:** iOS uses a segmented control and Android a connected button group, each platform's single-choice control for a short row.
- **iOS: overlays list.** The Overlays section is drawn as an inset grouped card in a `ScrollView` rather than a `List`, because a `List` can't report its content height and the sheet's fitted detent is measured from it.
- **Overlays are added at runtime (both).** Since `…-terrain.19` the engine adds layers and sources from style-spec JSON on a loaded map (see the native `FORK.md`, *Runtime style JSON*). After each style load (iOS `didFinishLoading`, Android `loadedStyle`), add each drawn overlay's sources with `addSource(identifier:json:)` / `addSourceFromJson` and its layers with `addLayer(json:below:)` / `addLayerFromJson` below its slot anchor (the first layer of the next slot), from the same `overlays.json` entries. When the drawn set changes (a refreshed template set, a server switch), remove the stale layers, then their sources, and add the new ones; don't reload the style. Switches still set `visibility` in place. In debug builds, assert on the returned error: a failure means the exported JSON doesn't parse in Native.
- **iOS: overlays still go into the style JSON** today: the drawn overlays and the imagery stack are inserted before the style loads, and a change to the drawn set reloads the style. Move to the runtime calls above.
- **iOS: transit chips are text only**, as the web draws them; the Lucide icons in the chip table aren't shown on either.
- **iOS: debug launch arguments.** Besides `--layers`, `--expand` and `--all-layers`, `--map-time <day>,<minutes>` fixes the map time for the `light-layers-time` shot, and `--sheet full` with `--layers` opens the selector at full height.
- **Android: overlays still go into the style JSON** today, as on iOS: the overlays, the imagery stack and the day/night layer are inserted before `setStyle`; switches, labels, indoor, basemap groups and 3D buildings then change in place. Move the overlays and the imagery stack to the runtime calls above; the day/night source stays in the built style (next item).
- **Android: day/night attribution.** An `ImageSource` can't take an attribution at runtime, so the day/night source is part of the built style, loading a PNG written to the cache just before; redraws then go to the source with `setImage`.
- **Android: signed out.** The Android shell shows the sign-in screen without a session, so the signed-out sheet is reached with a session whose server can't be reached; the sheet then shows exactly the signed-out state. Until the user loads, the app fetches the public defaults and `/integrations/configured` (unless it has this server's cached), so Hybrid and Aerial draw the public imagery there too.
- **Android: Map style and Place icons** use an `ExposedDropdownMenuBox` anchor with a `DropdownMenu`, since the box's own `ExposedDropdownMenu` doesn't resolve in Material 3 1.5.0. The Experimental tag is a small secondary-container badge beside the row title.
- **Android: debug launch extras.** Besides `layers <tab>`, `expand` and `all-layers`: `layers <tab>:full` opens at full height, and `layer-on`, `layer-appearance <group>=<id>`, `map-time <day>,<minutes>` and `basemap` set layer state as taps would (`scripts/preview.sh --layer-on …`).
- **Sheet title.** iOS shows `layers.title` as the sheet's navigation title, as [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets) suggests; the Android bottom sheet has no title, as on the web, and its tab row comes first.
- **iOS: signed out.** As on Android, the shell shows the sign-in screen without a session, so `light-layers-map-signed-out` is shot with a session against a server that serves the signed-out defaults (imagery only) and no state.
- **Android: overlays and the imagery stack are added at runtime** (from `…-terrain.19`), replacing the splice above. After each style load `AddedLayers.sync` adds them with `addSourceFromJson` / `addLayerFromJson`, each overlay below the next one sharing its slot anchor (so the API's order holds however they arrive) and the imagery under the style's bottom layer, always visible. A change to the drawn set removes the stale layers, then the sources nothing drawn names, and adds the new ones; switching an overlay only sets `visibility`. Only Day & night stays in the built style, so drawing it or not still rebuilds. A returned error crashes debug builds and is logged under `RuntimeLayers` in release.

## Known gaps

- **Day & night on the globe:** the apps draw the overlay from z0, because the globe sky that lights the dark side on the web (`GlobeSky`) isn't ported (B7). The engine has the globe sky since `…-terrain.16`; switch to `dayNightOpacity(true)` with the globe in the apps (see the native `FORK.md`, Globe).
- **POIs while results show:** the web hides basemap POIs while search results or an open collection have the map (`effectivePoiLabels`). This lands with Search and Library.

## Open questions

1. **Integration gating.** Settled: a layer is available when its integration is configured on the server, whatever the user's role. The web filters by `/integrations/configured` rather than the settings list `/integrations/available`, so every user gets Cycling, Transit, Street imagery and Esri. Settings is unchanged.
2. **Hybrid and Aerial signed out.** Settled: `/library/layers/defaults` is public, and signed out it serves the imagery templates, so Hybrid and Aerial draw the public sources. The web fetches them at launch and after sign-out.
3. **Master switch or cascade?** Settled: a group switch turns every child on or off, as the code does. The web's comment now says so.
4. **Untranslated names.**
   - Base map names are English literals in `basemap-options.ts`. Dependency 2 adds keys.
   - Group and layer names come from the server templates in English only, so Spanish users see "Cycling" and "Day & Night".
5. **Labels row:** it is on while *either* road or place labels are on. With one off, the row reads as on but only shows half. Should it be on only when both are?
6. **Cache on sign-out:** the web never calls `layersStore.clearCache()`, so the defaults and the default state of a signed-out user stay in `localStorage`. The apps clear them; the web probably should too.
7. **Monday-first day strip:** the strip always starts on Monday (the Portolan masks' order), even in locales whose week starts on Sunday. Fine to keep?
