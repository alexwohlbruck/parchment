# 10 · Place detail

Tapping a place on the map, or opening a place link, shows the place in the content sheet: its name and type, whether it's open, the actions, its photos and its details, while the map pins and frames it. This is the first phase of three:

| Phase | Spec | What it adds |
|---|---|---|
| **10** | this file | Opening a place, the map selection, the header, actions, chips, gallery, details and sources |
| 10b | [10b-place-widgets](10b-place-widgets.md) | The tab bar, the server's widgets (related places, OSM details, bike share), Find nearby, See all brand, what3words, the off-screen pin hint and the read-only Reviews tab |
| 10c | [10c-place-booking](10c-place-booking.md) | Booking and hotel prices, writing reviews through Mangrove, and correcting business listings |

Each phase ships on its own. This one clones:

- `web/src/views/place/Place.vue`
- `components/place/PlacePanel.vue` (everything outside the tabs, which 10b adds)
- `components/place/header/`: `PlaceHeader.vue` and `PlaceActions.vue`
- `components/place/details/`: `DetailsList.vue`, `DetailItem.vue`, `DetailActions.vue`, `DetailDisclosure.vue`, `PlaceSection.vue` and `PlaceDisplayChips.vue`
- `components/place/gallery/PlaceGallery.vue`, `components/place/sources/PlaceSources.vue`, `components/place/card/PlaceCategoryIcon.vue` and `components/place/display-chip-icons.ts`
- `services/place/place.service.ts` (fetch, cache and seed), `place-cache.ts` and `place-colors.ts`
- `stores/place/place.store.ts` and `category-palette.store.ts`
- `lib/place/`: `place-hours.ts`, `address-lines.ts`, `place-details.ts`, `place-photos.ts`, `place-route.ts`, `poi-place.ts`, `place-geometry-geojson.ts` and `place-camera.ts`
- `lib/map/interaction/osm-feature-id.ts` (`parsePlanetilerOsmId`)
- in `services/map/`: the POI click path (`maplibre-strategy.ts` `setupPoiHandlers`, `map-strategy.ts` `dispatchPoiClick`, `map.service.ts` `bindMapEvents`), `addMarker`, `flyTo`, `fitBounds` and `services/layers/features/place-polygon-layer.service.ts`
- `types/place.types.ts` and the server types it re-exports (`server/src/types/place.types.ts`, `place-widget.types.ts`)

## Scope

**In this feature:**

1. Opening a place from every place route, and from a tap on a basemap POI.
2. Loading: a seeded first paint, the details request, and a cache.
3. The map: the selected-place pin, the outline of an area or line, and the camera framing, all cleared on close.
4. The sheet: the place view in the content sheet, with a peek height that fits the header and actions.
5. The panel: header, actions, display chips, gallery with a full-screen viewer, details, and the sources footer.
6. Loading and failure states.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The tab bar, widgets, Find nearby, See all brand, what3words, the off-screen pin hint, the Reviews tab | 10b | Separate data path (`/places/widgets/:type`) and a shared `PlaceCard` port |
| Booking, review writing, listings | 10c | |
| The Save button, "Saved in" chips, and recording the place in Recents | Library | Bookmarks, collections and recents are end-to-end encrypted user data. The web's Save button opens the collection picker, which is Library UI. |
| Visits on this place (`PlaceVisitHistoryWidget`) | Timeline | Encrypted location history |
| Transit departures and the station line bullets in the header | Transit | `PlaceTransitCard` and the departure board are about 1,300 lines of their own, plus Portolan bullets |
| "Ask about this place" in the More menu, and the "Not on the map yet" card (`UnmappedPlaceCard`) | Ask | Both belong to Ask; 02 hides Ask for now. The card only appears on places Ask found on the web (`place.unmapped`). |
| Travel time on the Directions button | Directions | Needs the directions store, mode estimates and the premium navigation check. Until then the button reads "Directions". |
| Opening with no connection from a saved area | Offline maps | `seedPlaceFromOffline` reads the offline package |
| Right-click / long-press menu with "What's here" and a dropped pin | Map context menu | Its own feature. `/place/coords/:lat/:lng` already opens through `--url`. |
| The floating street imagery thumbnail over the map (`showStreetPeek`) | Street view | |
| Command palette commands (`useContextualCommands`) | Not planned | Desktop-only on the web |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Place routes | `AppRoute.place(type:id:)`, `placeProvider`, `placeLocation`, `placeCoords`, parsed by `lib/router/RouteParser.swift` | `Route.Place`, `PlaceProvider`, `PlaceLocation`, `PlaceCoords`, parsed by `lib/router/RoutePath.kt` |
| Place view | `views/place/PlaceView.swift`, a placeholder | `views/place/Place.kt`, a placeholder |
| Content sheet | `components/sheet/ContentSheet.swift`, detents 125 / half / full from `SheetMeta` | `components/sheet/ContentSheet.kt` over `BottomSheet.kt`, `SheetMeta(peekDp = 125, half = 0.5f)` |
| Map taps | none | none |
| Runtime GeoJSON sources, symbol layers, markers | none (only image and DEM sources) | none |
| Camera | `MapEngine.resetNorth`, `locate`, `setBottomPadding`; no fly-to or fit-bounds | `resetNorth`, `followUserLocation`; no fly-to or fit-bounds |
| Remote images | SwiftUI `AsyncImage` in `ItemIcon` only; no cache | Coil 3 (`Avatar.kt`, `ItemIcon.kt`) |
| `ItemIcon` (09a) | done, Lucide and Maki | done, Lucide and Maki |
| API client | `lib/api/ApiClient.swift`, bearer token, no response cache | `lib/api/ApiClient.kt`, bearer token, no response cache |
| Place i18n | `place.title` only | `place_title` only |

**New in both apps:** the place types, service, cache and store; the POI tap; the selected-place pin and outline; fly-to and fit-bounds; the measured peek height; the place panel and its components; a remote image view with a cache (iOS); and the ports of the `lib/place` functions listed above.

## Opening a place

### Routes

All four web paths open the same place view (`router/routes/map-routes.ts`). The apps parse them already.

| Path | Request | Seed id |
|---|---|---|
| `/place/:type/:id` (`node`, `way`, `relation`) | `GET /places/details?source=osm&id=<type>/<id>` | `osm/<type>/<id>` |
| `/place/provider/:provider/:placeId` | `?source=<provider>&id=<placeId>` | `<provider>/<placeId>` |
| `/place/location/:name/:lat/:lng` | `?name=<name>&lat=&lng=` | none |
| `/place/coords/:lat/:lng` | `?lat=&lng=` | `coords/<lat>/<lng>` |

