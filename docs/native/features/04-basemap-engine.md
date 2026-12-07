# 04 · Basemap, phase B: porting the fork's rendering

Phase A gave the native apps the web's style, with every fork property parsed but not drawn. Phase B ports the drawing into our MapLibre Native fork (`alexwohlbruck/maplibre-native`, branch `parchment/main`), following the porting order at the end of the web fork's `FORK.md` (`maplibre-gl-js` tag `v6.20.0-transit.1-terrain.7`).

The engine is shared, so there's one implementation for both apps. Each feature is written for both renderers we ship: Metal on iOS and OpenGL ES on Android.

## Rules for every port

- **Behaviour is defined by the web fork's `FORK.md`:** formulas, constants, pass order and defaults. Port the behaviour, not the GL JS code structure.
- **Render tests are the parity check.**
  - Port the web fork's render tests for the feature: `test/integration/render/tests/<feature>/…` with the same `style.json` and `expected.png`.
  - Add them to Native's render-test suite, and they must pass on the macOS Metal test runner.
  - Where Native's anti-aliasing differs, set a per-test `allowed` threshold and justify it in the test's metadata. Never replace `expected.png` with a native render.
- **Document the port.** Each feature's row in our `FORK.md` moves from "parsed, not rendered" to "done", with a short section covering the shaders and buffers touched and anything that differs from GL JS.
- **Merge and rebuild.** Each feature lands on `parchment/main` as its own merge. Then rebuild `dist-parchment` for both platforms and bump the tag's last number (`…-terrain.N`).
- **Check in the apps.** After the rebuild, take the basemap screenshots from phase A again on both apps and compare them with the web reference renders (`/tmp/parchment-ref/render.mjs`).

## Order and status

The fork's `FORK.md` feature table is the detailed record; this table tracks the steps.

