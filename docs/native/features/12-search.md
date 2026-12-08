# 12 · Search

Typing in the dashboard's search field suggests places, categories and brands as you type. Picking one opens it; pressing Search lists every match in the content sheet while the map shows them as badges with their names, in place of the basemap's own POIs. This is the first phase of two:

| Phase | Spec | What it adds |
|---|---|---|
| **12** | this file | The search field and its suggestions, committing a search, the results view for text, category and brand searches, paging, and the results on the map |
| 12b | [12b-search-filters](12b-search-filters.md) | Sort, Near me, the hours filter, the filters menu and the category's own filters, the `sort` and `f.*` route params, and the Browse suggestion |

Each phase ships on its own. This one clones:

- `web/src/components/command/CommandPalette.vue`, search mode only (on mobile the dashboard's search field is the palette opened straight into its Search command: `DashboardHome.vue` mounts it with `search-on-open`)
- `services/command/commands/search-commands.ts` (the Search command's `action`) and `services/search/search-suggestions.service.ts` (`buildSearchSuggestions`)
- `views/search/Search.vue`, without `SearchFilterChips` (12b)
- `components/place/card/PlaceList.vue` and `PlaceListItem.vue` (the rows are 10b's `PlaceCard` row)
- `stores/search.store.ts`: results, loading, error, paging and the "Search this area" state; not the filter and sort state (12b)
- `services/search/search.service.ts`: `fullSearch`, `getAutocomplete`, `searchByCategory`, `searchByBrand`
- `stores/place/category.store.ts` with `services/search/categories.service.ts` (`loadCategories`, `getCategoryById`)
- `lib/search/`: `search-result.ts` (`createSearchResultsRoute`, `createBrandResultsRoute`, `isPlaceSearchResult`, `getSearchResultIconName`, `getSearchResultIconPack`, `getSearchResultCategory`, `autocompleteResultToPlace`) and `search-match.ts` (`searchMatchRoute`)
- `lib/place/common-categories.ts` (`COMMON_CATEGORIES`), `lib/command/chip-rows.ts`, and from `lib/place/place-route.ts`: `getResultPlaceRoute` and `getTransitStopRoute`
- `lib/geo/map-bounds.ts`: `newViewFraction`, `boundsOfPoints`, `boundsContain` and `boundsAround`
- on the map: `services/layers/features/search-results-layer.service.ts`, `components/map/markers/SearchResultMarker.vue` and `PoiMarker.vue`, `lib/map/style/basemap-poi-look.ts`, the search-results parts of `lib/layers/core-layers.ts`, `effectivePoiLabels` in `services/map/map.service.ts`, `getVisibleBounds`, and the "Search this area" button in `views/Map.vue`
- types: `server/src/types/search.types.ts`, re-exported by `web/src/types/search.types.ts`

## Scope

**In this phase:**

1. The search field: focusing, typing, clearing and leaving search.
2. Suggestions: the Categories chips for an empty query, and the Brands, Categories and Places groups as you type.
3. Committing: the keyboard's Search key, the match a search clearly means, and opening a suggestion.
4. The results view for text, category and brand searches: header, list, loading, empty, error and paging.
5. The map: result badges with names, hiding the basemap POIs while results show, framing brands and sparse categories, and refreshing the results as the map moves ("Search this area" or automatic).
6. The search routes from every other feature (category line, display chips, See all brand, Find nearby) landing on real results.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Sort, Near me, Hours, the filters menu, the `sort` and `f.*` params, the Browse suggestion and "Hours not listed" | 12b | Its own UI and the hours-filter port |
| Recents in suggestions (the Recents group, its remove buttons), recording searches into Recents, and Frequents tiles | Library | Recents and bookmarks are end-to-end encrypted. The web records every committed search in `performSearch` (`recordSearch`, `recordCategorySearch`, `recordBrandSearch`); leave one hook there for Library to fill. |
| Bookmark results (`type: bookmark`) and the saved-collection badges on rows | Library | Opening one needs the bookmarks store (`getBookmarkPlaceId`). Skip them: the same place still comes back as a place result. |
| The Ask suggestion, Ask on a question (`askOnEnter`), and "Find on the web" (`FindOnWebRow`) | Ask | 02 hides Ask. Treat Ask as not offered. |
| Transit line bullets on suggestions, and matching a GTFS stop to its OSM station (`osmForStop`) | Transit | Portolan bullets and the stop index. See *Suggestions* for the interim rows. |
| Searching with no connection: local matches, saved areas, `OfflineDataNotice` | Offline maps | `searchLocally` reads bookmarks, recents and offline packages |
| The command list, settings results, hotkeys, Tab to Ask, arrow-key picking | Not planned | Desktop-only palette features, as in 10 |
| Advanced search (`overpassQuery`, `POST /search/advanced`) | Not planned | Nothing in the web app creates the param. See *Open questions*. |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Search field | `components/dashboard/DashboardHome.swift`: a `TextField` that expands the sheet on focus; nothing else | `components/dashboard/DashboardHome.kt` `SearchField`: IME action Search, expands the sheet on focus; nothing else |
| Search route | `AppRoute.searchResults(SearchQuery)` with `q`, `categoryId`, `categoryName`, `categoryIconCategory`, `overpassQuery`, in `lib/router/RouteParser.swift` | `Route.SearchResults` with the same, in `lib/router/RoutePath.kt` |
| Search view | `views/search/SearchView.swift`, a placeholder | `views/search/Search.kt`, a placeholder |
| From 10 | `getPlaceRoute`, the place seed list, the category palette, fit-bounds and fly-to, a runtime GeoJSON source with a symbol layer (`SelectedPlaceLayers.swift`), the map tap | the same (`PlaceSelection.kt`) |
| From 10b | the `PlaceCard` row, and `brandKey`, `brandName`, `lat`, `lng` on the search route | the same |
| From 09 | `LayerGroups` hides and shows the `labels.poi` group for the `poiLabels` setting | the same |

**New in both apps:** the search types, service, store and category store; the suggestions list; the results view; the results layer and badge images; visible-bounds and camera-idle plumbing; and the ports listed above.

## Search field

The dashboard's field (00), with the web palette's behaviour in search mode.

- **Placeholder:** `palette.placeholder.default`. iOS currently reads `dashboard.searchPlaceholder`, which isn't a web key; switch it.
- **Focus** expands the dashboard sheet to full (00) and replaces everything below the field (Library, Navigation, Recents) with the suggestions. The rest of the dashboard comes back when search ends.
- **Clear:** a clear button inside the field while it has text. It empties the query and shows the empty-query suggestions.
- **Leaving search** (the platform's close or back control, see *Components*; dropping the sheet to peek; or opening anything): clears the query, drops focus and shows the dashboard again.
- **Keyboard:** the return key is labelled Search (`enterkeyhint="search"`). With a non-empty trimmed query it commits a text search (`/search?q=<query as typed>`); with an empty one it does nothing.
- **Committing or opening anything** ends search, so the field is empty when the user comes back.

## Suggestions (`buildSearchSuggestions`)

### Empty query

- **Categories** (`palette.commands.search.groups.suggestedCategories`): every entry of `COMMON_CATEGORIES` (71), in its order, as chips. Port the list verbatim: id, label key, Lucide icon, category.
- *Frequents* (tiles) and *Recents* come with Library and slot in above and below, in the order of `SEARCH_GROUP_ORDER`.

### Typed query

- **Request:** `GET /search?q=<query>&lat=<map centre>&lng=<map centre>&radius=10000&autocomplete=true`, 150 ms after the last keystroke. A new request cancels the one in flight, and a response that arrives after a newer one started is dropped, so the list never flickers back to stale rows.
- **Loading:** if a request has run for 400 ms, the list is replaced by a centred spinner and `palette.commands.search.loading` (*new key*, see *Dependencies*). Under 400 ms the previous rows stay.
- **Groups,** in this order, each with its heading and only when non-empty. Within a group, rows keep the server's order.

| Group | Heading | From | Layout |
|---|---|---|---|
| Brands | `…groups.brands` | `type: brand` | rows |
| Categories | `…groups.categories` | `type: category` | chips |
| Places | `…groups.places` | `place`, `transit_route`, `transit_stop` | rows |

  (`browse` comes in 12b; `ask`, `askLast`, `frequents` and `recents` later, per *Deferred*.)
- **Empty:** `palette.commands.search.noResults` (*new key*; the web's literal "No results found."). A failed request shows the same; the web logs it and shows recents, which aren't here yet.

### Rows

| Type | Title | Second line | Icon | Opens |
|---|---|---|---|---|
| `brand` | `title` | `palette.commands.search.brand.locationsCount` with `brand.locationCount`, else `…brand.seeAll` | `ItemIcon` `sm` solid circle: `icon` or `Store`, the `default` category colour, `brand.logoUrl` as its image | brand results (`createBrandResultsRoute(brand.brandKey, brand.name)`) |
| `category` | — | — | chip, below | category results |
| `place` | `title` | `description`, unless it's a raw `key=value` tag (`/^\S+=\S+$/`) | `ItemIcon` `sm` solid circle: `icon` or `MapPin`, `iconPack` or Lucide, the colour of `iconCategory` (else `default`) | `getPlaceRoute(id)` |
| `transit_route` | `transitLine.longName`, else `title` | `description` | as `place`, with `TrainFront` when there's no icon; the route bullet comes with Transit | `getPlaceRoute(id)`, which is the Transit route view |
| `transit_stop` | `title` | `description` | as `place` | `getTransitStopRoute(title, lat, lng)`: `/place/location/<name>/<lat>/<lng>?complex=1` |

- **Row:** icon, then the title in 14 pt semibold over the second line in 14 pt secondary. Padding 8 × 6 pt, 4 pt group inset. Rows are at least 44 pt / 48 dp.
- **Seeding:** opening a `place` row seeds the place view with `autocompleteResultToPlace(result)` (name, point, icon) before pushing the route, so the name and pin show at once. The web doesn't seed from suggestions; see *Open questions*.

### Category chips

- Two rows that scroll sideways together: items are dealt alternately into the rows (`chipRows`; two items or fewer stay one row), so the first few stay leading in both. Each chip is sized to its own label.
- **Chip:** a capsule with a hairline border on the card surface, 4 pt leading and 10 pt trailing padding, 4 pt vertical: an `ItemIcon` `xs` solid circle in the category colour, then the name in 14 pt medium, one line. Chips 8 pt apart, rows 8 pt apart, inset 4 pt.
- **Empty-query chips** show the `COMMON_CATEGORIES` label, Lucide icon and category colour. **Typed chips** show the result's `title`, `icon`/`iconPack` and `iconCategory` colour.
- **Tap** opens category results (`createSearchResultsRoute`):
  - `categoryId`: the chip's id
  - `categoryName`: the category store's name for it, else the `COMMON_CATEGORIES` label, else the result's own `title`
  - `categoryIconCategory`: the store's `iconCategory`, else the `COMMON_CATEGORIES` category, else the result's `iconCategory`

  The last fallback in each is the apps'; see *Open questions*.

## Results view (`Search.vue`)

### Route and kinds

`/search` with one of:

| Kind | Params | Request |
|---|---|---|
| Category (when `categoryId` is set) | `categoryId`, `categoryName?`, `categoryIconCategory?` | `POST /search/category` |
| Brand (else, when `brandKey` is set) | `brandKey`, `brandName?` | `POST /search/brand` |
| Text (otherwise) | `q` | `GET /search` with `autocomplete=false` |

- **Container:** the content sheet, default heights, opening at half (02).
- **When it runs:** once the map has its size and camera, and again when `q`, `categoryId` or `brandKey` changes. Other param changes (12b's filters) don't re-run it.
- **Leaving:** see *On the map, While another view covers the results*.

### Requests (`performSearch`)

Each run clears the "Search this area" prompt and the error, and shows loading.

- **Text:** `GET /search?q=<q>&lat=&lng=&radius=10000&maxResults=100&autocomplete=false`, centred on the map centre. The list is the `place`, `transit_route` and `transit_stop` results' `metadata.place`, in order; other types are dropped.
  - **Match** (`searchMatchRoute`, port with `search-match.test.ts`): when the response's `match` names a result, open it in place of the list:
    - a category → category results with its `id`, `title` and `iconCategory`
    - a brand → brand results with `metadata.brand.brandKey` and `.name`
    - a place → its place view (`getResultPlaceRoute`), seeded with that result's place
    - `intent: browse` with a category goes to category results first (12b adds its filters; until then they're dropped)
    - `intent: ask` is skipped: Ask isn't offered
  - The match pushes over `/search`, so back lands on the results. **Coming back** to the results never follows the match again; it lists them (the web checks `history.state.forward`). Only a fresh search follows a match; a map refresh doesn't.
- **Category:** `POST /search/category` with `{ presetId: categoryId, bounds, maxResults: 30, offset: 0 }`. `bounds` is the visible map area (below). `hasMore` says whether another page may exist.
- **Brand:** `POST /search/brand` with `{ brandKey, brandName?, bounds, lat, lng, maxResults: 100 }`, `lat`/`lng` the map centre. The response's `brand` (`BrandHeader`: `name`, `logoUrl`, `locationCount`) fills the header.
- **Visible bounds** (`getVisibleBounds`): unproject the four corners of the map area left visible by the sheet and controls (the same area 10 frames into) and take their box (`north`, `south`, `east`, `west`). Fall back to the whole map's bounds when the area isn't known.
- **On success:** store the list (replacing the last one), the bounds it was searched with, and its count.
- **On failure:** keep the server's `message` (else `search.error.description`, *new key*) and clear the list.
- **Superseded:** a newer run cancels the older request, and the older response is dropped. (The web doesn't cancel, so a slow older response can land last; see *Open questions*.)

### Framing (`frameNearestResults`)

On a fresh run (not a map refresh or "Search this area") with at least one result:

- **Brand:** always fit the nearest 12 results.
- **Category:** when fewer than 6 results lie inside the searched bounds (`boundsContain`), the server has widened a thin category past the view, so fit the nearest 12.
- **Text:** never.
- **Fit:** the box of those results' centres (`boundsOfPoints`), max zoom 15, with 10's padding (`calculateFitPadding`) over the default 1,000 ms. Results come back nearest-first, so "nearest" is the first 12.
- For 2 s after a fit starts, camera-idle events adopt the new view as the refresh baseline instead of refreshing, so the fit can't trigger a search that fits again.

### Paging (category only)

- When the list is scrolled to within 400 pt of its end, and the last page had `hasMore`, request the next page: the same body with `offset` = results loaded so far and the bounds the search ran with (not the current view), so the nearest-first order holds.
- Append the page, dropping ids already listed. One page at a time; none while a search is running.
- A page that doesn't fill the sheet asks for the next straight away, until `hasMore` is false.
- While a page loads: a spinner centred below the list. A failed page is dropped silently and retried on the next scroll.

### Header

Shown except while the first load is in flight (`!isLoading || hasResults`). A row, 12 pt between items:

- **Icon:**
  - Category: `ItemIcon` `md` solid circle with the category store's `iconName` and `iconPack`, else the `COMMON_CATEGORIES` icon (the fallback is the apps', see *Open questions*). Colour from `categoryIconCategory`, else the store's `iconCategory`, else the first result's `icon.category`, else `default`. No icon when none resolves.
  - Brand: the logo, a 40 pt tile with 6 pt corners, hairline border, background fill, 4 pt inset, image fitted. Without a logo, `ItemIcon` `md` solid circle `Store`.
  - Text: none.
- **Title,** 18 pt bold, tight leading:
  - Category: `categoryName`, else the store's name, else the last segment of the id with `_` as spaces and each word capitalised (`amenity/fast_food` → `Fast Food`).
  - Brand: `brand.name`, else `brandName`.
  - Text: `search.results.title` (*new key*).
- **Second line,** 14 pt secondary, 8 pt apart:
  - Brand: `place.brand.locationsCount` with `locationCount`, grouped in the user's locale.
  - While a map refresh runs: a 10 pt spinner and `search.results.updating` (*new key*) in 12 pt accent.

### Body

Below the header (12b inserts the filter bar between them), in this precedence:

1. **Error,** when there is one, nothing is loading and the list is empty: the error state with `search.error.title` (*new key*), the message, and an outlined small `offline.retry` button that re-runs the search.
2. **Loading,** while the first load runs and the list is empty: 6 `PlaceCard` row skeletons.
3. **Offline,** when the device is offline and the list is empty: 10's offline state (`offline.emptyState.*`) with `offline.retry`.
4. **Empty,** when the search finished with no results: a `SearchX` (Lucide) empty state with `place.list.empty` and `place.list.emptyDescription`. The web leaves the body blank here; see *Open questions*.
5. **List:** the results as 10b's `PlaceCard` rows (`row`, `sm`, `rich`), 8 pt apart, in order. Tapping one seeds the place view with that row's place and opens it (`getResultPlaceRoute`, so a GTFS stop opens by name and point).

Side insets 16 pt, 12 pt between sections, 16 pt above the header.

## On the map

### Results layer (`search-results-layer.service.ts`)

While the results view has results, every result with a centre shows on the map:

- **Badge:** the basemap's POI badge for the result: `getSearchResultIconName` / `…IconPack` (bookmark icon, else `place.icon.icon`, else `MapPin`) on a disc plate in its `getSearchResultCategory` colours, the same art and colours as a basemap POI (`PoiMarker` with the `badge` shape `disc`). Size from `MARKER_PLATE_SIZE` (19 pt), glyph `MARKER_GLYPH_RATIO` (0.57), with the badge ring and lift (`composeBadge`). It is drawn the same whatever the `poiStyle` setting.
- **Label:** the place's name under the badge, only when the place has a name that isn't just its type. It borrows the lettering of the current style's first labelled POI badge layer (`basemapPoiLook`): that layer's layout and paint without `icon-image`, `text-field`, `text-color`, `symbol-sort-key`, `icon-opacity`, `text-opacity` and `visibility`. Without such a layer, `POI_LABEL_LAYOUT` (13 pt, `DIN Pro Medium`, max width 7, line height 1.05, offset `[0, 1]`, anchored top).
  - **Colour:** the category's ink (`searchResultLabelPaint`: the solid tint's foreground of the category colour), with a 1.5 pt halo, blur 0.4, `#FFFFFF` light / `#0D0D0D` dark.
  - **Collision:** labels don't overlap each other; the list's order is the sort key, so better results keep their labels.
- **Badges never collide or hide:** the web draws them as DOM markers over the map, so every result shows at every zoom. There's no clustering.
- **Source and layer ids:** `search-results-source-internal`; the labels `search-results-labels-internal`. Above the basemap and the place outline (top of the style), below the selected-place pin.
- **Data** follows the list: new results, a new page and (in 12b) the filtered list replace the features. An empty list hides the layer.
- **Style reloads** (theme, basemap, style) re-add the source and layer with the current results, re-resolving the label look and colours.
- **Tapping a badge** seeds and opens that place, as a list row does. Badge taps win over the POI tap from 10 (whose layers are hidden while results show anyway). Hover enlargement is desktop-only.

### Basemap POIs stand down (`effectivePoiLabels`)

- While results are non-empty, hide the `labels.poi` group, so the basemap's own POIs don't compete with the results. When the results clear, restore it to the `poiLabels` setting (09). The setting itself never changes.
- Library adds the same rule for an open collection: `poiLabels && !hasResults && !openCollection`.

### Refreshing as the map moves

When the camera comes to rest after the user moves it (not inside a programmatic fit's 2 s window):

1. **Should it refresh?** Only when there's a baseline from the last search, and either the last search returned its full 100 (`hitMaxResults`) or more than 30 % of the visible area is new since then (`newViewFraction > 0.3`). Compare visible bounds with visible bounds; see *Open questions*.
2. **With the `search:auto_refresh` permission:** re-run the search 800 ms after the last such move, as a map refresh: the header shows Updating…, the camera isn't framed, the list and badges are replaced, and the baseline becomes the new view.
3. **Without it:** show **Search this area** (`map.searchThisArea`) at the top centre of the visible map area. Tapping it re-runs the search in the current view without framing. It hides while a search runs and when any search starts.

A text search refreshes around the new map centre; category and brand searches with the new bounds.

### While another view covers the results

The web unmounts the results view when a place (or anything) opens from it: the results clear, the badges go, the POIs return and the place pin shows alone. Going back re-runs the search.

- The apps match what the map shows: when a view is pushed over the results, hide the results layer and restore the POIs.
- Coming back shows the kept list, scroll position and pages, and restores the layer, **without a new request**. See *Open questions*.
- Closing the results view (close, swipe away, or going back past it) clears the results.

### Place seeding

Add the results to 10's seed list: a place opening with the id of a listed result paints from it (`findCachedPlace`).

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /search?q&lat&lng&radius&maxResults&autocomplete` | Optional. Signed in adds the user's bookmarks as `bookmark` results (skipped until Library). | Suggestions (`autocomplete=true`, server default 50 results) and text searches (`false`, 100) |
| `POST /search/category` `{ presetId, bounds, maxResults?, offset?, sort?, filter?, tags? }` | Optional | Category results, 30 a page |
| `POST /search/brand` `{ brandKey, brandName?, bounds?, lat?, lng?, minResults?, maxResults? }` | Optional | Brand results, up to 100 |
| `GET /search/categories?maxResults` | Optional | Category names and icons (header, chip names) |
| `GET /search/categories/palette` | None | Category colours (from 10) |

- The `/search` group is rate-limited to 300 requests per client. Errors are `{ message }` localised by `Accept-Language`: 500 when a category or brand search fails, 422 for a body that fails validation (for example a category search without `bounds`).
- A text search's `match` and `intent` are on every response from current servers; treat them as optional, as the web does, for older ones.
- The `/geocoding/*` endpoints aren't part of Search: the server's `/search` already folds geocoded addresses (Pelias) into its place results.
- **Permission:** `search:auto_refresh` (`PermissionId.SEARCH_AUTO_REFRESH`) from the signed-in user's permissions (02).

### Types

Mirror `server/src/types/search.types.ts`: `AutocompleteResult`, `AutocompleteResponse`, `SearchResult` (`PlaceSearchResult` | other), `SearchResultMetadata`, `SearchResponse` (with optional `match` and `intent`), `QueryIntent`, `BrandSearchMeta` and `CategoryResult`. Also the web-local `BrandHeader` and the category and brand response shapes in `search.service.ts`. Decode leniently: an unknown result `type` is skipped.

### Stored state

- **Categories:** `GET /search/categories` cached per app language for 24 hours, kept in memory for the session, loaded when a category search or chip needs a name. (`category.store.ts`, key `parchment-categories-<language>`, schema 5.)
- Results, paging and the refresh baseline live in memory for the results view only.
- Nothing else persists in this phase. Recents come with Library.

### Routes

The search route carries `q`, `categoryId`, `categoryName`, `categoryIconCategory`, `brandKey`, `brandName` (10b), and the parser keeps `lat`, `lng` and `overpassQuery` without using them. 12b adds `sort` and `f.*`.

## Copy

Both apps reuse the web's keys (Android: `.` → `_`), English and Spanish from `en-US.json` and `es-ES.json`.

| Key | English |
|---|---|
| `palette.placeholder.default` | Search nearby... |
| `palette.commands.search.groups.suggestedCategories` / `.brands` / `.categories` / `.places` | Categories / Brands / Categories / Places |
| `palette.commands.search.commonCategories.*` (71) | Restaurants, Coffee, Gas, … |
| `palette.commands.search.brand.locationsCount` / `.seeAll` | {count} locations / See all locations |
| `palette.commands.search.loading` | Loading suggestions… (**new**) |
| `palette.commands.search.noResults` | No results found (**new**) |
| `search.results.title` | Search results (**new**) |
| `search.results.updating` | Updating… (**new**) |
| `search.error.title` / `.description` | Search error / Search failed (**new**) |
| `map.searchThisArea` | Search this area |
| `place.brand.locationsCount` | {count} locations |
| `place.list.empty` / `.emptyDescription` | No places found / Try a different search or area (**missing in Spanish**) |
| `offline.retry`, `offline.emptyState.title` / `.description` | Try again, You're offline / Go back online to view this |

## Components

Files mirror the web's: `views/search/`, `components/search/`, `services/search/`, `stores/search/`, `lib/search/`, and `components/map/` for the layer.

### iOS

- **Search field:** keep the dashboard's capsule `TextField` with `.submitLabel(.search)` and `.onSubmit`. While searching, the account button gives way to a close button (`xmark`, glass, 44 pt) that leaves search, and the field shows a clear button (`xmark.circle.fill`) while it has text. Not `.searchable`: the field lives in the dashboard sheet, not a navigation bar. HIG: [Search fields](https://developer.apple.com/design/human-interface-guidelines/search-fields).
- **Suggestions:** a `LazyVStack` in the dashboard's scroll view, with section headers in 12 pt medium secondary (the web's group heading), rows as plain `Button`s with a pressed highlight. Not a `List`: the sheet scrolls as one. `.scrollDismissesKeyboard(.immediately)`.
- **Chips:** a horizontal `ScrollView` holding two `HStack`s of capsule buttons, `.scrollIndicators(.hidden)`, `.contentMargins(.horizontal, 4)`.
- **Results view:** the content sheet's `NavigationStack` page. The header is the page's own heading; `.navigationTitle` with `.toolbarTitleDisplayMode(.inline)` shows the title once it scrolls under the bar, as in 10.
- **Paging:** an `.onAppear` sentinel row is not enough when the page doesn't fill the sheet; observe the scroll geometry (`onScrollGeometryChange`) for the 400 pt margin and re-check after each append.
- **Empty and error:** `ContentUnavailableView` with `magnifyingglass` (empty), `exclamationmark.triangle` (error) and a `.bordered` Try again.
- **Search this area:** a capsule `Button` with `.buttonStyle(.glass)`, `magnifyingglass` and the label, centred at the top of the visible map area, fading and sliding 8 pt on show and hide (200 ms in, 150 ms out).
- **Map:** an `MLNShapeSource` and an `MLNSymbolStyleLayer` drawing both badge and label: `iconImageName` per feature, `iconAllowsOverlap` and `iconIgnoresPlacement` on, `textOptional` on, `symbolSortKey` from the feature. Badge images are rendered once per icon × category × flavour and added with `style.setImage(_:forName:)`. Taps query that layer first with the 44 pt box from 10.

### Android

- **Search field:** keep the dashboard's field. While searching its leading icon becomes `arrow_back`, which leaves search (system back does the same), and a trailing `close` clears the text while there is any. M3: [Search](https://m3.material.io/components/search/overview).
- **Suggestions:** rows in the dashboard's column with section headers in `labelMedium`, `onSurfaceVariant`. Custom 48 dp rows (`Modifier.clickable` with a ripple), not 56–72 dp `ListItem`s (parity step 4).
- **Chips:** `AssistChip`s with a leading `ItemIcon`, in two `Row`s inside one `horizontalScroll`. M3: [Chips](https://m3.material.io/components/chips/overview).
- **Results view:** the content sheet page with `SheetHeader`, its title empty until the heading scrolls out, as in 10. The list is a `LazyColumn`; page when `layoutInfo` puts the end within 400 dp, and re-check after each append.
- **Empty and error:** icon, title, description and an `OutlinedButton`, centred, as in 10.
- **Search this area:** a small `ElevatedButton` with `search` and the label, top centre of the visible map area, with `AnimatedVisibility` (fade and 8 dp slide). M3: [Buttons](https://m3.material.io/components/buttons/overview).
- **Map:** a `GeoJsonSource` and a `SymbolLayer` with `iconImage(get("badge"))`, `iconAllowOverlap(true)`, `iconIgnorePlacement(true)`, `textOptional(true)` and `symbolSortKey(get("sortKey"))`. Badges are added with `style.addImage`. Taps use `queryRenderedFeatures` on that layer first.

## Dependencies

1. **From earlier phases:** 10 (seed list, `getPlaceRoute`, palette, fit-bounds, runtime GeoJSON and symbol layers, map tap) and 10b (the `PlaceCard` row and its skeleton, the search route's brand params). Search can't start before both.
2. **Badges on native.** Neither app adds a runtime image to the style yet, and the baked sprite (03) only holds the `poi|…` badges the basemap's own expressions name, not every preset icon a result can carry. Each app needs a badge renderer: the disc plate, the glyph from 09a's Lucide font or Maki art knocked out of it in the ink, the ring, and the lift, matching `composeBadge`. The colours come from `poiBadgeColors(category, flavor, palette)`:
   - **Style export:** add a `poi-badge-colors.json` per flavour (plate, ink, ring and lift for every category, resolved from `lib/map-style/tokens.ts`) and the badge metrics (`MARKER_PLATE_SIZE`, `MARKER_GLYPH_RATIO`, `MARKER_BADGE_RING_WIDTH`, the lift blur and drop from `poi-badge.ts`) to `manifest.json`'s files, so the apps don't restate them.
     - *Done:* `manifest.json` `files` lists `poi-badge-colors.json` and `poi-badge-metrics.json` (hashed like the other files). The colours file is keyed by flavour, then category id (the server's `categoryPalette`, `default` included): `{ "light": { "food_and_drink": { "plate": "#f6e0cb", "ink": "#954d04", "ring": "#954d04", "lift": "rgba(0,0,0,0.34)" }, … }, "dark": { … } }`, from `poiBadgeColorsFile` in `lib/map-style/style-export.ts`, which calls `poiBadgeColors` with the served palette. The metrics file is `POI_BADGE_METRICS`: `{ "plateSize": 19, "glyphRatio": 0.57, "ringWidth": 1.9, "liftBlur": 2.2, "liftDrop": 0.7 }`, CSS pixels except the ratio.
3. **Engine plumbing in both apps:** a camera-idle callback that knows whether the last move was the app's own; visible bounds from the sheet's obstruction; and a per-layer `visibility` toggle that the POI group and the results layer share without fighting the `poiLabels` setting.
4. **Web i18n** (both locales, used by the web in the same change):
   - New: `palette.commands.search.loading`, `palette.commands.search.noResults`, `search.results.title`, `search.results.updating`, `search.error.title`, `search.error.description`.
   - Missing in Spanish: `place.list.empty`, `place.list.emptyDescription`.
   - *Done:* all eight in `en-US.json` and `es-ES.json`. `CommandPalette.vue` uses `palette.commands.search.loading` and `.noResults`; `Search.vue` uses `search.results.title`, `.updating`, `search.error.title`, `search.error.description` (as the fallback when the error has no message) and `offline.retry` for Try again. "Advanced Search" is left as is (open question 10).

## Acceptance checks

1. **Empty query.** Tapping the field expands the sheet to full and shows the Categories chips in two rows, Restaurants and Coffee leading; the Library and Recents are hidden until search ends.
2. **Typing.** "starbucks" in uptown Charlotte shows a Brands row with the logo and its location count, then Places. "coffee" shows a Coffee chip under Categories. Typing quickly doesn't flicker back to older rows.
3. **Chip.** Tapping Coffee opens the results with the Coffee header and a food-coloured icon, the sheet at half, and badges with names on the map while the basemap's POIs are hidden.
4. **Commit.** Typing "freedom" and pressing Search lists text results with "Search results" as the title. Back closes the results; badges go and POIs return.
5. **Match.** Committing an exact place name opens that place directly; back lands on its results list, not the place again. Committing a category's name ("cafe") opens that category's results.
6. **Brand.** A brand result opens brand results with its logo and "N locations", and the camera frames the nearest dozen at zoom 15 or wider.
7. **Sparse category.** `--url "/search?categoryId=amenity/fuel"` far from fuel stations frames the nearest ones instead of an empty view.
8. **Paging.** Scrolling the Coffee results loads more with a spinner and no duplicate rows, until the server has no more.
9. **Refresh.** Signed in without auto-refresh, panning well away shows Search this area; tapping it replaces the results without moving the camera. With auto-refresh, Updating… shows in the header and the results update on their own.
10. **Badge tap.** Tapping a badge opens that place with its name at once. Back shows the same list, scrolled where it was, and the badges again.
11. **States.** A category with nothing nearby shows No places found. With the network off, a search shows You're offline with Try again. A failing server shows Search error with Try again.
12. **Theme.** Switching to dark with results showing keeps the badges and labels, in the dark colours.
13. **Routes from other features.** The category line, a display chip, See all <brand> and a Find nearby chip each open real results with the right title.
14. **Unit tests:** `searchMatchRoute`, `createSearchResultsRoute`, `createBrandResultsRoute`, `chipRows`, the map-bounds helpers, `getSearchResultIconName` and `getSearchResultName` (current location, bookmark, unnamed and generic types), `autocompleteResultToPlace`, the category-title fallback, the suggestions grouping and dedupe (a pure function in the apps), and the store's append dedupe and `hitMaxResults`, with the web's cases.

## Screenshots

Phone portrait. Web references at 390 × 844 with the same account. The dashboard states need typing, so drive them with a debug `--search "<query>"` launch argument that focuses the field and types the query. Pick the brand at the first build and record its key here.

| Name | State | Web |
|---|---|---|
| `light-search-empty` | field focused, empty query | `/`, palette focused |
| `dark-search-empty` | as above, dark | same |
| `light-search-typed` | `--search coffee` | `/`, "coffee" typed |
| `light-search-brand-suggestion` | `--search starbucks` | `/`, "starbucks" typed |
| `light-search-results-category` | half | `/search?categoryId=amenity/cafe&categoryName=Coffee&categoryIconCategory=food_and_drink` |
| `dark-search-results-category` | as above, dark | same |
| `light-search-results-map` | as above, at peek: the badges and labels | same |
| `light-search-results-text` | half | `/search?q=freedom` |
| `light-search-results-brand` | half, framed | `/search?brandKey=<key>&brandName=Starbucks` |
| `light-search-this-area` | category results, map panned, free account | same as category |
| `light-search-loading` | skeleton rows (stall the request) | same as category |
| `light-search-empty-results` | No places found | a category with nothing in view and none nearby |
| `light-search-error` | Search error (point the app at a server that fails the request) | same |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Leaving search:** iOS swaps the account button for a close button; Android turns the leading search icon into a back arrow, as Material's search pattern does. The web uses an × at the end of the field.
- **Touch only:** no command list, hotkey hints, arrow-key picking or Tab to Ask; Return always commits the typed query, as it does on the web until a row is picked with the keys.
- **Badges** are a symbol layer on both platforms rather than views over the map, so a hundred results stay cheap. With overlap and placement ignored they behave like the web's DOM markers.
- **Android: category chips are suggestion chips.** Material's [suggestion chips](https://m3.material.io/components/chips/guidelines) are the chip for "dynamically generated suggestions", which is what these are; assist chips start actions. They keep the 48 dp touch target, so the two rows sit 16 dp apart instead of 8.
- **Android: the account button steps aside while searching.** The field takes the full width, as Material's expanded [search view](https://m3.material.io/components/search/guidelines) does.
- **Android: results are list rows with dividers,** as Google Maps lists results, rather than cards 8 dp apart. The header is a `titleLarge` row with the sheet's close button at its end, matching the place view (10).
- **Android: only the user's own moves offer Search this area.** A camera idle refreshes only when the move included a gesture, so the sheet's padding changing the visible area never counts as panning.
- **iOS: suggestions are a plain system `List`** with section headers, inset separators and 44 pt rows (icon, title in `.body` medium, second line in `.subheadline` secondary), as Apple Maps lists suggestions; the field stays the dashboard's capsule rather than `.searchable`, which needs a navigation bar the persistent sheet doesn't have ([Search fields](https://developer.apple.com/design/human-interface-guidelines/search-fields), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables)). Category chips are `.bordered` small capsules in two rows that scroll together.
- **iOS: the results title is the sheet's navigation title** (`.inlineLarge`, as the place view's), with the brand's location count or Updating… as its `navigationSubtitle`. There is no category icon or brand logo beside it, matching 10's iOS header, which drops the category tile and the logo ([Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets)).
- **iOS: results are a plain `List` of the place rows** with inset separators, as Maps lists results, rather than cards 8 pt apart. Skeletons are redacted place rows; empty, error and offline are `ContentUnavailableView`s.
- **iOS: only the user's own moves count.** A camera idle refreshes or offers Search this area only when the engine reports a gesture, not when the sheet or the app moved the camera.
- **iOS screenshots:** the brand is Starbucks, `brandKey=Q37158`. "freedom" matches the Freedom brand on the current server, so `light-search-results-text` uses `/search?q=freedom%20drive`, which has no match; check 5 uses "freedom park", which matches the park.

## Open questions

1. **Coming back to results re-runs the search on the web** (the view unmounts when a place opens), losing scroll position and pages and refitting a brand. The apps keep the list and restore the layer without a request. Should the web keep its results too?
2. **The refresh baseline mixes two boxes.** After a search the baseline is the visible bounds, but each camera idle compares against `mapService.getBounds()`, the whole map including the area under the sheet. At half height that's already about half "new", so the first small pan offers Search this area (or auto-refreshes). The apps compare visible bounds with visible bounds. The fix belongs in `shouldMapRefresh`.
3. **An empty search shows nothing.** The results block renders only when there are results, loading or offline, so a finished search with no results shows the header and an empty sheet; `PlaceList`'s "No places found" state is unreachable. The apps show it. The fix is to render `PlaceList` once a search has finished.
4. **`searchQuery` reads `route.query.text`** for text searches (`Search.vue`), a param nothing sets, so it's always empty. It only gates the offline list for text searches, which therefore never shows. Should be `q`.
5. **Category header icon missing for everyday categories.** The header's icon comes only from the category store, which is capped at 1,000 presets and misses most single-tag categories (the comment in `common-categories.ts` says so), so Restaurants and Coffee often show no icon. The apps fall back to the `COMMON_CATEGORIES` icon, as the palette action already does for the name.
6. **Typed category chips can lose their colour and name in the route.** The action looks the id up in the store and `COMMON_CATEGORIES` only, ignoring the result's own `title` and `iconCategory`, so a preset outside both opens with a title derived from its id ("Wlan") and the default colour. The apps fall back to the result's own.
7. **Suggestions don't seed the place view.** Opening a place suggestion pushes the route without `setPartialPlace`, so the panel shows its loading state instead of the name and pin it already has, and a Pelias address picked here has nothing for `Place.vue`'s pelias case to keep. The apps seed with `autocompleteResultToPlace`.
8. **See all brand's `lat` and `lng` are ignored.** `BrandSeeAllChip` puts the place's coordinates on the route, but `Search.vue` searches around the map centre. Should the brand search centre on them, so the brand's nearest locations are near the place the user came from?
9. **`hitMaxResults` after paging.** `lastMaxResults` is always 100, but categories page by 30. After four pages, every camera idle counts as "hit max" and refreshes, which throws the pages away.
10. **Dead `overpassQuery`.** The route and `createSearchResultsRoute` carry it and the header has an "Advanced Search" title for it, but nothing sets it and `searchType` never returns `overpass` (the line is commented out). Remove it, or wire up `/search/advanced`?
11. **× on mobile reveals the command list.** With an empty query, the field's × resets the Search command, which shows the desktop command list (Appearance, Map, …) in the dashboard; a second × closes it. The apps leave search in one step.
12. **Placeholder changes on focus.** The web field reads "Search nearby..." until focused, then "Find an item..." (`palette.placeholder.argument`) with a "Search" chip in the field. The apps keep "Search nearby..." throughout.
13. **English literals.** "Search Results", "Search Error", "Try Again", "Updating…", "Loading suggestions...", "No results found." and the error fallbacks are hard-coded in `Search.vue` and `CommandPalette.vue` (*Dependencies* 4).
14. **Results searches aren't cancelled.** `performSearch` has no abort, so a map refresh that returns after a newer search (or a quick second chip) can overwrite its results. The apps cancel the older request.
15. **Two `boundsOfPoints`.** `lib/geo/map-bounds.ts` returns `{ minLat, … }` and `lib/map/camera/map-camera.ts` returns `{ north, … }` under the same name; `map.service.ts` imports the second for visible bounds and `Search.vue` the first for framing. Rename one.
