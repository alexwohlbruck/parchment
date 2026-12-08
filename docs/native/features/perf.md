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
