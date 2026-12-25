# 03 · Basemap, phase A: the web style on native

The native map renders the **same style JSON the web builds**, from the same source. Nothing moves out of `web/src/lib/map-style`: a build-time export runs `buildMapStyle` under Bun, unchanged, and publishes static files that both apps bundle and refresh.

Phase A covers style delivery, the 2D basemap, and the engine accepting every fork property. Later phases port the fork's rendering features (3D buildings and lighting, terrain, line elevation, transit offsets, custom layers) in `FORK.md`'s porting order, each with its own spec.

## Pieces

### 1. Style export (web)

`web/scripts/export-map-styles.ts`, run as `bun run export:styles`:

- **Variants.** It builds every variant: map style × flavor (light, dark) × POI style (badge, glyph) × HD roads (on, off). Barrelman buildings are set ready (`detail`), decks are off, and the category colours come from `server/src/lib/category/category-palette.ts`.
- **Placeholders.** It replaces origin-specific URLs:
  - vector tile URLs → `{{tiles}}`, which means `<server>/proxy/barrelman`
  - glyphs, sprite and globe relief → `{{assets}}`, which means the web origin
  - `globe://` → `pmtiles://{{assets}}/styles/v1/globe.<hash>.pmtiles`, as the source's `url` in place of `tiles`
- **Baked sprites.** One sprite per map style and flavor, at 1x and 2x: the base sprite plus every image the web adds at runtime.
  - The POI badges (`poi|…`, composed with `composeBadge`).
  - The chart patterns.
  - The gate plate and the security hatch.
  - Names are found by evaluating the style's image expressions over every category, not by sampling.
  - The packer is shared with `scripts/build-sprite.mjs`, not copied.
- **Output** goes to `web/public/styles/v1/`, which is gitignored and generated in the Netlify build before `vite build`:
  - `<style>-<flavor>-<poi>-<roads>.<hash>.json`, where `<roads>` is `hd` or `sd`
  - `sprite-<style>-<flavor>.<hash>[@2x].{json,png}`: one hash for all four files, so the style's `sprite` URL is the base name and the engine appends `@2x` and the extension itself
  - `globe.<hash>.pmtiles`
  - `layer-groups.<hash>.json`: label, basemap and indoor group layer ids, so a native app can toggle a group the way `map.service.ts` does
  - `controls.<hash>.json`: for example the 3D-buildings height and base expressions
  - `manifest.json`:

    ```json
    { "schema": 1, "commit": "<sha>", "styles": { "<variant key>": "<file>" }, "watchStyles": { "watch-light": { "style": "<file>", "background": "#rrggbb" }, "watch-dark": { … } }, "sprites": { "<style>-<flavor>": "<sprite base name>" }, "files": { "globe.pmtiles": "<file>", "layer-groups.json": "<file>", "controls.json": "<file>" } }
    ```
  - `watchStyles` are the flat styles `parchment-render` draws the watch map's raster tiles from (31i); no app loads them
- **Check mode.** `--check` lists every layer property the native engine doesn't support, and runs in CI.
- **Served** from `map.parchment.app/styles/v1/…`. Every file but `manifest.json` is content-hashed and cached as immutable; `manifest.json` is no-cache.
- **Optional web edit:** make the `import { Map }` in `web/src/types/map.types.ts` a type-only import.

### 2. Engine (fork, `alexwohlbruck/maplibre-native`)

- **Spec plumbing,** which is step 1 of the web `FORK.md`'s porting order: add every fork-only property to Native's style spec, regenerate the style code for core, iOS and Android, and parse and store each one.
  - A property that isn't drawn yet is accepted and ignored, so no layer is ever dropped.
  - Record each property in our `FORK.md` table as "parsed, not rendered".
- **Projection and sky:** parse the style's `projection` and `sky` keys without errors, even where they aren't drawn yet.
- **Release:** rebuild `dist-parchment` and tag `ios-v7.1.0-transit.1-terrain.1` / `android-v13.8.0-transit.1-terrain.1` on the fork. Don't publish GitHub release assets yet; the apps use the local builds.

### 3. Apps (both)

- **Use the fork's engine.**
  - iOS: `ios/project.yml` links and embeds the prebuilt `../../maplibre-native/dist-parchment/ios/MapLibre.xcframework` by relative path, so the fork is checked out beside this repo. There's no Swift package or binary target.
  - Android: `android/settings.gradle.kts` lists the local Maven repo `~/Documents/code/maplibre-native/dist-parchment/android/maven` first (override with `-Pparchment.maplibreMaven=<dir>`); the version is in `gradle/libs.versions.toml`.
  - Keep preview builds fast. The engine is prebuilt, so app builds don't compile C++.
