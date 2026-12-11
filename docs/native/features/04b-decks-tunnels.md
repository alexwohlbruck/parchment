# 04b · 3D bridge decks and tunnel cuts (engine step B9a)

On the web, bridges are 3D decks and tunnels are cut into the terrain. This is app-side WebGL:

- `web/src/lib/map-decks/`
- `web/src/lib/map-tunnels/`
- `web/src/lib/map-terrain/terrain-carver.ts`
- the `applyDecks` orchestration in `maplibre-strategy.ts`

Native ports it once, into the engine fork, so iOS and Android share one implementation.

## Architecture

- **Two built-in layer types:** `parchment-decks` and `parchment-tunnels`. They're registered with the `LayerManager` with `is3D() = true`, drawn through drawables and the shader registry (GLSL and MSL), and inserted by a core controller. Plugin layers and custom layers can't reach the raw tile data, the DEM or the stencil, and plugin layers ignore muting, so neither fits.
- **Data is unchanged from what Barrelman serves:**
  - Deck meshes are the `BDT1`/`BRM` blocks in field 20 of detail tiles requested with `decks=1`.
  - Tunnel cuts come from `tunnel_cuts` vector tiles, read through a hidden source.
  - Terrain is Mapterhorn.
  - The older per-mesh `.brm` path isn't ported.
- **Threading:**
  - Tile workers decode the meshes and cuts.
  - The render thread picks tiles, decides cover, keeps memory in budget and uploads.
  - DEM workers carve.
  - An immutable `DeckSurfaceIndex` is handed to the map thread, the same way `TerrainElevationIndex` is.
- **Terrain carving in core:** `TerrainCarver` carves `DEMData` while each tile is parsed, from raw bytes the tile keeps.
  - A changed carving re-parses the tile with no network request.
  - Neighbour borders are copied again.
  - Textures key on `contentRevision`.
  - Fine DEM zooms 16–18 are upsampled on the worker, only inside focus areas.
- **Depth:**
  - **Prerequisites:** whole depth range under terrain, per-drawable stencil and depth overrides with colour-mask-only drawing, and a clip-z bias in place of polygon offset.
  - **Tunnels:** draw in the web's stencil order.

## API

The engine owns:

- adding and removing the layers, and gating on terrain
- deciding when the decks cover the flat bridges
- muting the flat bridges and tunnels
- every carving owner
- bridge labels
- `elevateLines`

The apps:

- set `decks=1` on the detail source (style construction)
- turn decks on
- pass route overlays

| Surface | Calls |
|---|---|
| Core | `Map::setDecks(optional<DeckOptions>)`, `setDeckRoute(id, optional<DeckRoute>)`, `setDeckRouteTravelled`, `setDeckRouteColors`, `deckSurfaceAt`, `deckStandOn`, observer `onDecksChanged` / `onDeckRouteLaid` |
| iOS | `MLNMapView.decks` (`MLNDeckOptions`, `nil` = off), `-setDeckRoute:forIdentifier:` (`MLNDeckRoute`), `deckRouteTravelledDistance`, `-setDeckRouteColor:casingColor:`, `-deckSurfaceElevationAtCoordinate:`, `-deckStandOnElevationAtCoordinate:direction:`, delegate `-mapViewDidChangeDecks:` / `-mapView:didLayDeckRoute:spans:` |
| Android | `MapLibreMap.setDecks(DeckOptions?)`, `setDeckRoute(String, DeckRoute?)`, `setDeckRouteTravelled`, `setDeckRouteColors` / `resetDeckRouteColors`, `deckSurfaceAt`, `deckStandOn`; `MapView.addOnDecksChangedListener` / `addOnDeckRouteLaidListener` |

The deck palette comes from style root metadata `parchment:deck-palette`, written by the web style export, so the theme drives it with no app code.

## Tests

- **Render tests:** their `expected.png` is rendered by the web's own deck, tunnel and carver code, bundled for the headless Chromium harness. The fixtures are synthetic (`baked/fixtures`, a generated DEM, a handwritten cut tile), plus one captured bridge site and one portal site. Shading is off until B6.
- **Unit tests:** port every vitest suite in the deck, tunnel and terrain-carving code, and add golden JSON dumps of the TypeScript functions for C++ to compare against.

## Phases

| # | Phase | Size | Depends on | Status |
|---|---|---|---|---|
| P0 | Renderer prerequisites: depth range under terrain, drawable stencil/depth overrides and colour mask, clip-z bias | M | — | done (`…-terrain.13`) |
| P1 | `BRM`/`BDT1` decoder, field-20 extraction, deck bucket, decode tests | M | — | done (`…-terrain.13`) |
| P2 | `TerrainCarver`, `DEMData::set`, re-parse and backfill, fine DEM zooms, `GroundSampler`; carving-shape ports | L | — | done (`…-terrain.13`) |
| P3 | `parchment-decks` layer, deck shader, `Map::setDecks`, flat-bridge muting, palette from metadata | L | P0, P1 | done (`…-terrain.13`) |
| P4 | `parchment-tunnels` layer, portal meshes, stencil sequence, tunnel carving, flat-tunnel muting | L | P0, P2 | done (`…-terrain.13`) |
| P5 | Road beds and roofed-deck carving | M | P2, P3 | done (`…-terrain.27`) |
| P6 | `elevateLines` in core, `DeckSurfaceIndex`, bridge labels | M | P3 | done (`…-terrain.27`) |
| P7 | Route overlay, travelled distance, laid-route events | M | P3 | done (`…-terrain.27`) |
| P8 | iOS and Android wrappers, app integration | S each | P3 API | engine calls done (`…-terrain.27`); iOS guidance integration done (14e), Android per 08 and 14e |
| P9 | Shadows, receiving sun and occlusion, relief parity | M | B6 | done (`…-terrain.28`; tunnel walls don't cast yet) |

**In parallel:**

- P0, P1 and P2 from the start
- P4 alongside P3
- P6 alongside P7
- P8 alongside P5–P7

## Risks

- **Depth precision:** the plan-view clip planes and Metal's [0, 1] depth remap.
- **Stencil differences:** stencil behaviour differs between Metal and GL, and GL ES needs a real Android run.
- **Far-field tile cover:** native covers distant tiles differently from the web.
- **Carving cost:** re-parsing DEM tiles, and fine tiles at about 1 MB each.
- **Mobile memory:** scale the web's 96 MB mesh budget by device.
- **Barrelman format drift:** the decoders need version guards.
- **Reference renders:** they depend on the web's timers, so the harness has to wait explicitly.