- `pelias` provider routes always seed from the current place with id `pelias/<placeId>`, then fetch, and keep the seed if the fetch fails (`Place.vue` case 2).
- A place id maps back to a route with `getPlaceRoute` (`lib/place/place-route.ts`). Port it with `place-route.test.ts`: later features (Search, Library) open places through it.
- Changing only the query (10b's `?tab=`) must not reload the place. Reload only when the path changes.

### Tapping a POI on the map

1. **Which layers.** The clickable layers are `layerGroups.poi` in `web/src/lib/map-style/layer-groups.ts`: the POI dots, building and campus labels, and every symbol layer on the `poi`, `housenumber`, `aerodrome_label` and `mountain_peak` source layers. Not `detailLabels` (golf holes and pins, disc-golf baskets, ski pistes), which hide with the POI labels but aren't places. The apps read the ids from the style export (see *Dependencies*) and skip ids missing from the current style.
2. **Recognising a tap.** A single tap that isn't the first half of a double tap. Double-tap zoom must keep working: the place opens only once the double-tap window has passed (the web waits 500 ms within 30 px; use the platform's own double-tap failure instead).
3. **Hit test.** Query the clickable layers around the tap point and take the first (topmost) feature. See *Platform differences* for the hit box.
4. **Decode the id** with `parsePlanetilerOsmId`: the feature id is `osm_id × 10 + code`, where 1 = node, 2 = way, 3 = relation. Any other code, a non-number or an id ≤ 0 means nothing happens. Port it with its cases.
5. **Seed and open** (`poiPartialPlace`, `lib/place/poi-place.ts`): a partial place with id `osm/<type>/<osmId>`, `externalIds.osm = <type>/<osmId>`, `name` from the feature's `name` property, a point geometry, and `placeType` `poi` (hidden by the header). Then push `/place/<type>/<osmId>`. The panel shows the name and the pin straight away.
   - **Pin position:** the web seeds the geometry at the tap point, so the pin jumps when the real centre arrives. The apps seed at the feature's own coordinate when it's a point, and at the tap point otherwise. See *Open questions*.
6. **Taps on empty map** do nothing: no place opens, and an open place stays open.
7. **Taps while a place is open** push the new place on top, so back returns to the previous one. Tapping the place that is already open does nothing.
8. **Haptics:** none, as on the web.

## Loading

### Seeding the first paint (`seedPlaceFromLocal`, `setPartialPlace`)

Before the request, show what the app already knows, in this order:

1. The current place, when it has the same id and a geometry (a POI tap, or coming back to the same place).
2. For `coords/` ids: a synthesised place named `<lat>, <lng>` with `placeType` `Coordinates` and a point geometry.
3. Otherwise nothing: the panel shows the loading state.

The web also seeds from search results, bookmarks and recents. Search, Library and Recents add those sources when they land; keep the seed a list of lookups so they slot in.

When a seed exists, place the pin and frame the camera from it immediately. When the fetched place arrives, place and frame again only if it differs from the seed.

### The request (`fetchPlaceWithCache`)

- **Cache:** an in-memory LRU of 50 places (`place-cache.ts`). Each entry is keyed by its request parameters, sorted (`buildPlaceCacheKey`: `id=node/123&source=osm`), and also indexed by `place.id`. An entry is stale after 10 minutes. Port it with `place-cache.test.ts`.
- **Hit:** show the cached place, clear loading, and if stale refetch in the background. A background failure is silent and keeps what's shown.
- **Miss:** show the loading state and fetch. On success, cache and show it.
- **In flight:** a second request for the same key joins the first.
- **Superseded:** opening another place cancels the previous request.
- **Failure:** if a seed was shown, keep it (the panel stays usable, with no details). Otherwise show *Unavailable*.
- **Clear the cache** on sign-out and on server change, since places carry the user's bookmark state and server URLs (Google photos are proxied through `<server>/places/photos/google/<ref>`).

## The map

### Selected-place pin (`handlePlaceResult`, `addMarker`)

- One pin, id `selected-poi`, at `geometry.center`. It replaces any previous pin.
- It is the stock MapLibre GL JS marker: a 27 × 41 teardrop, anchored at its bottom tip, filled `#2563eb` (`SELECTED_MARKER_COLOR`), with a white inner dot and a soft shadow. Draw the same shape on both platforms from one exported image (see *Dependencies*), as a symbol on a GeoJSON source above every other layer, with `icon-allow-overlap` and `icon-ignore-placement` on.
- It doesn't hide or highlight the basemap's own icon for the place, as on the web.

### Outline (`place-polygon-layer.service.ts`, `createGeometryGeoJSON`)

- Port `createGeometryGeoJSON` (`lib/place/place-geometry-geojson.ts`) with `place-geometry-geojson.test.ts`. It turns `nodes`, `rings` or `polygons` into a GeoJSON feature, closing rings.
- **Source** `place-polygon-source-internal`, a GeoJSON source.
- **Fill** `place-polygon-fill-internal`: polygons and multipolygons only, the accent colour (09b) at 0.08 opacity, `fill-emissive-strength` 1, in the `middle` slot.
- **Stroke** `place-polygon-stroke-internal`: every geometry, the accent at 0.75 opacity, round joins and caps, width interpolated linearly by zoom (z10 0.2, z18 3, z21 6), `line-emissive-strength` 1, in the `top` slot.
- Shown only for polygon, multipolygon and linestring geometry with coordinates; points draw no outline.
- **Clear** at the start of every load, and on close.
- **Style reloads** (theme, basemap or style change) re-add both layers and replay the current place. An accent change repaints them.

### Camera (`framePlace`, `lib/place/place-camera.ts`)

- **Area or line with `bounds`** (`polygon`, `multipolygon`, `linestring`): fit the bounds over 1,200 ms with ease-out-quad (`t × (2 − t)`), max zoom 19.
  - Padding is the obstruction plus a margin on each side: 5 % of the map's width left and right, 8 % of its height top and bottom, each clamped to 16–100 pt (`calculateFitPadding`, `lib/map/camera/map-padding.ts`). Port it with its tests.
  - The bottom obstruction is the content sheet at its **opening** height (half), not wherever it is mid-animation. The web re-fits until the sheet settles; frame once against the settled height instead.
- **Anything else:** fly to the centre at zoom 17 for a point (`PLACE_POINT_ZOOM`), 16 otherwise (`PLACE_AREA_ZOOM`), offset so the centre lands in the middle of the map area left visible above the sheet. Keep the current bearing and pitch.
- **No geometry:** the camera doesn't move.

### Closing

Leaving the place view (back, close, swipe away, or opening another route) removes the pin and the outline. Going back to a previous place re-runs its load from the cache, which restores both.

## Sheet

- **Container:** the content sheet (02). Default heights, opening at half.
- **Peek:** the web measures its peek height (`dynamic-peek`, `useSheetPeek`): the place view's peek is the bottom of the header and actions block, plus the drag handle, the sheet chrome and the bottom safe area. It's at least 24 pt below the half height. Recompute it when the header's height changes (logo loads, description expands). This replaces the fixed 125 for the place view only; other views keep 125 until they opt in.
- **Header chrome:** the sheet's back and close buttons (02). The place's name is the panel's own heading, not the navigation title, so the category line can sit above it as on the web. See *Components* for the title once it scrolls away.
- **Dismiss:** swiping away returns to the map, as in 02.

