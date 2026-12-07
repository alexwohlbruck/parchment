# 07c · Globe, globe sky and 3D objects in the apps

The engine draws the globe and the web's globe sky from `…-terrain.16`, and 3D objects from `…-terrain.18`. The apps turn them on the way the web's `maplibre-strategy.ts` does. The exact engine calls are in the native fork's `FORK.md`, in the "Globe" and "3D objects" sections, under "What the apps must call".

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
- **Not yet in the engine:** landmarks, plant growth animation, lamp light pools, objects standing on bridge decks, the vehicle marker. Each follows its own engine step.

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
- **Android: no 3D objects on OpenGL ES yet (engine bug).** At `…-terrain.19` the object shader doesn't compile on the emulator (ANGLE over SwiftShader): `object.fragment.glsl` declares `u_light` in `ObjectPropsUBO`, which `ShadingUBO` (`_shading_ubo.glsl`) also declares, and `u_occlusion` in `ObjectDrawableUBO`, which `_shading.glsl` declares as a `sampler2D`; GLSL ES shares one namespace for unnamed block members, so it fails with `'u_light' : redefinition of an interface block member name`, `'u_occlusion' : redefinition`, and then `textureLod` on the vec4. The app's side works (the flat trees mute while objects are on and come back when they're off), but no models draw until the fork renames those members.
- **Android screenshots:** taken against the data-track fixture server with production tiles, so the objects shots show Union Square and Washington Square Park, as on iOS. `light-objects-off`, `light-globe-z12` (terrain and shading back past z12) and `light-mercator-world` / `light-mercator-plan` (check 3) are extra. Debug builds take `--objects off`.