- **`services/map/BasemapStyleService`:**
  - The variant key comes from the local map settings: theme (follows Appearance), map style (default `charlotte`), POI style (default badge), HD roads (default on).
  - Lookup order: cached copy, then bundled copy. Substitute `{{tiles}}` with the selected server's `/proxy/barrelman` and `{{assets}}` with the web origin, then load with `setStyle`.
  - The web origin for each server preset: Production → `https://map.parchment.app`; Development → the local web dev server (`http://localhost:5173` on iOS, `http://10.0.2.2:5173` on Android).
  - Changing theme or server reloads the style.
- **Refresh.** On launch and when the app returns to the foreground, fetch `manifest.json` with an ETag. Download any changed files for the current variant, swap them into the cache atomically, and use them on the next style load. Ignore a manifest whose `schema` the app doesn't support.
- **Bundle.** A build step runs `bun run export:styles` and copies the output into the app:
  - iOS: a pre-build script in `project.yml`
  - Android: a Gradle task before `mergeAssets`

  A request for an `{{assets}}` file that's bundled is answered from the bundle, so the first launch works offline:
  - iOS: `MLNOfflineStorage` delegate URL transform
  - Android: an OkHttp interceptor
- **After each style load,** apply the label and basemap groups the same way `map.service.ts:697-708` does. For now that's the defaults; the Layers feature adds the toggles.
- **Initial camera:** the web's default, from the map store. A debug `--camera <lat>,<lng>,<zoom>[,<bearing>,<pitch>]` launch argument overrides it for screenshots.
- **Attribution:** the style sources' attribution, through the platform attribution control.

## Acceptance checks

1. `bun run export:styles` produces every variant, the sprites, the globe archive and the manifest. Running it twice produces byte-identical files.
2. `--check` against the fork reports zero dropped layers.
3. The native map shows the Parchment basemap in light and dark.
4. **Parity.** At the same cameras, the native map matches web mobile. Screenshot each and compare them side by side, and with a pixel diff where it helps. The cameras:
   - Charlotte uptown at z15
   - Manhattan at z12
   - the world at z2

   Differences come only from fork rendering features that aren't ported yet, and each is listed.
5. With the cache cleared and the network off, the first launch still shows the basemap from the bundle. Tiles are missing, of course, but the glyphs, sprite and globe load.
6. Switching Appearance swaps the light and dark styles. Switching server swaps the tile URLs.
7. Unit tests cover: placeholder substitution, the variant key, the manifest and schema checks, and the cache swap.

## Screenshots

`light-basemap-uptown`, `dark-basemap-uptown`, `light-basemap-manhattan`, `light-basemap-world`

Each is paired with a web screenshot at the same camera. The shots go in the PR or the agent's report.

## Platform differences

None in behaviour: the map is the same engine on both. Implementation notes:

- **iOS: the globe archive skips the URL transform.** The Darwin HTTP source reads a `file://` URL whole and ignores the byte range PMTiles asks for, so `BasemapStyleService` writes a bundled or cached archive into the style as `pmtiles://file://…` before `setStyle`. Glyphs, sprites and the globe relief go through the `MLNOfflineStorage` delegate as specified.
- **Android: the globe archive goes through the interceptor.** OkHttp passes the `Range` header through, so the interceptor answers PMTiles reads with `206 Partial Content` from the bundled (uncompressed) or cached archive, and the style keeps the web origin's `pmtiles://https://…` URL.
- **Both apps: groups hide by `visibility`, not by filter.** The web hides a group with a never-matching filter because GL JS slices overzoomed tiles down to the source layers visible layers read. Native keeps the whole tile, so the apps set `visibility` instead; the rule is unchanged: a layer stays hidden while any of its groups is off.
- **Bundled glyphs are Latin only (both apps).** For each font stack the styles name, the bundle holds only `0-255.pbf` and `256-511.pbf` (Latin and Latin Extended); every other range loads from the network as usual. Every style variant, sprite, the globe archive and the relief are bundled whole, under `basemap/` laid out as the web origin serves them (about 34 MB on iOS; on Android under `assets/web/`, which the debug APK carries as 21 MB compressed).