## Panel

Top to bottom (`PlacePanel.vue`):

1. Header *(in the peek)*
2. Actions *(in the peek)*
3. Display chips
4. While loading: skeletons. Otherwise:
5. Gallery
6. Details
7. Sources

Content has 12 pt side insets; the gallery bleeds to the sheet's edges. Sections are 12 pt apart.

### Header (`PlaceHeader.vue`)

1. **Category line**, shown when the place has both a name and a type, or a type but no name:
   - **Icon:** `PlaceCategoryIcon`: an `ItemIcon` (09a), `xs` drawn at 20 pt, solid, circle, `customColor` = the category colour. Name and pack from `getSearchResultIconName` / `getSearchResultIconPack` (`lib/search/search-result.ts`): `place.icon.icon` and `place.icon.iconPack`, else Lucide `MapPin`.
   - **Type:** `placeType.value` in 12 pt semibold, in the category colour. Hidden when it's a geometry word: `Point`, `LineString`, `Polygon`, `MultiPolygon`, `Line`, `Area` or `poi`.
   - **Tap:** when `place.icon.presetId` is set, opens Search results with `categoryId` = the preset, `categoryName` = the type and `categoryIconCategory` = `place.icon.category`. Otherwise it isn't tappable.
   - **Rating:** when `ratings.rating` is set: a dot separator (if the type shows), a filled amber-400 star, the rating × 5 to one decimal, and `· <count>` when `reviewCount` > 0, formatted with grouping. 12 pt, secondary.
2. **Name row:**
   - **Logo:** the first photo with `isLogo`. A 48 pt tile, 8 pt corners, hairline border, white background, the image fitted inside. A shimmer while it loads; it fades in over 200 ms. If it fails, hide the tile (see *Open questions*).
   - **Name:** `name.value`, or the type when there is no name. 28 pt in the display face, line height 1.05, at most two lines.
3. **Open status** (`resolveOpeningStatus` and `describeOpeningStatus`, `lib/place/place-hours.ts`), shown when it resolves:
   - A 7 pt dot with a 3 pt halo at 18 %: forest-500 when open, coral-500 when not. No dot when permanently closed.
   - The status in 14 pt medium: forest-600 when open, coral-500 when not, secondary when permanently closed.
   - Then, in secondary text, each preceded by ` · `: the detail (`place.hours.closesAt`) and the distance from the user (`place.hours.distanceAway`).
   - The distance shows only when the app already has a location fix; the place view never asks for location permission.
4. **Time zone notice**, under the status when it isn't permanently closed: `place.hours.localTimeNotice` with the place's current time and its short UTC offset name, when the place's offset differs from the device's (`getTimezoneDifference`). 12 pt secondary.
5. **Description:** `description.value` in 14 pt secondary, relaxed leading.
   - Clamped to about 5 lines, with a fade at the bottom, when the full text is taller than 128 pt.
   - Then a 12 pt accent text button with a chevron: `place.header.showMore` / `place.header.showLess`.

**Category colours** come from `GET /search/categories/palette` (no auth): `[{ id, label, colors: { light, dark } }]`. Cache it for a week, start from `FALLBACK_PALETTE` (`stores/place/category-palette.store.ts`) and refresh in the background. An unknown category uses `default`. The colours are CSS strings (`#FF9933`, `hsl(30, 50%, 38%)`); parse them with the app's CSS colour parser from 09a.

**Opening hours** port as pure functions with `place-hours.test.ts` (the parts this phase uses: `getLocalDayAndTime`, `resolveOpeningStatus`, `describeOpeningStatus`, `openingStatusLine`, `formatRawHours` and `getTimezoneDifference`). The test clock and zone must be injectable. Times are formatted in the user's locale (see *Platform differences*).

**Distances** format like `useUnits().formatDistance`: metric below 1,000 m as whole metres, then km to one decimal; imperial below 528 ft as whole feet, then miles to one decimal.

### Actions (`PlaceActions.vue`)

One row: the primary button filling the width, then two square icon buttons.

| Button | Style | Shows when | Does |
|---|---|---|---|
| **Directions** (`directions.directions`), a down-to-dot arrow turned to point right | Filled, primary | Always | Opens Directions. The Directions feature makes this place the destination; until then it opens its placeholder. Disabled while the place has no geometry. |
| *Save* | | | Deferred to Library |
| **Share** (`general.share`) | Outlined icon | Always | The system share sheet with `<web origin><place path>` and the place's name as the title |
| **More** (`general.more`) | Outlined icon | Always | A menu, below |

**More menu** (`moreItems`):

1. **Plan route** (`directions.planRoute`): Directions with this place as the start (`directionsFrom`). Same placeholder rule as Directions.
2. *Ask about this place*: deferred to Ask.
3. **Suggest an edit** (`quickEdit.editPlace`): opens `quickEditElement(type, id)`. Only when `externalIds.osm` matches `node|way|relation/<n>`.

### Display chips (`PlaceDisplayChips.vue`)

- The server's `displayChips` without a `section` (diet chips go in Details). In a wrapping row, 6 pt apart.
- **Chip:** a 12 pt label after a 12 pt Lucide glyph, in a capsule with a hairline border. `negative` sentiment: no fill, secondary text. Otherwise a muted fill.
- **Icons:** `chip.icon` is a kebab-case Lucide name (`credit-card`, `paw-print`). Convert to PascalCase and resolve it through the ported Lucide table, as `resolveIconByName` does. An unknown name draws `Info` rather than 09a's `Folder`.
- **Tap:** when `searchId` is set, opens Search results with `categoryId` = `searchId` and `categoryName` = the chip's label. Otherwise the chip isn't a button. (The web looks the name up in its category store first; Search brings that store.)

### Loading and unavailable

- **Loading** (no cached place yet): below the chips, a 192 pt image skeleton bleeding to the edges, then three lines of text skeleton, then two shorter lines.
- **Unavailable** (no place and not loading), centred, with a `mappin.slash` / `location_off` icon:
  - `place.unavailable.title` and `place.unavailable.description`.
  - When the failure was the connection: `offline.emptyState.title`, `offline.emptyState.description`, a wifi-off icon, and a **Try again** button (`offline.retry`) that reloads the place. The web offers the button only in this case.

### Gallery (`PlaceGallery.vue`)