| Step | Feature | Depends on | Status |
|---|---|---|---|
| B1 | Upstream 3D terrain (`upstream/feature/terrain-3d`) merged into `parchment/main` | — | done (`…-terrain.2`) |
| B1 | Line ext buffer: variable `line-offset` along `line-progress`, eased offset on vector tiles, clipped lines, `line-rounded-corner-distance` | — | done |
| B1 | Plan view: settable field of view and `setNearFarZ`, with the app logic from `web/src/lib/map/camera/plan-view.ts` (flat on → 0.5° FOV and plan clip planes; roof-edge opacity fades over the last 8° of pitch) | — | engine done (`…-terrain.3`); app logic in 05 |
| B2 | Line elevation: profiles, datum heights, `line-pitch-alignment`, draw order, snapping and run paths | B1 lines, terrain | done on Metal; GL ES not yet checked |
| B2 | Symbol attributes: upstream `symbol-height-offset`/`-anchor`, `symbol-anchor-offset` (+ alignment), per-feature height anchor, `symbol-elevation-profile` | — | done on Metal; GL ES not yet checked |
| B3 | Horizon fade, then terrain haze; decal icons, distant label gamma, tile fade-in | B1, B2 | done on Metal; GL ES not yet checked |
| B4 | Terrain draping (drape beneath), terrain worker, elevation-range cache, building ground buffer, `fill-extrusion-ground`, GPU anchors, depth range, `setNearFarZ` | terrain | partly: depth range and `setNearFarZ` done; building ground buffer and `fill-extrusion-ground` done (`…-terrain.23`: buildings stand on the lowest ground under them at a tile-agreed anchor, as do their shadows; Metal render-tested against the web, GL ES not yet run); GPU anchors not taken (no custom layer reads buckets; objects and landmarks read the same drawn ground); drape beneath, terrain worker and range cache not started |
| B5 | Hiding without reload: muted layers, symbol clip, negative-height extrusions | — | done |
| B6 | Shading: sun shadows, ground occlusion, lamplight, terrain relief shading | B4, B5 | done (`…-terrain.14` relief, `…-terrain.15` shadows and lamplight); `…-terrain.26`: as on the web, flat ground is shaded (object shadows, lamp pools) only under a casting 3D-building layer; lamp pools render-tested against the web on flat ground and on terrain |
| B7 | Upstream globe (`upstream/feature/globe`) and the globe sky | terrain | done (`…-terrain.16`); terrain and shading pause on the globe |
| B8 | Performance items, and label placement matched to the web | profile first | label placement done (`…-terrain.17`: line-label sizes at zoom 18, GL JS's perspective cut-off, per-tile vector cover under terrain with DEM tiles for far symbols); open: tile placement order, offset line-label collision along projected paths, variable tile zoom past 60° without terrain, and the performance items |
| B9a | 3D bridge decks and tunnel cuts: plan in [04b-decks-tunnels](04b-decks-tunnels.md) | terrain, B5 | P0–P4 done (`…-terrain.13`); P5–P8 done (`…-terrain.27`: deck beds, roofed-deck and Barrelman road-bed carving, `deckSurfaceAt`/`deckStandOn`, objects standing on decks, raised overlay lines, road labels on the decks, the guidance route overlay with travelled colours and laid spans; Metal render-tested against the web, GL ES not yet run); P9 done (`…-terrain.28`: the decks cast sun shadows and take the sun's shadow and ground occlusion; tunnel walls cast none yet) |
| B9 | Other app-side 3D layers as shared C++ custom layers: objects and landmarks, vehicle puck, indoor terrain carving | B6 | objects done (`…-terrain.18`: furniture, trees, planting and woods, lines, sports props, shadow casting); landmarks done (`…-terrain.21`: models replacing their buildings, materials, glass, neon, animation, shadows, `promoteId`, model credits in the attribution UI); `…-terrain.25`: terrain filled under flat landmarks, lamp light pools in the lamplight and bulb glows (landmarks and street lamps; objects lit by the lamplight, lamps lit at night), objects standing on landmark lawns, landmarks lingering as they leave, plant growth and leaving (apps set the new `reducedMotion` object option from the system setting); Metal render-tested against the web, GL ES not yet run; `…-terrain.26`: vehicle puck (the web's guidance `VehicleLayer`: hatchback, SUV, pickup and bike models, on-screen scale, shadow, drawn over every layer outside the style; `MLNMapView.vehiclePuck` / `MapLibreMap.setVehiclePuck`, set each guidance frame, see the fork's `FORK.md` "Vehicle puck"), Metal render-tested against the web, GL ES not yet run; `…-terrain.27`: objects standing on decks (furniture at a point, wires, rails and fences along a deck, walls and hedges kept clear) and the deck lift the apps read for the puck (`deckStandOn`); open: flag flutter, indoor terrain |

## App notes

- **Terrain camera.** When the apps turn terrain on, they must also turn on `centerClampedToGround` (`MLNMapView.centerClampedToGround` on iOS, `MapLibreMap.setCenterClampedToGround(true)` on Android). GL JS clamps the camera centre to the ground by default; upstream Native leaves it off. With it on, horizon, scale and road placement match the web.
- **Vehicle puck (14e).** While guidance shows a 3D vehicle, set the puck on each new guidance sample: model and colour from the vehicle choice, the puck's position, `bearing` = the facing (else the puck's bearing), `lift` = the deck lift, elevation unset. Set nil/null when guidance ends or the indicator is the arrow. An unchanged puck draws nothing, so no extra redraw timer, and it survives style reloads.
- **Deck lift and route overlay (14e, `…-terrain.27`).** Compute the puck's deck lift as the web's `deckProfile` does: every 5 m along the route's bridge spans, `max(0, deckStandOn(point, bearing) − terrainElevation(point))`, rebuilt 400 ms after each decks-changed callback (iOS `deckStandOnElevationAtCoordinate:direction:`, `mapViewDidChangeDecks:`; Android `deckStandOn(LatLng, direction)`, `addOnDecksChangedListener`). While guidance draws its route with decks on, hand it over with `setDeckRoute("guidance", …)` (drawn line, route distances, offset, bridge spans), the segment colours and the travelled metres, and hide the flat line along the laid spans. Exact calls in the fork's `FORK.md` "What the apps must call (P8)".
- **Label density.** Since `…-terrain.17`, pitched views place the same labels as the web where neighbours don't collide: Grandfather Mountain matches exactly, with terrain and without, and the extra creek names and road shields are gone. In dense scenes (Lower Manhattan, the Brooklyn Bridge) native still keeps a different label in a few collisions, mostly across tile edges and on offset line labels such as ferry names. Pass the style's isolated collision layers (the POI dots) as the web does, or the dots crowd out building and road labels.
