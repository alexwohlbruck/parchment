# 07 · Engine hookups

The app side of the fork features that need the app to pass a value in. Fork tag `…-terrain.9`.

## Behaviour

1. **Isolated collision layers.**
   - Before the style loads, set the engine's isolated collision layers from `controls.json` → `isolatedCollisionLayers` (`["POI dots"]`).
   - This is the web's `isolatedCollisionLayers: ISOLATED_COLLISION_LAYERS` map option (`maplibre-strategy.ts:318`): POI dots declutter among themselves and never cost a badge or label its place.
   - APIs: iOS `MLNMapView.isolatedCollisionLayerIdentifiers`; Android `MapLibreMap.setIsolatedCollisionLayers`.
2. **Terrain haze colour.**
   - After each style load, read the loaded style JSON's `sky.fog-color` (per theme, from `web/src/lib/map-style/themes.ts`) and pass it to the engine's `setTerrainHaze`.
   - Check the engine headers for the exact iOS and Android name.
   - Without it, the far ground hazes to transparent.
3. **Terrain shading.**
   - Pass `controls.json` → `terrain3d.terrain.shading` (2.5) through the terrain APIs: iOS `MLNTerrain initWithSourceIdentifier:exaggeration:shading:`; Android `Terrain(source, exaggeration, shading)`.
   - Nothing draws it until step B6. It's wired now so B6 needs no app change.

## Recheck on `…-terrain.9`

1. **Terrain off and on:** `--terrain cycle` no longer moves the camera.
2. **Brooklyn Bridge:** its road label is uppercase, as on the web.
3. **Horizon fade and haze:** lines, labels and circles fade towards the horizon at pitch, and the ground hazes into the theme's fog colour. Compare a pitched view against the web reference at the same camera. Use Charlotte uptown at z14, pitch 70, light and dark, rendered with `/tmp/parchment-ref/render-terrain.mjs` (shading 2.5).
4. **Label placement:** with isolated collision on, badges and labels at uptown z15 and z16 match the web references more closely. Report what still differs.
5. **Android:** check logcat for shader link errors. The fades and hiding shaders have never run on OpenGL.

## Screenshots

- `light-horizon-uptown` and `dark-horizon-uptown` (35.2271, -80.8431, z14, pitch 70)
- the earlier basemap set, retaken

## Platform differences

- **iOS haze API.** `MLNMapView` exposes `Map::setTerrainHaze` as two properties, `terrainHazeColor` and `terrainHazeRange`. The app sets only the colour; the range stays `0`, so the ground haze the web draws from `fog-ground-blend` has no native counterpart yet.
- **Android haze API.** `MapLibreMap` exposes it as `setTerrainHazeColor(@ColorInt int)` and `setTerrainHazeRange(float)`. As on iOS, the app sets only the colour.
- **Maximum pitch.** Native stops at 60° by default. The iOS app raises `maximumPitch` to the web's `MAX_PITCH` (85) so the pitch-70 cameras match. Android calls `setMaxPitchPreference(85)`, and applies the launch pitch with a tilt update, since `CameraPosition.Builder.tilt` clamps to 60° whatever the map's maximum.
