# 13e · Library: routes and trips

The **Routes** tab lists the user's drawn and imported routes. A route's page shows its line on the map, its distance, time and climb, and can export it as GPX. The **Trips** tab lists saved directions trips. Both have an archive.

Drawing and editing routes is the Route builder feature. Opening a trip, and getting directions along a route, are Directions. Builds on [13](13-library.md) and [13b](13b-collections.md) (the Library shell and list behaviour). This phase clones:

- `web/src/views/library/routes/Routes.vue`, `RouteDetail.vue` (read-only), `views/library/trips/Trips.vue` and `views/library/Archive.vue` (routes and trips)
- `components/library/routes/RouteList.vue`, `RouteCard.vue` and `RouteProfileStats.vue`
- `components/library/trips/SavedTripCard.vue`
- `services/library/routes.service.ts` (list, fetch, delete, archive, the shared hydrate), `route-envelope.ts` and `route-files.service.ts` (export)
- `services/library/saved-trips.service.ts` (list, rename, delete, archive)
- `stores/library/routes.store.ts` and `saved-trips.store.ts`
- `lib/library/route-gpx.ts`, `lib/geo-file/geo-write.ts` (`toGpx`), `lib/data-export/export-geo.ts` (`routeTrack`), `lib/directions/saved-trip.ts`, `lib/directions/travel-mode-colors.ts`, `lib/time-format.ts` (`formatDurationLong`, `formatTimeRange`), with their tests
- `types/routes.types.ts` and `types/saved-trip.types.ts`, re-exporting the server's `RouteBody` and `SavedTrip` row

## Scope

**In this phase:**

1. **Routes tab:** search, sort, the list, empty states, and the row menu.
2. **A route's page:** header, stats, the line on the map, GPX export, archive, delete.
3. **Trips tab:** search, the list, rename, archive, delete.
4. **Archive pages** for routes and trips.
5. Reading private routes and every trip, which are always encrypted.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Drawing a route, editing one (`/routes/new`, `/routes/:id/edit`), importing GPX or KML (`RouteImportDialog`) | Route builder | Built in [27](27-route-builder-layer-editor.md) |
| The route page's Directions button (`builder.toDirections`), and Start | Directions, Guidance | Start is disabled on the web too ("coming soon") |
| The route page's insights: elevation and surface charts and their map highlight (`RouteInsights`, `useRouteInsightsLayer`) | Route builder | Built in [27](27-route-builder-layer-editor.md) (27b) |
| Direction chevrons and straight-line segments on the route line | Route builder | Built in [27](27-route-builder-layer-editor.md) (27b) |
| Opening a trip (`/directions/trip/:id?…&st=`), its leg chips (`TripLegChips`), saving a trip, sharing a trip (`useTripShare`, a planned-trip snapshot) | Directions | The trip page and its snapshots are Directions |
| "Copy share link", Share, Turn off link, `/r/:token` | 13h | Public links |

## Routes tab (`RouteList.vue`)

- **Toolbar:**
  - Search `library.search.routes`, matching name and description.
  - Sort by Name, Last modified and Distance (`general.name`, `general.lastModified`, `library.sort.distance`).
  - The add menu (**Draw a route**, **Import GPX or KML**) waits for Route builder, so this phase has no add button.
- **Rows** (`RouteCard`), unarchived only, compact:
  - **Icon** by mode: walking `Footprints` cobalt, cycling `Bike` forest, driving `CarFront` violet (`md`).
  - **Title:** the name, else "Untitled route" (hard-coded on the web; see *Dependencies*). A 12 pt lock after it for a private route.
  - **Second line**, one line, joined with ` · `:
    - The mode, translated (see *Open questions*).
    - The distance (`route.distance`, else `body.stats.distance`), formatted with 10's distance rules.
    - The description.
  - **Tap** opens `/routes/:id`.
  - **Menu:**
    - *Edit:* waits for Route builder.
    - *Copy share link:* 13h.
    - **Archive** / **Unarchive**.
    - **Delete** (destructive), asking first (see *Open questions*).
- **Empty:**
  - A `Route` icon, "No routes yet" (`library.empty.noRoutes`). The **Create route** action waits for Route builder.
  - With a query: the no-match state with Clear search.

## A route's page (`RouteDetail.vue`)

- **Open:**
  - `GET /library/routes/:id`, then hydrate it (*Reading routes*).
  - Draw it (*Map*) and fit its bounds with 10's padding.
- **Not found:** "Route not found" (hard-coded; see *Dependencies*). A route whose body won't open shows its title with the unreadable line from *Reading routes*.
- **Header:** the sheet's back button (02), then:
  - The mode icon (20 pt, the mode colour).
  - The title, semibold, with a lock when private.
  - The description in secondary text.
