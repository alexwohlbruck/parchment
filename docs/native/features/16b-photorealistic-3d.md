# 16b · Photorealistic 3D

Premium users can put Google's Photorealistic 3D Tiles at the top of the satellite imagery stack. Hybrid and Aerial then show the city as a textured 3D mesh from z12, with the raster imagery beneath it while tiles load and when zoomed out. This is the second phase of [16](16-street-view.md). It also brings the **imagery stack editor** that [09](09-layers.md) and [11](11-settings.md) deferred, since that editor is the only way to pick the source. This phase clones:

- `web/src/lib/imagery/imagery-stack.ts`: `availableImagery`, `resolveImageryStack`, `photorealisticSource`, `imageryStyle` and `PHOTOREALISTIC_MIN_ZOOM`. The raster half is already ported in 09; this adds the `3d-tiles` kind.
- `lib/imagery/photorealistic-layer.ts` (`PhotorealisticLayer`, `ProxyPathsPlugin`) and `lib/imagery/photorealistic-camera.ts` (`enuToMercator`, `splitViewProjection`)
- in `services/map/strategies/maplibre-strategy.ts`: `setSatelliteImagery`, `applyPhotorealistic`, `labelsOnMesh`, `decksWanted`, `objectsShown`, `swapImagery`, `firstAboveImagery` and `roadsOnly`
- `components/map/imagery/ImageryStackSettings.vue`, placed in `views/settings/pages/AppearancePage.vue`
- `components/map/controls/AttributionControl.vue` (the `imagery:credits` part)
- Server: `controllers/tiles/tile-proxy.controller.ts` (`/google/3dtiles/*`), `services/tiles/provider-tile-proxy.service.ts` (`proxyGoogle3dTile`), `lib/tiles/tile-path.ts` (`isGoogle3dPath`), `constants/default-layers/imagery.ts` (`default:imagery-google-3d`), `services/integrations/core/upstream-budget.ts` (`GOOGLE_3D_TILES`: 50,000 requests a day), and the `premium:photorealistic_3d` permission (`constants/permissions.ts`, `roles.ts`)

## Scope

**In this feature:**

1. The imagery stack editor in Settings → Appearance → Style: reorder, add and remove sources.
2. Drawing Photorealistic 3D Tiles over Hybrid and Aerial, from z12, aligned to the map's ground, under the labels.
3. Google's data credits in the map attribution while the mesh is drawn.
4. The premium gate.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| "New source…" in the editor (`settings.mapSettings.style.imagery.create`, the layer editor with `?imagery=1`) | The layer editor ([13f](13f-layers-canvases.md)) | It opens the custom layer editor |
| Battery saver's roads-only mode (`roadsOnly`, `usePowerStore().saver === 'extreme'`) | A native roads-only style | The levels shipped (25), but extreme still draws the full basemap |

## Behaviour

### The stack editor (`ImageryStackSettings.vue`)

**Row:** `settings.mapSettings.style.imagery.title`, with `.description` and the `Satellite` icon, under Style. It has an **Add** menu (`.add`) listing the available sources that aren't in the stack, by template name.

**Available sources** (`availableImagery`):

- every `imagery` layer with a `raster` or `3d-tiles` source
- `3d-tiles` only when the user has `premium:photorealistic_3d`

**The stack:**

- An ordered list, top source first, numbered from 1.
- Each row has a drag handle, its number, its name, and a remove button (`.remove`).
- Dragging reorders it.
- Empty, it shows `.empty`.

**Saving:** every change writes `satelliteImagery` (09; synced by 11b) and restyles the map.

**Losing the permission:** a stored `default:imagery-google-3d` that the user can no longer pick stays stored, but `resolveImageryStack` runs over `availableImagery` and drops it. The stored choice comes back if the permission returns.

### Drawing (`applyPhotorealistic`)

**When the mesh is drawn:** all of these must hold.

- The basemap is Hybrid or Aerial.
- Roads-only is off.
- The resolved stack contains a `3d-tiles` source. The topmost one wins (`photorealisticSource`), since a mesh hides everything below it.

