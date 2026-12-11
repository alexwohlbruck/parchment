# 05 · Plan view

Looking straight down, the web map flattens into an orthographic drawing. Buildings show only their roofs, sitting on their footprints, with no walls leaning out from the centre. Both apps match this.

The app logic clones these web files:

- `web/src/lib/map/camera/plan-view.ts`: the constants and pure functions
- `web/src/services/map/strategies/maplibre-strategy.ts`: `updateCameraProjection`, `updateClipPlanes`, `updateRoofEdge` and their call sites

The engine side is in the fork at tag `…-terrain.3`.

## Behaviour

- **Top-down.** The map is top-down when `|pitch| < 0.001` and the globe render path isn't in use (`isTopDown`). Native has no globe yet, so this is pitch only for now. Still port `globeRendersAt`, so it's ready when the globe lands.
- **Field of view.**
  - Top-down: set the vertical field of view to `ORTHO_FOV` (0.5°).
  - Otherwise: restore the default the map started with. Read it once, before the first change.
  - Only set it when the value actually changes (tolerance 0.001).
- **Clip planes.** Set them *after* the field of view.
  - Top-down: `planClipPlanes(fov, viewHeight)`, which gives `distance = viewHeight/2 / tan(fov/2)`, `nearZ = 0.5 * distance` and `farZ = 2 * distance`.
  - Otherwise: clear them.
  - Units: points on iOS (`bounds.height`), dp on Android.
- **Roof edge.** The opacity of the `Building roof edge` layer (`BUILDING_ROOF_EDGE_LAYER`) is `roofEdgeOpacity(pitch)`: 1 when flat, falling to 0 by 8°, rounded to two decimals. Write it only when it changes, and reset the cached value after each style load.
- **When it runs.** Re-evaluate on every pitch, zoom and resize change, and after each style load, as the web strategy's event wiring does.

## Engine APIs

- **iOS:** `MLNMapView.fieldOfView` (degrees) and `MLNMapView.nearFarZ`. Set `MLNNearFarZ()` to clear.
- **Android:** `MapLibreMap.setFieldOfView(Double)`, and `setNearFarZ(NearFarZ?)` where `null` clears.

## Acceptance checks

1. At pitch 0, uptown Charlotte at z16 shows roofs only and no walls. The roof edge outline is visible.
2. Tilting even slightly brings back the normal perspective camera: walls show and the roof edge fades out by 8°.
3. The lib functions have unit tests ported from `plan-view.ts`. If the web has tests for it, mirror their cases.
4. No visible jump or flicker when pitch crosses 0. Check with a pitch animation from 0 to 30 and back.

## Platform differences

- **Events (Android):** pitch and zoom changes come from `OnCameraMoveListener`, a resize from the `MapView`'s layout listener when its height changes, and the style load from `setStyle`'s callback. The view height for the clip planes is in dp.

## Screenshots

- `light-plan-view-uptown`: 35.2271, -80.8431, z16, pitch 0
- `light-pitched-uptown`: the same camera at pitch 45

Each is paired with the web reference at the same camera.