- **Stats card** (`RouteProfileStats`, `StatRow`), bordered:
  - The distance first and largest.
  - Then the duration (`Clock`, `formatDurationLong`), the elevation gain (`ArrowUpRight`) and the elevation loss (`ArrowDownRight`), each only when it isn't zero.
  - Values come from the row's `distance`, `duration`, `elevationGain` and `elevationLoss`, else `body.stats`.
- **Actions row:**
  - **GPX** (`library.routeDetail.gpx`): exports the route (below). Disabled without a geometry.
  - **More menu:** Archive / Unarchive, and **Delete route** (`library.routeDetail.deleteRoute`, destructive, asking first). Deleting goes back.
  - *Directions*, *Start*, *Edit* and *Share* wait (see *Deferred*).

### GPX export (`route-gpx.ts`, `route-files.service.ts`)

`routeGpx` writes GPX 1.1:

- **A `<rte>`:** the waypoints, each with its name.
- **A `<trk>`:** the full geometry, with elevation where `body.elevation` has it. Only when the geometry has more than one point.
- **Metadata:** named after the route.

Port `toGpx` and `routeTrack` with their tests. The file name is the route's name with unsafe characters removed, plus `.gpx`. Hand it to the system share sheet (iOS) or the Storage Access Framework's create-document intent (Android).

### Map

While a route's page is open:

- **Source** `route-builder-line` (GeoJSON LineString from `body.geometry`, `[lng, lat]` pairs).
- **Two line layers:**
  - **Case** `route-builder-line-case`: `getTravelModeCaseColor(mode)`.
  - **Line** `route-builder-line-main`: `getTravelModeColor(mode)`.
  - Widths, joins and caps as `route-builder-layer.ts`.
- **Markers:** a start and an end marker (`route-builder-` waypoint handles in read-only mode: no drag, no menu). A closed loop shows one marker.
- **Order:** below the selected-place pin, above the basemap's labels.
- **Cleanup:** removed when the page closes. Style reloads re-add them.

### Reading routes (`route-envelope.ts`)

- **`metadataEncrypted` is always present, for both schemes.** Open it with the route metadata key (13) to get `name`, `description`, `icon`, `iconPack` and `iconColor`.
  - If it won't open (no identity, wrong keys), the fields stay empty and the row shows "Untitled route".
  - If the name is still empty, fall back to `body.name`.
- **Shareable routes:** the plain `body` holds `waypoints`, `geometry`, `elevation`, `segments`, `preferences` and `stats`. The plain `distance`, `duration`, `elevationGain` and `elevationLoss` columns are set too.
- **Private routes:** `body` is null. Open `bodyEncrypted` with the route body key. If it fails, the page shows the route as unreadable (`library.routeDetail.unreadable`) with no line or stats.
- **Body fields** follow `RouteBody` in `server/src/schema/routes.schema.ts`:
  - `waypoints [{ lat, lng, name?, pathMode? }]`
  - `geometry [[lng, lat]]`
  - `elevation? number[]`
  - `segments?`, `pathMode?`, `preferences?`
  - `stats? { distance, duration, elevationGain?, elevationLoss? }`, in metres and seconds
  - Keep unknown fields.

## Trips tab (`Trips.vue`, `SavedTripCard.vue`)

Saved trips are always end-to-end encrypted: both the name and the trip.

- **Loading:**
  - A spinner only while the list is empty.
  - Fetch on appear, on foreground and (Android) on reconnect.
  - On failure, keep the trips already shown. With none, show the failure in the list, never as a toast.
- **Toolbar:** search `library.search.trips`, a substring match on the name. No sort menu: newest first, as the server returns them.
- **Rows,** unarchived only, two lines:
  - **Icon:** `Route` cobalt (`md`).
  - **Title:** the name, else `library.entities.trips.untitled`.
  - **Second line:**
    - **Readable:** the start date, weekday and month abbreviated in the locale ("Tue, Mar 4"), then ` · ` and the time range (`formatTimeRange(startTime, endTime)`) from `body.trip`.
    - **Unreadable** body: `library.trips.unreadable`.
  - *Leg chips:* Directions.
  - **Tap:** waits for Directions; until then the row isn't tappable.
  - **Menu:**
    - **Rename** (`library.trips.rename`): a prompt titled Rename, with the current name and Save. It re-seals the metadata and sends `PUT /library/trips/:id { metadataEncrypted }`. A failure shows `library.trips.saveFailed`.
    - *Share:* Directions.
    - **Archive** / **Unarchive**.
    - **Delete** (destructive), asking first. A failure shows `library.trips.deleteFailed`. Confirms with `history.deleted` and **Undo**, which re-saves the trip under a new id.
