# 21 · Offline maps

Save an area of the map so it works with no connection: the map itself, the layers the user picks, places to search and open, scheduled transit times, and walking, cycling and transit directions. A saved area keeps itself up to date, can be kept until a chosen day, and is renamed, resized, updated and deleted from the Offline maps page. Writes the user makes with no connection (saving a place, editing a route or canvas) wait in a queue and sync when the connection comes back; the Pending changes sheet shows what is waiting.

The web saves areas into Cache Storage through a service worker and answers search and directions from a Web Worker. The apps keep the same areas, packages, statuses and copy, but store tiles in MapLibre Native's own offline database and download in the background, as Apple Maps and Google Maps do.

Builds on [03](03-basemap.md) (bundled and cached styles, the asset URL transform), [04b](04b-decks-tunnels.md) and [06](06-terrain.md) (decks, tunnels, terrain), [09](09-layers.md) (layers and groups), [09b](09b-accent-colour.md) (the accent), [10](10-place.md) (place loading), [12](12-search.md) (search), [13a](13a-data-layer.md) (device database, connectivity, the mutation queue engine), [13c](13c-saving-places.md) (bookmark writes), [14](14-directions.md) and [14e](14e-guidance.md) (planning and rerouting), [15](15-transit.md) (departures, the Portolan layer) and [17](17-canvas.md) (canvas writes).

## Phases