- **Photos:** `photos` without `isLogo`. Hidden when there are none.
- **Strip:** horizontal, 192 pt tall, each photo at its own aspect (width follows the image), 8 pt corners, a medium shadow, 8 pt apart, 12 pt inset at both ends, snapping each photo to the centre. Pressing scales a photo to 98.5 %.
- **Placeholder** while a photo loads: a shimmer. **Failed:** a muted tile with `place.gallery.failedToLoad`.
- **Accessibility label:** `place.gallery.viewPhoto` with `{n}` and `{total}`. The image's own description is `alt`, else the place name.
- **Viewer:** tapping opens a full-screen viewer on that photo:
  - swipe between photos, pinch and double-tap to zoom, drag down or the close button to dismiss
  - it opens from the tapped thumbnail and closes back into the current photo's thumbnail, scrolling the strip so that thumbnail is in view
  - previous and next have the labels `place.gallery.previousPhoto` / `place.gallery.nextPhoto`

### Details (`DetailsList.vue`)

Up to three cards, each 12 pt padded with 12 pt between rows. Every row has a 16 pt Lucide glyph in secondary colour, then its text.

**Card 1: contact.** Shown when the place has any of an address, phone, website, email or hours.

1. **Address** (`MapPin`), when `address` is set:
   - First line `getAddressDisplay`, second line `getAddressSecondary` (`lib/place/address-lines.ts`, port with its test).
   - With a geometry it's a **disclosure** (the chevron at the trailing end). Expanded, a muted inset panel lists:
     - **Coordinates** (`Globe`, `place.details.coordinates`): `lat, lng` to 6 decimals.
     - **Plus code** (`Plus`, `place.details.plusCode`): the Open Location Code at length 10.
     - *what3words* comes in 10b.
   - Without a geometry it's a plain row.
2. **Hours** (`Clock`), when `openingHours` is set:
   - **Title:** the status line (`openingStatusLine`) coloured by state: open and open 24/7 forest-500; opens later and temporarily closed compass-500; closed and permanently closed coral-500.
   - When the hours don't resolve, the title is the mapper's own text (`formatRawHours`), uncoloured.
   - **Disclosure** when there are regular hours and the place isn't permanently closed, with `place.hours.seeHours` as the subtitle. Expanded: seven rows Sunday to Saturday (`place.hours.days.<n>`), each `open – close` or `place.hours.closed`, with today in medium weight and the primary text colour (the rest secondary). Then the time zone notice when it applies.
   - Otherwise a plain row.
3. **Phone** (`Phone`): the number in accent colour. Tap calls it (`tel:`).
4. **Websites** (`Link`): one row per URL from `placeWebsites` (all `websites`, else `website`). Tap opens it in the in-app browser.
5. **Email** (`Mail`): tap composes (`mailto:`).

Link rows truncate to one line. Only `http`, `https`, `tel` and `mailto` links open (`safeHref`); anything else shows as plain text.

**Card 2: food.** Shown when there are cuisines or diet chips.

- **Cuisines** (`UtensilsCrossed`): `amenities.cuisine` through `parseCuisines` (split on `;`, underscores to spaces, first letter capitalised), as 12 pt semibold capsules in accent text on the accent at 10 %.
- **Diet chips:** `displayChips` with `section: diet`, drawn like the display chips with a muted fill. Indented under the cuisines when both show.

**Card 3: amenities.** Shown when any of these is set:

| Row | Glyph | Source | Text |
|---|---|---|---|
| Wi-Fi | `Wifi` | `internet_access` (not `no`) | `place.osmTags.labels.internet_access` over the `getWifiStatus` label. Then the network name and password, each with its label and a copy button. |
| Outdoor seating | `Trees` | `outdoor_seating` is `yes` | `place.details.outdoorSeating` |
| Wheelchair | `Accessibility` | `wheelchair` | `yes` → `…wheelchairAccessible`, anything else → `…notWheelchairAccessible` |
| Smoking | `Cigarette` | `smoking` | `no` → `…noSmoking`, `outside` → `…smokingOutside`, else `…smokingAllowed` |
| Restrooms | `Toilet` | `toilets` or `toilets:wheelchair` | `toilets:wheelchair` `yes` → `…wheelchairRestroom`, `toilets` `yes` → `…hasRestroom`, else `…noRestroom` |

**Row actions (`DetailActions.vue`).** The web reveals a copy button and a "View on OpenStreetMap" link on hover, which touch screens never see. The apps put both in each row's context menu (long press):

- **Copy:** the row's copy value, with a confirmation: `place.details.addressCopied` for the address, `place.details.hoursCopied` for hours, otherwise `place.osmTags.copiedMessage` with the row's label. The address copies `formatted` or `getFullAddress`. Hours copy the summary the web builds (`formatOpeningHours`): permanently or temporarily closed, open 24/7, or the raw text one rule per line.
- **View on OpenStreetMap** (`place.details.viewOnOpenStreetMap`): when the place has an `osm` source URL. On the address, coordinates and plus code rows, add `#map=19/<lat>/<lng>`.
- Rows without either action have no menu.

### Sources (`PlaceSources.vue`)

- A bordered 8 pt-corner box under everything, 12 pt secondary text: `place.sources.dataFrom` with `{sources}` filled by the source names.
- Names are 600 weight; a name with a safe URL is a link opening the in-app browser.
- Sources with no name are dropped and the rest de-duplicated by id. Separator: `, ` between names, and ` <place.sources.and> ` before the last.
- Hidden when no source has a name.

## Native design

Clone the web's **content and behaviour**, not its look. Each app presents the place the way its platform's own maps app does: Apple Maps' place card on iOS, Google Maps' place sheet on Android. This section overrides the visual parts of *Panel* and *Components*; the data, order of information, copy keys and behaviour stay as specified.

### iOS (Apple Maps place card)

- **Type:** system text styles only, with Dynamic Type. The name is `.title2.bold()` (`.largeTitle`-sized at full height is fine), in the system font. **No serif.**
- **Header:**
  - The name, then one secondary line: category · distance (· price level), with no category icon tile.
  - The open status follows on its own line in green or red with the closing or opening time, as Maps does.
  - Rating as SF Symbol stars with the count.
  - Close is the system close button in the sheet's toolbar (`Button(role: .close)`), not a custom circle.
