# Map performance

The target is 60–120 fps with 3D on: a frame within 16.7 ms, or 8.3 ms on a 120 Hz screen. The engine should be able to go well past that, and the app then caps the frame rate to save power ([frame-rate cap](#frame-rate-cap)).

## How it's measured

- **Device:** Pixel 8 Pro (120 Hz, Mali-G715), Android beta, on charge, with 3D terrain, buildings and objects on and shadows set to always. The emulator's GPU is SwiftShader, so it's only used for main-thread and GL-call counts.
- **Build:** the `profile` build type: R8, not debuggable, signed with the debug key, with Compose's baseline profiles installed by `profileinstaller`, and launch extras on. `-Pparchment.profileSuffix=.debug` installs it over `app.parchment.debug` and keeps its sign-in.
- **Trace:** each case opens at a fixed `--es camera`, waits 16 s for tiles, then records a 10–20 s Perfetto trace (sched, gfx atrace) while `input swipe` pans back and forth.
- **Frame time** is the gap between the engine's `eglSwapBuffers` calls while it is drawing. Gaps over 250 ms count as idle. **Jank** is the share of gaps over 16.7 ms.
- **CPU ms per frame** is the render thread's scheduled time divided by its frames, so it is the uncapped cost. **GPU** is the mean `GPU completion` wait per frame. **PSS** is the total from `dumpsys meminfo` after the run.
- **Overlays:** `--es overlays none,transit,-buildings,hybrid` shows layer groups for that launch only, without saving them. A bare name means `default:group:<name>`, `-` hides it, `none` hides every group the app draws, and `hybrid` or `aerial` picks the basemap. 3D objects and terrain keep `--es objects off` and `--es terrain off`.
- **Not instrumented:** tiles in flight, and pinch, rotate and tilt gestures, because `adb input` has no multi-touch. Tilted cases open at a pitch through the launch camera instead.

## Debug versus profile build (terrain.31, Charlotte z15, flat, panning)

| Build | fps | p50 | p90 | p99 ms | Jank | Render CPU ms/frame | UI thread CPU |
|---|---|---|---|---|---|---|---|
| Debug APK, -Oz engine | 12 | 63 | 123 | 187 | 95% | 72 | 40% of a core |
| Profile, -O2 engine | 17 | 50 | 93 | 196 | 69% | 49 | 38% of a core |
| Profile, objects off | 82 | 8.1 | 13.6 | 78 | 7% | 9.5 | — |

The debug build costs about a third of the frame time: CheckJNI, no R8, and the -Oz engine. Most of the remaining cost comes from the engine's 3D objects (see below). Idle: both builds draw 0–1 frames in 20 s at 1–2% CPU.

## Zoom matrix (terrain.32, profile build, Charlotte, flat, panning)

| Zoom | fps | p50 | p90 | p99 ms | Jank | Render CPU ms/frame | GPU ms | Render thread busy | PSS |
|---|---|---|---|---|---|---|---|---|---|
| 3 (globe) | 33 | 22.1 | 28.9 | 46.3 | 90% | 12.2 | 12.2 | 40% | 540 MB |
| 6 | 40 | 20.2 | 26.0 | 37.5 | 68% | 10.5 | 10.0 | 42% | 487 MB |
| 9 | 88 | 8.3 | 11.5 | 16.7 | 1% | 6.6 | 4.6 | 57% | 360 MB |
| 12 | 85 | 8.1 | 11.2 | 24.5 | 3% | 7.1 | 7.0 | 60% | 634 MB |
| 14 | 64 | 8.0 | 15.1 | 97.7 | 8% | 9.3 | 7.0 | 60% | 1026 MB |
| 15 | 20 | 18.1 | 75.5 | 145 | 52% | 33.8 | 10.9 | 69% | 1049 MB |
| 16 | 8 | 95.5 | 139 | 168 | 100% | 96 | 12.8 | 75% | 865 MB |
| 17 | 8 | 97.8 | 118 | 127 | 100% | 92 | 16.2 | 74% | 837 MB |
| 18 | 7 | 119 | 151 | 164 | 100% | 115 | 17.5 | 76% | 997 MB |
| 19 | 8 | 109 | 154 | 200 | 100% | 100 | 15.5 | 76% | 853 MB |

terrain.31 matched this from z3 to z14 within noise (z14: 49 fps, 13.2 ms/frame).

### Cost split at z17

| z17, panning | fps | p50 ms | Render CPU ms/frame | PSS |
|---|---|---|---|---|
| 3D on | 8 | 97.8 | 92 | 837 MB |
| Objects off | 14 | 55.4 | 55 | 681 MB |
| Terrain off | 9 | 91.0 | 80 | 518 MB |
| Objects and terrain off | 14 | 52.5 | 52 | 429 MB |

## NYC stress test (terrain.32)

| Case | Result |
|---|---|
| Midtown 40.754,-73.987, z17.5, bearing 30, pitch 70, panning | About 1 frame in 10–15 s, with the render thread at 84–98% and 1.9–2.1 GB PSS. Objects off: still frozen |
| 2-minute idle at z17 | Not recorded: the phone left mid-run |
| Lower Manhattan decks and Brooklyn z17–18 | Not recorded yet |

## Where the time goes (simpleperf, symbolised)

| Thread | Hot path | Share |
|---|---|---|
| Render, Charlotte z15 (terrain.31) | `RenderObjectLayer::place` → `objects::gatherSpecs` → `runPlanted` / `buildExclusions`, re-run every frame | 57% |
| Render, Charlotte z17 (terrain.32) | Objects planting while the camera moves | 27% |
| Render, Charlotte z17 (terrain.32) | `CrossTileSymbolIndex::addLayer` → `addBucket` | 22% |
| Render, NYC Midtown (terrain.32) | `CrossTileSymbolIndex::addLayer` → `addBucket`, `findMatches`, `removeBucketCrossTileIDs` | 64% |
| Render, all cases | scudo `malloc`/`free` and its lock | 15–35% |
| UI, any pan | `Map::Impl::onUpdate` → `TunnelController::apply/mute` and `DecksController::sync*` → `Style::getLayer(id)` linear scans with string copies, on every camera update | 80% of UI-thread CPU, about 40% of a core |
| Workers | `decodeBitmap` (BitmapFactory), about 10 ms each, around 40 a second while panning | 4 × 10–25% |

The emulator's GL encoder showed about 1,000 `glGenVertexArrays` and 550 `glBufferData` calls a frame on terrain.31. terrain.32 brought a still frame down to about 150 VAOs.

## What blocks the target

**Engine (the fork):**
1. Cross-tile symbol re-indexing on every frame. Buckets look re-created or re-numbered every frame, possibly by the UI-thread tunnel and deck syncs mutating layers. This freezes Midtown.
2. Objects planting while the camera moves, which takes about 40 ms of the z17 frame.
3. The UI-thread `TunnelController` and `DecksController` syncs on every `onUpdate`.
4. Allocator churn on the render thread.
5. Platform bitmap decoding on the workers.
6. 0.85–2 GB PSS from z14 up.
7. The globe at z3–6 runs at 20–22 ms a frame.

Since then (fork `terrain.33`–`39`): items 1 and 3 are fixed (`terrain.33`). Item 3's walk is now also skipped for GeoJSON data, paint and image changes (`terrain.39`). Faded-out symbol drawables are skipped (`terrain.37`). A following camera no longer rebuilds landmarks, object models or terrain drapes (`terrain.39`). The allocation counter in `mbgl-pan` (`--allocation-samples`) is the tool for item 4. `terrain.40` fixes no cost item: it binds a buffer under every attribute Metal reads from a uniform, a lifetime bug that could crash in the shadow passes, and draws terrain with GL JS's near plane. `terrain.41` cuts the objects' gather over new tiles and new ground, item 4's largest share: map-thread allocations on a Charlotte z17 pan with terrain fell from 14.0k to 9.4k a frame (p90 23.3k → 20.0k). `terrain.42` moves the objects' gather off the render thread while the map moves (new objects appear a few frames after the view has moved) and keeps the landmarks' building keys per tile: 7.5k a frame (p90 16.7k). With terrain the map thread takes about twice the CPU it takes without (7–9 against 4 ms a frame on an M4 Pro), while the terrain's GPU passes stay under 1 ms (depth 0.3–0.5, drape targets 0.02–0.04).

`terrain.43` targets heavy 3D urban scenes (NYC Midtown, z16.5 pitch 65, real production tiles with 3D buildings/facades, landmarks, 3D objects, terrain, and sun shadows) on both Android OpenGL ES and iOS Metal:
- **Android OpenGL ES UBO allocator:** `gl::BufferAllocator` previously tracked unaligned occupancy against 256 B-aligned offsets, leaving 100%-full 8 KB pages below 10% occupancy and causing `defragment()` to relocate its own newly packed pages in a loop. Fixing aligned occupancy, switching to 64 KB pages, recycling completed/empty pages per frame, and capping/batching defragmentation cut ANGLE NYC Midtown mean frame time from **54.2 → 6.13 ms (8.8× faster)**, p90 **191.2 → 8.73 ms (22× faster)**, p99 **415.2 → 29.78 ms (14× faster)**, p90 allocations **80.5k → 8.5k (−89%)**, and peak memory **2.00 → 1.67 GB**.
- **Android GL parallel shader compile & upload stalls:** probes `GL_KHR_parallel_shader_compile` to link screen-layer shaders asynchronously in continuous mode (keeping mask, depth, terrain, prepare, and shadow-cast shaders synchronous and dropping incomplete drape bakes); removes unconditional release-build `glGetError()` driver flushes during VBO/IBO creation.
- **iOS Metal buffer ring, autorelease pool, and attribute caching:** tracks command buffer completions for in-place `mtl::BufferResource` reuse + a 16 MB retirement pool, wraps each command encoder frame in an `NS::AutoreleasePool` (stopping headless/non-UIKit `MTLCommandBuffer` leaks), and reuses `MTL::VertexDescriptor`/attribute bindings across unchanged frames.
- **Cross-platform CPU & memory:** in-place landmark & object restanding keyed by terrain elevation tile revisions; `RenderOrchestrator` fixes per-source layer renderable toggling and switches `layerRenderItems` to a sorted vector; `TilePyramid` shares per-frame `tileCover` across sources, keeps cached tiles across layer relayouts, and bounds `TileCache` to each source's zoom span; `PaintParameters` reuses intact stencil clipping masks across sources; constant-zero-opacity `line`/`fill`/`circle` layers skip bucket tessellation while remaining queryable; `GeometryTile::setFeatureState` skips parsing unstated layers; `RenderLandmarkLayer::findContained` caches per-building first vertices; `ObjectBucket` drops `Furniture` tile clones and scopes planting exclusions to tiles overlapping planted areas; adds `Map::setPlacementInterval` (core, iOS `MLNMapView.placementInterval`, Android `MapLibreMap.setPlacementInterval`) and stretches moving placement by 2×.
- **Measured (`mbgl-pan`, M4 Pro):**
  - **NYC Midtown (z16.5, pitch 65, 400 frames):** Metal **mean 5.8–6.6 ms** (CPU ~2.3–2.5 ms), p99 **20.3 ms** (down from 35.5 ms), p90 allocs **5.5k** (down from 10.6k+), peak memory **953 MB** (down from 1,051 MB); ANGLE **mean 6.13 ms** (p50 4.70, p90 8.73, p99 29.78, max 55.91 ms; down from 54.2 ms mean / 415 ms p99).
  - **Charlotte (z17, pitch 60, 200 frames):** Metal **mean 6.12 ms** (CPU 1.89 ms, max 16.12 ms, p90 allocs **6.1k** vs 16.7k in `terrain.42`); ANGLE **mean 5.48 ms** (p50 4.40, p90 8.04, max 21.14 ms).
- **Measured on Pixel 8 Pro (`profile` APK, `terrain.43` + `pixel-hotpaths`, 12 s `input swipe` pan + `atrace gfx` + `ParchmentFrames`, battery temp 29.4–31.5 °C):**
  - **Charlotte z17 flat:** **90.9 fps** (was 8 fps on `terrain.32`, **11.4× faster**), p50 **8.59 ms** (was 97.8 ms), p90 **19.9 ms**, jank **15.8%** (was 100%), render CPU **8.89 ms/frame** (was 92 ms), UI CPU **3.37 ms/frame**, PSS **758 MB** (was 837 MB).
  - **Charlotte z15 flat:** **64.5 fps** (was 20 fps on `terrain.32`, **3.2× faster**), p50 **10.75 ms** (was 18.1 ms), p90 **26.07 ms** (was 75.5 ms), GPU p50 **6.45 ms**, render CPU **11.88 ms/frame** (was 33.8 ms), PSS **1,132 MB**.
  - **Charlotte z12 flat:** **98.5 fps** (was 85 fps on `terrain.32`), p50 **8.45 ms**, p90 **18.28 ms**, render CPU **6.44 ms/frame** (was 7.1 ms), PSS **577 MB** (was 634 MB).
  - **Brooklyn Prospect Heights z15 flat (40.676, -73.968):** default overlays **57.3–59.4 fps** (up from 45.5 fps before `pixel-hotpaths`; p50 **12.2–12.7 ms**, p90 **30.9–33.6 ms**, GPU p50 **7.26–7.85 ms**, render CPU **12.7–13.5 ms/frame**, PSS **1,452 MB** after pass 2); `--es overlays none` **59.2 fps** (p50 **11.52 ms**, p90 **34.58 ms**, GPU p50 **7.78 ms**, render CPU **13.06 ms/frame**, PSS **1,489 MB**).
  - **NYC Midtown 3D stress (40.754, -73.987, z17.5, bearing 30, pitch 70):** **38.1–39.4 fps** (up from ~0.1 fps on `terrain.32` and 28.6 fps before `pixel-hotpaths`), p50 **18.6–19.1 ms**, p90 **42.8–44.3 ms**, max **83.2 ms**, render CPU **22.0–23.7 ms/frame**, **3.5–3.7 VAOs/frame**, PSS **1,564–1,617 MB** (was 1.9–2.1 GB on `terrain.32`).
  - **NYC Midtown 3D (40.758, -73.985, z16.5, bearing 25, pitch 65):** **40.3 fps** (`ParchmentFrames` 41.0 fps), p50 **18.89 ms**, max **136.8 ms**, render CPU **20.43 ms/frame**, GPU p50 **17.15 ms**, PSS **1,335 MB** (battery temp 25.0–26.0 °C). Mali-G715 `gpuPassMs` ceiling in Midtown 3D: ~7–8 ms opaque (terrain) + ~14–16 ms translucent (3D buildings/facades/landmarks/objects/symbols) = **~22 ms/frame GPU** on normal frames, plus ~15–17 ms shading + ~2–4 ms depth/drapes on shadow-rebake frames — CPU is now matched with Mali-G715 GPU time.
  - **NYC Midtown 3D idle (z16.5, pitch 65, 12 s):** render CPU **1.8%** of a core, UI **0.0%**, workers **0.0%**, PSS **1,276 MB**.
  - **NYC Chelsea / Midtown continuous zoom in & out (40.7505, -73.9945, pitch 55, 15 s `VSCROLL` sweep):** jumped from **6.7 fps** (mean **148.2 ms**, p50 **132.7 ms**, p90 **318.0 ms**, max **411.3 ms**, worst 1 s window **3–6 fps**, peak **1,465 VAOs/frame**) on pass 2 to **21.7 fps** (mean **46.0 ms**, p50 **26.7 ms**, p90 **111.5 ms**, max **215.5 ms**) after pass 3 (`parchment/zoom-smoothness`) + wiring `TerrainLoadMode.BALANCED` and `setPlacementInterval(150 ms)` in `MapCanvas`.
- **Pass 4–6 (`parchment/terrain-objects-pass4`, Android GLES + iOS Metal):**
  - **GPU / shaders:** `ObjectOpaqueShader` (no `discard`) for opaque & full-leaf 3D object batches + guarded `clumps()` in `ObjectShader`; `RenderTerrain` shared static mesh VBO across tiles, dedicated `32×32` depth mesh into half-res depth target (skipped `< 5°` pitch), 8-VTF diagonal-pair `relief_shade()`, `drapeMaxAnisotropy = 4`; GLES `StreamDraw` instance VBO orphaning, skipped `glInvalidateFramebuffer` on depth-only shadow FBOs, cleared fullscreen blur targets; Metal shared per-frame `MTLCommandBuffer` across offscreen passes.
  - **CPU / workers / memory:** `RenderObjectLayer` quantized frustum culling, order-independent `castHash` decoupling `origin`/LOD swaps from `RenderShading`, `elevationKeyForBox` + 5 cm tolerance in `restand()`, delayed wake for `leaveCheckAt` (off-loop on Android), depth-1 `FeatureCache::previous`, 0.25-span pan step + 350 ms moving-gather throttle; zero-trig `tileMercator` & tight `featureBounds` exclusion culling in object planting; O(delta) `ImageManager` tile sync ring; native C++ `<zlib.h>` 8-bit RGB/RGBA PNG decoder on Android (bypassing JNI `BitmapFactory` for DEM tiles); `util::tileCover` caps per-tile `overscaledZ` at `max(overscaledZoom, ceil(maxZoom))`; `SymbolLayout::boundedLineSpacing` caps overzoomed dense line-symbol tiles at 16,384 anchors/layer; `MLN_SYMBOL_GUARDS` disabled under `NDEBUG`.
  - **Measured on Pixel 8 Pro (`profile` APK, cool `Thermal Status: 0`):**
    - **Chelsea/Midtown continuous zoom (`VSCROLL ±1`, z15.5 ↔ z25.5, pitch 55, 3D ON):** **42.9 fps** (`ParchmentFrames` 42.3 fps, up from 19.8–21.7 fps), p50 **18.20 ms** (was 26.7–27.3 ms), p90 **40.53 ms** (was 109.6–111.5 ms), p99 **90.56 ms** (was 341.4 ms), max **115.16 ms** (was 380.3 ms), render CPU **15.12 ms/frame** (was 36.63 ms), **native heap 925 MB / PSS 1,752 MB** (down from **4,400 MB native / 5,259 MB PSS**; static `z23.5` dropped **3,670 → 284 MB**, `z25.0` **4,386 → 307 MB**), **0.0 °C** temp rise.
    - **NYC Midtown 3D stress (z17.5, pitch 70, 3D ON):** **40.9 fps**, p50 **20.55 ms**, p90 **38.77 ms** (was 42.8–44.3 ms), render CPU **19.15 ms/frame** (was 22.0–23.7 ms), worker CPU **2.98 s** (−62% vs Pass 4), total CPU **108.1%** (matching 3D OFF's 104.3%).
    - **NYC Midtown 3D (z16.5, pitch 65, 3D ON):** **34.8 fps** cool (p50 **20.71 ms**, GPU p50 **17.55 ms**, **0.0 °C** temp rise `30.6 → 30.6 °C`), worker CPU dropped from **18.0 s → 10.55 s → 6.06 s (−66%)**, PSS dropped from **1,509 → 1,154 MB** (native **680 → 547 MB**).
    - **Brooklyn Prospect Heights z15 flat (3D ON):** **56.1 fps**, p50 **12.84 ms**, GPU p50 **8.61 ms**, worker CPU **15.66 s** (−41%).

**App:** nothing found that costs whole frames. The app-side fixes below remove per-frame JNI and recomposition, and the frame cap removes wasted frames.

## App-side changes

| Change | Platform | Effect |
|---|---|---|
| `profile` build type, `profileinstaller` | Android | Measures what users get. The debug APK costs about 30% more per frame |
| The map's OkHttp client allows 20 calls per host instead of OkHttp's default 5 | Android | A screenful of tiles no longer queues 5 at a time per host |
| The camera-move listener reads `cameraPosition` once per frame. `PlanViewProjection` caches the roof-edge layer and skips unchanged `setNearFarZ` | Android | Five JNI camera reads, a layer lookup and a near/far call fewer per frame |
| The compass reads `isRotatedOrPitched` through `derivedStateOf` | Android | The compass no longer recomposes on every camera frame |
| Bearing, pitch and near/far are written only when they change | iOS | Observation notifies on every write, so a pan no longer re-renders the compass each frame |
| `CADisableMinimumFrameDurationOnPhone` | iOS | ProMotion iPhones can draw the map at 120 Hz instead of 60 |
| [Frame-rate cap](#frame-rate-cap) | Both | No 120 Hz frames for the puck, vehicles or guidance |
| Portolan transit: cached uploaded style image IDs (eliminating `getImage`/`image(forName:)` bitmap copies) + batched Android `addImages`, guarded `applyNarrowed` and focus effects on `cameraIdles`, upfront ribbon filters/visibility on mount (no re-filtering already-mounted feeds), single `querySourceFeatures` per feed, `Dispatchers.Default` symbol prep (Android), memoized `estRows`, `portolan-stations` `maxZoom = 16`, and hidden `-ghost` ribbons when 3D buildings are off | Both | NYC z14.5 pan+pause Transit: **36.6 → 41.2 fps** (+12.6%), p90 **42.6 → 33.9 ms** (−20%), render **16.3 → 14.3 ms/f**; z15.5 pitch 55° PSS **1,196 → 1,046 MB** (−151 MB); all 8 runs stayed cool at 37.0 °C (Status 0) |
| Hide `Building 3D` and `Building roof edge` when 3D buildings are off, extending 2D `Building` fill past z15 | Both | Drops shadow-map pass peak to 0 ms (z14 flat GPU max **68.6 → 42.9 ms**, −38%) while keeping 2D building footprints |

Idle on both platforms is already clean: a still map draws no frames (Pixel: 0–1 frames in 20 s at 1–2% CPU; iOS simulator: 0.1–1% CPU).

## Pixel, terrain.38, zoom sweep

Reported from the Pixel: panning is smooth except around z15, flat, dark theme, at Prospect Heights (40.676,-73.968), with the transit network on and 3D trees showing.

**Pixel: not measured yet.** The phone was off USB for the whole window and then unavailable, so the z12–z18 sweep, the Pixel simpleperf profile and the objects, terrain and transit isolation are still to do. The `--es overlays` extra above can now switch groups off for those runs.

**Emulator overlay pass (CPU only).** Parchment_Data AVD with SwiftShader, profile build at a7c8b8ba9 plus the overlays extra and the VAO fix, dark theme, served by a throwaway proxy to production tiles. Each case pans for 10 s under simpleperf (cpu-clock, 1 kHz). The comparison base has 3D buildings, objects and terrain off, because with them on the emulator draws only 7–8 frames in 10 s. Columns:
- **Engine ms/frame:** render-thread samples in `libmaplibre.so` and libc.
- **Engine ms/s:** the same per second of panning.
- **UI ms/frame:** the main thread.

The emulator's GPU and driver time means nothing. About 80–90% of the render thread is SwiftShader's GL pipe (`glUnmapBuffer`, `glGenBuffers`, `glClientWaitSync`), and that's what sets its frame rate.

| Brooklyn z15 (lean base) | Frames in 10 s | Engine ms/frame | Engine ms/s | UI ms/frame |
|---|---|---|---|---|
| No overlays | 11 | 45.8 | 50 | 54.4 |
| Transit | 11 | 55.5 | 61 | 54.6 |
| Loom transit | 36 | 18.1 | 65 | 8.1 |
| Cycling | 9 | 65.2 | 59 | 79.8 |
| Street imagery coverage | 13 | 35.6 | 46 | 37.6 |
| Terrain (hillshade) | 16 | 35.7 | 57 | 27.7 |
| Day & night | 39 | 16.1 | 63 | 6.6 |
| Time zones | 33 | 17.6 | 58 | 7.5 |
| Air quality | 28 | 23.1 | 65 | 12.1 |
| Hybrid basemap | 93 | 8.1 | 75 | 3.1 |
| Aerial basemap | 333 | 0.5 | 17 | 1.5 |
| All overlays | 16 | 57.8 | 92 | 39.3 |
| 3D on, no overlays | 8 | 80.8 | 65 | 43.8 |
| 3D on, all overlays | 7 | 98.3 | 69 | 53.6 |

| Lean base | No overlays | Transit | Cycling | All overlays |
|---|---|---|---|---|
| Brooklyn z12, engine ms/s | 61 | 96 | 49 | 58 |
| Brooklyn z17, engine ms/s | 73 | 77 | 76 | 60 |
| Midtown z12, engine ms/s | 50 | 63 | — | 56 |
| Midtown z15, engine ms/s | 75 | 85 | — | 87 |
| Midtown z17, engine ms/s | 85 | 105 | — | 82 |

- **No single overlay adds measurable engine CPU.** Engine time per second stays at 45–75 ms/s for every overlay. Per-frame figures move inversely with the frame rate, because each slow frame takes in more of the pan's new tiles.
- **All overlays at once roughly doubles engine CPU at Brooklyn z15**, from 50 to 92 ms/s. Transit at Brooklyn z12 goes from 61 to 96 ms/s. Both deserve a symbolised Pixel profile.
- **GeoJSON source updates while panning are about 0 a second** in every case, so the app isn't re-pushing sources.
- **The UI thread costs 1.5–3 ms a frame** when the emulator draws quickly (Aerial, Hybrid, z12). That's room to spare against an 8.3 ms budget.
- **VAOs created a frame (corrected):** 9 on Aerial, 260–370 at z12 and z17, 650–750 at Brooklyn z15 and about 1,400 at Midtown z15. At 1–4 fps every frame covers a large slice of the pan, so these are tile-arrival counts, not steady-state ones. Re-check on the Pixel.
- **The z15 cliff still needs the Pixel.** These emulator figures can't show GPU-bound cost. Next: the Pixel sweep with `--es overlays none` against the user's own layer state, isolating objects, terrain and transit. Then a simpleperf run symbolised against a .so whose build ID matches (the terrain.38 profile APK's is `0ad23725…`; the engine agent can build it).

## Overlays in the engine (terrain.40, `mbgl-pan`, M4 Pro)

The app's styles merged as the apps merge them (light base; transit; every overlay that needs no key: cycling, Mapillary, station buildings and platforms, Loom, time zones, air quality), Brooklyn 40.676, -73.968, flat, 393 × 852 at 2×, panning from a filled cache. Render CPU a frame on Metal and map-thread allocations a frame:

| Zoom | None | Transit | All |
|---|---|---|---|
| 15 | 0.98 ms, 820 | 1.23 ms, 1,393 | 1.74 ms, 2,746 |
| 12 | 0.31 ms, 500 | 0.42 ms, 820 | 2.2–2.8 ms, 2,079 |

On ANGLE all overlays at z12 add 0.75 ms of GPU (translucent) and 0.6 vertex arrays a frame; cycling's 16 line layers are the largest share (about 0.25 ms), each other group within noise. Sampled, the map thread spreads its time over the tile pyramid, the render tree and the tweakers, with no per-frame relayout or placement from any overlay; feature parsing runs on the workers for tiles coming into view. The cost is the layers themselves, so expect several times these figures on a Pixel.

## Frame-rate cap

`mapFrameCap` (Android `lib/map/FrameCap.kt`) and `FrameCap.fps` (iOS `lib/map/FrameCap.swift`) choose the most frames a second the map may draw. Android applies the result with `MapView.setMaximumFps`, whose fork pacer holds early frames rather than sleeping the render thread. iOS applies it with `MLNMapView.preferredFramesPerSecond`, where 0 means the display's rate.

| State | Cap |
|---|---|
| Finger on the map, including its fling | The display's rate (120) |
| Camera flight, or any programmatic move outside guidance | The display's rate |
| Guidance following | 60 |
| Still camera with the puck, vehicles or landmarks animating | 60 |
| Battery saver or Low Power Mode | 30, or 60 during a gesture |

**Render quality (iOS, terrain.36):** `RenderTier` beside `FrameCap` sets `MLNMapView.renderQuality`. It is `.battery` while Low Power Mode is on (followed live through `NSProcessInfoPowerStateDidChange`), `.balanced` on devices with under about 6 GB of memory or an iPhone older than the A15, and `.high` otherwise.

**Render quality (Android, terrain.36):** `mapRenderQuality` in `lib/map/FrameCap.kt`, applied by `FrameCap` in `MapCanvas`, calls `MapLibreMap.setRenderQuality`. It is `BATTERY` while battery saver is on (followed live), `BALANCED` when `ActivityManager.isLowRamDevice`, the device has under about 6 GB of memory, or it declares a media performance class below Android 12's, and `HIGH` otherwise.

**Frame stats (Android):** `--es frame-stats on` (debug and profile builds) logs the engine's `gpuFrameMs`, `gpuPassMs` and VAOs created under `ParchmentFrames` about once a second, as the p50 and max of the frames drawn (`FrameStatsWindow`). The engine's `numVertexArraysCreated` is a running total since the map started, so each frame counts its increase. Builds before `aba6decd6` summed the totals, so their VAO figures grow with session length and can't be used. Off, no listener is registered. The emulator reports −1 for the GPU timings.

- **Inputs on Android:** camera-move-started and idle listeners (`REASON_API_GESTURE`), `MapCanvasState.guidance`, and `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`.
- **Inputs on iOS:** `regionWillChange` and `regionDidChange` gesture reasons, `showGuidanceRoute`, and `NSProcessInfoPowerStateDidChange`.

## Live vehicle animation

- **Android** (`TransitVehiclesEffect`): a loop sends `setGeoJson` at most 30 times a second while any vehicle glides, and stops once the tracks are still (`VehicleTrackSet.isMoving`).
- **iOS** (`TransitVehicleLayers`): a `CADisplayLink` runs at 15–30 fps and stops once no vehicle moves.

Each update re-tiles the GeoJSON source and lays out and re-places its symbols. That's cheap for tens of vehicles, but it adds a full map frame each time. An engine-side animated point API, like the puck's, would move them without re-layout.

## NYC z14–z15 building & basemap optimization

Three root causes drove the z14–z15 NYC memory and frame-time cliff:

1. **Sub-pixel rounded building corners (`maplibre-native`):** `fill-extrusion-rounded-corner-distance: 1.5` and `line-rounded-corner-distance: 1.5` emitted 3-segment (4-vertex) corner arcs even at z14–z15 where the 90° sagitta is `< 0.47` CSS px, multiplying NYC building vertex and paint-binder memory by 3–4× (`1,870 → 604 MB` RSS in `mbgl-pan` at z14). `effectiveRoundedCornerDistance(tileUnits, overscaling)` in `geometry_tile_data` now skips rounding below 18 screen-space tile units (~1.1 CSS px), keeping full smooth arcs at z16+ and on overzoomed tiles.
2. **Zero-width z14 basemap layers & `Building roof edge` (`web/scripts/convert-basemap-style.mjs`):** `Building roof edge` started at `minzoom: 14` even though its `line-width` ramp begins at 15 (+226 MB RSS at z14), and 20 line layers (5 rail-hatching layers, `Footway tunnel outline`, road/tunnel outlines) bucketed tiles below the zoom where their `line-width` first leaves 0. Raising `Building roof edge` to `minzoom: 15` and clamping line `minzoom` to each layer's first non-zero width stop removes that wasted work.
3. **Hidden 3D building lifecycle (`maplibre-native` + Android `MapCanvas`):** `RenderFillExtrusionLayer` now calls `removeAllDrawables()` when `visibility` becomes `None` so GPU VBOs and shading casts free immediately, and Android applies `buildings3d` visibility synchronously in `setStyle`'s loaded callback rather than one Compose frame later.

Measured on Pixel 8 Pro (Android 17, 120 Hz, `app.parchment.profile`, dark Cupertino + HD roads, 36.7 °C skin temp):

| Scenario | Before FPS (pf) | After FPS (pf) | p90 Frame Time | PSS Total (Gfx) |
|---|---:|---:|---:|---:|
| z14.5 Pan — 3D + Transit | 69.3 (62.2) | **93.8 (88.8)** (+35%) | 26.0 → **18.2 ms** (−30%) | 1,265 → **933 MB** (gfx 688 → 474) |
| z15.0 Pan — 3D Bldgs ON | 61.3 (56.8) | **78.4 (67.8)** (+28%) | 29.4 → **21.9 ms** (−26%) | 1,616 → **1,046 MB** (gfx 915 → 503) |
| z14.0 Pan — 3D Bldgs ON | 102.6 (91.8) | **98.0 (94.0)** | 17.1 → **17.1 ms** | 1,433 → **905 MB** (gfx 823 → 480) |
| z14.0 Pan — 2D + Transit | 102.1 (94.7) | **99.8 (93.5)** | 17.2 → **17.5 ms** | 684 → **696 MB** (gfx 324 → 329) |