- **Empty:**
  - A `Bookmark` icon, `library.trips.empty.title` and `.description`.
  - The **Plan route** action (`directions.planRoute`) opens Directions.
  - With a query: `SearchIcon` and the no-match state with Clear search.

**Reading trips** (`openTrip`): open `metadataEncrypted` with the trip metadata key and `bodyEncrypted` with the trip body key (13). The body is `{ request, trip }`:

- `request`: the trip URL's planning query (`wp`, `mode`, `sort`, `depart`, `sig`).
- `trip`: a `TripOption` (`id`, `startTime`, `endTime`, `segments`, …).

Decode `trip` leniently: only `id`, `startTime` and `endTime` are needed in this phase. Keep the rest for Directions.

## Archive pages

`/library/archive/routes` and `/library/archive/trips`, titled `library.archive.title.routes` / `.trips`, built like 13b's. Rows offer Unarchive.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/routes` → `Route[]` | `library:read`, own routes | Routes tab |
| `GET /library/routes/:id` | `library:read`, owner | Route page |
| `PUT` / `DELETE /library/routes/:id/archive` → `Route` | `library:write`, owner | Archive |
| `DELETE /library/routes/:id` → 204 | `library:write`, owner | Delete |
| `GET /library/trips` → `SavedTrip[]`, newest first | `library:read` | Trips tab |
| `PUT /library/trips/:id { metadataEncrypted }` | `library:write`, owner | Rename |
| `PUT` / `DELETE /library/trips/:id/archive` | `library:write` | Archive |
| `DELETE /library/trips/:id` → 204 | `library:write` | Delete |
| `POST /library/trips`, then `PUT /library/trips/:id { metadataEncrypted, bodyEncrypted }` | `library:write` | Undo of a delete (re-save) |

- **No live updates:** there are no realtime events for routes or trips. Refetch on appear and on foreground.
- `GET /library/trips/:id` exists but nothing uses it.

### Stored state

| What | Where |
|---|---|
| Route list (metadata decrypted only in memory; cache the rows without decrypted fields) | the device, for first paint |
| Trips | memory only, as the web |

## Copy

| Key | English |
|---|---|
| `library.search.routes` / `.trips` | Search routes… / Search trips… (`library.search.routes` is **missing in Spanish**) |
| `library.sort.distance` | Distance (**missing in Spanish**) |
| `library.empty.noRoutes` | No routes yet (**missing in Spanish**) |
| `library.routeDetail.gpx` / `.deleteRoute` | GPX / Delete route |
| `library.entities.routes.title.*`, `library.entities.trips.title.*`, `library.entities.trips.untitled` | route(s), trip(s), Untitled trip |
| `library.trips.rename` / `.unreadable` / `.loadFailed` / `.saveFailed` / `.deleteFailed` | Rename / Can't open this trip on this device / Couldn't load your trips / Couldn't save this trip / Couldn't remove this trip |
| `library.trips.empty.title` / `.description` | No saved trips yet / Save a trip from its details to find it here |
| `library.archive.title.routes` / `.trips` | Archived routes / Archived trips |
| `directions.planRoute` | Plan route |
| `history.deleted` | Deleted {name} |

## Components

### iOS