**Rasters under the mesh** (`imageryStyle`): while a mesh is in the stack, every raster imagery layer gets `maxzoom` 12, so the rasters stop where the mesh takes over. Below z12 (`PHOTOREALISTIC_MIN_ZOOM`) the mesh isn't drawn and its credits clear.

**Position in the style:** directly above the imagery layers and below everything else (`firstAboveImagery`). Hybrid's labels draw over it.

**Labels on the mesh** (`labelsOnMesh`):

- On Hybrid with a mesh, the decks' source is loaded but the decks aren't drawn, so road names rise onto bridges in the mesh.
- Changing whether that applies reloads the style. Any other stack change swaps the imagery in place (`swapImagery`).

**3D objects:** trees, furniture and landmarks stay off over imagery (`objectsShown` needs Standard). The mesh already contains them.

**The tiles:**

- The root tileset is `{PROXY_URL}/google/3dtiles/root.json`.
- Child URLs in the tilesets name Google's host (`https://tile.googleapis.com/v1/3dtiles/…`). Rewrite them to the proxy beside the root (`ProxyPathsPlugin`), keeping the query, which carries Google's `session`.
- Every request carries the user's bearer token, because the proxy enforces the permission.
- Honour `Cache-Control`, `ETag` and `Expires`. Google requires it, and the proxy passes them through.
- Send `If-None-Match` on revalidation. The proxy forwards it and returns 304.
- No other on-disk caching: Google's terms don't allow storing tiles beyond what the headers permit.

**Level of detail:** traverse by screen-space error from the map's own camera and field of view (`splitViewProjection`), so the mesh sharpens at the same rate the map does.

**Placing the mesh:**

- The mesh is drawn in a local east-north-up frame around the map centre (`enuToMercator`).
- The frame re-anchors when the centre drifts more than 2,000 m.

**Ground alignment** (`measureGround`):

1. Every 30 frames, cast nine rays straight down from 20,000 m, on a grid of −150, 0 and 150 m east and north of the origin.
2. Take the lowest hit, which is the street, not a roof.
3. Shift the mesh so that hit meets the map's ground there: the terrain height when terrain is on, otherwise 0.
4. Ignore any shift larger than 150 m. That comes from a coarse tile cutting under the ellipsoid, and finer tiles will correct it.

**Depth:** clear depth before drawing the mesh, so its streets don't sink under the terrain where the two disagree. Clear it again after, so labels draw over towers.

**Unloading:** unload tiles outside the view (`UnloadTilesPlugin`). Draco and KTX2/Basis-compressed content must decode (`GLTFExtensionsPlugin` with Draco, `TileCompressionPlugin`).

**Errors:**

- 501 (Google Maps not configured), 403 (no permission) and 429 (the daily `GOOGLE_3D_TILES` budget is spent): stop requesting until the next style load. The rasters stay.
- Other failures retry with the renderer's own backoff.

### Credits (`AttributionControl.vue`)

- While the mesh is drawn, show its data credits: the tiles' `copyright` attributions, de-duplicated and joined with `; `. Show them in the map's attribution beside the style's own credits.
- Clear them when the mesh stops, or below z12.
- Google's terms also require the Google logo with the 3D Tiles. Show it in the attribution while the mesh is drawn (see *Open questions*).

## Renderer

