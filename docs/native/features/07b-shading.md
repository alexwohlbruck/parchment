# 07b · Building shading, sun shadows and lamplight

With fork tag `…-terrain.15`, the engine draws the web's building shading: terrain relief, sun (or moon) shadows, ground occlusion, the facade shader, and lamplight at night. The apps turn it on and keep the sun moving, as `applyBuildingShade`, `updateSunShadow` and `setShadowMode` in `web/src/services/map/strategies/maplibre-strategy.ts` do. The engine API and its exact semantics are in the native fork's `FORK.md`, under "What the apps must call", in the Shading section.

## Data

- **Tuning:** `web/src/lib/map/lighting/building-shade.ts` (`SHAPE`, `SHAPE_BY_FLAVOR`, `TUNING`, `DAYLIGHT`, `LAMPLIGHT`, `EDGE_WIDTH_CSS_PX`, `FACADE_FLAVOR`, `LIGHT_INTENSITY`, `themeShading`).
  - The style export writes each flavour's resolved values into `controls.json` as `shading` (**new**, see *Dependencies*), so the apps don't restate them.
  - `edgeWidth` is stored in CSS pixels; the apps multiply it by the screen scale.
- **Sun:** port `castShadow(now, centre)` and `shadeLight(offset, altitude)` (`lib/map/lighting/`) as pure functions, with the web's tests. They use the sun position already ported for day & night (09). At night `castShadow` returns the moon or the sky glow.
- **Shadow mode:** the web's map setting (`shadows`: off, when tilted, always), stored with the other map settings.
  - Default and storage key as on the web.
  - The control goes on Settings → Appearance → Map configuration, as on the web.

## Behaviour

- **With 3D buildings on:**
  - Set the engine shading from the current flavour's `controls.json` `shading`.
  - `minZoom` is the `Building 3D` layer's minzoom.
  - `edgeWidth` × screen scale.
  - `opacity` is the buildings' opacity.
- **With 3D buildings off:** clear the shading.
- **The sun:** recompute `castShadow` on camera idle and every minute. Then:
  - set `shadowOffset`, `heightScale`, and `shadowAlpha` = flavour alpha × `strength`
  - set the style light to `shadeLight(offset, altitude)`
  - set the light again after every style load
- **Shadow mode:**

  | Mode | Engine setting |
  |---|---|
  | Off | `visibility` 0 |
  | When tilted | pitch ramp 2 → 8 |
  | Always | neither |

- **Terrain:** `terrain.shading` = 2.5 (`TERRAIN_SHADING`). This should already be set by 06; check it.
- **Re-apply** after every style load, theme change, basemap change and 3D buildings toggle.

## Dependencies

1. **Style export:** add `shading` to `controls.json`, keyed by flavour, built from `building-shade.ts` by the web's own functions, with no copied values. Use `--check` to validate.
   - Done: `controls.json` has `shading` and `shadowModes`, from `shadingFile()` and `shadowModesFile()` in `lib/map-style/style-export.ts`. Set the engine to `options` merged with `themes[mapStyle]`, then `minZoom`, `opacity`, `edgeWidth` × screen scale, the sun and the mode on top. `styleLightIntensity` is `shadeLight`'s `intensity`. `TERRAIN_SHADING` is `terrain3d.terrain.shading`.

     ```json
     "shading": {
       "light": {
         "options": { "shadowOffset": [0.6, -0.6], "edgeWidth": 1.9, "band": 0.51, "fadeZoom": 2.4, "topDownOpacity": 0.5, "aoRadiusMin": 15, "aoRadiusMax": 80, "shadowAlpha": 0.25, "aoIntensity": 0.33, "strength": 0.26, "edge": 0.28, "sunTint": [1.04, 1.01, 0.95], "skyTint": [0.95, 0.96, 1.01], "shadowColor": [0.33, 0.27, 0.25], "wallRise": 0.14, "roofLift": 0.07, "lightIntensity": 0, "facades": { "glass": [0.55, 0.7, 0.86], "glassMix": 0.6, "night": 0, "windowLight": [1, 0.82, 0.56], "windowGlow": 1, "litScale": 0 } },
         "themes": { "charlotte": {}, "chart": { "sunTint": [1.05, 1, 0.9], "skyTint": [0.98, 0.95, 0.9], "shadowColor": [0.36, 0.27, 0.18] }, "cupertino": { … }, "mountain-view": { … } },
         "styleLightIntensity": 0.1
       },
       "dark": { … }
     },
     "shadowModes": { "off": { "visibility": 0 }, "tilted": { "visibilityPitchRamp": [2, 8] }, "always": {} }
     ```

## Acceptance checks

1. **Lower Manhattan by day** (40.7075, -74.0110, z16, pitch 60, bearing 30, light theme, 2 pm in June through a debug `--time` launch argument): shadows fall the same way as the web reference `/tmp/parchment-native/web/shading-day.png`, and walls are shaded the same.
2. **Same view at 11 pm:** lamplight and lit windows as in `/tmp/parchment-native/web/shading-night.png`.
3. **Shadow mode** off, when tilted and always behave as described. With "when tilted", pitch 0 has no shadows and they fade in by 8°.
4. **3D buildings off** clears the shading. Turning them back on restores it.
5. **Dark theme** uses the dark tuning.
6. **Unit tests:** `castShadow`, `shadeLight`, the controls parse, and the mode mapping.

## Screenshots

`light-shading-day`, `light-shading-night`, `dark-shading-day`, `light-shading-flat` (plan view: pitch 0, mode "when tilted").

## Platform differences

- **iOS: lamplight follows the dark flavour, as on the web.** Lit windows and spill come from the dark tuning (`facades.night`, `lightIntensity`), not from the clock, so the 11 pm reference, drawn dark, matches `dark-shading-night` (an extra screenshot); `light-shading-night` shows the light flavour's moonlit shadows only.
- **iOS: the sun is recomputed every minute** (the spec), where the web ticks every five; both also follow the camera on idle.