- **Lists:** as 13b: a `.plain` `List`, `.searchable`, sort `Menu`, swipe actions for Archive and Delete.
- **Route page:** a `ScrollView` with a grouped stats card. The stats are a `Grid` of value-over-label pairs, the distance in `.title2`. GPX is a `.bordered` button that runs the export and then a `ShareLink`-style activity view (`UIActivityViewController`) for the file. HIG: [Activity views](https://developer.apple.com/design/human-interface-guidelines/activity-views).
- **Rename:** an `.alert` with a `TextField` and Save.
- **Delete confirmation:** `.confirmationDialog`.

### Android

- **Lists:** as 13b.
- **Route page:** a `LazyColumn` with an `OutlinedCard` for stats. GPX is an `OutlinedButton` that launches `ActivityResultContracts.CreateDocument("application/gpx+xml")`.
- **Rename:** an `AlertDialog` with an `OutlinedTextField`.
- **Delete confirmation:** an `AlertDialog`.

## Dependencies (outside the apps)

1. **Web i18n:** Done: `library.entities.routes.untitled`; `library.routeDetail.notFound` / `.deleted` / `.unreadable` / `.copyShareLink` (the other menu items use `general.edit` / `general.delete`); Spanish for `directions.modes.*`, `library.search.routes`, `library.sort.distance`, `library.empty.noRoutes`; `library.dialog.deleteRoute.title` / `.description` and `library.dialog.deleteTrip.title` / `.description`. The web uses the delete confirmations and `.unreadable`; it doesn't translate the mode yet (*Open questions*).
   - Keys for the route strings hard-coded on the web: "Untitled route", "Route not found", "Route deleted", and the RouteCard menu items. Suggested keys: `library.entities.routes.untitled`, `library.routeDetail.notFound`, `library.routeDetail.deleted`, `library.routeDetail.unreadable`.
   - Translated mode names (`directions.modes.walking` etc. if they exist, else new keys).
   - The three missing Spanish keys above.
   - A delete confirmation for routes and trips: `library.dialog.deleteRoute.*` and `library.dialog.deleteTrip.*`.
2. **Route builder** later adds editing, import and insights on this page.

## Acceptance checks

1. **Web data.** Routes drawn on the web, shareable and private, list with their names, modes and distances. A private route's page draws its line and stats.
2. **Without the identity**, route rows read "Untitled route" (the name is always encrypted), and a private route's page says it can't be opened.
3. **Sort by Distance** orders longest last (asc) and flips on a second tap.
4. **Route page.** The line is drawn in the mode colour and framed above the sheet. The stats match the web's.
5. **GPX.** Exporting a cycling route gives a file that opens in a GPX viewer with the same track and waypoints as the web's export.
6. **Archive and delete.** Archiving a route moves it to the archive page. Deleting asks first and removes it on the web.
7. **Trips.** Trips saved on the web list with their names, dates and times. Renaming one shows the new name on the web. Deleting and then Undo brings it back.
8. **Unreadable trip.** A trip from another identity shows "Can't open this trip on this device".
9. **Unit tests** port `route-gpx`, `toGpx`, `routeTrack`, `saved-trip`, `formatTimeRange` and `formatDurationLong`, and cover route hydration (metadata always, body only when private, the `body.name` fallback).

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-library-routes` | Routes tab, one private | `/library/routes` |
| `dark-library-routes` | as above, dark | same |
| `light-route-detail` | A cycling route with climb | `/routes/<id>` |
| `light-route-detail-map` | as above at peek: the line | same |
| `light-library-trips` | Trips tab | `/library/trips` |
| `light-library-trips-empty` | No trips | same |
| `light-library-archive-routes` | Archived routes | `/library/archive/routes` |

## Platform differences

- **GPX export (both):** the share sheet (iOS) or a save-file picker (Android) instead of a browser download.
- **Directions on a route's page (Android):** Directions (14) has shipped, so the button is live. It plans from the route's first to its last waypoint in the route's mode, because 14 holds two stops until 14d; Start stays out until Guidance.
- **Opening a saved trip (Android):** rows with a readable body open the trip page (`/directions/trip/:id?…&st=`), which is 14b's placeholder until it ships. Unreadable rows aren't tappable.
- **Deleting a route (Android):** confirms with "Route deleted" and no Undo, since re-creating a route is the Route builder's `POST`. A failed delete shows `library.routeDetail.deleteFailed` (new key; the web hard-codes "Failed to delete route").
- **Directions, opening a saved trip and deleting a route (iOS):** as Android's three entries above, so both apps behave the same.
- **GPX (iOS):** a `ShareLink` to a file written when the page opens, so the share sheet appears on the first tap ([HIG: Activity views](https://developer.apple.com/design/human-interface-guidelines/activity-views)). The file name is `geoFilename`'s slug plus `.gpx`.
- **Stats card (iOS):** a filled rounded panel rather than a bordered card, as grouped content reads on iOS; the climb and descent use `arrow.up.right` / `arrow.down.right`.
- **Sort by Distance (both apps, as the web):** the first tap sorts longest first (`useLibrarySort` starts every field but Name descending) and a second tap flips it, so acceptance check 3's "longest last" is the second tap.
- **Trips in the archive (iOS):** archived rows aren't tappable, matching 13b's archive rows; Unarchive is in their menu and swipe.
- **Undo banners (iOS):** the shared banner window was never installed, so no iOS confirmation or Undo showed; it now is, and keeps touches inside the banner.

## Open questions

1. **Untranslated mode word.** `RouteCard` shows `capitalize(route.mode)`, the raw English word. The apps translate it.
2. **No confirmation on delete** for routes and trips. Fixed on the web: deleting a route (list or page) or a trip asks first with `library.dialog.deleteRoute.*` / `.deleteTrip.*`, and a private route whose body won't open shows `library.routeDetail.unreadable` instead of stats.
3. **Route names are always encrypted, even for shareable routes,** so a signed-out link viewer, or the owner on a device without the identity, sees "Untitled route" (13h). Canvases and collections keep shareable metadata in plain text. Should route metadata follow them?
4. **`RouteDetail` doesn't match the other detail views.** It uses `PanelLayout` with its own back button, navigates by a string route name, and derives the link token with `url.split('/').pop()`.
5. **`bodyNonce` is unused.** The routes table has the column and PUT accepts it, but no client sends or reads it.
6. **The Trips tab ignores the sort and fuzzy-search conventions** of the other tabs.
