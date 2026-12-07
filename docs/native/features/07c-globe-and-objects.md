# 07c · Globe, globe sky and 3D objects in the apps

The engine draws the globe and the web's globe sky from `…-terrain.16`, 3D objects from `…-terrain.18`, and landmarks from `…-terrain.21`. The apps turn them on the way the web's `maplibre-strategy.ts` does. The exact engine calls are in the native fork's `FORK.md`, in the "Globe", "3D objects" and "3D landmarks" sections, under "What the apps must call".

## Globe

- **Projection:** the map is a globe whenever the web's projection setting (11, Behavior → Map projection) is "globe", the web's default. The apps write `"projection": {"type": "globe"}` into the style JSON before `setStyle`, as `builtStyle` does. Switching projection rebuilds the style (no runtime setter in Native).
- **Globe sky:** `setGlobeSky` with the web's options, plus the six images from `web/src/assets/map-globe`:
  - **Images:** bundle them via `scripts/export-native-assets.ts` and hand them to the engine once. Downscale them to the device's screen class, since the full-size set uses about 100 MB.
  - **`lighting`:** true while the Day & night layer (09) is on.
  - **`time`:** the map time (09). Live time otherwise.
- **Day & night:** with the globe sky lighting the dark side, the overlay uses `dayNightOpacity(true)` (09's known gap).
- **Clip planes:** clear `nearFarZ` while the globe draws, using `Map::isGlobeRendering` or the platform equivalents. The plan-view clip planes (05) apply only in Mercator.
- **Terrain and shading:** leave both set. The engine pauses them on the globe and resumes them at the zoom-12 transition.
- **Map overlays:** pins, badges and markers use the engine's occlusion query (iOS `-isCoordinateOccluded:`, Android `Projection.isLocationOccluded`) to hide anything behind the globe.

## 3D objects

- **Turning them on:** objects draw when 3D objects (`objects3d`, 08) are on and the style has the detail source. The settings are:
  - Model pack: the web's `web/public/models/objects.<hash>.pack`, bundled by the export script and passed once as bytes.
  - `dark`: from the theme.
  - Seasons and `year`: as the web computes them.
  - `opacity`: the buildings' opacity.
  - Draw-under layer: as `FORK.md` says.
- **Off:** pass nil/null when `objects3d` is off. The engine then unmutes the flat tree and furniture layers.
- **Re-apply:** after every style load and theme change.
- **Not yet in the engine:** plant growth animation, lamp light pools, objects standing on bridge decks, the vehicle marker. Each follows its own engine step.

## Landmarks

The engine draws the web's 3D landmarks from `…-terrain.21`: hand-made models placed from Barrelman's `landmarks` tiles, each replacing the buildings it stands in for. The engine calls are in `FORK.md`'s "3D landmarks" section, under "What the apps must call".

- **Turning them on:** call `setLandmarks` (iOS `MLNMapView.landmarks`, Android `MapLibreMap.setLandmarks`) while 3D objects (`objects3d`, 08) are on and the style has the `landmarks` source. Pass nil/null otherwise. Leave the model URL empty: the engine fetches models from beside the source's tiles (`<tiles>/landmarks/models/<file>`), through the map's resource transform, as the web does.
- **Options**, as the web's `applyLandmarks` and `landmarkFlavor` set them:
  - `dark`: from the theme.
  - `opacity`: the buildings' opacity (1 in the apps, which have no indoor basement fade).
  - `reducedMotion`: the system's reduce-motion setting, so moving parts hold still.
  - `indoorBuildings`: the OSM refs of buildings whose floor plan is showing, so their landmark steps aside.
  - `surfaces`: the web's `landmarkFlavor(...).surfaces`, with grass and path from the theme and foliage and bark from the object palette. Unset, the engine uses the flavor's defaults.
- **Re-apply:** after every style load and whenever the theme, the indoor building or reduce motion changes.
- **The style hides what a landmark replaces.** Keep the exported style as it is: every building, `buildings_3d` and coaster-track layer wraps its height, opacity or width in the web's `hidingReplaced` (feature states `replaced` and `inside`), and the `detail` source keeps `promoteId: {"buildings_3d": "id"}`. The engine sets and clears `replaced` itself. `export-map-styles.ts` already emits both, through `buildMapStyle`. Don't call `setFeatureState` for `replaced`.
- **Model credits:** some model licences ask for a credit while the model is on screen. The engine adds each credit to the SDK's attribution sheet (iOS) and dialog (Android) after the sources' credits, so the apps' attribution button shows them with no extra code. An app that replaces that UI must show `landmarkCredits` (iOS) or `getLandmarkCredits()` (Android) while the list isn't empty.
- **Not yet in the engine:** a terrain fill under landmarks (on terrain a model stands whole on the lowest ground under it), light pools and bulb glows from lamps, objects standing on landmark lawns, and a landmark lingering as it leaves the view.

### Landmark acceptance checks

The engine's render tests use these views, with the web's renders as `expected.png` (`metrics/integration/render-tests/landmarks/real-*`). Check each in the apps with 3D objects on:

1. **Empire State Building** (−73.98407, 40.75102; z15.15, pitch 55, bearing 30): the model stands in place of its flat building. No extrusion shows through it, and the neighbours stay.
2. **Chrysler Building** (−73.97618, 40.75337; z15.6, pitch 55, bearing −20): the crown's steel and the windows match the web. Switching to the dark theme lights the windows and the crown.
3. **Statue of Liberty** (−74.04427, 40.68890; z17.1, pitch 58, bearing 150): the statue stands on her pedestal, lit and shadowed like the web.
4. **3D objects off:** the landmarks go and the replaced buildings come back.
5. **Credits:** with a credited model on screen, its credit is listed in the attribution sheet or dialog, and is removed once the model leaves the view.

## Acceptance checks

1. **World view** (z1.5): the globe with its sky and stars, matching the web reference `/tmp/parchment-native/engine/globe-world-web.png`. Turning Day & night on lights the dark side.
2. **Tilted globe** (z4, pitch 50): matches `globe-tilted-web.png`. Zooming past 12 blends to Mercator with terrain and shading.
3. **Mercator setting:** switching the projection to Mercator rebuilds the style flat. Plan view (05) still works.
4. **Downtown street** (z18.4, pitch 60, shadows on): trees, benches, lamps and the fountain match `objects-street-web.png`, with shadows.
5. **3D objects off:** turning them off removes the models and brings back the flat tree dots. Dark theme shades the models dark.
6. **Unit tests:** projection in the style JSON, the sky options mapping, and the object options mapping.

## Screenshots

`light-globe-world`, `dark-globe-world`, `light-globe-tilted`, `light-globe-daynight`, `light-objects-street`, `dark-objects-street`, `light-objects-park`.

## Platform differences

- **iOS: the globe sky images ship at 2048 px wide for every device.** The export script halves the 4096-wide night lights and Milky Way and takes clouds and the ocean mask to 2048; the engine then holds about 34 MB instead of about 100 MB. No per-device size class: the smallest supported iPhone still fills a world view with more pixels than 1024 would give.
- **iOS: Hidden space comes from `controls.json`.** The export writes `globeSky.hiddenStyles` (the engraved map styles, from `themeEngraved`) so the app needn't hard-code which styles float the globe on the page. An older export without it shows space on every style.
- **iOS: Seasons is a device setting on Appearance**, next to 3D objects, like the web's toggle; `objects3d` isn't synced in the apps yet either. Plant day (the web's developer override) isn't ported.
- **iOS: object opacity is always 1.** The web fades it with the indoor basement view, which the apps don't have.
- **iOS: occlusion only affects the off-screen hint.** Pins, badges and markers are style layers, which the engine already hides behind the globe; the only view placed over the map, the selected place's off-screen hint, hides while its pin is behind the globe ([HIG: Maps](https://developer.apple.com/design/human-interface-guidelines/maps)).
- **iOS: no live cloud feed.** Clouds come from the bundled composite (the engine takes images once), where the web refreshes them every 3 hours.
- **iOS screenshots:** the tile server was the production proxy, so `light-objects-street` and `light-objects-park` show Union Square and Washington Square Park rather than the engine fixture behind `objects-street-web.png`. `light-objects-off` is extra, for check 5. Debug builds take `--daynight` to show the Day & night layer at launch.
- **Android: the same 2048 px sky images and `globeSky.hiddenStyles`** as iOS, from the same export (`assets/globe-sky`, `assets/models/objects.pack`). Each image is decoded off the main thread and handed to `setGlobeSkyImage` before the next is decoded, once per map. Seasons is a device setting on Appearance, as on iOS, and object opacity is always 1.
- **Android: occlusion only affects the off-screen hint**, as on iOS: `MapCanvasState.screenLocation` returns nothing while `Projection.isLocationOccluded` is true, so the hint hides behind the globe.
- **Android: 3D objects draw on OpenGL ES from `…-terrain.20`**, which renamed the object blocks' `u_light` and `u_occlusion` members that clashed with the shading blocks in GLSL ES. On the emulator (ANGLE over SwiftShader) trees, benches, lamps, bins and fences draw with ground shadows and no z-fighting, shade dark in the dark theme, and give way to the flat tree dots with 3D objects off. With Seasons on, December trees show autumn colours and bare branches, so the shots differ from the green iOS ones.
- **Android screenshots:** taken against a fixture server with production tiles, so the objects shots show Union Square and Washington Square Park, as on iOS. `light-objects-off`, `light-globe-z12` (terrain and shading back past z12) and `light-mercator-world` / `light-mercator-plan` (check 3) are extra. Debug builds take `--objects off`.
- **iOS: landmarks never step aside for a floor plan.** The app has no indoor floor plans yet, so `indoorBuildings` stays empty; opacity is 1, as for the objects. Their surfaces come from `controls.json`'s `landmarks` table, interpolated between its 24 samples at the objects' plant year, and reapply with the style, the theme, Seasons, 3D objects and Reduce Motion ([HIG: Motion](https://developer.apple.com/design/human-interface-guidelines/motion)).
- **iOS: landmark credits use the SDK's attribution sheet**, an action sheet that truncates long credits in the middle (the Eiffel Tower's Thingiverse credit) rather than wrapping them. No NYC model is credited, so check 5 ran at the Eiffel Tower (`light-landmark-credits-eiffel`: two Open Landmarks credits) and back over Midtown (`light-landmark-credits-away`: none). `ParchmentUITests/LandmarkScreenshots` opens the sheet at any `CAMERA`.
- **iOS landmark screenshots:** `light-`/`dark-landmark-empire-state`, `-chrysler`, `-statue-of-liberty` at the acceptance views, against production tiles through a throwaway proxy, so the phone's taller frame shows more of the city round each model than the web's 512×384 render test. `light-landmark-objects-off` is check 4.
- **Android: landmarks hang the map's render thread on `…-terrain.21`.** `RenderLandmarkLayer::holdTimer` is a `util::Timer`, and on Android the render thread's `Scheduler::GetCurrent()` is `android::MapRenderer`, not a `util::RunLoop`, so the timer's `RunLoop::getLoopHandle()` is a bad cast. The first `report()` that holds for a loading model (`render_landmark_layer.cpp:709`) locks a mutex at a garbage address (`Timer::Impl::start` → `RunLoop::Impl::removeRunnable`, `run_loop.cpp:168`) and spins at 100% CPU: the map freezes with half its tiles drawn and nothing in logcat. The timer's destructor takes the same path, so removing the layer would freeze it too. The landmark shots below came from a local engine build without the timer (the hold asks for a frame instead), not from `terrain.21`.
- **Android: turning landmarks off at runtime leaves the replaced buildings hidden** (engine). `~RenderLandmarkLayer` is defaulted, so the `replaced` feature states it set are never removed; the orchestrator only applies changes from live landmark layers. With 3D objects switched off in Settings the Empire State model goes and its extrusion doesn't come back (`light-landmark-objects-off-runtime`) until the style reloads. Launching with objects off is fine (`light-landmark-objects-off`).
- **Android: landmarks on OpenGL ES** (emulator, ANGLE over SwiftShader, on the local build above): the Empire State, the Chrysler crown and the Statue of Liberty match the web's renders, with window glass, floodlit stone and lit windows in the dark theme, ground shadows, and the Eiffel Tower's alpha-masked lattice. No GL-specific artefacts showed. Surfaces, opacity, reduce motion (Android's animator scale at 0) and the empty `indoorBuildings` are as on iOS ([M3: Motion](https://m3.material.io/styles/motion/overview)).
- **Android: landmark credits use the SDK's attribution dialog**, which sets every entry in capitals, the credits included. Check 5 ran with the proxy serving the Eiffel Tower's Paris tile in place of a Central Park one, so the credited model stands among drawn buildings (`light-landmark-credit-model`, `light-landmark-credits`: both Open Landmarks credits; `light-landmark-credits-gone` after panning to Yorkville: none). The attribution button was hidden off-screen before this change: the map's bottom inset read the dashboard's peek offset inside a `SideEffect`, which doesn't track it, so it stayed at the full screen height.
- **Android landmark screenshots:** `light-`/`dark-landmark-empire-state`, `-chrysler`, `-statue-of-liberty` at the acceptance views, against production tiles through a throwaway proxy, so the taller phone frame shows more of the city than the web's 512×384 render test.