- **Actions:** one row of equal-width buttons, each an SF Symbol over a short label: **Directions** (prominent, `.glassProminent`), then Call, Website and Share when the place has them, then More (`ellipsis`). Use `.buttonStyle(.glass)`, as Maps' action row does. Up to five buttons; any that don't fit go into More.
- **At a glance:** instead of web chips, a horizontal strip of columns separated by hairlines, as Maps shows Hours · Rating · Distance. Each column has a small caption header and a value. Amenity chips (Wi-Fi, restrooms, accessible) become rows in Details, not capsules.
- **Photos:** a horizontally scrolling strip of large rounded rectangles (continuous corners) under the actions.
- **Details:** an inset-grouped section titled "Details". Each row is a caption label above a value, as in Maps (Hours, Phone, Website, Address). Tappable values use the tint colour. Hours is a `DisclosureGroup`. Long-press uses `.contextMenu`.
- **Sources:** a footnote at the bottom in secondary text.
- HIG: [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons), [Typography](https://developer.apple.com/design/human-interface-guidelines/typography), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).

### Android (Google Maps place sheet, Material 3 Expressive)

- **Type:** the M3 type scale in the system font. The name is `headlineSmall`. **No serif.**
- **Header:**
  - The name, then the rating (★ number and count), then category · distance on one `bodyMedium` line in `onSurfaceVariant`, with no category icon tile.
  - The open status follows in green or red with the time.
  - Close is a standard `IconButton` (`close`) at the end of the title row, level with the name, not in its own row.
- **Actions:** a horizontally scrolling row of pill buttons, each with a leading Material Symbol, as Google Maps has: **Directions** as a filled `Button`, then `FilledTonalButton`s for Call, Website and Share when the place has them, then More.
- **Tabs (10b):** a `PrimaryTabRow` (Overview, Reviews, About) under the actions.
- **Photos:** a `LazyRow` of rounded image cards.
- **Details:** `ListItem` rows with a leading Material Symbol (`location_on`, `schedule`, `call`, `public`, `wifi`…), headline the value and supporting text the label where useful. Groups are separated by `HorizontalDivider`s, not outlined cards. Amenities are rows too.
- **Density:** follows the parity rule: 48–56 dp rows.
- M3: [Lists](https://m3.material.io/components/lists/overview), [Buttons](https://m3.material.io/components/buttons/overview), [Tabs](https://m3.material.io/components/tabs/overview), [Typography](https://m3.material.io/styles/typography/overview).

### Layout metrics

Exact spacing for both apps. These override any spacing implied elsewhere; screenshots are checked against them.

**iOS** (8 pt grid, after Apple Maps):

| Element | Metric |
|---|---|
| Content margin | 16 pt left and right |
| Header top | 12 pt below the grabber area |
| Name | `.title2.bold()`, up to 2 lines, wraps before the close button |
| Close button | system 30 pt glass close, its centre on the name's first line, 16 pt from the edge |
| Name → secondary lines | 4 pt |
| Category and status lines | `.subheadline`, 2 pt apart |
| Header → actions | 16 pt |
| Action buttons | 52 pt tall, 12 pt continuous corners, 8 pt apart. Symbol `.body`; label `.caption.weight(.medium)`, one size for every button (never shrink one label alone; if a label doesn't fit, move that button into More) |
| Between blocks (actions, at a glance, photos, Details, sources) | 24 pt |
| Section header ("Details") | `.title3.bold()`, 8 pt above its card |
| Details card | inset-grouped, 12 pt corners. Rows: 11 pt top and bottom padding, caption `.footnote` secondary, 2 pt, then value `.body`. A separator between every row |
| Address row | address only. Coordinates and plus code are their own rows, revealed by the address row's disclosure |
| Hours row | caption "Hours", value is today's hours (not the open status, which the header already shows). The disclosure reveals the week: `.subheadline`, 6 pt between days, today semibold |
| Amenity rows | the same row style as the rest: a 28 pt symbol column in secondary colour, value `.body` |
| Photos | 120 pt tall, 12 pt continuous corners, 8 pt apart |
| Directions | `.glassProminent` tinted with the accent; label and symbol in the accent's `primaryForeground`, so it never reads as disabled in dark mode |
| Secondary actions | `.glass`; symbol in the accent, label in `.primary` |
| Tabs (10b) | a native segmented control (`Picker` with `.segmented`) under the actions: Overview, Reviews, About. Related groups are sections inside Overview with a header and "See All", which pushes the full paged list; `?tab=<id>` selects the segment or pushes that list |
| Sheet background | the standard sheet background or a thick material, so the map doesn't show through behind text |

**Android** (4 dp grid, M3 and Google Maps):

| Element | Metric |
|---|---|
| Content margin | 16 dp left and right |
| Drag handle | M3 default (22 dp tall area) |
| Title row | brand logo 32 dp (the height of the name's first line), 12 dp to the name, centred on that line. Close `IconButton` 48 dp touch target at the end |
| Name | `headlineSmall`, up to 2 lines |
| Name → secondary lines | 4 dp |
| Rating, category and status lines | `bodyMedium`, 2 dp apart |
| Header → actions | 12 dp |
| Action buttons | 40 dp tall (M3 small), 8 dp apart; the row scrolls edge to edge with 16 dp content padding |
| Between blocks | 16 dp, with a `HorizontalDivider` before Details |
| Detail rows | M3 `ListItem`: 56 dp one-line, 72 dp two-line; leading icon 24 dp at 16 dp start, text at 56 dp |
| Hours row | headline is today's hours, not the open status (the header shows it). Expanding lists the week in `bodyMedium`, 4 dp apart, today bold |
| Photos | 120 dp tall, 12 dp corners, 8 dp apart |

### Both

- The selected-place pin, outline, camera, loading and unavailable states stay as specified.
- Where this section and *Components* disagree on looks, this section wins.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /places/details` with `source` + `id`, `name` + `lat` + `lng`, or `lat` + `lng` (optional `radius`, default 500) | None required. Signed in, the response adds the user's `bookmark` and `collectionIds`, and users with `premium:data-providers` get premium providers (Foursquare and others) for 200 lookups an hour. | The place |
| `GET /search/categories/palette` | None | Category colours |
| `GET /places/photos/google/:ref` | None (302 to the image) | Google photo URLs inside `photos` |

The `/places` group is rate-limited to 300 requests per client. Errors are `{ message }`, localised by `Accept-Language`, which the API clients already send: 400 for bad parameters or OSM type, 404 for not found, 500 otherwise.

**Signed out vs signed in.** As on the web, the map and every place route are behind sign-in (the sign-in screen covers the app, 01), so the panel always renders for a signed-in user. What varies by account is only the data: premium providers fill in ratings, reviews, photos and hours on more places, and `bookmark` / `collectionIds` are set for saved places (unused until Library).

### Types

Mirror `server/src/types/place.types.ts` in `types/` on each platform, decoding unknown fields leniently. This phase reads:

- `id`, `externalIds`, `name`, `description`, `placeType`, `geometry` (`type`, `center`, `bounds`, `nodes`, `rings`, `polygons`), `photos`, `address`, `contactInfo` (`phone`, `email`, `website`, `websites`), `openingHours`, `amenities`, `ratings`, `displayChips`, `icon`, `timezone`, `sources`
- `AttributedValue<T>` wraps most fields as `{ value, sourceId, timestamp?, updatedBy? }`. `amenities` values are a string, a boolean or a number.
- Keep every other field in the model, unused for now (`widgets`, `nearbyCategories`, `brand`, `reviews`, `placeActions`, `tags`, `transit`, `bookmark`, `collectionIds`, `unmapped`), so 10b and 10c don't change the decoder's shape.

### Stored state

Only the category palette is stored (a week). The place cache is memory only. Nothing else in this phase persists.

## Copy

Both apps reuse the web's keys (Android: `.` → `_`). English and Spanish come from `web/src/lib/i18n/en-US.json` and `es-ES.json`. Every key below exists in both, except where noted.

| Key | English |
|---|---|
| `directions.directions` / `directions.planRoute` | Directions / Plan route |
| `general.share` / `general.more` | Share / More |
| `quickEdit.editPlace` | Suggest an edit (**missing in Spanish**, see *Open questions*) |
| `place.header.showMore` / `.showLess` | Show more / Show less |
| `place.hours.openNow` / `.closesAt` / `.opensAt` / `.opensDay` | Open now / Closes {time} / Opens at {time} / Opens {day} at {time} |
| `place.hours.closed` / `.open247` / `.permanentlyClosed` / `.temporarilyClosed` / `.temporarilyClosedUntil` | Closed / Open 24/7 / Permanently closed / Temporarily closed / Temporarily closed until {date} |
| `place.hours.seeHours` / `.distanceAway` / `.localTimeNotice` | See hours / {distance} away / {time} local time ({zone}) |
| `place.hours.days.0` … `.6` | Sunday … Saturday |
| `place.details.address` / `.coordinates` / `.plusCode` / `.phoneNumber` / `.website` / `.emailAddress` | Address / Coordinates / Plus code / Phone number / Website / Email address |
| `place.details.outdoorSeating` / `.wheelchairAccessible` / `.notWheelchairAccessible` | Has outdoor seating / Wheelchair accessible / Not wheelchair accessible |
| `place.details.noSmoking` / `.smokingOutside` / `.smokingAllowed` | No smoking / Smoking allowed outside / Smoking allowed |
| `place.details.wheelchairRestroom` / `.hasRestroom` / `.noRestroom` | Wheelchair accessible restroom / Has restroom / No restroom |
| `place.details.viewOnOpenStreetMap` / `.addressCopied` / `.hoursCopied` | View on OpenStreetMap / Address copied to clipboard / Hours copied to clipboard |
| `place.details.wifi.available` / `.free` / `.customers` / `.paid` | WiFi available / Free WiFi available / WiFi for customers / Paid WiFi available: **new keys**, see *Dependencies* |
| `place.osmTags.labels.internet_access` / `.internet_access_ssid` / `.internet_access_password` | Internet access / Network name / Password (`…password` is **new**, see *Dependencies*) |
| `place.osmTags.copiedMessage` | {label} copied |
| `place.gallery.viewPhoto` / `.previousPhoto` / `.nextPhoto` / `.failedToLoad` | View photo {n} of {total} / Previous photo / Next photo / Failed to load image |
| `place.sources.dataFrom` / `.and` | Data from {sources} / and |
| `place.unavailable.title` / `.description` | Place unavailable / We couldn't load this place |
| `offline.emptyState.title` / `.description`, `offline.retry` | You're offline / Go back online to view this / Try again |
| `general.copy`, `general.close` | Copy / Close |

## Components

Files mirror the web's: `views/place/`, `components/place/{header,details,gallery,sources,card}/`, `services/place/`, `stores/place/`, `lib/place/`.

### iOS

- **Sheet:** the content sheet's `NavigationStack` page. The name is the page's own heading. Set `.navigationTitle(name)` with `.toolbarTitleDisplayMode(.inline)` so the bar shows the name only once the heading scrolls under it, as Maps does. Add a measured detent, `.height(peek)`, in place of 125 for this view. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Actions:** Directions is `.buttonStyle(.borderedProminent)` with `.controlSize(.large)` and `.buttonBorderShape(.capsule)`. Share is a `ShareLink`, More a `Menu`, both `.bordered` capsules with SF Symbols `square.and.arrow.up` and `ellipsis`. Directions uses `arrow.turn.up.right`. HIG: [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons), [Menus](https://developer.apple.com/design/human-interface-guidelines/menus), [Activity views](https://developer.apple.com/design/human-interface-guidelines/activity-views).
- **More menu icons:** Plan route `point.topleft.down.to.point.bottomright.curvepath`, Suggest an edit `pencil`.
- **Chips:** capsules in a flow layout (a custom `Layout`). Tappable ones are buttons.
- **Details:** each card is a rounded grouped surface, not a `List` (the panel scrolls as one). Disclosures are `DisclosureGroup`s with the chevron trailing. Long-press menus are `.contextMenu`. Phone, email and web links go through `openURL`; websites and source links open in `SFSafariViewController`. The copy confirmation is a short `sensoryFeedback(.success)` plus a transient banner. HIG: [Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls), [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus).
- **Images:** a `RemoteImage` view backed by `URLSession` with a shared `URLCache` and an in-memory decoded-image cache, used by the logo, the gallery and `ItemIcon`'s `imageURL`. `AsyncImage` re-downloads on every appearance in a scrolling strip.
- **Gallery viewer:** a `fullScreenCover` with a paging `TabView`, each page a zoomable image, and a `.navigationTransition(.zoom(sourceID:in:))` from the thumbnail. HIG: [Images](https://developer.apple.com/design/human-interface-guidelines/images).
- **Skeletons:** `.redacted(reason: .placeholder)` on placeholder shapes.
- **Unavailable:** `ContentUnavailableView`.
- **Map:** a tap `UITapGestureRecognizer` that `require(toFail:)` the map view's double-tap recognizer, then `visibleFeatures(in:styleLayerIdentifiers:)`. The pin and outline are an `MLNShapeSource` with `MLNSymbolStyleLayer`, `MLNFillStyleLayer` and `MLNLineStyleLayer`. Framing uses `setCamera(_:withDuration:animationTimingFunction:edgePadding:completionHandler:)` with `cameraThatFitsCoordinateBounds(_:edgePadding:)`, and `fly(to:withDuration:)` for points.

### Android

- **Sheet:** the content sheet page with `SheetHeader`, whose title is empty until the heading scrolls out, then the place name. Peek is the measured height in place of `peekDp`. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Actions:** Directions is a filled `Button` with `directions` (`Modifier.weight(1f)`). Share and More are `OutlinedIconButton`s with `share` and `more_vert`; More opens a `DropdownMenu` with `route` and `edit`. Share uses `Intent.ACTION_SEND` through `Intent.createChooser`. M3: [Buttons](https://m3.material.io/components/buttons/overview), [Icon buttons](https://m3.material.io/components/icon-buttons/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Chips:** `AssistChip`s (tappable) and non-clickable `SuggestionChip`s in a `FlowRow`. M3: [Chips](https://m3.material.io/components/chips/overview).
- **Details:** `OutlinedCard`s with `ListItem` rows. Disclosures expand with `AnimatedVisibility` and a rotating `expand_more`. Long press opens a `DropdownMenu` anchored to the row (`combinedClickable`). Links go through `LocalUriHandler`; websites open in a Custom Tab. Copy confirms with a `Snackbar`, or nothing on Android 13+ where the system shows its own clipboard confirmation. M3: [Cards](https://m3.material.io/components/cards/overview), [Lists](https://m3.material.io/components/lists/overview), [Snackbar](https://m3.material.io/components/snackbar/overview).
- **Images:** Coil `AsyncImage`, sharing the app's `ImageLoader` and its OkHttp client.
- **Gallery viewer:** a full-screen `Dialog` with a `HorizontalPager` of zoomable images, entered with a shared-element transition from the thumbnail. Back closes it.
- **Skeletons:** placeholder shapes with a shimmer, as the app's other loading states.
- **Unavailable:** an icon, title, description and an `OutlinedButton`, centred.
- **Map:** `addOnMapClickListener` (it fires only after a double tap is ruled out), then `queryRenderedFeatures(RectF, *layerIds)`. The pin and outline are a `GeoJsonSource` with `SymbolLayer`, `FillLayer` and `LineLayer`. Framing uses `animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, l, t, r, b), 1200)` and `newCameraPosition` for points.

## Dependencies (outside the apps)

1. **Style export** (`web/scripts/export-map-styles.ts`):
   - Done: `layer-groups.json` has `clickable.poi` (`layerGroups.poi`), the layers that open a place (`labels.poi` also holds `detailLabels`).
   - Done: every sprite has `selected-poi` (27 × 41 pt, 1× and 2×), the MapLibre default marker in `SELECTED_MARKER_COLOR`. Its tip is 34.8 pt down, so anchor it at the bottom with a 6.2 pt downward offset.
   - Needs 09's `metadata["parchment:slots"]` for the outline's `middle` and `top` slots.
2. **Accent colour (09b)** for the outline.
3. **Web i18n:**
   - Done: `getWifiStatus` (`lib/place/place-details.ts`) returns `labelKey`, one of `place.details.wifi.available`, `.free`, `.customers` and `.paid`.
   - Done: `place.osmTags.labels.internet_access_password` in both locales.
   - Done: the `quickEdit` block in `es-ES.json`.
4. **Open Location Code:** port `encode` at length 10 on both platforms, tested against the reference `encoding.csv` vectors from the open-location-code project. Android may use `com.google.openlocationcode:openlocationcode` instead.
5. **`SearchQuery` / search route:** add `categoryIconCategory` to the parser and the type (the web's `createSearchResultsRoute`), so the category line opens Search with its colour.

## Acceptance checks

1. **POI tap.** At uptown Charlotte z17, tapping a café's icon opens its place at half height, with the name shown before the details arrive. The pin sits on the café and the camera centres it above the sheet. Double-tapping the same icon zooms in without opening anything.
2. **Empty map.** A tap on a street or park area away from any icon opens nothing and leaves an open place open.
3. **Stack.** Opening a second POI from an open place and going back shows the first again, with its pin and framing, without a request.
4. **Area.** Opening a park (`way`) fits its outline: an accent fill and stroke, clear of the sheet and the top controls. A linestring (a named trail) shows a stroke only.
5. **Close.** Closing or swiping the sheet away removes the pin and the outline.
6. **Routes.** `--url /place/node/<id>`, `/place/coords/35.2271/-80.8431`, `/place/location/<name>/<lat>/<lng>` and a provider route each open the right place. The coordinates route first shows `35.2271, -80.8431`.
7. **Peek.** Dragging to peek leaves exactly the header and actions visible, and that height follows the header when the description expands.
8. **Hours.** With the device clock and time zone injected, a place open 9–17 shows "Open now · Closes 5 PM" at noon and "Opens at 9 AM" at 07:00, in the right colours. A place in another time zone shows the local-time notice. Unparseable hours show the mapper's text.
9. **Details.** Address expands to coordinates and plus code. Phone calls, the website opens in the in-app browser, email composes. Long-pressing the address offers Copy and View on OpenStreetMap; copying shows the confirmation.
10. **Gallery.** Photos scroll and snap. Tapping one opens the viewer on it, swiping changes photo, and closing returns into the right thumbnail. A broken URL shows "Failed to load image".
11. **Unavailable.** `/place/node/1` shows Place unavailable. With the network off and no cache, it shows You're offline with Try again, which loads the place once the network is back.
12. **Cache.** Reopening a place within 10 minutes shows it instantly with no loading state. After 10 minutes it shows the cached copy, then updates.
13. **Theme and style reload.** Switching the theme or the basemap while a park is open keeps its outline, repainted in the new flavour's accent.
14. **Unit tests** cover the ports of `place-hours`, `address-lines`, `place-details` (`parseCuisines`, `getWifiStatus`, `placeWebsites`), `place-route`, `poi-place`, `parsePlanetilerOsmId`, `place-geometry-geojson`, `place-cache` (LRU, staleness, id index), `calculateFitPadding` and plus-code encoding, using the web's test cases as fixtures.

## Screenshots

Phone portrait, the sheet at half unless noted. Web references at 390 × 844 with the same account. Open each with `--url`.

**Fixture places.** Pick one of each in uptown Charlotte at the first build and record its id here, so both platforms and the web use the same place:

| Fixture | Needs | Id |
|---|---|---|
| `cafe` | photos, hours, phone, website, display chips, a cuisine | `node/12277427942` (Waterbean Coffee). Signed out it has no photos or cuisine: those come from premium providers |
| `brand` | a brand logo and a rating (premium account) | `node/10965747084` (Chick-fil-A). The rating needs a premium account |
| `park` | a `way` with a polygon outline | `way/1004216938` (First Ward Park), which also has 10 photos |
| `closed` | closed at screenshot time, ideally with a time zone notice (pick one outside the device's zone) | `node/5444052489` (Cafe Julia, Honolulu), closed at weekends. The server has no places outside the US |

| Name | State | Route |
|---|---|---|
| `light-place-cafe` | `cafe`, half | `/place/node/<cafe>` |
| `dark-place-cafe` | as above, dark | same |
| `light-place-cafe-peek` | `cafe`, peek | same |
| `light-place-cafe-full` | `cafe`, full, address and hours expanded | same |
| `light-place-brand` | `brand`: logo, rating | `/place/node/<brand>` |
| `light-place-park` | `park`: outline on the map | `/place/way/<park>` |
| `dark-place-park` | as above, dark | same |
| `light-place-closed` | `closed`, time zone notice | `/place/node/<closed>` |
| `light-place-coords` | a coordinate | `/place/coords/35.2271/-80.8431` |
| `light-place-loading` | loading skeleton (throttle or stall the request) | `/place/node/<cafe>` |
| `light-place-unavailable` | Place unavailable | `/place/node/1` |
| `light-place-gallery-viewer` | viewer open on photo 2 | `/place/node/<cafe>` |
| `light-place-more-menu` | More menu open | `/place/node/<cafe>` |

Save each one with its web reference under `/tmp/parchment-native/web/`.

## Platform differences

- **POI hit box (both):** the web asks for features under the exact tap point, which is easy to miss with a finger. The apps query a 44 × 44 pt box centred on the tap (the HIG and Material minimum target) and take the topmost feature.
- **Row actions (both):** copy and View on OpenStreetMap move from hover buttons to a long-press menu, the touch equivalent.
- **Times (both):** times follow the user's locale and 12/24-hour setting (`DateFormatter` / `DateTimeFormatter.ofLocalizedTime(SHORT)`), dropping `:00` where the locale's short style allows. The web always writes `9 AM`.
- **Distances (both):** the apps have no units setting yet, so they follow the device's measurement system (`Locale.measurementSystem` / `LocaleData.getMeasurementSystem`). The web defaults to metric for everyone.
- **Directions icon:** iOS `arrow.turn.up.right`, Android `directions`. Both are the system's own symbol for directions; the web turns a Lucide arrow.
- **Copy confirmation (Android 13+):** the system's clipboard preview replaces the app's snackbar, as Material advises.
- **iOS: the sheet's controls sit in the header.** The place view hides the navigation bar: Close (and Back, when another view is under it) are glass circles at the trailing end of the category line, as a Maps place card's are, and the name wraps before them. The header starts at the sheet's 12-point inset. With no bar, the name doesn't move into a bar title on scroll ([Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets)).
- **iOS: the name is in New York**, the system serif, at 28 points. The app doesn't bundle the web's display face.
- **iOS: no emissive strength on the outline.** MapLibre Native has no `fill-emissive-strength` or `line-emissive-strength`, and draws no 3D lighting that would dim them.
- **iOS: SVG brand logos are drawn with WebKit.** Barrelman serves Wikidata logos as SVG, which UIKit can't decode, so the image loader rasterises them at 192 points.
- **iOS: five strings fall back to English in Spanish.** `place.hours.openNow`, `place.hours.closesAt`, `place.hours.distanceAway`, `place.sources.dataFrom` and `place.sources.and` are missing from the web's `es-ES.json`.
- **Android: the peek ends at the actions.** A sheet-coloured band covers the navigation bar, so the Details rows below the actions don't show through it at peek ([Bottom sheets](https://m3.material.io/components/bottom-sheets/guidelines)).
- **Android: no emissive strength on the outline.** MapLibre Native has neither `fill-emissive-strength` nor `line-emissive-strength`.
- **Android: camera easing.** Fit-bounds uses `easeCamera` over 1,200 ms with the SDK's own ease curve, which can't be set to ease-out-quad; fly-to is `animateCamera` at its default duration. Both wait for the content sheet to rest at its opening height, then frame against it.
- **Android: detail rows are 48 dp** (parity step 4). They keep `ListItem`'s anatomy (leading symbol, headline, supporting text) at the 48 dp touch minimum rather than `ListItem`'s 56 / 72 dp.
- **Android: display chips are Details rows**, led by their Lucide glyph since the icon name comes from data. Material's chips are actions and most of these chips have none; this matches iOS's At a glance rule.
- **Android 12: the copy confirmation is a toast.** At half height the sheet's bottom edge is off screen, so a snackbar anchored to it wouldn't be seen. Android 13+ shows the system's clipboard preview instead.
- **Android: the photo viewer opens without a shared-element transition**, because a full-screen `Dialog` is its own window. Closing it scrolls the strip to the photo it was on.
- **Android: images name the app.** Wikimedia refuses OkHttp's default User-Agent, so the shared image loader sends `Parchment/<version> (Android)`, and decodes the SVG brand logos with `coil-svg`.
- **Android: five strings fall back to English in Spanish:** `place.hours.openNow`, `place.hours.closesAt`, `place.hours.distanceAway`, `place.sources.dataFrom` and `place.sources.and` are missing from the web's `es-ES.json`.
- **iOS: the name is the sheet's navigation title** (`.inlineLarge`), with the system Back and Close buttons in its toolbar. This replaces the earlier "controls sit in the header" and New York entries above.
- **iOS: no brand logo tile.** A Maps place card has none beside the name, so the logo photo isn't shown in the header.
- **iOS: the at-a-glance strip hides when it would hold only Hours**, which the status line under the name already says.
- **iOS: Details keeps the web's order** (Address, Hours, Phone, Website, Email, then cuisine, amenities and the server's chips) rather than Maps' Hours-first order. Captions reuse web keys (`search.hours.label`, `measure.distance`, `palette.commands.place.call.name`); the section title is the new `place.details.title`, added to both web locales.
- **iOS: the name is the sheet's navigation title** (`.inlineLarge`), with the system Back and Close buttons in its toolbar. This replaces the earlier "controls sit in the header" and New York entries above.
- **iOS: no brand logo tile.** A Maps place card has none beside the name, so the logo photo isn't shown in the header.
- **iOS: the at-a-glance strip hides when it would hold only Hours**, which the status line under the name already says.
- **iOS: Details keeps the web's order** (Address, Hours, Phone, Website, Email, then cuisine, amenities and the server's chips) rather than Maps' Hours-first order. Captions reuse web keys (`search.hours.label`, `measure.distance`, `palette.commands.place.call.name`); the section title is the new `place.details.title`, added to both web locales.

## Known gaps

- **POI prefetch:** the web starts the request while it waits out the double-tap window (`poi:preview`). The apps don't, because neither map view reports a pending tap.
- **Seeds from search, bookmarks and recents:** added by Search and Library.
- **Chip and category names in Search:** chips pass their own label as the category name. Search's category store will supply the canonical name and colour.

## Open questions

1. **Pin jump on POI taps.** The web seeds the place at the tap point, then moves the pin to the real centre when the details arrive. The apps seed at the feature's own point. Should the web do the same?
2. **Split hours lose their second span.** The expanded week list shows only the first span per day (`regularHours.find`), so a place open 11–14 and 17–22 reads "11:00 AM – 2:00 PM". The apps match the web until this is fixed; the fix is to list every span for the day.
3. **`wheelchair=limited` reads as "Not wheelchair accessible",** and `toilets=customers` as "No restroom". Every value other than `yes` falls into the negative. The apps match the web; both need a "Limited" and "Customers only" case and keys.
4. **Logo failure** leaves an empty grey 48 pt box beside the name on the web. The apps hide the tile instead. Should the web?
5. **The selected pin ignores the accent.** It's always `#2563eb`, while the outline and the off-screen hint use the accent. Should the pin follow the accent?
6. **Hours on a 12-hour clock everywhere.** `formatClockTime` writes `AM`/`PM` in every locale, including Spanish. The apps follow the locale (see *Platform differences*).
7. **Metric by default.** The web's `unit-system` defaults to metric even in the US. The apps follow the device until a units setting exists.
8. **Sunday-first week.** The hours list always starts on Sunday, whatever the locale's first weekday. The apps match the web.
9. **Error toast and empty state together.** On a failed load the web shows a toast with the server's message *and* the Place unavailable panel. The apps show the panel only.
10. **Hover-only actions on touch.** The web's copy and OpenStreetMap buttons are invisible on touch devices (`opacity-0 group-hover`). The web's mobile layout should get the same long-press menu.