| Phase | What ships | Clones | Needs |
|---|---|---|---|
| **21b** · Saving and managing areas | The Offline maps page (list, map overlay, storage line), Save an area and Edit (the frame, Include, Use offline, Keep), the download pipeline (engine packs for tiles, background downloads for packages), pause, resume, update, rename, keep-until, delete, expiry, timetable refresh, the ambient tile cache | `views/offline/OfflineMaps.vue`, `NewOfflineMap.vue`; `components/offline/RegionRow.vue`, `RegionFrame.vue`, `KeepUntilPicker.vue`, `StorageMeter.vue`; `composables/offline/useOfflineLayerOptions.ts`, `useOfflineRegionLayer.ts`; `stores/offline.store.ts`; `services/offline/offline-cache.service.ts`, `tile-sample.service.ts`; `lib/offline/region-plan.ts`, `tile-math.ts`, `layer-options.ts`, `offline-packages.ts`, `keep-until.ts`, `format-bytes.ts`, `offline-cache-key.ts` (`packageUrl` only); `types/offline.types.ts`; `server/src/types/offline-package.types.ts`; `server/src/controllers/offline/offline.controller.ts` (contract only) | 03, 09, 09b, 13a |
| **21c** · Search and places offline | The offline engine (loading packages, the place index), search with no connection (`searchLocally`: coordinates, what3words, saved places, recents, saved areas), opening a place page from a saved area, the search and place notices | `services/offline/offline-engine.service.ts`, `offline-engine.worker.ts`, `offline-engine.types.ts`; `lib/offline/search/place-index.ts`, `package-place.ts`; `lib/search/local-search.ts`, `tokenize.ts`; `services/search/search.service.ts` (`searchLocally`, `getAutocomplete`'s fallback); `services/place/place.service.ts` (`seedPlaceFromOffline`); `views/place/Place.vue` (`loadWithLocalFallback`, `shownOffline`); `components/offline/OfflineDataNotice.vue` | 21b, 12, 10; 13c and 13d for saved and recent places |
| **21d** · Departures and directions offline | Scheduled departures from a saved timetable, walking, cycling and transit trips planned on the device, the walking and cycling reroute fallback, the departures and directions notices | `lib/offline/transit/timetable.ts`, `stop-board.ts`, `raptor.ts`; `lib/offline/streets/street-graph.ts`, `street-router.ts`; `lib/offline/offline-trips.ts`; `composables/place/useWidgets.ts` (`offlineWidget`); `services/directions/directions.service.ts` (`planFromSavedAreas`); `services/guidance/reroute.service.ts` (`rerouteFromSavedAreas`); `stores/directions/directions.store.ts` (`plannedOffline`) | 21c, 14, 14b, 15b; 14e for rerouting |
| **21e** · Pending changes | Every entity's queued-write handlers (bookmarks, routes, canvases), queueing when offline or when a write dies on the network, the sync status chip, the Pending changes sheet, the failure toast with Review | `services/library/bookmark-mutations.ts`, `route-mutations.ts`, `canvas-mutations.ts`, `mutation-handlers.ts`; the offline branches of `bookmarks.service.ts`, `routes.service.ts`, `canvases.service.ts`; `components/sync/SyncStatus.vue`, `SyncQueuePanel.vue`, `SyncQueueDialog.vue`; `stores/sync.store.ts` (the failure toast, `reviewOpen`) | 13a, 13c; route handlers wait for route writes (Route builder), canvas handlers for 17b |
| **21f** · Tiles ahead on a route | Fetching the tiles along the road ahead while guidance runs, into the engine's ambient cache | `services/guidance/route-prefetch.service.ts`, `composables/guidance/useRoutePrefetch.ts`, `lib/guidance/route-tiles.ts` | 14e, 21b's ambient cache |

Ship 21b, then 21c, then 21d. 21e needs only 13a and 13c and can ship first. 21f needs only 14e and the ambient cache setting from 21b. Each phase has its own acceptance checks and screenshots.

## Scope

**Not planned:**

| What | Why |
|---|---|
| Satellite and hybrid imagery offline | Esri and Google forbid bulk saving. The web excludes them (`NO_BULK_HOSTS`, `NO_BULK_PROXIES`) and so do the apps. |
| 3D landmark and bridge models offline (`/proxy/barrelman/landmarks/models/*`, `bridges/models/*`) | The fork's object layers fetch them outside any style source, so no region can carry them. The web doesn't save them either. |
| Photorealistic 3D, street view imagery, live vehicles, live departures | Live or licensed data. |
| Driving directions offline | Saved areas' street packages carry only foot and bike access (`STREET_FLAGS`), and the web plans no driving offline. Driving *reroutes* work offline inside the active route's corridor ([14i](14i-corridor-reroute.md)). |
| Automatic suggested areas (home, upcoming trips), "Optimize storage" | Neither the web nor its copy has them. See *Open questions*. |
| Flushing the queue in the background | 13a's open question 13. Queued writes wait for the next foreground with a network, as on the web. |

## What works offline

| | With a saved area | Without one |
|---|---|---|
| Map | Every tile the area saved, at every zoom it saved, plus the ambient cache | The ambient cache (recently seen tiles), the bundled style, Latin glyphs, sprites and globe (03) |
| Search (21c) | Coordinates, what3words, saved and recent places, then the area's places and stops | Coordinates, what3words, saved and recent places |
| Place pages (21c) | Name, kind, address, hours text, phone, website, and departures for stops | Whatever the seed holds (a saved, recent or coordinate place) |
| Departures (21d) | Scheduled times from the area's timetable, for 14 days from its last refresh | none |
| Directions (21d) | Walking, cycling and transit inside one area | none |
| Rerouting (21d) | Walking and cycling | none |
| Saving and editing (21e) | Queued, synced on reconnect | Queued, synced on reconnect |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Routes | `AppRoute.offlineMaps`, `.offlineMapsNew`, `.offlineMapsEdit(id:)`, parsed and built for `/offline-maps`, `/offline-maps/new`, `/offline-maps/:id/edit` | `Route.OfflineMaps`, `.OfflineMapsNew`, `.OfflineMapsEdit(id)` in `RoutePath.kt` |
| Views | 21b built: `views/offline/OfflineMapsView.swift` and `NewOfflineMapView.swift` (see *iOS build notes*) | placeholder pages |
| Entry point | the dashboard's Offline maps tile (cobalt, `icloud.and.arrow.down`) | the dashboard tile (`ic_cloud_download`) |
| Engine offline storage | `MLNOfflineStorage.shared.delegate = BasemapAssetTransform` answers web-origin assets from the bundle (03); no packs | `LocalWebFileInterceptor` on the engine's OkHttp client (03); no regions |
| Tile cache | the engine's default ambient cache | same |
| Queue engine | `services/sync/MutationQueue.swift`, `MutationRegistry.swift`, `MutationHandlers.swift` (only `debug:echo`), `stores/SyncStore.swift` | `services/sync/MutationQueue.kt`, `MutationRegistry.kt`, `MutationRepository.kt`, `DebugEchoMutation.kt`, `stores/SyncStore.kt` |
| Canvas body queue | `canvas:saveBody` lands with 17b | same |
| Local search | none (12 defers it); `WhatFreeWords` exists for place details | same |
| Directions | `services/directions/DirectionsService.swift`, `stores/directions/DirectionsStore.swift` (14, in progress) | same, Kotlin |

## How areas map to MapLibre Native (decision)

### What the web does

- The download sheet reads the **live map**: every style source with enumerable `{z}/{x}/{y}` tiles, minus the ones layers own, is the basemap option; raster-dem sources are 3D terrain; every top-level layer group and loose layer is its own option, and a transit layer adds the Portolan pyramids (`buildLayerOptions`).
- `planRegion` lists every tile URL per source over the area (minzoom to a capped maxzoom: vector 14 by default and 16 at most, raster 16, raster-dem 12), plus sprite and glyph files.
- `downloadRegion` fetches them six at a time into Cache Storage `offline-regions`, keyed by URL without a `token` param, keeping 200, 204 and 404 responses. The service worker answers any request from that cache first.
- Packages (`places`, `timetable`, `streets`) are fetched through the API client (they need the session) into the same cache, then read by the worker.

### What MapLibre Native offers

- **Offline packs** ([`MLNOfflineStorage`](https://maplibre.org/maplibre-native/ios/latest/documentation/maplibre/mlnofflinestorage), [`OfflineManager`](https://maplibre.org/maplibre-native/android/api/)): a region is a **style URL** plus bounds plus a zoom range (`MLNTilePyramidOfflineRegion`, `OfflineTilePyramidRegionDefinition`). The engine loads the style, then downloads every source's tiles over the bounds and zooms, the glyph ranges for every font stack in the style's symbol layers, and the sprite. Resources go into the engine's SQLite database, shared and reference-counted across packs, keyed by URL. The map reads that database before the network and falls back to a stale copy when the network fails.
- **The ambient cache:** the same database, for everything the map loads outside a pack, evicted least-recently-used past `maximumAmbientCacheSize`. Resources can also be put into it directly (`preloadData(_:forURL:…)`, `putResourceWithUrl`).
- **Limits:** a pack has one zoom range for all its sources, and its style must be reachable at a URL. There is no per-resource failure count; errors arrive as notifications and the engine retries.

The apps load their style as **substituted JSON**, not a URL (03), and add sources at runtime that no style file contains: the tunnel cuts (`Map::setTunnels`, as the core source `parchment:tunnel-cuts`), the deck param on the detail source, terrain's DEM source, overlay layer sources and Portolan pyramids.

### Options

| | A. App-side downloader into the ambient cache | **B. Engine packs over a generated region style (recommended)** | C. Fork API: packs from inline style JSON or a source list |
|---|---|---|---|
| How | Port `planRegion`, fetch every URL, `preloadData` each into the database | Write a region style JSON per area holding exactly the sources to save, with the runtime's tile URLs, serve it at a reserved URL through the existing URL transform and interceptor, and create packs from it | Add `MLNTilePyramidOfflineRegion(styleJSON:…)` / a definition with sources, in the fork, documented in `FORK.md` |
| Kept from eviction | **No.** Ambient resources are evicted past the cache size, so a saved area can silently disappear | Yes: pack resources are never evicted | Yes |
| Background downloads | App code, so a background `URLSession` could carry it, but 30,000 small tasks is exactly what background sessions are bad at (discretionary, throttled) | The engine's own network stack, foreground or kept alive by a background task | Same as B |
| Progress, pause, resume, update, delete | All app code | Engine (`progress`, `suspend`, `resume`, `invalidatePack`, `removePack`) | Engine |
| Engine work | none | none expected (see *Engine questions*) | a fork change, ported to both apps and recorded in `FORK.md` |

### Recommendation: B

1. **One area, several packs.** A pack's zoom range applies to every source in it, so an area is split by the zoom its sources stop at:

   | Part | Sources | Pack zooms |
   |---|---|---|
   | `tiles` | every vector source the area includes | 0–16 |
   | `terrain` | the raster-dem source, when 3D terrain is included | 0–12 |
   | `raster` | raster layer sources with 256-pixel tiles, when a layer brings one | 0–15 (the engine covers a 256-pixel source one zoom deeper than the region's zoom, so tiles stop at 16, as on the web) |

   Each pack's context is UTF-8 JSON `{"v":1,"area":"<area id>","part":"tiles"}`. Nothing else lives in the context; the area record is in the device database (*Data model*).
2. **The region style.** For each part, write `offline/<area id>/<part>.style.json` and give the pack the style URL `https://offline.parchment.invalid/<area id>/<part>.json`. The `.invalid` host never resolves; the transform answers it:
   - iOS: `BasemapAssetTransform.offlineStorage(_:urlForResourceOf:with:)` maps it to the file's `file://` URL. The Darwin HTTP source reads `file://` whole (03), which is right for a style.
   - Android: an `OfflineStyleInterceptor` beside `LocalWebFileInterceptor` on the engine's OkHttp client answers it with the file (`application/json`).

   ```json
   {
     "version": 8,
     "name": "parchment-offline:<area id>:tiles",
     "glyphs": "<web origin>/fonts/{fontstack}/{range}.pbf",
     "sources": {
       "openmaptiles": { "type": "vector", "tiles": ["<server>/proxy/barrelman/basemap/{z}/{x}/{y}?v=1"], "maxzoom": 14 },
       "detail": { "type": "vector", "tiles": ["<server>/proxy/barrelman/detail/{z}/{x}/{y}?v=1&elevation=7&fixtures=1&campus=1"], "minzoom": 9, "maxzoom": 16 },
       "detail+decks": { "type": "vector", "tiles": ["<the same URL with decks=1, from DeckTiles.url(on: true)>"], "minzoom": 9, "maxzoom": 16 },
       "parchment:tunnel-cuts": { "type": "vector", "tiles": ["<server>/proxy/barrelman/tunnel_cuts/{z}/{x}/{y}?v=1"], "maxzoom": 14 }
     },
     "layers": [
       { "id": "fonts-0", "type": "symbol", "source": "openmaptiles", "source-layer": "place",
         "layout": { "visibility": "none", "text-field": "", "text-font": ["<stack>"] } }
     ]
   }
   ```

   - **Sources** come from the area's chosen options (21b, *Include*). The `terrain` and `raster` parts hold only their own sources and no layers.
   - **The decks and tunnels.** The map asks for the detail source with `decks=1` and draws tunnel cuts only while 3D terrain and 3D objects are on (`Decks3d.wanted`). So when an area includes 3D terrain, its `tiles` part also holds the detail source with the deck param and the tunnel cut source, and the area works in both 2D and 3D offline. Without terrain, neither is saved.
   - **Layers:** none. Glyphs aren't in the packs: the engine's glyph download asks for every non-ideographic range of every font stack (about 150 requests a stack, 3,000 an area), which the web host answers with 403s once it rate-limits, and with `index.html` (200) for a range it doesn't have. Instead the web's seven `GLYPH_RANGES` for every font stack any bundled style names (filtered to fonts the app bundles, which drops label lists `fontstacks()` misreads as stacks) are saved once per device under `offline/glyphs/` and answered by the asset transform (`OfflineGlyphs`), the Latin ranges coming from the bundle. A range the host lacks is saved empty.
   - **Not in the region style:** `sprite` (bundled and refreshed by 03's cache), the `globe` PMTiles and `globe-relief` (bundled, 03), GeoJSON sources, and any source `toOfflineSource` rejects (non-enumerable templates, `NO_BULK_HOSTS`, `/proxy/esri/` and `/proxy/google/`).
3. **URL identity is the contract.** The map finds a saved tile only if it asks for the byte-identical URL. Every tile URL in a region style is built by the **same functions the map uses** (`StylePlaceholders.substitute` with the area's server, `DeckTiles.url`, the overlay and Portolan URL builders), never by string concatenation. The server is part of the URL, so an area belongs to the server it was saved on (*Data model*). A unit test builds a region style and the runtime style for the same settings and asserts every region tile template appears verbatim in the runtime style or its runtime-added sources.
4. **Zoom caps match the web's.** A region source keeps the runtime source's `minzoom` and `maxzoom`. A vector source without a `maxzoom` gets 14 (the web's `DEFAULT_MAX_ZOOM`), and the pack's top zoom caps everything at 16 (`MAX_ZOOM`). With those, the engine covers the same tiles `sourceTileUrls` lists for vector sources.
5. **The ambient cache** is set at launch to 128 MB (`maximumAmbientCacheSize` / `setMaximumAmbientCacheSize`). The web's `map-tiles` cache holds 2,500 tiles, about 110 MB at its measured 45 KB average; the engine's 50 MB default holds less than half that. Pack resources don't count toward it.

### iOS build notes (21b)

- **Engine question 1, answered on the simulator:** the downloader fetches the region style through `BasemapAssetTransform` and keys it, and every tile, by the original URL; with the network gone and the ambient cache cleared (`-offline-clear-ambient YES`), an area drew at z16 with labels, roads, buildings and POIs, and blank outside its tiles. Questions 2 (glyphs) is moot (above); 3–6 weren't run.
- **3D terrain's option** carries the DEM, the detail source with the deck param and the tunnel cuts (`terrainExtras`), so they count toward its bytes and the plan; the `tiles` pack takes every vector source, so the copies land there.
- **Parts:** vector sources and 512-pixel rasters go in `tiles`, raster-dem in `terrain`, 256-pixel rasters in `raster`. Sources served from a web origin (`globe-relief`) count toward the plan but aren't saved.
- **Packages for another server's areas** wait until that server is selected (the background session needs its token).
- **Fixtures:** `-offline-fixture-areas YES` loads the screenshot areas without packs or writes (Uptown lists all three packages, for 21c and 21d).
- **Transit's Portolan pyramids** (`LayerOptions.portolanSources`, the web's `portolanOption`): the transit layer's option carries every merged tier and every feed outside them, with their manifests and the index, built by `PortolanMounts.tiles` so the URLs are the ones the map mounts. Save an area adds the option once `OfflineMapSources.loadPortolan` has the index (a moment after the page opens), preselected when the layer is visible. Not run live: the transit layer comes from the signed-in layer library.

### iOS build notes (21c, 21d)

- **Files:** `types/OfflinePackage.swift`; `lib/search/Tokenize.swift`, `CoordinateQuery.swift` (with plus code decoding), `LocalSearch.swift`; `lib/offline/search/PlaceIndex.swift`, `PackagePlaceMapping.swift`; `lib/offline/streets/StreetGraph.swift`, `StreetRouter.swift`; `lib/offline/transit/Timetable.swift`, `OfflineStopBoard.swift` (`StopBoard` was taken by 15's board), `Raptor.swift`; `lib/offline/OfflineTrips.swift`; `services/offline/OfflineEngine.swift` (an `actor`); `components/offline/OfflineDataNotice.swift`.
- **The planner answers in the server's JSON,** so `TripResponse.tripsResponse` maps offline trips exactly as online ones; `DirectionsService.worded` fills each instruction's text with 14e's `stepText`. Times stay `Double`, as the web's, so results match its goldens once they exist.
- **Where it plugs in:** `SearchSuggestionsModel` and `SearchResultsService` (offline, or a retriable failure online); `PlaceService.load` (offline only, with `PlaceStore.shownOffline` and a reload on reconnect); `PlaceWidgetsModel` (a transit widget asks the engine first while offline); `DirectionsStore.fetchPlan` (`plannedOffline` from the response's `metadata.providers`); `RerouteService.reroute`.
- **Checked** on hand-made stand-in packages for the Uptown fixture area (`-offline-fixture-areas YES`, files copied into the container) with production tiles through a proxy that drops every API request: search with the notice, First Ward Park's page, a station's scheduled board, and walking, cycling and transit trips. No real package was fetched (they need a session), and the web goldens (*Dependencies* 2) don't exist yet, so only the ported unit tests compare with the web.

### iOS build notes (21e)

- **Handlers** (`MutationHandlers.registerAll`): `bookmark:create`, `bookmark:update`, `bookmark:remove`, `canvas:update`, `canvas:delete`, `route:delete`, with their replays and rollbacks on `BookmarksStore`, `CanvasesStore` and `RoutesStore` (as `canvas:saveBody` already was). `canvas:create`, `route:create` and `route:update` aren't registered: the app makes no canvas offline yet and has no route builder.
- **Queue or call:** `SyncStore.queueing(online:offline:)` checks `isOffline`, then falls back on a retriable failure. A failed row's second line is the server's `message`, else `offline.sync.failed` (`MutationQueue` no longer stores the generic error text).
- **Chip:** `components/sync/SyncStatusChip.swift` between the search field and the account button; where the field leaves no room it drops its label and keeps the symbol and count. **Sheet:** `SyncQueueSheet.swift`, presented by `.syncQueueSheet()` from whichever sheet is on top (dashboard, content, Settings), so the failure banner's Review works over any page.
- **Checked:** the chip reading *Reconnecting…* against an unreachable API. The sheet, the banner and real replays weren't run live: a stand-in server can't open an account, so nothing could be queued; the queue-or-call decision and the chip's words are unit-tested.

### iOS build notes (21f)

- `lib/guidance/RouteTiles.swift` (the stretch's tiles, the halfway rule, the distance ahead per mode) and `services/guidance/RoutePrefetchService.swift`, called from `GuidanceStore.tick` and stopped when guidance ends. Tile URLs come from `TileMath.tileUrl` over the basemap's sources (`OfflineMapSources`), the same subdomain pick the engine makes, and each response goes in with `MLNOfflineStorage.preload(_:for:modifiedOn:expiresOn:eTag:mustRevalidate:)` and its caching headers.
- **Sources:** the basemap's xyz sources (the DEM only with 3D terrain on), not every source a visible layer uses: the app keeps no live layer list outside `MapCanvas`, and overlay layers rarely matter for a dead zone.
- **Not run live:** guidance needs a planned route, and the stand-in server can't plan one online; the halfway rule, the per-route memo and the tile lists are unit-tested.

### Android build notes (21f)

- `lib/guidance/RouteTiles.kt`: `routeTiles`, `tilesDue` (the halfway rule), `tilesAheadMeters`, and `RouteTileBursts`, which holds the per-route memo, the 150 cap and the stretch covered, so the scheduling is unit-tested (`RouteTilesTest`). `services/guidance/RoutePrefetchService.kt` fetches each burst six at a time on OkHttp and puts every 200 or 204 into the ambient cache with `OfflineManager.putResourceWithUrl`, with `Last-Modified`, `Expires` or `max-age`, `ETag` and `must-revalidate` / `no-cache`.
- **Wiring:** `AppContainer` follows `GuidanceStore.state`: each progress update calls `update` (not while arrived or away), and a new route or the end of guidance calls `stop`, which cancels requests in flight. The map's zoom comes from the shell's `MapCanvasState`, and the last one seen is kept for when the map isn't up.
- **Skipped** while `connectivity.isOffline` or with Data Saver on for the app (`restrictBackgroundStatus == RESTRICT_BACKGROUND_STATUS_ENABLED`). OkHttp has no request priority, so prefetches use the app's client rather than the map's, and don't queue behind its per-host limit.
- **Sources:** as iOS, the basemap's xyz sources (the DEM only with 3D terrain on).
- **Not run live:** as on iOS; the tile lists and the bursts are unit-tested.

## Data model

### The area (`OfflineRegion`)

The web's `OfflineRegion` (`types/offline.types.ts`), with three changes: `server` is added, `sources` and `files` move into the region style files, and `parts` lists the packs.

| Field | Type | Notes |
|---|---|---|
| `id` | UUID string | `crypto.randomUUID()` on the web |
| `server` | string | normalised as 13a normalises an account's server |
| `name` | string | |
| `bounds` | `[west, south, east, north]` | degrees |
| `layers` | `[{ id, name }]` | the chosen options, basemap included |
| `parts` | `["tiles", "terrain"?, "raster"?]` | the packs this area has |
| `packages` | `[{ kind, url }]`? | `url` from `packageUrl` (*Endpoints*) |
| `timetableUntil`, `timetableSavedAt` | `YYYY-MM-DD`, ISO | set when a timetable is saved |
| `keepUntil` | `YYYY-MM-DD`? | absent keeps the area until deleted |
| `status` | `downloading` · `paused` · `ready` · `failed` | |
| `total` | int | the plan's count (`planRegion(...).total + packages.count`), the progress baseline |
| `saved`, `failed`, `bytes` | int | aggregated from the parts (21b, *Progress*) |
| `estimatedBytes` | int | the sheet's estimate at save time |
| `createdAt`, `updatedAt` | ISO | |

### Device database (schema version 2)

13a reserved this table for Offline maps. Areas aren't caches, so from version 2 the device database follows the account database's rule: **never destructive**. Cache tables (`server_documents`) may still be dropped and recreated inside a migration.

```sql
-- v2
CREATE TABLE offline_regions (id TEXT PRIMARY KEY NOT NULL, server TEXT NOT NULL,
  created_at TEXT NOT NULL, row TEXT NOT NULL);
CREATE INDEX offline_regions_server ON offline_regions(server);
-- row = the OfflineRegion JSON above, re-encoded without dropping unknown fields
```

Room's `Migration(1, 2)` and GRDB's `v2` run exactly these statements, with a fixture test as 13a requires.

### Files

| What | iOS | Android |
|---|---|---|
| Region styles and packages | `Application Support/offline/<area id>/`: `<part>.style.json`, `places.json`, `timetable.json`, `streets.json`, excluded from backup, `completeUntilFirstUserAuthentication` | `noBackupFilesDir/offline/<area id>/`, same names |
| Engine database | `MLNOfflineStorage`'s `cache.db` under Application Support (the engine excludes it from backup) | `filesDir/mbgl-offline.db`; add it to `dataExtractionRules` and `fullBackupContent` exclusions |

Packages are stored as the server's JSON, decoded (the transfer is gzip). Writes go to a temporary file and are moved into place, so a half-written package is never read.

### Lifetime

- **Device data.** Areas belong to the device, not the account (13a's inventory: "cleared by the user"). Sign-out keeps them, and keeps their packages.
- **Per server.** The Offline maps page lists the selected server's areas. Another server's areas stay on the device and reappear when it's selected; their downloads carry on in the background.
- **Reconciliation at launch** (after packs load: `MLNOfflineStorage.packs` KVO, `listOfflineRegions`):
  - A pack whose context names no area is deleted.
  - An area missing one of its `parts` gets the pack recreated, and goes back to `downloading` unless it was `paused`.
  - An area that is `downloading` and missing a package file it lists re-requests it.

---

# Phase 21b · Saving and managing areas

## Scope

The Offline maps page, Save an area and Edit, and everything that downloads, keeps and deletes an area. The **Use offline** switches ship here and save the packages, but nothing reads them until 21c and 21d.

## Entry points

- The dashboard's Offline maps tile (02), as today.
- `/offline-maps`, `/offline-maps/new` and `/offline-maps/:id/edit` links.
- Android: tapping the download notification opens `/offline-maps`.

An edit link for an id that isn't on the device replaces itself with `/offline-maps` (`router.replace`), as the web does.

## The Offline maps page (`OfflineMaps.vue`)

**Header:** `offlineMaps.title`. With at least one area, a trailing add button (`offlineMaps.create` as its label) opens Save an area.

**Empty:** `offlineMaps.empty.title`, `offlineMaps.empty.description`, and a primary button `offlineMaps.create` that opens Save an area. The web's `offlineMaps.unsupported` state never applies to the apps.

**List:** the selected server's areas, newest first (`createdAt` descending). Each row (`RegionRow.vue`):

- **Icon:** a map icon in cobalt (web `MapIcon`).
- **Title:** the area's name.
- **Detail line**, by status:

  | Status | Copy | Colour |
  |---|---|---|
  | `downloading` | `offlineMaps.region.saving` with `{percent}` | secondary |
  | `paused` | `offlineMaps.region.paused` with `{percent}` | secondary |
  | `failed` | `offlineMaps.region.failed`, plural on the failed part count | destructive |
  | `ready` with `keepUntil` | `offlineMaps.region.keepUntil` with `{size}` and `{date}` (the keep day) | secondary |
  | `ready` with `timetableUntil` | `offlineMaps.region.readyTransit` with `{size}` and `{date}` (the timetable's last day) | secondary |
  | `ready` otherwise | `offlineMaps.region.ready` with `{size}` and `{date}` (`updatedAt`) | secondary |

  `{size}` is the web's `formatBytes`, ported: decimal steps of 1,000 through byte, kB, MB and GB, one fraction digit when the value is under 10 MB or GB and none otherwise, in the locale's short unit style. Don't use `ByteCountFormatter` or `Formatter.formatShortFileSize`, whose rounding and units differ. `{date}` is the locale's short month and day.
- **Progress bar** under the detail line while `downloading` or `paused`, at `{percent}`; muted while paused.
- **Trailing control:** Pause (`offlineMaps.actions.pause`) while downloading; Resume (`offlineMaps.actions.resume`, a play symbol) while paused; Resume with a retry symbol while failed. Nothing while ready.
- **More menu** (`general.more`):
  1. `offlineMaps.actions.edit` → the area's Edit page
  2. `offlineMaps.actions.update` (disabled while downloading)
  3. `offlineMaps.actions.keep` → the keep picker for this area (*Keep*)
  4. `offlineMaps.actions.rename` → a prompt titled `offlineMaps.rename.title`, prefilled with the name, confirmed with `general.save`; a blank or unchanged name changes nothing; the name is trimmed
  5. divider
  6. `general.delete` (destructive) → confirm with `offlineMaps.delete.title`, `offlineMaps.delete.description` with `{name}`, destructive `general.delete`
- **Tapping the row** opens Edit.

**Storage line** under the list, when the areas hold any bytes: `offlineMaps.storage` with `{used}` (the sum of the listed areas' `bytes`) and `{free}` (the device's free space: `volumeAvailableCapacityForImportantUsage` on iOS, `StorageManager.getAllocatableBytes(UUID_DEFAULT)` on Android). Refreshed when the page appears and after each delete or completed download.

**The map** (`useOfflineRegionLayer`), while the page shows:

- Every listed area as a rectangle in a GeoJSON source `offline-regions`, with a fill layer `offline-regions-fill-layer` and a line layer `offline-regions-line-layer` (`AREA_FILL_LAYER_SPEC`, `AREA_LINE_LAYER_SPEC`), in the accent colour (09b). Fill opacity per feature: 0.1, or 0.28 for the highlighted area.
- The highlighted area is the row being pressed, or the area under the finger.
- Tapping an area (44 pt / 48 dp box on the fill layer, topmost) opens its Edit page. POI taps open nothing while this page shows (`useMapPoiClickSuppression`).
- On appearing, the camera fits every listed area with 48 pt padding. With none, it doesn't move.
- The layers go when the page goes.

## Save an area and Edit (`NewOfflineMap.vue`)

**Title:** `offlineMaps.new.title`, or the area's name when editing.

**The frame** (`RegionFrame.vue`):

- A square fixed on screen; the map moves and zooms under it, so zooming is how the area grows or shrinks.
- Its side is 80 % of the shorter side of the visible map area (the map minus the sheet and top controls), centred in that area.
- Drawn over the map, not in it: everything outside dimmed with black at 35 % opacity, a 16 pt corner radius, a 2 pt border in white, or the destructive colour while the area is too large.
- **Bounds** are the min and max longitude and latitude of the four unprojected corners, recomputed on every camera change.
- When the square changes size (the sheet moves, the device rotates), the map zooms by `log2(newSide / oldSide)` and pans the old centre back to the square's centre, so the same area stays inside.
- **Editing** starts by fitting the area's bounds into the square with no animation.
- POI taps open nothing while the frame shows (see *Open questions*).

**Hint:** `offlineMaps.new.hint`, in secondary text under the header.

**Include** (`offlineMaps.new.layers`): one row per option from `buildLayerOptions`, ported (*Layer options*):

- Leading icon: the option's icon, or a map icon. Label: `offlineMaps.layers.basemap` for the basemap, `offlineMaps.layers.terrain` for 3D terrain, otherwise the layer or group's own name.
- A switch. The basemap is required: on and disabled.
- **Preselected:** for a new area, the options visible on the map now (visible groups and visible layers); when editing, the area's saved `layers`. Preselection happens once, when the options first arrive.

**Use offline** (`offlineMaps.new.features`):

| Row | Icon | Packages |
|---|---|---|
| `offlineMaps.features.search` | search | `places` |
| `offlineMaps.features.directions` | route | `streets`, `timetable` |

Both on for a new area. When editing, a row is on when any of its packages is saved.

**Keep** (`KeepUntilPicker.vue`): a row `offlineMaps.keep.title` with the current value on its trailing side: `offlineMaps.keep.forever`, or `offlineMaps.keep.until` with the short date. Choosing opens:

| Option | Value |
|---|---|
| `offlineMaps.keep.forever` | none |
| `offlineMaps.keep.week` | today + 7 days |
| `offlineMaps.keep.month` | today + 30 days |
| `offlineMaps.keep.months3` | today + 90 days |
| `offlineMaps.keep.year` | today + 365 days |
| `offlineMaps.keep.pick` | a calendar, earliest tomorrow |

Each preset shows its short date; the current choice has a checkmark. Days are local calendar days (`localDay`, `addDays`). Default: none (forever) for a new area, the saved value when editing.

**Footer**, pinned to the bottom of the sheet:

- **Summary line**, one of:
  - offline (13a `isOffline`): `offlineMaps.new.needsConnection`
  - too large: `offlineMaps.new.tooLarge`, in the destructive colour
  - otherwise `offlineMaps.new.summary` with `{size}` (the sum of the meter's parts) and `{width}` (`boundsWidthKm`, rounded), and on its trailing side `offlineMaps.new.free` with the device's free space
- **Storage meter** (`StorageMeter.vue`), when online, not too large and with parts: a 6 pt rounded bar split into one segment per part in proportion to its bytes, and a wrapping legend of a dot, the part's label and its size. Parts with zero bytes are left out.

  | Part | Bytes | Colour |
  |---|---|---|
  | each chosen option, in list order | `plan.optionBytes[id]` | basemap cobalt, 3D terrain forest, others in turn violet, amber, sky, magenta, olive, periwinkle |
  | each chosen Use offline row | `estimatePackageBytes(packages, bounds)` | search coral, directions teal |

- **Button:** `offlineMaps.new.download`, or `offlineMaps.new.saveChanges` when editing. Disabled with no bounds yet, while too large, while offline, or while saving.

**Too large** means either:

- the plan's `total` (tiles plus files, `planRegion`) is over **30,000** (`MAX_TILES`), the same count on all three platforms, or
- the estimate is larger than the device's free space (apps only; same copy).

**Estimate** (`planRegion`, `tile-sample.service.ts`), ported with its tests:

- Per source, tiles per zoom over the bounds (`countTilesByZoom`), times the bytes per tile: a measured sample scaled by zoom (`scaledTileBytes`: sample × 0.5 × 2^(maxzoom − z), clamped to 2,000–500,000), or else the average for its kind (vector 45,000, raster 30,000, raster-dem 90,000).
- Each file 40,000 bytes. A source or file two options share counts toward the first.
- The sample is one GET of the tile under the bounds' centre at the source's top zoom, through the app's own HTTP client, at most once per URL (a 500-entry memo), 500 ms after the bounds or choices stop changing.
- Packages: bytes per km² of the bounds (`places` 71,000, `timetable` 216,000, `streets` 42,000).

**Saving** (`save`):

1. **Name** (new areas only): `GET /geocoding/reverse?lat&lng&limit=1` at the bounds' centre; the first result's `locality`, else `neighborhood`, else `region`. After 3 s, or on any failure, `offlineMaps.new.defaultName`.
2. Create or edit the area (*Downloading*).
3. Replace the page with the Offline maps page.

## Layer options (`buildLayerOptions`)

Ported as a pure function in `lib/offline/` with the web's tests, fed from the app's own state instead of a live GL JS map:

| Input | From |
|---|---|
| `styleSources` | the current variant's substituted style (03), plus the runtime sources: terrain's DEM source from `controls.json` `terrain3d` (06), the tunnel cuts from `controls.json` `tunnels` |
| `glyphs`, `fontstacks` | the style's `glyphs`; font stacks from every bundled variant |
| `layers`, `groups` | 09's `LayersStore` (user layers, groups, visibility), with each layer's source URL built as the map builds it |
| `portolan` | 15e's Portolan client: the feed index, the merged tiers and the elevation query (`withElevationFormat`). |

Its rules, unchanged: a hidden layer's source stays in the style, so the basemap must not claim it; templates under `/proxy/portolan/` belong to the transit layer; the basemap option is required; raster-dem sources form the 3D terrain option; each top-level group (with its descendants) and each loose layer shown in the selector is an option; an option with no saveable sources is dropped.

The option's `files` (sprites, the seven glyph ranges `GLYPH_RANGES`, Portolan manifests) count toward the plan and the 30,000 limit exactly as on the web. The apps don't download sprites or the globe (bundled) and the engine downloads glyphs itself (*Recommendation*), but the count stays the web's so the same area is too large everywhere.

## Downloading (`offline.store.ts`, `offline-cache.service.ts`)

### Creating

1. Insert the area: `status: downloading`, `saved`, `failed`, `bytes` 0, `total` from the plan, `createdAt` and `updatedAt` now, `keepUntil` if chosen.
2. Write its region styles (*Recommendation*, 2) and create a pack per part (`addPack(for:withContext:)` / `createOfflineRegion`), with `includesIdeographicGlyphs` / `includeIdeographs` false and, on Android, the display density as `pixelRatio`.
3. Start the background execution (*Background*), then resume the packs and request the packages.

### Packages

- `GET <server>/offline/<kind>?bbox=<w,s,e,n>` (`packageUrl`: each coordinate to 5 decimals), with the session token, `Accept-Language` and `Accept-Encoding: gzip`, a 240 s timeout (`PACKAGE_TIMEOUT_MS`).
- One request per kind, in the order `places`, `timetable`, `streets`.
- Success writes `<kind>.json` and counts one saved resource with the file's bytes. Any HTTP error counts one failed part. A 401 also goes through `onUnauthorized`, like any API call. A 429 is retried after its `Retry-After`.
- When a timetable is saved: `timetableSavedAt` = now, `timetableUntil` = the local day 13 days after (`TIMETABLE_DAYS` 14, counting the first).

### Progress

Updated at most every 250 ms (`PROGRESS_INTERVAL_MS`):

- **Per pack:** completed resources and bytes (`countOfResourcesCompleted` / `countOfBytesCompleted`; `completedResourceCount` / `completedResourceSize`). Expected resources are the engine's count once it's precise (`countOfResourcesExpected == maximumResourcesExpected` on iOS, `isRequiredResourceCountPrecise` on Android); before that, the larger of the engine's count and the plan's count for that part.
- **Area:** `saved` = Σ completed + saved packages; `bytes` = Σ pack bytes + package file sizes; `percent` = ⌊100 × (saved + failed) ÷ Σ expected⌋, held at 99 until every part is complete.

### Statuses

| Status | When |
|---|---|
| `downloading` | any part incomplete, not paused by the user. Stays `downloading` while offline or suspended in the background, so it resumes. |
| `paused` | the user paused it |
| `ready` | every pack complete (`MLNOfflinePackState.complete`, `OfflineRegionStatus.isComplete`) and every package saved; sets `updatedAt` |
| `failed` | every part has stopped and at least one failed. A pack counts as failed when the engine reported an error other than a connection error (`MLNOfflinePackErrorNotification`; `OfflineRegionError.reason` not `REASON_CONNECTION`) and it then completes no resource for 2 minutes while online; the app suspends it. The failed count is the number of failed parts (packages and packs). |

### Actions

| Action | Does |
|---|---|
| **Pause** | Suspend the area's packs (`suspend()`, `setDownloadState(STATE_INACTIVE)`), cancel its package requests (iOS with resume data), set `paused`. |
| **Resume** (paused or failed) | Resume the packs, re-request missing or failed packages, set `downloading`, start the background execution. |
| **Update** | Invalidate the packs (`invalidatePack(_:)`, `OfflineRegion.invalidate`), so the engine revalidates every resource (cheap 304s for what hasn't changed), then resume; refetch every package. `downloading` until done. |
| **Edit** (Save changes) | Packs can't change shape, so: create new packs from the new contents; refetch packages if the bounds changed or a kind was added; delete package files for kinds dropped; clear `timetableUntil` and `timetableSavedAt` if the timetable is dropped; save `keepUntil`; set `downloading`. Delete the old packs **once the new `tiles` pack completes**, so tiles both share are never fetched twice. |
| **Rename** | Update `name` in the record. |
| **Keep for…** | Set or clear `keepUntil`. |
| **Delete** | Stop the background execution, remove the packs (`removePack`, `OfflineRegion.delete`; the engine keeps resources other packs still use), delete the area's directory and record, refresh the storage line. |

### Connectivity, launch and foreground

- **Going offline** (13a `isOffline` turns true): suspend every downloading area's packs, keep their status. Package requests are left to the system, which waits for the network.
- **Reconnecting** (`onReconnected`) and **launch while online**: resume every `downloading` area not paused by the user, then refresh timetables.
- **Expiry** (`removeExpired`): at launch and on every foreground, delete every area whose `keepUntil` is before today (`isExpired`: kept through the whole of that day).
- **Timetable refresh** (`refreshTimetables`): at launch, on reconnect and on foreground, for each `ready` area with a timetable whose `timetableSavedAt` (else `updatedAt`) is at least 5 days old (`TIMETABLE_REFRESH_MS`) and isn't downloading: refetch the timetable and, on success, reset the timetable dates.

### Rate limits

A large area asks for tens of thousands of tiles. The server allows 3,000 tile requests a minute per client (`DEFAULT_RATE_LIMITS.tiles`) and answers 429 with `Retry-After`. The engine waits that long before retrying (*Engine questions*, 4). Package requests allow 30 a minute per user.

## Background

Downloads keep going when the app leaves the foreground, as Apple Maps' and Google Maps' do. The web stops when the tab closes and resumes on the next visit.

### iOS

- **Tiles: [`BGContinuedProcessingTask`](https://developer.apple.com/documentation/backgroundtasks/bgcontinuedprocessingtask)** (iOS 26), the API for work the user starts in the foreground that should finish after they leave ([Performing long-running tasks on iOS and iPadOS](https://developer.apple.com/documentation/backgroundtasks/performing-long-running-tasks-on-ios-and-ipados)).
  - `Info.plist` `BGTaskSchedulerPermittedIdentifiers` gains `app.parchment.offline.download.*`.
  - On the tap that starts work (Download, Save changes, Resume, Update), register a launch handler for `app.parchment.offline.download.<area id>` and submit a `BGContinuedProcessingTaskRequest` with `title` the area's name, `subtitle` `offlineMaps.region.saving` with the percent, and `strategy = .fail`. A refusal changes nothing: the download continues while the app is open.
  - The handler sets `progress.totalUnitCount = 100`, updates `completedUnitCount` and the subtitle with the percent, and calls `setTaskCompleted(success:)` when the area is `ready`, `failed`, `paused` or deleted.
  - `expirationHandler`: suspend the area's packs and complete the task. The area stays `downloading` and resumes at the next foreground.
  - Without a task (refused, expired), a `beginBackgroundTask(withName: "offline-download")` assertion gives the usual grace on backgrounding; on its expiration, suspend the packs.
- **Packages: a background `URLSession`** ([Downloading files in the background](https://developer.apple.com/documentation/foundation/downloading-files-in-the-background)), identifier `app.parchment.offline.packages`, `sessionSendsLaunchEvents = true`, `isDiscretionary = false`, `timeoutIntervalForRequest` 240 s, `timeoutIntervalForResource` 1 h. Each download task's `taskDescription` is `<area id>|<kind>`. `application(_:handleEventsForBackgroundURLSession:completionHandler:)` (through `UIApplicationDelegateAdaptor`) recreates the session and calls the handler after `urlSessionDidFinishEvents`. A package can take the server minutes to build, and this survives suspension and termination by the system.
- **Force-quit** from the app switcher cancels both; reconciliation at the next launch resumes them.

### Android

- **A long-running [WorkManager worker](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)**, `OfflineDownloadWorker` (`CoroutineWorker`), as unique work `offline-area-<id>` (`ExistingWorkPolicy.KEEP`; `REPLACE` on Edit and Update), constrained to `NetworkType.CONNECTED`.
  - It calls `setForeground` at once with a [`dataSync`](https://developer.android.com/develop/background-work/services/fgs/service-types#data-sync) foreground service type, activates the area's packs, downloads its packages through the API client's OkHttp, and returns when the area is `ready`, `failed` or `paused`.
  - `onStopped` (constraints lost, the user stopping it from the Task Manager, the [Android 15 `dataSync` time limit](https://developer.android.com/about/versions/15/behavior-changes-15#datasync-timeout)): suspend the packs and keep `downloading`. WorkManager reruns it when its constraints hold; the next foreground re-enqueues it otherwise.
  - Manifest: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, and `androidx.work.impl.foreground.SystemForegroundService` merged with `android:foregroundServiceType="dataSync"`.
- **Notification:** channel `offline-maps` named `offlineMaps.title`, importance low. Ongoing, small icon `cloud_download`, title the area's name, text `offlineMaps.region.saving` with the percent, a determinate progress bar, one action `offlineMaps.actions.pause`, and a tap that opens `/offline-maps`. Updated at most once a second.
- **Permission:** on the first Download tap, if `POST_NOTIFICATIONS` isn't granted and the system will still ask, request it ([Notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)). The download starts whatever the answer.

## Native design

Both platforms present Offline maps the way their own maps app does: Apple Maps' *Offline Maps* list (Profile → Offline Maps) and Google Maps' *Offline maps* list (profile menu → Offline maps). Both pick an area with a frame over a dimmed map and a download button with the size, and the frame here is Google Maps' fixed square, which the web shares.

### iOS (Apple Maps Offline Maps)

- **Page:** the content sheet's `NavigationStack` page with `.navigationTitle("offlineMaps.title")`, the add button a toolbar `Button` with `plus`. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Toolbars](https://developer.apple.com/design/human-interface-guidelines/toolbars).
- **List:** `List` in `.insetGrouped` style, one section of areas, the storage line as the section footer. Rows are 44 pt minimum with the `ItemIcon` (map, cobalt), the name in `.body`, the detail line in `.subheadline` secondary, and a linear `ProgressView` under it while downloading or paused. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Progress indicators](https://developer.apple.com/design/human-interface-guidelines/progress-indicators).
- **Trailing control:** a borderless icon `Button`: `pause.fill`, `play.fill`, or `arrow.clockwise` for a failed area.
- **More:** the row's `.contextMenu` and a trailing `Menu` with `ellipsis`, holding the menu above: `crop` Edit, `arrow.clockwise` Update, `calendar.badge.clock` Keep for…, `pencil` Rename, then `trash` Delete with `role: .destructive`. Swipe actions: Delete (destructive, full swipe), and Update. HIG: [Menus](https://developer.apple.com/design/human-interface-guidelines/menus), [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus).
- **Rename:** an `.alert` with a `TextField`. **Delete:** `.confirmationDialog` with a destructive button. HIG: [Alerts](https://developer.apple.com/design/human-interface-guidelines/alerts).
- **Empty:** `ContentUnavailableView` with `icloud.and.arrow.down`, the title and description, and a `.borderedProminent` capsule button.
- **Save an area:** a `Form` with sections Include and Use offline (`Toggle` rows with the `ItemIcon` as label icon) and the Keep row. Keep is a `Menu` of the presets with checkmarks and their dates as subtitles, and Pick a date opens a `.sheet` with `DatePicker(.graphical)`, `in: tomorrow...`. HIG: [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles), [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers).
- **Footer:** `.safeAreaInset(edge: .bottom)` on a glass background: the summary line in `.footnote`, the meter, then a full-width `.borderedProminent` `.controlSize(.large)` button with `arrow.down.circle`. The meter's colours are the palette's (09a), not system tints.
- **Frame:** a SwiftUI overlay above the map (`Canvas` with an even-odd cutout), not a map layer.
- **Background progress** shows in the system's continued-processing UI, with no extra UI from the app.
- **Haptics:** `sensoryFeedback(.success)` when an area becomes ready while the page shows.

### Android (Google Maps Offline maps, Material 3 Expressive)

- **Page:** the content sheet page with `SheetHeader` titled `offlineMaps.title` and an `IconButton` with `add`. M3: [Top app bar](https://m3.material.io/components/top-app-bar/overview).
- **List:** a `LazyColumn` of `ListItem`s: leading `ItemIcon`, headline the name, supporting text the detail line, a `LinearWavyProgressIndicator` (Expressive) under it while downloading and a flat `LinearProgressIndicator` while paused, then a trailing `IconButton` (`pause`, `play_arrow`, `refresh`) and an `IconButton` with `more_vert` opening a `DropdownMenu` (`crop_free`, `refresh`, `event_upcoming`, `edit`, a `HorizontalDivider`, `delete` in the error colour). Rows keep the web's density (parity step 4). M3: [Lists](https://m3.material.io/components/lists/overview), [Progress indicators](https://m3.material.io/components/progress-indicators/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Rename and delete:** `AlertDialog`s, rename with an `OutlinedTextField`, delete with the confirm button in the error colour. M3: [Dialogs](https://m3.material.io/components/dialogs/overview).
- **Empty:** a centred icon, title, description and a filled `Button`.
- **Save an area:** `ListItem` rows with trailing `Switch`es; the Keep row opens a `DropdownMenu` of the presets, and Pick a date a `DatePickerDialog` with dates before tomorrow disabled. M3: [Switch](https://m3.material.io/components/switch/overview), [Date pickers](https://m3.material.io/components/date-pickers/overview).
- **Footer:** a `Surface` at `surfaceContainer` pinned to the sheet's bottom: summary in `bodySmall`, the meter, a full-width filled `Button` with `download`.
- **Frame:** drawn with a `Canvas` overlay; the too-large border is `colorScheme.error`.
- **Background progress** is the notification.

## Copy (21b)

See *Copy* at the end for the full table.

## Acceptance checks (21b)

Run against the local stack and a debug build. Use uptown Charlotte (`--camera 35.2271,-80.8431,13.5`).

1. **Save.** Online, Save an area at the camera above shows the frame, a summary near the web's for the same frame (the same tile count and within 10 % of its size), and Download. Downloading returns to the list with a row reading "Saving · n%", rising, then "<size> · Transit times until <date>". The area's rectangle is on the map.
2. **Airplane mode on a device** (iOS and Android). After the area is ready, turn on airplane mode, kill and relaunch: the map draws the area at z12–16 with labels, roads, buildings and indoor detail, in light and dark, in every map style. Panning outside the area shows only what the ambient cache holds.
3. **Simulator and emulator.** iOS Simulator: macOS Network Link Conditioner's 100 % Loss profile (13a shows *Reconnecting…*, `isOffline` true); the same result as 2. Android emulator: `adb shell cmd connectivity airplane-mode enable`; the same.
4. **3D.** With 3D terrain included, the area offline shows terrain, the bridge decks and the tunnel cuts with 3D on, and the flat detail layer with 3D off.
5. **Non-Latin labels.** An area with Cyrillic or Greek labels (a fixture area in Athens) shows them offline in charlotte and cupertino styles.
6. **Pause and resume.** Pause stops progress (no tile requests in the server log), Resume continues from where it stopped, not from zero.
7. **Offline mid-download.** Turning the network off mid-download keeps "Saving · n%"; turning it on resumes without a tap.
8. **Background (iOS).** Start a download and go home: the system's continued-processing progress shows the area's name and percent, and the area finishes. `xcrun simctl terminate` mid-download, relaunch: it resumes. A package that takes the server minutes to build still arrives with the app suspended.
9. **Background (Android).** Start a download and go home: the notification shows progress and Pause works from it. Swiping the app away doesn't stop it. `adb shell am force-stop`, relaunch: it resumes. With notifications denied the download still runs.
10. **Update.** On a ready area, Update revalidates: the server log shows conditional requests answered 304 for unchanged tiles, and the row ends ready with a new date.
11. **Edit.** Enlarging the area downloads only the new tiles (the server log shows no request for tiles already saved); dropping 3D terrain removes the terrain pack; the area stays usable offline throughout.
12. **Too large.** Zooming out until the frame turns red shows "Zoom in to pick a smaller area" and disables Download, at the same zoom as the web for the same camera and choices.
13. **Keep.** An area kept until yesterday (debug clock) is gone at launch and at the next foreground. The row of an area kept until a day reads "<size> · Deletes <date>".
14. **Delete.** Deleting an area removes its rectangle, its directory and its packs; the storage line drops by about its size; another area sharing tiles still draws them offline.
15. **Timetable refresh.** With a debug clock 6 days ahead, launching online refetches the timetable (one `/offline/timetable` request) and moves "Transit times until" forward.
16. **Server switch.** An area saved on one server isn't listed on another; switching back lists it, ready.
17. **Reconciliation.** Deleting the device database file (debug) and relaunching deletes the orphaned packs; deleting a pack (debug) re-creates it and the area downloads again.
18. **Unit tests**, both platforms: ports of `region-plan.test.ts`, `tile-math.test.ts`, `layer-options.test.ts`, `keep-until.test.ts`, `offline-cache-key.test.ts` (`packageUrl`), `format-bytes`; the region style builder (sources, the deck and tunnel copies only with terrain, no sprite or globe, a font layer per stack); the URL identity test (*Recommendation*, 3); the part split by zoom; the progress and status aggregation (precise and imprecise counts, the 99 % hold, the failed rule with an injected clock); the device database v2 migration.

## Screenshots (21b)

Phone portrait, the sheet at half unless noted. Web references at 390 × 844 on `/offline-maps` with `localStorage['parchment-offline-regions']` set to the fixture below; the apps load the same fixture with `--offline-fixture-areas` (debug: inserts the records with no packs, so statuses don't move).

**Fixture areas** (recorded once in `web/src/test/fixtures/offline/screenshot-areas.json`, *Dependencies*): "Uptown" ready with a timetable, "Plaza Midwood" downloading at 42 %, "NoDa" paused at 63 %, "South End" failed with 2 parts, "Asheville" ready and kept until a fixed date.

| Name | State | Web route |
|---|---|---|
| `light-offline-empty` | no areas | `/offline-maps` |
| `light-offline-list` | the fixture areas, rectangles on the map | `/offline-maps` |
| `dark-offline-list` | as above, dark | `/offline-maps` |
| `light-offline-list-menu` | the More menu open on Uptown | `/offline-maps` |
| `light-offline-delete-confirm` | delete confirmation for Uptown | `/offline-maps` |
| `light-offline-new` | Save an area at the uptown camera, everything on | `/offline-maps/new` |
| `dark-offline-new` | as above, dark | `/offline-maps/new` |
| `light-offline-new-too-large` | zoomed out to z9 | `/offline-maps/new` |
| `light-offline-new-offline` | network off | `/offline-maps/new` |
| `light-offline-keep-picker` | the Keep options open | `/offline-maps/new` |
| `light-offline-edit` | Edit on Uptown | `/offline-maps/<id>/edit` |
| `ios-offline-background-progress` | iOS only: the system progress UI | none |
| `android-offline-notification` | Android only: the download notification | none |

---

# Phase 21c · Search and places offline

## Scope

Reading the `places` packages: an offline engine, search with no connection, and place pages opened from a saved area. 12 and 13c left `searchLocally` here; 10 left `seedPlaceFromOffline` here.

## The offline engine (`offline-engine.service.ts`, `offline-engine.worker.ts`)

One engine per app, off the main thread: an `actor OfflineEngine` on iOS (nonisolated, its work in a detached task), a class on `Dispatchers.Default` behind a `Mutex` on Android. Both stand in for the web's worker.

- **Regions it answers from:** the selected server's `ready` areas that have packages, as `EngineRegion { id, savedAt: "<updatedAt>|<timetableSavedAt>", files }`, pushed whenever that list changes (`setOfflineRegions`). With none, every query answers empty or null at once and the loaded data is dropped.
- **Loading is lazy:** the first query after a change loads each region (`loadRegion`): reads its package files, decodes them, and keeps a region whose `id@savedAt` didn't change. The place index is rebuilt only when the set changed.
- **Queries:** `search(query, near?, limit = 20)`, `place(id)`; 21d adds `departures` and `plan`.
- A query that throws answers empty and logs; a decode failure of one region skips that region.

**Place index** (`place-index.ts`), ported with `place-index.test.ts`:

- One entry per place id (first wins). Streets (`category` starting `highway/`) keep one row per name per 1,500 m (`STREET_DEDUPE_METRES`).
- Each entry's words are `tokenize(name)`; extra words are `tokenize(placeType + " " + address.street)`.
- **Score:** exact name 4; name starts with the query 3; every token prefixes a name word 2; every token prefixes a name or extra word 1; else no match. Plus `0.9 × 0.5^(metres from near ÷ 3,000)` when `near` is given, plus 0.2 for transit stops. Highest first, then `limit`.
- `tokenize`: NFD, strip diacritics, lowercase, split on anything that isn't a letter or number. `everyTokenPrefixes(tokens, words)`.

**Package rows as app data** (`package-place.ts`):

| | Rule |
|---|---|
| Place id | `osm/<id>` for `node/`, `way/`, `relation/` ids; `stop/<feed>/<stop>` as is |
| Row id from a place id | `osm/…` → strip `osm/`; `stop/…` → as is; anything else → none |
| Result | `type: place`, title the name, description the route names joined with ` · ` for stops, else the formatted address, else `placeType`; icon the row's icon and pack, else `TrainFront` for stops or `MapPin` |
| Address | `"<housenumber> <street>, <city>, <state> <postcode>"`, skipping empty parts |
| Place | built like `localPlace` (10's seed shape), with phone, website and hours (`rawText`, `isOpen24_7` when the text is `24/7`) attributed to source `offline`; stops and transit categories get a `TRANSIT` widget with the stop's `lat`, `lng`, `name`, `feedId`, `stopId` |

## Search with no connection (`searchLocally`)

- **When:** 13a `isOffline` is true, or the server's autocomplete fails with a retriable error kind. A cancelled request answers empty.
- **What, in order:**
  1. A typed coordinate (`coordinateResult`) or a what3words address (`what3wordsResult`, from the bundled word list): that one result.
  2. Saved places (13c bookmarks and 13b's decrypted points) and recent places (13d), through `localAutocomplete`: saved matches score +0.5 above recents; ties break by distance from the map centre.
  3. If fewer than the limit (20), the engine's `search(query, mapCentre, 20)`, as results, minus ids already listed. The list is cut to 20.
- **Intent:** always the lookup intent, so no category or brand suggestion appears.
- **Notice:** when offline and the list has results, `offlineMaps.notice.search` sits above them (*Notice*).
- 12's committed search (`fullSearch`) offline shows the same local results as a results list.

## Place pages from a saved area (`seedPlaceFromOffline`, `loadWithLocalFallback`)

- Opening a place while offline: seed from local data (10's seed), then, **offline only**, ask the engine: `place(rowId)` for the place's id; if none and the seed has a name and centre, `search(name, centre, 5)` and take a transit stop within 150 m (`SAME_STOP_METRES`), keeping the seed and adding that stop's departures widget.
- The saved area's row beats a bare search-result seed.
- When the page shows only device data (`shownOffline`), it doesn't fetch, and shows `offlineMaps.notice.place` at the top of the panel. On `onReconnected`, a page that was shown offline (or empty) loads again from the server.
- With no seed and no row: 10's *You're offline* state.

## Notice (`OfflineDataNotice.vue`)

A small muted row: a cloud-off symbol (iOS `icloud.slash`, Android `cloud_off`) and the text in caption size, on a rounded fill (iOS `.secondary` fill at the system's grouped-row radius; Android `surfaceContainerHigh`). 21c uses it for search and places; 21d for departures and directions.

## Acceptance checks (21c)

1. **Search in airplane mode.** With the Uptown area ready and airplane mode on (device) or 100 % loss (simulator), typing "first ward" lists First Ward Park from the area, with the notice. A saved place matching the query lists above it. "35.2271, -80.8431" gives the coordinate. A what3words address resolves.
2. **Without an area,** only coordinates, what3words, saved and recent places come back.
3. **Server down.** Online with the local server stopped, search falls back the same way (retriable kind).
4. **Place offline.** Opening First Ward Park from that search shows its name, kind, address and the notice, with no request. Opening a light-rail station shows its departures widget (21d fills it).
5. **Reconnect.** Turning the network back on with a place shown offline loads the full place without a tap.
6. **Unit tests:** ports of `place-index.test.ts`, the package-place mapping (ids, address, description, the transit widget), `tokenize`, `localAutocomplete`'s tests, and goldens from *Dependencies* 2: the same queries over the fixture package give the same ids in the same order as the web.

## Screenshots (21c)

Airplane mode (device) or network off, the Uptown area ready.

| Name | State | Web route |
|---|---|---|
| `light-offline-search` | "coffee" typed, results and notice | `/`, "coffee" typed |
| `dark-offline-search` | as above, dark | same |
| `light-offline-place` | First Ward Park from a saved area, notice | `/place/way/1004216938` |

---

# Phase 21d · Departures and directions offline

## Scope

Reading the `timetable` and `streets` packages: a departures board for stops, and trips planned on the device. 14 left offline planning here, 14e the reroute fallback, 15 offline departures.

## Engine additions

Ported from the web as pure functions in `lib/offline/`, with the web's tests and the goldens (*Dependencies* 2):

- **Timetable decode** (`timetable.ts`): delta-decoded trip times, service days from `startDate` and the `days` bitmask, each feed's time zone; `timetableEnd`, `departureAt`, `arrivalAt`.
- **Stop board** (`stop-board.ts`): find the stop by feed and stop id, else the nearest station within 150 m; departures in the next 90 minutes, at most 40, in the shape of the online board (`TransitStopInfo`).
- **Street graph** (`street-graph.ts`): delta-decoded nodes and shapes, both directions per edge, a spatial grid of 0.002° cells, `STREET_FLAGS`, one-way rules for bikes, the main-network filter, `nearestNode`.
- **Street router** (`street-router.ts`): speeds walking 1.35 m/s and cycling 4.5 m/s, the cost factors by flags, pushing a bike against a one-way at 4×, maneuvers where the street name changes, folding jogs under 20 m.
- **RAPTOR** (`raptor.ts`): 60 s boarding slack, 5 rounds.
- **Trips** (`offline-trips.ts`): the region covering both ends (preferring one with a timetable for transit); transit candidates (15 min walking reach, 3 options, dropping a minute-saving extra change), a walking trip for walking, for multi under 8 km, or for transit with no transit trip; a cycling trip for biking and multi; sorted by arrival and ranked. The response has the server planner's shape, with data source `offline`.

Engine queries: `departures(stop, after)` answers from the first timetable that has the stop; `plan(request)` answers from the loaded regions. Instruction text is worded in the app's language afterwards (`stepText`, 14e's port).

## Departures (`offlineWidget`)

While offline, a `TRANSIT` widget (15b) asks the engine first. A board comes back with source `offline`, and the widget shows `offlineMaps.notice.departures` above it. No board: the widget's own offline state, as 15b.

## Directions (`planFromSavedAreas`)

- **When:** offline, or online when the planner request fails with a retriable kind.
- **Request:** the first and last waypoints, the selected mode, the departure time (the chosen one or now), the request id.
- **Answer:** trips, with `metadata.providers = ["offline"]`, shown through 14's normal mapping and cache. With none (no area covers both ends, or no trip): 14's error state.
- **Notice:** while the trips were planned offline (`plannedOffline`), `offlineMaps.notice.directions` above the trips (14) and in the trip detail (14b).
- Intermediate stops are ignored offline, as on the web.

## Rerouting (`rerouteFromSavedAreas`)

When `POST /directions/reroute` fails with a retriable kind during walking or cycling guidance (14e), plan from the current position to the destination offline (`walking` or `biking`) and use the first trip's first segment. Driving rethrows.

## Acceptance checks (21d)

1. **Departures.** Airplane mode, the Uptown area ready: a Lynx Blue Line station shows scheduled departures with the notice.
2. **Walking and cycling.** Directions between two places inside the area give a walking trip with turn instructions in the app's language and a cycling trip that avoids riding against one-way streets.
3. **Transit.** At a weekday 8:00 (debug clock), a trip across uptown offers a light-rail option with walking legs, matching the web's golden itinerary for the same request.
4. **Outside.** A destination outside every area shows 14's error, not a trip.
5. **Reroute.** In a guidance simulation with the network dropped, leaving the route on foot reroutes from the saved area.
6. **Timetable age.** With a debug clock past `timetableUntil`, transit offers no trip and walking still works.
7. **Unit tests:** ports of `raptor.test.ts`, `street-router.test.ts`, `offline-trips.test.ts`, the timetable and graph decoders against the web fixtures (`offline-fixtures.ts`), and the planner goldens.

## Screenshots (21d)

| Name | State | Web route |
|---|---|---|
| `light-offline-departures` | a station's departures offline, notice | `/place/<station>` (recorded at first build) |
| `light-offline-directions` | walking and cycling trips offline, notice | `/directions?wp=…&wp=…` (two uptown places) |
| `light-offline-directions-transit` | a transit trip offline | same, transit |
| `light-offline-trip-detail` | the transit trip's detail, notice | `/directions/trip/<id>` |

---

# Phase 21e · Pending changes

## Scope

13a built the queue engine and left every entity's handlers and the UI here. This phase registers the handlers, makes each write service queue when it should, and adds the status chip, the sheet and the failure toast.

## When a write queues

Every write below first checks 13a's `isOffline`. Offline, it applies the change locally (optimistically) and enqueues; it never calls the server. Online, it calls the server as its spec says, and **if that call fails with a retriable kind** (`offline`, `unreachable`, `timeout`), it does the offline path instead of showing an error. Any other failure shows the error as before.

## Handlers (`mutation-handlers.ts`)

Registered at launch in `MutationHandlers.registerAll`, so an entry from an earlier launch always finds its handler. A type registers only once its write service exists in the app (route writes come with Route builder; canvas writes with 17b).

| Type | Enqueued with | Local change first | `execute` | `rollback` | Label |
|---|---|---|---|---|---|
| `bookmark:create` | `{ tempId, params }` | a bookmark under a new offline id, linked into its collections; last-saved collection remembered | `POST /library/bookmarks` with `collectionIds` through `resolveId`; `mapId(tempId, id)`; replace the temporary row (keeping `collectionIds` from params if the answer has none) | remove the temporary row and unlink it | `offline.sync.labels.save` `{name}` |
| `bookmark:update` | `{ id, updates, previous }` | the merged bookmark, its collection links moved; removed when it leaves its last collection and isn't frequent | `PUT /library/bookmarks/<resolveId(id)>` with `collectionIds` resolved; 200 applies the answer, 204 removes it everywhere | restore `previous` (re-add if gone) | `offline.sync.labels.update` `{name}`, or `library.entities.bookmarks.title.singular` |
| `bookmark:remove` | `{ bookmarkId, collectionIds, bookmark }` | unlinked from those collections; removed if left in none | `DELETE /library/bookmarks/<resolveId>` with body `{ collectionIds }` resolved | re-link the snapshot into each collection | `offline.sync.labels.remove` `{name}` |
| `route:create` | `{ tempId, params }` | the route under an offline id | Route builder's `replayCreate` (encrypt, then create); `mapId`; replace | remove it | `offline.sync.labels.create` `{name}` |
| `route:update` | `{ id, updates, previous }` | the updated route | `replayUpdate(resolveId(id), updates)` | upsert `previous` | `offline.sync.labels.update` `{name}` |
| `route:delete` | `{ id, previous }` | removed; a still-queued create is dropped instead (`cancelPendingCreate`) and nothing is enqueued | `replayDelete(resolveId(id))` | upsert `previous` | `offline.sync.labels.delete` `{name}` |
| `canvas:create` | `{ tempId, params }` | the canvas under an offline id | 17's `replayCreate` (the two-step create); `mapId`; replace | remove it | `offline.sync.labels.create` `{name}` |
| `canvas:update` | `{ id, metadata, previous }` | the new metadata | `replayUpdateMetadata(resolveId(id), metadata)` | upsert `previous` | `offline.sync.labels.update` `{name}` |
| `canvas:saveBody` | 17b (already shipped) | | | none | |
| `canvas:delete` | `{ id, previous }` | removed; a queued create is dropped instead | `replayDelete(resolveId(id))` | upsert `previous` | `offline.sync.labels.delete` `{name}` |

Type strings are the web's. 17's spec calls the metadata write `canvas:updateMetadata`; the web's type, and the apps', is `canvas:update`.

A canvas or route opened under an offline id follows the id map once its create replays (`resolveId`), as 17 describes.

## Sync status chip (`SyncStatus.vue`)

Beside the account button on the dashboard, where 13's recovery-words reminder sits (both can show). Hidden unless offline or the queue has entries (`hasWork`).

| | |
|---|---|
| **Label** | `offline.badge` when status is `offline`; `offline.reconnecting` when `reconnecting`; `offline.sync.syncing` while flushing; `offline.sync.failed` with failures; else `offline.sync.title` |
| **Count** | the number of `pending` entries, after the label, when above 0 |
| **Icon** | a spinner while flushing; an alert in the destructive colour with failures while online; otherwise wifi-off |
| **Tap** | while offline, run 13a's probe now (`checkNow`). With entries, open the Pending changes sheet. |
| **Accessibility** | the label, then `offline.sync.pendingCount` with the count |

## Pending changes sheet (`SyncQueuePanel.vue`, `SyncQueueDialog.vue`)

- **Title** `offline.sync.title`. While offline, a secondary line `offline.sync.willSync`.
- **Rows,** queue order: an icon (clock for pending, a spinner for syncing, an alert in the destructive colour for failed), the label, and for failed rows a second line in the destructive colour: the server's `message` when the error carried one, else `offline.sync.failed`.
- **Actions:** pending → Discard (`offline.sync.discard`) = `cancel` (rollback, then remove). Failed → Retry (`offline.sync.retryAction`) = `retry`, and Discard = `dismiss`. Syncing → none.
- Closes itself when the queue empties.

## Failure toast (`sync.store.ts`)

When an entry fails: `offline.sync.failedToast` with `{label}`, or `offline.sync.failedManyToast` with `{count}` when more than one has failed, with the action `offline.sync.reviewAction` that opens the sheet. One at a time: a newer one replaces it.

## Native design

### iOS

- **Chip:** a capsule `Button` with `.buttonStyle(.glass)` beside the account button: the label in `.footnote`, the count in `.footnote.monospacedDigit()` secondary, and `wifi.slash`, `exclamationmark.circle.fill` (red) or a small `ProgressView`.
- **Sheet:** `.sheet` with `.presentationDetents([.medium, .large])` and a `NavigationStack` titled `offline.sync.title`. A `List` of rows (`clock`, `ProgressView`, `exclamationmark.circle.fill`); failed rows have a trailing borderless `arrow.clockwise` Retry button; swipe actions and the context menu hold Discard (destructive) and, for failed rows, Retry. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Toast:** the app's banner (`BannerStore`) with the action button.

### Android

- **Chip:** an `AssistChip` with the leading icon (`wifi_off`, `error` in the error colour, or a small `CircularProgressIndicator`) and the count as trailing text. M3: [Chips](https://m3.material.io/components/chips/overview).
- **Sheet:** a `ModalBottomSheet` with a title and `ListItem` rows; trailing `IconButton`s for Retry (`refresh`) and Discard (`close`), as the web shows them. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Toast:** a `Snackbar` with the action. M3: [Snackbar](https://m3.material.io/components/snackbar/overview).

## Acceptance checks (21e)

1. **Save offline.** Airplane mode: saving a place into a collection shows it saved at once, and the chip reads "Offline 1". Turning the network on syncs it: the chip shows Syncing…, then disappears; the bookmark has its server id, and the web shows it.
2. **Network dies mid-request.** With the fixture's `echo-mode` delay past the timeout, or the server stopped mid-save, the save queues instead of showing an error.
3. **Order and ids.** Offline: create a bookmark, edit it, remove it from one of two collections. Online, the three replay in order, the edit and the removal against the server id.
4. **Cancel.** Discarding a pending create removes the bookmark locally and nothing reaches the server.
5. **Failure.** With a write that the server refuses (a 400 through the fixture), the toast appears with Review sync; the sheet shows the failed row and its message; the optimistic change has been rolled back; Retry re-sends it; Discard removes it.
6. **Survives relaunch.** Kill the app with two pending entries offline; relaunch online: both replay.
7. **Canvases** (with 17b): creating a canvas offline opens it under a temporary id; after reconnect its route shows the server id and the canvas loads on the web. Deleting a canvas created offline before it synced sends nothing.
8. **Sign-out warning** (13a): with pending entries, sign-out warns first.
9. **Unit tests:** each handler's execute and rollback against a fake API (create maps the id, update handles 200 and 204, remove re-links on rollback, a delete cancels a pending create), the queue-or-call decision per error kind, the chip's label and count rules, and the toast's single and many forms.

## Screenshots (21e)

`--debug-mutations` with the fixture server (13a). The web references with the same entries queued in the browser offline.

| Name | State | Web route |
|---|---|---|
| `light-sync-chip-offline` | dashboard, offline with 2 pending | `/` |
| `light-sync-sheet` | the sheet: 1 pending, 1 syncing, 1 failed | `/`, the sync panel open |
| `dark-sync-sheet` | as above, dark | same |
| `light-sync-failed-toast` | the failure toast | `/` |

---

# Phase 21f · Tiles ahead on a route

## Scope

While guidance follows a route online, fetch the tiles along the road ahead in one burst, so the radio wakes once for a long stretch and a dead zone ahead still has a map. 14e left this here because the apps' tile cache is the engine's.

## Behaviour (`createRoutePrefetch`)

- **Sources:** the style's sources that a visible layer uses, of type vector, raster or raster-dem, with a `{z}/{x}/{y}` template and not `tms`.
- **When:** on each progress update, once the traveller is halfway through the fetched stretch. Not while offline, not under Low Data Mode (iOS `NWPath.isConstrained`) or Data Saver (Android `RESTRICT_BACKGROUND_STATUS_ENABLED`), the apps' equivalents of the web's `saveData`. In the background (14e's background guidance), it still runs: that is when it matters most.
- **Stretch:** from the traveller ahead by 8 km driving, 3 km cycling, 1.2 km walking, 500 m either side (`routeTiles`), at the map's current zoom capped by each source's zoom range.
- **Fetch:** at most 150 tiles a burst, 6 at a time, low priority, each URL once per route. Each response is put into the engine's ambient cache under its exact URL (`MLNOfflineStorage.preloadData(_:forURL:modificationDate:expirationDate:eTag:mustRevalidate:)`; `OfflineManager.putResourceWithUrl`), with the response's caching headers.
- Stops when guidance ends or the route changes.

## Acceptance checks (21f)

1. In a guidance simulation, the server log shows one burst of tile requests ahead of the puck, then the next burst once halfway.
2. Dropping the network 1 km into a 3 km walking route: the map ahead still draws.
3. With Low Data Mode or Data Saver on, no prefetch requests.
4. Unit tests: ports of `route-tiles` tests and the burst scheduling (halfway rule, per-route memo, the 150 cap).

## Screenshots (21f)

None; compare by acceptance checks.

---

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /offline/places?bbox=w,s,e,n` | session (`requireAuth`); 30 a minute per user | Named places, streets and stops, labelled in `Accept-Language` (`labelPlaces`) |
| `GET /offline/timetable?bbox=…[&days=1–21]` | same | Scheduled transit for 14 days by default |
| `GET /offline/streets?bbox=…` | same | The walk and bike graph |
| `GET <server>/proxy/barrelman/<source>/{z}/{x}/{y}?…` | none; 3,000 a minute per client, 429 with `Retry-After` | Vector tiles, the decks param, tunnel cuts |
| `GET <server>/proxy/portolan/*` | none | Transit pyramids and manifests (with 15e) |
| `GET https://tiles.mapterhorn.com/{z}/{x}/{y}.webp` | none (third party) | Terrain DEM |
| `GET <web origin>/fonts/{fontstack}/{range}.pbf` | none | Glyphs |
| `GET /geocoding/reverse?lat&lng&limit=1` | session | The area's name |
| `/library/bookmarks…`, route and canvas writes | as 13c, Route builder, 17 | Queued writes (21e) |

Packages are gzip when asked (`Accept-Encoding: gzip`), `Cache-Control: no-cache`. Barrelman's error bodies are forwarded. Large packages can take Barrelman up to 180 s to build.

### Types

- `server/src/types/offline-package.types.ts`: `PlacesPackage`, `TimetablePackage`, `StreetsPackage`, `STREET_FLAGS`, `STREET_EDGE_STRIDE`, `OFFLINE_PACKAGE_VERSION` (1). A package with another `version` is treated as missing.
- `web/src/types/offline.types.ts` as *Data model* changes it.
- 13a's queue entry and `MutationHandler`.

### Stored state

| What | Where | Cleared by |
|---|---|---|
| Area records | device database `offline_regions` | the user (delete, keep-until) |
| Region styles and packages | `offline/<area id>/` | deleting the area |
| Tiles and glyphs | the engine's database, in packs | deleting the area |
| Recently seen tiles | the engine's ambient cache, 128 MB | least-recently-used eviction |
| Queued writes | 13a's account `mutations` | replay, discard, sign-out |

## Copy

Both apps reuse the web's keys (Android: `.` → `_`), from `web/src/lib/i18n/en-US.json` and `es-ES.json`. Every key exists in both except where noted.

| Key | English | Phase |
|---|---|---|
| `offlineMaps.title` | Offline maps | 21b |
| `offlineMaps.create` | Save an area | 21b |
| `offlineMaps.storage` | Offline maps use {used} · {free} free | 21b |
| `offlineMaps.empty.title` / `.description` | No offline maps yet / Save an area to see it with no connection | 21b |
| `offlineMaps.region.saving` / `.paused` | Saving · {percent}% / Paused · {percent}% | 21b |
| `offlineMaps.region.failed` | 1 part couldn't be saved \| {count} parts couldn't be saved | 21b |
| `offlineMaps.region.ready` / `.readyTransit` / `.keepUntil` | {size} · Updated {date} / {size} · Transit times until {date} / {size} · Deletes {date} | 21b |
| `offlineMaps.actions.pause` / `.resume` / `.update` / `.rename` / `.keep` / `.edit` | Pause / Resume / Update / Rename / Keep for… / Edit | 21b |
| `offlineMaps.rename.title` | Rename offline map | 21b |
| `offlineMaps.delete.title` / `.description` | Delete offline map? / {name} will need a connection again | 21b |
| `offlineMaps.layers.basemap` / `.terrain` | Map / 3D terrain | 21b |
| `offlineMaps.new.title` / `.saveChanges` / `.download` | Save an area / Save changes / Download | 21b |
| `offlineMaps.new.hint` | Move and zoom the map to fit the area in the square | 21b |
| `offlineMaps.new.layers` / `.features` | Include / Use offline | 21b |
| `offlineMaps.new.summary` / `.free` | About {size} · {width} km across / {size} free | 21b |
| `offlineMaps.new.tooLarge` / `.needsConnection` / `.defaultName` | Zoom in to pick a smaller area / Connect to the internet to save an area / Saved area | 21b |
| `offlineMaps.features.search` / `.directions` | Search places / Get directions | 21b |
| `offlineMaps.keep.title` / `.forever` / `.until` | Keep / Until you delete it / Until {date} | 21b |
| `offlineMaps.keep.week` / `.month` / `.months3` / `.year` / `.pick` | 1 week / 1 month / 3 months / 1 year / Pick a date | 21b |
| `general.more` / `general.save` / `general.delete` / `general.back` | More / Save / Delete / Back | 21b |
| `offlineMaps.notice.search` | Places saved on this device, so results may be incomplete | 21c |
| `offlineMaps.notice.place` | Saved offline, so some details may be missing or out of date | 21c |
| `offline.emptyState.title` / `.description`, `offline.retry` | You're offline / Go back online to view this / Try again | 21c (10's state) |
| `offlineMaps.notice.departures` | Scheduled times only, with no live updates | 21d |
| `offlineMaps.notice.directions` | Planned offline, so live delays and closures aren’t included | 21d |
| `offline.badge` / `offline.reconnecting` | Offline / Reconnecting… | 21e |
| `offline.sync.title` / `.willSync` / `.syncing` / `.failed` | Pending changes / Your changes will sync when you reconnect / Syncing… / Couldn't sync | 21e |
| `offline.sync.pendingCount` | {count} pending change \| {count} pending changes | 21e |
| `offline.sync.retryAction` / `.discard` | Retry / Discard change | 21e |
| `offline.sync.reviewAction` / `.failedToast` / `.failedManyToast` | Review sync / Couldn't sync "{label}" / Couldn't sync {count} changes | 21e |
| `offline.sync.labels.save` / `.update` / `.remove` / `.create` / `.delete` | Save "{name}" / Update "{name}" / Remove "{name}" / Create "{name}" / Delete "{name}" | 21e |
| `library.entities.bookmarks.title.singular` | the bookmark label fallback | 21e |

No new keys. The iOS continued-processing subtitle and the Android notification reuse `offlineMaps.region.saving`; the notification channel reuses `offlineMaps.title`.

## Components

Files mirror the web's modules: `views/offline/`, `components/offline/`, `components/sync/`, `stores/offline/`, `services/offline/`, `lib/offline/` (with `search/`, `streets/`, `transit/`).

### iOS

- `views/offline/OfflineMapsView.swift`, `NewOfflineMapView.swift` (replacing the placeholders)
- `components/offline/RegionRow.swift`, `RegionFrame.swift`, `KeepUntilPicker.swift`, `StorageMeter.swift`, `OfflineDataNotice.swift`, `OfflineRegionLayer.swift` (the map rectangles)
- `stores/offline/OfflineStore.swift` (`@Observable`: areas, usage, actions, reconciliation, expiry, timetable refresh)
- `services/offline/OfflinePackService.swift` (packs, progress, contexts), `OfflinePackageDownloader.swift` (the background `URLSession`), `OfflineBackgroundTasks.swift` (`BGContinuedProcessingTask`), `RegionStyleWriter.swift`, `OfflineRegionRepository.swift` (the device table), `TileSampleService.swift`, `OfflineEngine.swift` (21c)
- `lib/offline/RegionPlan.swift`, `TileMath.swift`, `LayerOptions.swift`, `OfflinePackages.swift`, `KeepUntil.swift`, `FormatBytes.swift`, `RegionStyle.swift`; `lib/offline/search/PlaceIndex.swift`, `PackagePlace.swift`; `lib/offline/transit/Timetable.swift`, `StopBoard.swift`, `Raptor.swift`; `lib/offline/streets/StreetGraph.swift`, `StreetRouter.swift`; `lib/offline/OfflineTrips.swift`; `lib/search/LocalSearch.swift`, `Tokenize.swift`
- `components/map/BasemapAssetTransform.swift` gains the `offline.parchment.invalid` mapping
- `services/sync/MutationHandlers.swift` registers 21e's handlers; `services/library/BookmarkMutations.swift`, `RouteMutations.swift`, `CanvasMutations.swift`
- `components/sync/SyncStatusChip.swift`, `SyncQueueSheet.swift`
- `services/guidance/RoutePrefetchService.swift`, `lib/guidance/RouteTiles.swift` (21f)
- `project.yml`: `BGTaskSchedulerPermittedIdentifiers`

### Android

- `views/offline/OfflineMaps.kt`, `NewOfflineMap.kt`
- `components/offline/RegionRow.kt`, `RegionFrame.kt`, `KeepUntilPicker.kt`, `StorageMeter.kt`, `OfflineDataNotice.kt`, `OfflineRegionLayer.kt`
- `stores/offline/OfflineStore.kt`
- `services/offline/OfflinePackService.kt`, `OfflineDownloadWorker.kt`, `OfflineNotifications.kt`, `RegionStyleWriter.kt`, `OfflineStyleInterceptor.kt`, `OfflineRegionDao.kt` (device database), `TileSampleService.kt`, `OfflineEngine.kt`
- `lib/offline/…` and `lib/search/…` as on iOS, in Kotlin
- `services/sync/` registrations, `services/library/BookmarkMutations.kt`, `RouteMutations.kt`, `CanvasMutations.kt`
- `components/sync/SyncStatusChip.kt`, `SyncQueueSheet.kt`
- `services/guidance/RoutePrefetchService.kt`, `lib/guidance/RouteTiles.kt`
- Manifest: permissions and the `SystemForegroundService` merge; `res/xml` backup rules exclude `mbgl-offline.db`. Dependency: `androidx.work:work-runtime-ktx`.

## Dependencies (outside the apps)

1. **Web i18n:** add `offline.sync.discard` to `es-ES.json`.
2. **Offline goldens**, `web/scripts/export-offline-goldens.ts` (Bun): fetch the three packages for a fixture bbox over uptown Charlotte (`-80.8570,35.2150,-80.8300,35.2370`) from the local stack once and commit them under `web/src/test/fixtures/offline/native/` (gzip), then run the web's own `buildPlaceIndex`/`searchPlaceIndex` (a list of queries and `near` points), `decodeTimetable` + `stopBoard` (three stops at fixed times), `decodeStreetGraph` + `planOfflineTrips` (walking, biking, transit and multi requests at a fixed date) and write their outputs as JSON beside them. Both apps' tests read these. Re-run whenever the web's offline code changes; a CI check compares.
3. **Screenshot fixture areas**, `web/src/test/fixtures/offline/screenshot-areas.json` (*Screenshots (21b)*), loaded by the web reference and by `--offline-fixture-areas`.
4. **15e** caches the Portolan index and feed `style.json` files in the device database, so a saved transit layer can mount offline.
5. **Fork, only if the engine questions fail** (*Engine questions*). Any change goes in `alexwohlbruck/maplibre-native` with `FORK.md` updated in the same pull request.
6. **`parchment-docs`:** an "Offline maps on iOS and Android" page: what an area saves, background behaviour, storage.

## Engine questions

Verify each on both platforms at the start of 21b, with a throwaway pack; only a failure needs fork work.

1. **Region styles through the transform.** Does the offline downloader fetch a pack's style and resources through the resource transform (iOS `MLNOfflineStorageDelegate`) and the engine's OkHttp client (Android), and does the database key each resource by its **original** URL, not the transformed one? If not: add `MLNTilePyramidOfflineRegion(styleJSON:bounds:fromZoomLevel:toZoomLevel:)` and its Android twin in the fork (Option C).
2. **Glyphs from invisible layers.** Does the downloader collect font stacks from symbol layers with `visibility: none`? If not, give the font layers a visible `text-opacity: 0` instead (no fork change).
3. **Core-added sources.** The fork's tunnel controller adds `parchment:tunnel-cuts` (tiles `[tunnelCutsURL]`, zooms 0–14) as a normal style source, so its tiles go through the normal file source and hit the database. Confirm with check 21b-4.
4. **429s.** Does the engine wait out `Retry-After` on a 429 during a pack download, without counting an error that would trip the failed rule? If it retries at once, the app suspends the pack for `Retry-After` seconds itself.
5. **Terrain past the saved zoom.** The DEM source goes to z15 but areas save it to z12, as on the web. Offline at z14, does the fork's terrain fall back to the z12 parent DEM, or flatten? If it flattens or leaves holes, the fork keeps the deepest loaded parent for a failed DEM tile.
6. **256-pixel raster cover.** Confirm the engine covers a 256-pixel raster source one zoom deeper than the region's zoom (`coveringZoomLevel`), which the `raster` part's 0–15 range assumes.

## Platform differences

- **Background downloads (both).** Areas keep downloading after the app leaves the foreground: iOS through `BGContinuedProcessingTask` and a background `URLSession`, Android through a `dataSync` foreground worker with a notification. The web stops when the tab closes and resumes on the next visit.
- **Engine packs, not Cache Storage (both).** Tiles live in MapLibre Native's database, in packs per zoom range (`tiles`, `terrain`, `raster`), and Update revalidates (304s) instead of re-downloading. Progress comes from the engine's counts, so the percent can move differently from the web's for the same area.
- **Areas belong to a server (both).** The list shows the selected server's areas. The web lists every area whatever the server (see *Open questions*).
- **2D and 3D both work offline (both).** With 3D terrain included, the apps save the detail tiles with and without the deck pieces, and the tunnel cuts. The web saves whichever the map had at the time, and never the tunnel cuts (see *Open questions*).
- **Glyphs (both).** The engine saves every non-ideographic glyph range for every font stack of every map style. The web saves seven ranges (Latin, Greek, Cyrillic, punctuation, arrows) for the current style's stacks.
- **Sprites and globe (both)** aren't saved per area: they're bundled and refreshed (03). They still count toward the size estimate and the 30,000 limit, so the same area is too large everywhere.
- **Free space (both).** An estimate larger than the device's free space shows *Zoom in to pick a smaller area* and disables Download. The web asks the browser for persistent storage and doesn't check.
- **No hover (both).** A row highlights its area while pressed; tapping an area on the map opens it. The web highlights on hover.
- **POI taps on Save an area (both)** open nothing while the frame shows. On the web, a tap on a POI there leaves the page (see *Open questions*).
- **Status chip beside the account button (both),** as 13's reminder chip is. The web puts it in the sidebar footer (desktop) and the sheet footer (mobile).
- **Failed rows show the server's message (both)** when it sent one, else *Couldn't sync*. The web shows the raw error message (see *Open questions*).
- **Prefetch keeps going in the background (both)** during background guidance, and respects Low Data Mode / Data Saver in place of `navigator.connection.saveData`.
- **Android: notification permission** is asked on the first download.
- **iOS: no download notification.** The system's continued-processing UI shows progress instead.

## Known gaps

- **Trips spanning two areas** don't plan offline: one area must cover both ends (`regionFor`), as on the web.
- **Aerial and hybrid styles** draw only their vector labels offline (no imagery).
- **The packages need a session.** An area saved while signed out (not possible today: the map is behind sign-in) or whose session ended mid-download marks its packages failed; Resume after signing in fetches them.
- **Areas from another server** download in the background but can't be seen until that server is selected.

## Open questions

1. **Web: the deck param is saved as the map had it.** `useOfflineLayerOptions` reads the live detail source, whose URL carries `decks=1` only while 3D terrain and objects are on (`maplibre-strategy.ts:1081`). An area saved in 2D has no detail tiles in 3D offline, and the other way round. The tunnel cuts (fetched by `lib/map-tunnels`, not a style source) are never saved. Should the web save both detail forms and the cuts when terrain is included, as the apps do?
2. **Web: areas ignore the server.** `parchment-offline-regions` has no server field. After switching servers, every area is listed but none draws (its tile URLs name the old server) and its packages are fetched from the old server on refresh. Add `server` and filter, as the apps do?
3. **Web: POI taps on Save an area.** `NewOfflineMap.vue` doesn't suppress POI clicks (only the list page does), so tapping a café while framing an area leaves the page. Suppress them there too?
4. **Web: raw errors in Pending changes.** A failed row shows `error.message`, often "Request failed with status code 400". Show the server's `{ message }` or *Couldn't sync*?
5. **Web: `offline.sync.discard` is missing in Spanish** (*Dependencies* 1), and `offline.sync.pendingCount` is unused on the web (the apps use it for accessibility).
6. **Web: the timetable's last day is assumed.** `timetableDates` computes 14 days client-side while the request sends no `days`, relying on the server's default. Send `days=14` explicitly so the label can't drift?
7. **Web: glyphs for non-Latin scripts.** The seven `GLYPH_RANGES` leave Arabic, Hebrew, Devanagari, Thai and CJK labels blank offline. Widen the list (or derive it from the area's tiles)?
8. **Download over cellular.** Apple Maps and Google Maps offer "Wi‑Fi only" for offline maps. Neither the web nor its copy has it; the apps download over any network. Add a setting, with copy, to all three?
9. **Suggested areas and auto-update.** Both platform maps apps update offline maps automatically and suggest areas (home, trips). The apps refresh timetables automatically but tiles only on Update. Should areas update themselves when they're older than some age, on Wi‑Fi?
10. **Engine questions 1–6** above, if any fails.
