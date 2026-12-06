# 06 · Terrain and 3D roads

The web map draws 3D terrain by default (`terrain3d: true` in `web/src/stores/map/map.store.ts`). Elevated roads, bridges, tunnels and transit then rise and sink on it (line elevation, fork tag `…-terrain.7`).

The app logic clones `setMap3dTerrain` in `web/src/services/map/strategies/map-strategy.ts`, plus the `terrainSpec` override in `maplibre-strategy.ts`. The source and settings come from the exported `controls.json` (`terrain3d`: `sourceId`, `source`, `terrain`), which is built from `web/src/lib/map-style/terrain.ts`, so the apps never restate them.

## Behaviour

- **Map setting.** A new `terrain3d` map setting, default on, is stored with the other map settings. The Map settings page that will toggle it comes later.
- **Turning terrain on**, after every style load:
  - Add the raster-dem source from `controls.json` if it's missing.
  - Set terrain from `controls.json`: `source`, `exaggeration` 1 and `shading` 2.5. The engine parses `shading` but doesn't draw it yet (step B6).
  - Turn on `centerClampedToGround`.
- **Turning terrain off.** Clear the terrain first, then remove the source. Order matters, as the web notes. Turn `centerClampedToGround` back off.
- **Fine terrain.** The web's `fine-terrain://` upsampled source isn't part of this feature. Use the plain source.
- **Attribution.** The terrain source's attribution (Mapterhorn) appears in the attribution control.

## Acceptance checks

1. With default settings, a pitched mountain view shows real relief whose horizon and scale match the web reference. Use Grandfather Mountain NC: 36.1, -81.81, z13, pitch 60.
2. Elevated lines draw raised, and tunnels sink, matching the web reference. Use the Brooklyn Bridge at 40.7061, -73.9969, z16.5, pitch 60, bearing -30, and I-277 at Charlotte uptown, 35.2195, -80.8466, z16, pitch 55.
3. The plan view still works with terrain on. At pitch 0 it shows roofs only and no terrain artefacts.
4. Turning the setting off and on at runtime (debug launch argument `--terrain off`) removes and restores terrain without errors.
5. Unit tests cover reading `terrain3d` from `controls.json` and the on and off sequence. Fake the map behind an interface.

## Screenshots

`light-terrain-grandfather`, `light-bridge-brooklyn`, `light-elevated-uptown`

Each is paired with a web reference rendered with terrain, using the harness `/tmp/parchment-ref/render-terrain.mjs`.

## Platform differences

None in behaviour. Implementation notes:

- **iOS: no `shading` on the terrain.** `MLNTerrain` takes only a source and an exaggeration, so iOS reads `shading` from `controls.json` but can't pass it on. Nothing is lost until the engine draws shading (step B6), which then needs the property on `MLNTerrain`.
- **iOS: `--terrain cycle`.** Besides `--terrain off`, the debug argument `cycle` turns terrain off and on every 4 seconds, to check acceptance 4 at runtime.
- **Android: no `shading` on the terrain** either: `org.maplibre.android.style.terrain.Terrain` takes only a source and an exaggeration, so B6 needs the property there too. `--terrain off|cycle` works as on iOS.