**Recommendation:** an **engine feature in the MapLibre Native fork**, built on [Cesium Native](https://github.com/CesiumGS/cesium-native) (Apache 2.0, C++). Cesium Native handles 3D Tiles traversal, glTF and Draco/KTX2 decoding, and screen-space-error selection. The fork draws the result through its own Metal and OpenGL ES backends as a style layer type (or a C++ custom layer), with one implementation for both apps.

### Why

- **It matches the plan.** The app-side WebGL layers become shared C++ in the fork (the native fork's `FORK.md`; decks and tunnels went the same way). The core already has `CustomLayerRenderParameters::depthRangeFor3D`, so a 3D layer can share the depth range under terrain.
- **One camera.** Inside the engine, the mesh reads the exact transform, terrain height (`groundAt`) and depth state of the frame being drawn. A separate 3D view over the map would drift during gestures, and couldn't put labels above towers or imagery below them.
- **Cesium Native is the reference implementation** of the same work `3d-tiles-renderer` does on the web: traversal, Google's session and credits, and Draco. It's maintained, Apache 2.0, and already used inside native engines (Unreal and Unity).

### Rejected

| Option | Why not |
|---|---|
| RealityKit (iOS) / Filament or SceneView (Android) over the map | Two separate implementations, a second GPU context, camera sync lag, and no shared depth with the map, so labels can't sit over the mesh or imagery under it |
| Port `3d-tiles-renderer`'s traversal into Swift and Kotlin | Two hand-ports of a large, subtle library (tileset refinement, implicit tiling, Google's session handling) |
| Google's mobile Maps SDK 3D | Google's map instead of ours. Its terms forbid mixing with a non-Google map. |
| A web view with three.js | Not native. It breaks the map's gestures and memory budget. |

### Engine API

The fork gets a style-spec addition. Document it in the fork's `FORK.md` in the same pull request, with formulas and constants from *Behaviour*.

- **Source** `{ type: "3d-tiles", url, minzoom }`, plus a request-header hook so the app can add the bearer token. Use `ResourceOptions` / `HTTPFileSource` on iOS and the OkHttp interceptor on Android, both of which already exist for the API.
- **Layer** `{ type: "mesh-3d", source }`, placed by `before` like any layer.
- **Credits:** reported back to the app through an attribution callback.

Port it to the web fork's `FORK.md` too, if the web later moves its custom layer into the engine.

### Cost

This is the heaviest item in the street view feature. Budget it as a fork project with its own render tests (fixed tiles checked in as fixtures, not live Google data), separate from the app work. The stack editor and the gate can ship before it, hiding `3d-tiles` sources in `availableImagery` until the engine supports them.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET <server>/proxy/google/3dtiles/root.json` and `…/datasets/<id>/files/<name>.(json\|glb)` | Bearer token with `premium:photorealistic_3d`. 501 when no Google Maps key is configured (neither the integration nor `GOOGLE_MAPS_API_KEY`); 429 with `Retry-After` once the daily budget is spent. | The tilesets and glTF content. The server replaces the key placeholder with its own key, keeps the `session` query, and passes `Cache-Control`, `ETag`, `Expires` and `Last-Modified` through; `If-None-Match` is forwarded and answered 304. |
| `GET /library/layers/defaults` (09) | public | The `default:imagery-google-3d` template (`integrationId: google-maps`, filtered by `/integrations/configured`) |
| `GET /users/me` permissions (01) | signed in | `premium:photorealistic_3d` |
| `satelliteImagery` (09, 11b) | synced preference | The stack |

## Native design

### iOS

- **Editor:** a `Section` in the Appearance `Form`:
  - a `NavigationLink` row "Satellite imagery" with the stack's top source as its value
  - pushing a page with an editable `List` (`.onMove`, `.onDelete`, `EditButton`) and an **Add** `Menu` in the toolbar
  - Empty: `ContentUnavailableView` with `.empty`.
- **Icons:** `square.2.layers.3d`; add `plus`.
- **HIG:** [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Settings](https://developer.apple.com/design/human-interface-guidelines/settings).

### Android

- **Editor:** a settings row "Satellite imagery" (`satellite_alt`) with the top source as supporting text, opening a page with a reorderable `LazyColumn`. Each row has a drag handle (`drag_indicator`, long-press drag) and a remove `IconButton` (`close`).
- **Add:** a `DropdownMenu` from a top app bar action (`add`). Empty: the standard empty state.
- **M3:** [Lists](https://m3.material.io/components/lists/overview), [Menus](https://m3.material.io/components/menus/overview).

### Both

- The mesh itself has no chrome.
- The credits use the existing attribution control (03), which expands to show them.

## Copy

All keys exist in both locales: `settings.mapSettings.style.imagery.title` / `.description` / `.add` / `.remove` / `.empty` ("Satellite imagery" / "Higher sources win; lower ones fill the gaps" / "Add" / "Remove" / "No sources, so satellite shows a blank map").

Source names come from the server templates, in English only. This is the same gap as 09's open question 4.

## Acceptance checks

1. **Gate.**
   - Without `premium:photorealistic_3d`, the Add menu has no "Google Photorealistic 3D".
   - With it, adding the source and choosing Aerial at uptown Charlotte z16, pitch 60, shows the mesh.
   - Revoking the permission drops it from the map without changing the stored stack.
2. **Zoom handover.** Zooming out past z12 hides the mesh and shows the raster stack. Zooming in brings it back, with no gap or double imagery.
3. **Ground.** With terrain on and off, the mesh's streets meet the map's labels and route lines with no visible float or sink at street level.
4. **Labels.** On Hybrid, road names draw over the mesh and rise onto bridges.
5. **Credits.** The attribution shows Google's data credits and logo while the mesh draws, and drops them below z12 or on Standard.
6. **Budget.** With the proxy returning 429, the map keeps the rasters and stops requesting tiles until the style reloads.
7. **Editor.** Reordering and removing persist across launches and sync to the web (11b).
8. **Render tests (fork):** fixed tilesets render the same on iOS and Android, within the fork's diff threshold.
9. **Unit tests:** `availableImagery` with and without the permission, `photorealisticSource`, `imageryStyle`'s `maxzoom` under a mesh (port `imagery-stack.test.ts`), `enuToMercator` and `splitViewProjection` (port `photorealistic-camera.test.ts`), and the proxy URL rewrite.

## Screenshots

Web references at 390 × 844 with a premium account.

| Name | State | Web reference |
|---|---|---|
| `light-photorealistic-aerial` | Aerial, mesh, uptown `--camera 35.2271,-80.8431,16.5` pitch 60, bearing 30 | `/`, same camera |
| `light-photorealistic-hybrid` | as above, Hybrid with labels | same |
| `dark-photorealistic-hybrid` | as above, dark | same |
| `light-photorealistic-z11` | Aerial at z11: rasters only | same, z11 |
| `light-imagery-editor` | the stack editor with three sources | `/settings/appearance` |
| `light-imagery-editor-add` | Add menu open | same |

## Platform differences

- **Editor on its own page (both).** The web edits the stack inline on the Appearance page with drag handles. The apps push a page with the platform's reorderable list, which is the idiom for editing an ordered list.

- **Android (16b): editor and gate.** Settings → Appearance → Style has a "Satellite imagery" row (`satellite_alt`, the top source as supporting text, `.empty` when none) that pushes `ImageryStackPage` (`Route.SatelliteImagery`, `/settings/appearance#satellite-imagery`). Rows are 48 dp segmented list items: drag indicator, position, name, remove; long-press anywhere on a row drags it. The description sits under the list as a footer. Add is a top app bar action, disabled when every source is already in the stack. Reordering writes only the shown sources' slots (`reorderStack`), so a stored source the user can't see keeps its place. `canPickPhotorealistic` needs `premium:photorealistic_3d` (and `ENGINE_DRAWS_MESH`, now true).
- **Mesh (both, 16b).** Drawn by the fork's `3d-tiles` source and `mesh-3d` layer (the fork's `FORK.md`, *Photorealistic 3D*). `ImageryStack` resolves the `3d-tiles` template as its own kind; `photorealisticSource` takes the topmost, which goes into the style as `imagery:<id>` (`{type: "3d-tiles", url}`) and a `mesh-3d` layer with `minzoom` 12, directly above the rasters (iOS `ImageryStack.style`, Android `imageryLayers`). The map resolves the stack with the premium permission, so losing it drops the mesh without touching the stored stack. The car screens keep rasters only.
- **Rasters under the mesh (both).** Unlike the web, the rasters aren't capped at z12 under a mesh: in the fork a draped raster with a layer `maxzoom` vanishes under terrain in a pitched view (z11.5, pitch 45, terrain on: blank; pitch 0, terrain off or z10.5: drawn), which broke the zoom handover. The mesh draws over them, and they fill wherever it has no tile yet, as this doc's intro describes. Open question 3 goes away.
- **Session on the tile requests (both).** The proxy needs the bearer token. iOS `MapRequestAuth` (`MLNNetworkConfiguration`'s `willSendRequest:`, a lock-held copy of the server and session refreshed on every style load) and Android `PhotorealisticAuthInterceptor` (on `mapHttpClient`) add it only to `<selected server>/proxy/google/3dtiles/`, so no other host sees it.
- **Credits and Google's mark (both).** The SDKs list the tiles' credits first in their attribution sheet and dialog. While credits are non-empty, a "Google" wordmark (white, shadowed) sits beside the attribution button: iOS `PhotorealisticMark` from `mapView(_:didChangeMeshCredits:)`, Android `AttributionControl(googleMark:)` from `MapView.addOnMeshCreditsChangedListener`. It is text, not Google's logo file (see *Open questions*).
- **Android emulator (`…-terrain.46`).** The mesh draws on the emulator too. Android's renderer drops every layer's drawables before each emulator frame to work around its GL translation; the mesh layer used to unload its tiles with them and fetch them again every frame, so nothing drew there. It now keeps its tiles on the GPU and builds the drawables again (the fork's `FORK.md`, *Photorealistic 3D*, "Android emulator"). Devices were never affected. Checked on an API 36.1 emulator through the throwaway proxy: Aerial at uptown z16.5 pitch 60 draws the Charlotte fixture with the Google mark, and each of its 7 files is fetched once.
- **Labels on the mesh: not done.** Hybrid's labels draw over the mesh, but road names don't rise onto bridges in it: the apps only load the decks on Standard (`Decks3d.wanted`).
- **Android (16b): checked** through the throwaway proxy with the server's own imagery templates as a fixture (production's `/library/layers/defaults` needs a session): `light-appearance-style`, `light-imagery-editor` (one source), `light-imagery-editor-add` (USGS Imagery and Sentinel-2 cloudless; Esri needs its integration configured), `light-imagery-editor-three`, a drag of the top row to the bottom, and `dark-imagery-editor`. Not run: sync to the web (11b's path is unchanged), and every mesh check (2–6, 8). Mesh checks: see *Checked (16b mesh)* below.

- **iOS (16b): editor and gate.** Settings → Appearance → Style has a "Satellite imagery" row (`square.2.layers.3d`, the top source as its value, synced as `app.map.satelliteImagery`) that pushes `SatelliteImageryPage` (`AppRoute.satelliteImagery`, `/settings/appearance#satellite-imagery`). The page is a plain `List` of 44 pt rows: long-press to drag, swipe or Edit to remove, the description as the section footer, and Add as a `plus` `Menu` in the toolbar, disabled when every source is in the stack; empty shows `ContentUnavailableView` with `.empty`. Reordering writes only the shown sources' slots (`ImageryStack.reorder`). `canPickPhotorealistic` needs `premium:photorealistic_3d` (and `ImageryStack.engineDrawsMesh`, now true). Checked through the throwaway proxy with the server's imagery templates: `light-appearance-style`, `light-imagery-editor` (USGS NAIP alone, as Esri needs its integration). Not run: every mesh check (2–6, 8).
- **Checked (16b mesh).** Production's Google Maps integration isn't configured (its proxy answers 501), so the checks ran on the fork's Charlotte fixture tileset (`metrics/integration/tiles/3dtiles/charlotte`, plain glTF root and four Draco quadrants, one through an external tileset) served at the proxy path by a throwaway proxy with a premium stand-in user. iOS (iPhone 17 Pro simulator): Aerial and Hybrid at uptown z16.5 pitch 60 in light and dark, labels over the mesh, the Google mark; z11.5 shows the rasters with no mesh or mark (check 2); with the proxy answering 429 the engine asked once and stopped, rasters only (check 6); requests without the session were refused, so the hook signs them. Not run: real Google tiles (Manhattan, Charlotte), check 3 against real streets, check 4's bridges, check 7's sync, check 8 render tests.

- **Credits in About (both, 16b finish).** Both apps open their own About sheet from the attribution button rather than the SDK's sheet, so the tiles' credits never showed. `mapAttributions` now lists the engine's mesh credits first, in its order, then the style's sources (iOS `MapAttribution.list`, Android `Credits.mapAttributions`).
- **Server (16b finish).** The budget answered 503, which the engine retries with backoff; the Google 3D route now answers 429, so the engine stops. A server without the admin integration can set `GOOGLE_MAPS_API_KEY`: `getConfiguredIntegrations()` adds an `env:google-maps` system record when no stored row exists (a stored row wins), and the proxy reads the env key as a fallback.
- **Checked (16b finish, iOS).** Through the native test server's Photorealistic module (`scripts/native-test-server`, the fork's Charlotte fixture reshaped like Google's tilesets: absolute `/v1/3dtiles/` child paths, `session` only on the root's links) on iPhone 17 Pro Max: Aerial and Hybrid at uptown z16.5 pitch 60 with the Google mark and labels over the mesh; z11.5 rasters only, no mark; the engine rewrote every child to the proxy, carried the session to the external tileset's glb, signed every request and fetched each file once; 429, 501 and 403 each made one request, then none for 40 s, rasters kept; with the permission revoked the map made no tile request, and restoring it brought the mesh back. iPad Pro 11-inch: the mark and the signed root request (the scene restored a zoomed-out camera, so the fixture was too small to see). Mac Catalyst built. Android: see *Checked (16b finish, Android)*.
- **Checked (16b finish, Android).** Through the native test server's fixture on a Pixel 8 emulator (API 36.1), light and dark: Aerial and Hybrid at uptown z16.5 pitch 60 with the Google mark, Hybrid's labels over the mesh, and each of the 7 files fetched once; no seams while panning, zooming and tilting from 60° to 0°. About lists the tiles' credits first. z11.5 makes no tile request and shows no mark, and zooming across z12 hides and brings back the mesh and the mark in place (check 2). 429, 403 and 501 each made one request and none after; the rasters stayed, and the mesh came back only on the next style load (check 6). Removing the source in the editor and adding it back turns the mesh off and on without a relaunch, and the stack persists across launches. With the permission revoked, the editor hides the source and the map drops the mesh; the stored stack is kept and the mesh returns with the permission (check 1). Unlike iOS, a launch with permissions cached from a session that had the permission makes one root request (answered 403) before the refresh drops the mesh. Terrain off: the mesh base meets the street labels. Terrain on at z17 pitch 70: the draped rasters near the camera don't draw, with or without the mesh (an engine issue, reported to the fork). Not run: real Google tiles, check 3 against real streets, check 4's bridges, check 7's sync, check 8.
- **Real Google tiles: not run.** Waits for a key; `scripts/native-test-server/README.md` has the one-session live check.

## Open questions

1. **Google logo.** The web shows the tiles' text credits but not the Google logo that the Map Tiles API policies require next to Photorealistic 3D Tiles. The apps show a "Google" wordmark in text rather than Google's logo file. Does that satisfy the policy, or should the apps (and the web) bundle the logo?
2. **No proxy path for refreshed sessions.** `GoogleCloudAuthPlugin` is given the fake token `proxy` with `autoRefreshToken`. If Google's session expires mid-view, the plugin re-requests the root through the proxy. Confirm the proxy's `isGoogle3dPath` allows every URL the refresh produces.
3. **Raster cap with the mesh hidden.** Under a mesh, rasters stop at z12, even when the mesh fails (403, 429 or 501). That leaves Aerial blank above z12 after a failure. Should the cap lift when the mesh stops?
