# 16 · Street view

Street view shows street-level photos from Mapillary, with the map in an inset. You can open it in three ways: tap a photo dot on the map while Street imagery is on, tap the floating thumbnail over the map on a place, or tap the photo on a Route preview step. This is the first phase of two:

| Phase | Spec | What it adds |
|---|---|---|
| **16** | this file | The street view screen and its native panorama renderer, the inset map with its view cone, the three ways in, the Street view map control, and the Street imagery layer's tap |
| 16b | [16b-photorealistic-3d](16b-photorealistic-3d.md) | Google Photorealistic 3D Tiles as a satellite imagery source (premium), and the imagery stack editor that picks it |

The web has no Photorealistic 3D *street view*. Photorealistic 3D on the web is a source in the satellite stack, drawn over Hybrid and Aerial, so it gets its own phase. It isn't part of this screen.

This phase clones:

- `web/src/components/map/street-view/`: `StreetView.vue` (the viewer), `StreetViewPip.vue` (the inset, close and swap), `StreetViewControl.vue` (the map control) and `StreetImageryPeek.vue` (the place thumbnail)
- `views/Map.vue`: the street view state (`streetView`, `pipSwapped`), turning the layer on automatically and restoring it, the peek's position and fade (`showStreetPeek`, `streetPeekStyle`, `mapChromeHidden`), and the teleports that swap map and imagery
- `router/index.ts`: `/street/:id` (`AppRoute.STREET`, `meta: { auth, hideUI }`)
- `services/map/map.service.ts`: the `click:mapillary-image` handler and the pegman watchers
- `services/map/strategies/maplibre-strategy.ts`: the `mapillary-image` click, `setPegman`, `removePegman` and `updateStreetViewColors`
- `lib/street-view/pegman.ts` (`updatePegmanData`, `getDestinationPoint`, `createPegmanLayers`); `street-view-paint.ts` is already baked into the export (09)
- `services/layers/features/street-view-layers.service.ts` (`toggleStreetViewLayers`)
- `composables/place/useStreetImagery.ts` and `services/place/street-imagery.service.ts`
- `components/guidance/preview/PreviewStepCard.vue`: the step's street image, deferred by [14e](14e-guidance.md)
- `stores/map/map.store.ts`: `pegman`, `controlSettings.streetView` and `getDefaultControlSettings`
- `stores/integrations.store.ts`: `getIntegrationConfigValue`
- `lib/geo/geodesy.ts` (`bearingDeg`) and `types/map.types.ts` (`Pegman`, `ControlVisibility`)
- For the renderer's maths, the MIT-licensed `mapillary-js@4.1.2` the web bundles: `src/component/shaders/` (`spherical`, `perspective`, `perspective_distorted` and `fisheye` fragment shaders), `src/geo/Transform.ts` and `src/geo/Geo.ts` (camera models and rotation), `src/render/RenderCamera.ts` (field of view and zoom), and `src/api/provider/GraphQueryCreator.ts` (Graph API fields)

Server code involved: `controllers/place/place.controller.ts` (`GET /places/street-imagery`), `services/place/street-imagery.service.ts`, `services/integrations/mapillary/mapillary-integration.ts` (`findNearestImage`), `controllers/tiles/tile-proxy.controller.ts` (the Mapillary tile proxy), `constants/default-layers/mapillary.ts` and `groups.ts` (`default:group:mapillary`), and `services/integrations/core/integration-definitions.ts` (Mapillary `publicFields: ['accessToken']`).

## Scope

**In this feature:**

1. The street view route `/street/:id`: the panorama, look and zoom, stepping along the sequence, tap-to-move, attribution, and the loading and failure states.
2. The inset map with the view cone (the web's "pegman"), the swap between map and imagery, and close.
3. **Ways in:**
   - a tap on a Street imagery photo dot on the map
   - the floating thumbnail on place routes (the `showStreetPeek` that [10](10-place.md) deferred)
   - the step photo in Route preview ([14e](14e-guidance.md))
4. The **Street view control** on the map, and turning the coverage layer on while street view is open.
5. Native panorama renderers on both platforms (see *Renderer*).

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The Map controls settings row for Street view (Always / While active / Never) | Map controls section of Settings ([11](11-settings.md) defers `ControlSettingsSection`) | This phase stores `controlSettings.streetView` with the web's default and reads it. The row comes with the other control rows. |
| Photorealistic 3D and the imagery stack editor | [16b](16b-photorealistic-3d.md) | A separate renderer (3D Tiles in the engine) and a premium gate |
| Sequence playback (Mapillary's play button) | Later | See *Known gaps* |
| High-resolution image tiles while zoomed (`/<id>/tiles`) | Later | See *Known gaps* |
| The Route preview card itself | [14e](14e-guidance.md) | This phase adds only the image to it. If 14e isn't built yet, the image ships with it. |
| The desktop and tablet placement of the peek (beside the left panel) | Tablet layouts | Phones only for now, as in every native spec so far |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Route | `AppRoute.street(id:)`, parsed by `lib/router/RouteParser.swift`; `RouteMeta` hides the sheets and controls | `Route.Street`, parsed by `lib/router/RoutePath.kt`; `RouteContent.kt` draws nothing for it |
| Street imagery coverage | Drawn from `overlays.json` (09), in the layers sheet as "Street imagery" when Mapillary is configured | Same |
| Map taps | POIs only (10) | POIs only (10) |
| Configured integrations | `ConfiguredIntegration { integrationId }` in `types/Layer.swift`; `config` isn't decoded | `ConfiguredIntegration(integrationId)` in `lib/layers/LayerTypes.kt`; `config` isn't decoded |
| Map controls | `components/map/controls/`: Compass, Layers, Locate | `components/map/controls/` |
| GPU views outside the map | none | none |
| Place peek slot | The place view (10) has no floating thumbnail | Same |

**New in both apps:**

- the panorama renderer and the street view screen
- the Mapillary Graph client and the image cache
- the street imagery preview service
- the pegman layer
- the Street view control
- the photo-dot tap
- the place peek
- the Route preview image
- decoding `config` on configured integrations

## Opening street view

Every way in ends in one *open request* (`click:mapillary-image` on the web): an image id, the image's coordinate, and optionally a target to face.

1. **Camera:** fly the map to the image's coordinate (`flyTo({ center })`, keeping the zoom, bearing and pitch).
2. **Route:**
   - Push `/street/<id>`.
   - When street view is already open, **replace** the route instead, so stepping between photo dots doesn't stack history and Close leaves street view in one step.
3. **Layer:** if no `street-view` layer is visible, turn the Street imagery group on through the 09 visibility service (the group override and its three layers), and remember that street view did it. On leaving street view, turn it back off only if street view turned it on (`autoEnabledStreetView`).
4. **Layout:** the imagery opens large with the map in the inset (`pipSwapped = true`).

### From a photo dot (`maplibre-strategy.ts`, `click 'mapillary-image'`)

- **Layer:** the photo dots are the `mapillary-image` circle layer of template `default:mapillary-image`. Read its style layer id from that template's entry in `overlays.json` (09); don't hard-code it.
  - The dots have radius 0 below z14 and grow to 3 px at z16, so in practice they're tappable from about z15.
  - The vector tiles' feature properties carry `id`, `sequence_id`, `compass_angle`, `captured_at` and `is_pano`.
- **Recognising a tap:** the same single-tap recogniser and 44 × 44 pt hit box as the POI tap in 10. It runs only after the POI hit test finds nothing, so a POI under the finger still opens the place (see *Open questions*).
- **Request:** the feature's `id`, with the coordinate taken from the feature's own point. A photo dot has no target to face.
- **In street view:** a tap on a dot in the inset map moves to that image (replace). POI taps are ignored there (see *Platform differences*).

### From the place peek (`StreetImageryPeek.vue`, `useStreetImagery`)

**When it shows** (`showStreetPeek`): all of these must hold.

- The route is a place route (`place`, `placeProvider`, `placeLocation`, `placeCoords`).
- Street view isn't open.
- The place has a `geometry.center`.
- The preview request returned an image.
- The thumbnail didn't fail to load.

**The request:** `GET /places/street-imagery?lat=&lng=` for the place's centre.

- Re-request whenever the centre changes. For example, a seeded POI's tap point can be replaced by the fetched centre.
- Cancel the request in flight first, so a late answer never lands on a newer place.
- A failure or `preview: null` hides the peek silently.
- The apps keep an in-memory LRU of 50 answers, keyed by the coordinate rounded to 5 decimals, for the session. Clear it on server change. The web doesn't cache these; the rate limit (see *Endpoints*) is why the apps do.

**Position:**

- 128 × 80, floating over the map, never over the sheet.
- 8 pt from the leading edge, inside the safe area.
- 8 pt above the content sheet's top edge (`overSheet`), and never lower than 8 pt above the bottom safe area.
- It tracks the sheet live while it's dragged.

**Fade** (`mapChromeHidden`): the peek fades out together with the map controls once the sheet covers more than half the screen, and fades back in below that.

**Motion:**

- **Enter:** fade in while rising 8 pt, over 300 ms ease-out. **Leave:** the reverse, over 200 ms ease-in.
- The image fades in over 500 ms while settling from 104 % to 100 % scale.
- Pressing scales the peek to 95 %.

**Content:**

- The thumbnail (`thumbUrl`, about 1024 px wide), filling the peek and cropped.
- A 20 pt round badge in the bottom-leading corner with the street view glyph.
- Accessibility label: `streetView.previewLabel` (**new key**, see *Dependencies*).

**Tap:** an open request with `imageId` and the image's `lat`/`lng`. The target to face is the place's centre.

### From Route preview (`PreviewStepCard.vue`)

- **When it shows:** a step is selected (not the overview), the preview request for the step's `instruction.coordinate` returned an image, and the image didn't fail.
- **Request:** the same request, cancellation and cache as the peek, re-run on every step change.
- **Layout:** the image is a 16:9 button in the card between the step text and the controls.
  - It has 16 pt side margins and 16 pt corners.
  - The image fades in over 300 ms.
- **Accessibility label:** `guidance.preview.streetView`.
- **Tap:** an open request with no target to face (see *Open questions*).

### Deep links

- `--url /street/<id>` opens the image directly.
- The web's `?large=true` query (which records the swap) is ignored on open: the imagery always opens large, as on the web.

## The street view screen

### Layout (`StreetViewPip.vue`, `Map.vue` teleports)

- **Hidden UI:** the route hides every sheet and map control (02). Two views fill the screen:
  - the **large view**: the imagery at first
  - the **inset**: the map at first, and the same map instance throughout. The map is resized into the inset, never duplicated.
- **Inset placement (phones):**
  - At the top, under the top safe area, 8 pt from each side, full width, 16:9.
  - It sits at the top so it doesn't cover the controls at the bottom of the imagery.
  - It has rounded corners and a medium shadow.
- **Swap** (`map.controls.swapViews`): exchanges the two views. The layout change animates (see *Native design*).
- **Close** (`general.close`):
  - goes back to wherever street view was opened from
  - goes to the map root when there's no history, as after a deep link
  - Back does the same on Android.
- **Inset map:**
  - It stays interactive: pan, zoom and the photo-dot tap.
  - It follows the imagery: each time the image changes, it jumps (no animation) to the image's position (`jumpTo({ center: position })`).
  - Panning it doesn't move the imagery.

### Pegman: the view cone on the map (`pegman.ts`)

- **Source:** a GeoJSON source `pegman`, above every layer except the selected-place pin.
- **`pegman-position`:** a circle for the Point feature, radius 6, `#4285F4`, with a 2 px white stroke.
- **`pegman-fov`:** a fill for the Polygon feature, `#4285F4` at 0.2 opacity.
- **Geometry** (`updatePegmanData`, port it):
  - The point is the image's position.
  - The cone is a polygon from the position through 17 points on an arc, then back to the position.
  - The arc's radius is `0.00001` radians of the earth's arc, about 64 m. It runs from `bearing − fov/2` to `bearing + fov/2` in 16 steps, using `getDestinationPoint`.
  - The bearing is the view's world heading.
  - The FOV is the **horizontal** field of view of the large view. The web passes Mapillary's vertical FOV; see *Open questions*.
- **Updates:** on every heading, zoom or image change, throttled to the display's frame rate.
- **Removal:** when street view closes. Style reloads re-add it while street view is open.

### Panorama behaviour (`StreetView.vue`, Mapillary JS defaults)

**Image types** (`camera_type`):

- `spherical` / `equirectangular`: panoramas. You can look all the way around.
- `perspective` and `fisheye`: ordinary photos. You can look around and zoom only inside the photo's frame. The area outside the frame is black.

**Look:**

- Drag to look around, with momentum.
- Pitch is limited to ±85°. Heading is free on panoramas.
- On a photo, heading and pitch are limited so the view stays inside the frame where it can.

**Zoom:**

- Levels 0 to 3, as `RenderCamera`: vertical FOV = `2·atan(tan(30°) / 2^zoom)`, so 60° at rest.
- Pinch changes the zoom continuously.
- Double tap zooms in one level, centred on the tap. At level 3 it returns to 0.

**First facing** (`faceTarget`):

- Applies on the first image only, and only when the request has a target and the image is a panorama.
- Face the target: the view's world heading = `bearingDeg(imagePosition, target)`.
- Otherwise open at the image's own heading (`computed_compass_angle`, else `compass_angle`).

**Keeping the heading:** moving to another image keeps the world heading and zoom. A photo instead opens centred on its own heading.

**Stepping along the sequence** (Mapillary's sequence component):

- Step back and Step forward move to the previous and next image in `sequence`, in the order `image_ids?sequence_id=` returns.
- Each is disabled at its end of the sequence, and while the sequence hasn't loaded.

**Tap to move** (in place of Mapillary's direction arrows):

1. A single tap below the horizon (at least 5° down) moves towards the tap.
2. The candidates are the sequence neighbours plus the spatial neighbours: images within 30 m (`images?lat&lng&radius=30`).
3. Keep the candidates whose bearing from the current position is within ±25° of the tap's heading and which are at least 1 m away. Move to the nearest one.
4. A tap in the sky, or with no candidate, does nothing.

**Moving between images:**

- Over 350 ms, the old image narrows its FOV by 15 % towards the direction of travel while the new image crossfades in on top. Mapillary JS's 3D motion uses the SfM mesh; see *Known gaps*.
- With Reduce Motion on, it's a 200 ms crossfade. This is content swapping in place, so it's allowed by 00c.

**Route:** each image change replaces `/street/<id>`. It never pushes, so Close still leaves in one step.

**Loading:**

- Until the first image has a texture, a spinner shows centred over a 30 % black scrim (the web's overlay).
- After that, while the next image or sequence loads, the current image stays up and the spinner shows without the scrim.

### Attribution

Mapillary's imagery is CC BY-SA 4.0, so every image shows its credit, as Mapillary JS's attribution component does.

- **Text:** `streetView.capturedBy`, with `{creator}` = `creator.username` and `{date}` = `captured_at` in the locale's medium date style (no time).
- **Mapillary** is a proper noun, written first and not translated: `Mapillary · <capturedBy>`.
- **Tap:** a menu with **Open in Mapillary** (`streetView.openInMapillary`). It opens `https://www.mapillary.com/app/?pKey=<id>&focus=photo` in the in-app browser.

### Unavailable

When the image can't be loaded (Graph 400 or 404, a bad id, or no Mapillary token on the server), the large view shows a centred empty state:

- `streetView.unavailable.title` and `streetView.unavailable.description` (**new keys**).
- A connection failure shows `offline.emptyState.title` / `.description` with `offline.retry` instead, as on the place view.
- Close and Swap still work.
- A failure on a later move keeps the current image and shows nothing.

## Map control (`StreetViewControl.vue`)

- **Position:** bottom right, at the top of the stack: Street view, Layers, Locate (02).
- **Visibility:** hidden when no `street-view` layer exists, that is, when Mapillary isn't configured on the server. Otherwise it follows `controlSettings.streetView`:
  - `always`: shown
  - `never`: hidden
  - `while-active`: shown only while a `street-view` layer is visible
  - **Default:** `while-active` on phones and `always` on tablets (`getDefaultControlSettings`: `isMobile` is width < 768).
  - Store the setting under the web's name and shape now, so 11b's sync and the Settings row can adopt it.
- **The control:** a toggle showing whether the Street imagery layers are visible. Turning it on or off sets every `street-view` layer and their group (`toggleStreetViewLayers`), so the layers sheet stays in step.
- **Accessibility label:** `settings.mapSettings.controls.streetView`.
- **Fade:** it fades with the other map controls (`MapControlFade`).

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /integrations/configured` | public (already fetched by 09) | The Mapillary record's `config.accessToken`. It's a public field (`publicFields: ['accessToken']`): a Mapillary *client* token, meant to be sent from clients. No Mapillary record means street view is off. |
| `GET /library/layers/defaults` | public (09) | The three Street imagery templates (`default:mapillary-overview`, `-sequence`, `-image`) in `default:group:mapillary` |
| `GET <server>/proxy/mapillary/mly1_computed_public/2/{z}/{x}/{y}` | none (through `overlays.json`, 09) | The coverage vector tiles. The server attaches the token. |
| `GET /places/street-imagery?lat=&lng=` | public. Rate-limited: 60 a minute per signed-in user, 20 per IP signed out. Over that, 429. | `{ preview: StreetImageryPreview \| null }`: `imageId`, `thumbUrl`, `isPano`, `capturedAt?`, `compassAngle?`, `lat`, `lng`, `distanceMeters?`. The nearest image within 50 m, ranked by Mapillary. 400 when the coordinates are missing; errors are `{ message }`. |
| `GET https://graph.mapillary.com/<id>?fields=…` | `Authorization: OAuth <accessToken>` | One image's metadata (fields below) |
| `GET https://graph.mapillary.com/image_ids?sequence_id=<sequence>` | same | The sequence, in order: `{ data: [{ id }] }` |
| `GET https://graph.mapillary.com/images?lat=&lng=&radius=30&limit=30&fields=id,geometry,computed_geometry,sequence` | same | Spatial neighbours for tap-to-move |
| `thumb_1024_url`, `thumb_2048_url`, `thumb_original_url` | none (signed CDN URLs) | The image bytes |

**Talking to Mapillary directly.** The apps call the Graph API directly with the server's client token, as the web's Mapillary JS does.

- Send the token in the `Authorization` header, never in a URL, so it stays out of logs.
- It's never bundled. The web's `VITE_MAPILLARY_ACCESS_TOKEN` fallback has no app equivalent.
- Re-read it when the server changes.
- A 401 or 403 from the Graph API means the token is bad: show *Unavailable* and log it.

**Image fields:** `id,camera_type,camera_parameters,width,height,compass_angle,computed_compass_angle,computed_rotation,geometry,computed_geometry,captured_at,creator,sequence,is_pano,thumb_1024_url,thumb_2048_url,thumb_original_url`.

- **Position:** `computed_geometry` (SfM-corrected), else `geometry`.
- **Orientation:** `computed_rotation`, else `computed_compass_angle`, else `compass_angle` (see *Renderer*).

### Types

Each platform gets these, in `types/` (decode leniently):

- `StreetImageryPreview`, mirroring `server/src/types/place-widget.types.ts`
- `StreetImage`: the Graph fields above
- `Pegman { position, bearing, fov }`, mirroring `types/map.types.ts`
- `ControlVisibility` with the web's raw values

`ConfiguredIntegration` gains `config: [String: JSONValue]?` (Swift) and `config: JsonObject?` (Kotlin).

### Caches and stored state

| What | Where | Lifetime |
|---|---|---|
| Street imagery previews | memory, LRU 50 | session; cleared on server change |
| Image metadata | memory, LRU 100 | session |
| Sequences | memory, LRU 20 | session |
| Decoded textures | GPU | the current and previous image, plus the next and previous in the sequence prefetched at 1024 px |
| `controlSettings.streetView` | device, with the map settings | stored |
| Whether street view turned the layer on | memory | street view's lifetime (see *Open questions*) |

The CDN URLs expire, so image bytes are never persisted. The system URL cache may hold them for the session.

## Renderer

**Recommendation:** each app gets its own small renderer:

- **iOS:** Metal, in an `MTKView`
- **Android:** OpenGL ES 3.0, in a `TextureView`

Both draw the same thing: one full-screen triangle with a fragment shader that turns each pixel's view ray into the image's texture coordinate. The camera models are ported from mapillary-js's shaders (MIT), so both apps and the web project images the same way.

### Why

- **Every image type.** Mapillary serves panoramas, perspective photos (with `k1`/`k2` radial distortion) and fisheye photos. A textured sphere handles only the first, and the other two need per-pixel unprojection anyway. One shader with three branches handles all of them.
- **No new dependency and no new licence.** Each renderer is a few hundred lines. The maths is ported from MIT code, and the token comes from the server.
- **Same maths on both platforms.** Yaw, pitch and FOV conventions, the first facing and the cone are ported once into two languages from the same formulas, and tested with the same cases.
- **It composes.** The view is a normal view: it can be clipped to the inset's rounded rectangle and animated during the swap, and it runs alongside the map's own Metal or GL surface without a second engine.

### Rejected

| Option | Why not |
|---|---|
| RealityKit (`RealityView` with a virtual camera and an inward sphere) | Perspective and fisheye need custom unprojection, which `UnlitMaterial` can't do. A ShaderGraph material could, but brings a whole scene graph and loading pipeline for one quad, with no shared code with Android. |
| SceneKit | Deprecated as of iOS 26 |
| Filament / SceneView (Android) | Megabytes per ABI for a single textured quad, and still needs a custom material for the camera models |
| Mapillary JS in a `WKWebView` / `WebView` | Exact parity for free, but web gestures and accessibility, a second WebGL context next to the map's GPU memory, a cold-start bundle load, and Mapillary's own web UI and English strings. It breaks parity step 4. |
| Apple Look Around (`MKLookAroundViewController`) / Google Street View (`StreetViewPanoramaView`) | Different imagery from the coverage layer, the peek and the server preview, which are all Mapillary. iOS-only or Android-only. Google's terms forbid showing its content with a non-Google map, and its SDK needs a client key in the app. |

### Shader contract (both platforms)

**Inputs:**

- the image texture (mipmapped, linear filtering, clamped)
- the camera type, `camera_parameters` (`focal`, `k1`, `k2`) and the image aspect
- the image's world-to-camera rotation
- the view's yaw, pitch and vertical FOV, and the viewport aspect
- an opacity, for the crossfade, which draws two passes

**Frames:**

- The world is local east-north-up.
- The camera follows the OpenSfM convention used by mapillary-js: x right, y down, z forward.
- **Rotation:**
  - `computed_rotation` is an angle-axis vector, world to camera (`Transform.ts`).
  - Without it, build the rotation from the compass angle alone, with the horizon level: yaw = compass angle, clockwise from north.

**Projection, per camera type:**

- **Spherical** (`spherical.fragment.glsl`): longitude = `atan2(x, z)`, latitude = `asin(−y)`, mapped to `[0, 1]²` with `u = 0.5 + lon / 2π` and `v = 0.5 − lat / π`.
- **Perspective** (`perspective_distorted.fragment.glsl`): project with `focal`, then apply radial distortion `d = 1 + k1·r² + k2·r⁴`. Pixels behind the camera, or outside `[0, 1]²`, are black.
- **Fisheye** (`fisheye.fragment.glsl`): `θ = atan(r)`, `θd = θ·(1 + k1·θ² + k2·θ⁴)`. Black outside the frame.

**Resolution tiers:**

1. Show the 1024 px texture first, or the peek's thumbnail, which the image loader already has.
2. Then the 2048 px texture.
3. The original only while the zoom is above level 1. Downsample it at decode to at most `min(maxTextureSize, 8192)` px wide (`CGImageSourceCreateThumbnailAtIndex` / `BitmapFactory.Options.inSampleSize`). Free it on the next move.

**Frame pacing:** draw only on change (gesture, animation or texture arrival): `isPaused` + `setNeedsDisplay` on iOS, `RENDERMODE_WHEN_DIRTY` on Android.

### iOS

- **Rendering:** an `MTKView` with `framebufferOnly`, wrapped in a `UIViewRepresentable`.
- **Textures:** loaded with `MTKTextureLoader` from data decoded off the main thread, with mipmaps generated by a blit encoder.
- **Gestures:** `UIPanGestureRecognizer` for look, with momentum from its velocity under `UIScrollView.DecelerationRate.normal`. `UIPinchGestureRecognizer` for zoom. A double tap, and a single tap that `require(toFail:)` the double tap.

### Android

- **Rendering:** a `TextureView` with its own EGL context on a render thread. A `TextureView`, not a `GLSurfaceView`, so Compose can clip it to the inset shape and animate it.
- **Textures:** uploaded with `GLUtils.texImage2D` and `glGenerateMipmap`.
- **Gestures:** `pointerInput` with `detectTransformGestures` for look and zoom, a `SplineBasedFloatDecayAnimationSpec` fling for momentum, and `detectTapGestures(onDoubleTap, onTap)`.

## Native design

Clone the web's content and behaviour, presented the way each platform's maps app does it: **Look Around** in Apple Maps, **Street View** in Google Maps. The map inset, swap, close, sequence stepping, attribution and the peek stay as specified above.

### iOS (Look Around)

- **Peek** (Maps' Look Around thumbnail over the map):
  - A 128 × 80 pt image with 12 pt continuous corners, a hairline `separator` stroke and a soft shadow.
  - The badge is `binoculars.fill` in white on a 55 % black circle.
  - No Liquid Glass on the photo: glass is for controls, not content ([Materials](https://developer.apple.com/design/human-interface-guidelines/materials)).
- **Entering:**
  - From the peek, the thumbnail grows into the large view (`matchedGeometryEffect` between the peek and the screen), as Look Around expands from its preview.
  - From a photo dot or the Route preview, the large view scales up from 92 % while fading in.
  - Closing reverses whichever ran. If the peek is no longer on screen, it's the scale-and-fade.
  - Reduce Motion: fades only.
- **Screen:**
  - The panorama runs edge to edge.
  - The status bar stays, with light content.
  - The inset is a 16 pt continuous-corner card.
- **Inset controls:**
  - **Close** is the system close button (`Button(role: .close)`), glass, at the inset's top trailing corner.
  - **Swap** is a glass circular button with `arrow.up.left.and.arrow.down.right` at its top leading corner.
  - The swap animates both frames with `.smooth`.
- **Bottom toolbar:** a glass capsule (`GlassEffectContainer`) centred above the home indicator, holding:
  - Step back (`chevron.backward`, label `streetView.stepBack`)
  - a compass dial showing the world heading, rotating as you look (not a button)
  - Step forward (`chevron.forward`, label `streetView.stepForward`)

  Disabled ends use the system disabled style.
- **Attribution:** `.caption2` in white with a light shadow, bottom leading, above the toolbar. Tapping it opens a `Menu` with Open in Mapillary (`arrow.up.right.square`), which opens in `SFSafariViewController`.
- **Loading:** `ProgressView()` in white. **Unavailable:** `ContentUnavailableView`.
- **Map control:** a `MapControlButton` with `binoculars`, switching to `binoculars.fill` and the tint while on, with `.symbolEffect(.bounce)` on change. Look Around's own map button is binoculars.
- **Haptics:** none, as Look Around.
- **VoiceOver:**
  - The panorama is one adjustable element, labelled `streetView.facing` with `{heading}` = the eight-point heading word (`guidance.voice.headings.*`).
  - Swiping up or down turns it 45°.
  - Custom actions: one per tap-to-move candidate sector, labelled `streetView.move` with the heading.
- **HIG:** [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials), [Toolbars](https://developer.apple.com/design/human-interface-guidelines/toolbars), [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons), [Gestures](https://developer.apple.com/design/human-interface-guidelines/gestures), [Motion](https://developer.apple.com/design/human-interface-guidelines/motion), [Accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility).

### Android (Google Street View, Material 3 Expressive)

- **Peek** (Google Maps' Street View thumbnail over the map):
  - An `ElevatedCard` with the medium shape (12 dp), 128 × 80 dp, holding the image.
  - The badge is the Material Symbol `streetview` in white on a 55 % black circle (a documented photo scrim; see *Platform differences*).
- **Entering:**
  - From the peek: a **container transform** (`SharedTransitionLayout` + `sharedBounds`) from the card to the full screen.
  - From a dot or the Route preview: M3 **fade through**, scaling from 92 %.
  - Closing reverses it. Predictive back scales the screen down with the gesture, then runs the reverse (00c).
  - Reduce Motion: fades only.
- **Screen:**
  - Edge to edge, with light system bar icons.
  - The inset has the large shape (16 dp) and `shadowElevation` 3 dp.
- **Inset controls:** `FilledTonalIconButton`s in the inset's corners, `close` (trailing) and `open_in_full` / `close_fullscreen` (leading, by state), in `surfaceContainer` colours. The swap animates with `animateBounds` under `MotionScheme.expressive()`.
- **Bottom toolbar:** a `HorizontalFloatingToolbar` (M3 Expressive) centred above the navigation bar, holding:
  - Step back (`chevron_left`)
  - the compass dial
  - Step forward (`chevron_right`)
- **Attribution:** `labelSmall` in white with a shadow, bottom start. Tapping it opens a `DropdownMenu` with Open in Mapillary (`open_in_new`), which opens in a Custom Tab.
- **Loading:** `LoadingIndicator` (M3 Expressive). **Unavailable:** icon, title, description and `OutlinedButton`, as the place view.
- **Map control:** the map control style (`surfaceContainer`, `onSurface`) with `streetview`. While on, it uses `secondaryContainer` / `onSecondaryContainer`.
- **TalkBack:**
  - The panorama has `contentDescription` = `streetView.facing`.
  - Custom actions turn it left and right 45°, plus one per candidate sector (`streetView.move`).
  - The heading is its `stateDescription`.
- **M3:** [Toolbars](https://m3.material.io/components/toolbars/overview), [Icon buttons](https://m3.material.io/components/icon-buttons/overview), [Cards](https://m3.material.io/components/cards/overview), [Loading indicator](https://m3.material.io/components/loading-indicator/overview), [Motion: transitions](https://m3.material.io/styles/motion/transitions/transition-patterns), [Menus](https://m3.material.io/components/menus/overview).

### Route preview image

- **iOS:** a 16:9 image with 16 pt continuous corners, with the press scale.
- **Android:** a clickable `Card` with the large shape.
- **Both:** a tap opens street view with the same entry transition as from a dot.

## Copy

Both apps reuse the web's keys ([00b](00b-i18n.md): iOS verbatim, Android `.` → `__`). English and Spanish come from `web/src/lib/i18n/en-US.json` and `es-ES.json`.

| Key | English | Spanish |
|---|---|---|
| `settings.mapSettings.controls.streetView` | Street view | Vista de calle |
| `map.controls.swapViews` | Swap views | Intercambiar vistas |
| `general.close` | Close | |
| `guidance.preview.streetView` | Street-level view at this step | Vista a pie de calle en este paso |
| `guidance.voice.headings.north` … `.northwest` | north … northwest | norte … noroeste |
| `offline.emptyState.title` / `.description`, `offline.retry` | You're offline / Go back online to view this / Try again | |
| `streetView.previewLabel` | Street-level view near this place: **new** | Vista a pie de calle cerca de este lugar |
| `streetView.stepBack` / `.stepForward` | Step back / Step forward: **new** | Retroceder / Avanzar |
| `streetView.facing` | Facing {heading}: **new** | Mirando al {heading} |
| `streetView.move` | Move {heading}: **new** | Avanzar hacia el {heading} |
| `streetView.capturedBy` | {creator} · {date}: **new** | {creator} · {date} |
| `streetView.openInMapillary` | Open in Mapillary: **new** | Abrir en Mapillary |
| `streetView.unavailable.title` / `.description` | Street view unavailable / This image couldn't be loaded: **new** | Vista de calle no disponible / No se pudo cargar esta imagen |

## Components

Files mirror the web's: `components/map/street-view/` (screen, inset, control, peek), `services/street-view/` (Graph client, preview service), `stores/street-view/` (current image, sequence, heading), `lib/street-view/` (pegman geometry, camera maths, neighbour choice), and on each platform a `components/map/street-view/panorama/` folder for the renderer.

- **iOS:** the screen is an overlay in the root `ZStack` above the map, not a modal, because the map itself moves into the inset. The route's `RouteMeta` already hides the chrome.
- **Android:** the screen is a layer in `MapScreen` above `MapCanvas`, driven by `Route.Street`. The map's container animates its bounds into the inset.

## Dependencies (outside the apps)

1. **Web i18n:** add the nine new `streetView.*` keys above to `en-US.json` and `es-ES.json`. Use `streetView.previewLabel` for the `alt` in `StreetImageryPeek.vue`, which hard-codes English today. Re-run `bun scripts/export-native-strings.ts`.
2. **No server change.** The preview endpoint, the tile proxy and the public token all exist. Optionally, add an `x-ratelimit-remaining` header to `/places/street-imagery` so clients can back off before a 429.
3. **parchment-docs:** a short "Street view" page covering the three ways in and the Mapillary requirement, linked from the Mapillary integration page.

## Acceptance checks

1. **Not configured.** On a server without the Mapillary integration: no Street view control, no Street imagery row, no peek on any place, and `--url /street/123` shows *Street view unavailable*.
2. **Control.**
   - On a phone, with defaults, the control is hidden until Street imagery is turned on in the layers sheet, then shown on.
   - Toggling it off hides the coverage and the control. The layers sheet row stays in step both ways.
3. **Photo dot.**
   - With coverage on at uptown Charlotte z17, tapping a dot flies the map to it and opens street view on that image, imagery large.
   - Tapping a POI icon still opens the place.
4. **Peek.**
   - Opening the `cafe` place (10) shows the thumbnail above the sheet at the leading edge. It follows the sheet while dragging and fades once the sheet passes half.
   - Tapping it opens street view facing the café, if the image is a panorama.
   - A place with no imagery within 50 m shows no peek.
5. **Route preview.** Stepping through a walking route's steps shows each step's photo where one exists. Tapping one opens street view, and Close returns to the preview on the same step.
6. **Look and zoom.**
   - Dragging turns the view with momentum. Pinching zooms between 60° and about 8° of vertical FOV. Double tap steps the zoom.
   - On a perspective image, the view can't leave the frame by more than the black margin.
7. **Moving.**
   - Step forward moves along the sequence, keeping the heading. It's disabled on the last image.
   - Tapping the road ahead moves to the next image ahead. Tapping the sky does nothing.
   - Each move replaces the route: after five moves, one Close leaves street view.
8. **Inset.**
   - The map in the inset centres on each new image and shows the blue dot with the cone pointing where the imagery looks. Turning the view turns the cone.
   - Swap exchanges the views in both directions. Tapping a dot on the inset moves there.
9. **Layer restore.**
   - Opening street view with coverage off turns it on for the duration and off again on Close.
   - With coverage already on, Close leaves it on.
10. **Close and back.**
    - Close returns to the place, the Route preview or the map, whichever opened it.
    - After a deep link, Close goes to the map root.
    - Android predictive back previews the exit.
11. **Failure.** With the network off after opening, a move keeps the current image. Opening a new id offline shows *You're offline* with Try again, which loads it once the network is back.
12. **Attribution.** Every image shows "Mapillary · <user> · <date>". Open in Mapillary opens that image's Mapillary page.
13. **Memory.** Fifty moves along a sequence keep the app's memory flat: textures beyond the current, previous and prefetched ones are freed. Checked with Instruments Allocations and the Android Studio memory profiler.
14. **Accessibility.**
    - VoiceOver and TalkBack read "Facing northeast". Adjusting turns 45°. The Move actions move.
    - The step buttons and Close are reachable and labelled.
15. **Unit tests** cover:
    - `updatePegmanData`: 19 cone coordinates, closing on the centre, the empty collection when not visible
    - `getDestinationPoint`
    - `bearingDeg` and the first-facing heading, including wrap-around
    - the zoom ↔ FOV formula
    - the three camera projections: centre ray, frame corners and a distorted point, against values computed from mapillary-js's `Transform`
    - `computed_rotation` → rotation matrix
    - tap-to-move candidate choice: sector, minimum distance, nearest wins, sky taps ignored
    - the open request's push versus replace
    - the auto-enable and restore rule
    - the preview cache key and LRU
    - the control visibility rule for each `ControlVisibility` value

## Screenshots

Phone portrait. Web references at 390 × 844, same account.

**Fixtures:** record them at the first build so all three platforms use the same images.

| Fixture | Needs | Id |
|---|---|---|
| `pano` | a 360° Mapillary image in uptown Charlotte, near the `cafe` place | *record* |
| `photo` | a perspective image nearby | *record* |

**Determinism:** `--street-heading <deg>` and `--street-zoom <level>` fix the view in both apps. On the web, drag to the same heading as shown by the cone.

| Name | State | Web reference |
|---|---|---|
| `light-street-peek` | `cafe` place at half, peek visible | `/place/node/12277427942` |
| `dark-street-peek` | as above, dark | same |
| `light-street-view` | `pano`, imagery large, inset map with cone, heading 90 | `/street/<pano>` |
| `dark-street-view` | as above, dark (the inset map is dark; the imagery is unchanged) | same |
| `light-street-view-swapped` | map large, imagery in the inset | `/street/<pano>`, then Swap |
| `light-street-view-photo` | `photo`, perspective frame with black margins at zoom 0 | `/street/<photo>` |
| `light-street-view-zoomed` | `pano` at zoom 2 | `/street/<pano>` |
| `light-street-view-attribution` | attribution menu open | (no web equivalent: the web's link opens directly) |
| `light-street-view-loading` | first image loading (stall the Graph request) | `/street/<pano>` |
| `light-street-view-unavailable` | bad id | `/street/1` |
| `light-street-layer` | coverage on at uptown z17, Street view control shown on | `/` with Street imagery on |
| `light-route-preview-street` | Route preview on a step with a photo | `/navigate/preview` |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Toolbar and stepping (both).** Mapillary JS's sequence stepper (top-centre, with a play button) and its ground arrows become a native floating toolbar with Step back and Step forward, plus tap-to-move on the ground. This is the touch idiom of Look Around and Street View. Playback is a known gap.
- **Inset taps (both).** In street view, the inset map responds only to photo dots. The web lets a POI tap in the inset open a place and silently leave street view; the apps don't, so the inset can't navigate away by accident.
- **Attribution menu (both).** The web's Mapillary attribution is a direct link. The apps put Open in Mapillary in a menu, so a stray tap on the credit doesn't leave the app.
- **Close (iOS)** is the system close button. **Android** also closes with Back, with predictive back.
- **Badge scrim (Android).** The peek's badge uses a literal 55 % black circle with a white glyph, because it sits on a photo whatever the theme. This is an addition to 00c's documented literals, next to the photo viewer's counter.
- **Pegman colour (both).** `#4285F4` is map content, kept from the web (see *Open questions*).
- **Inset corners (Android).** If the map's `SurfaceView` can't be clipped to the inset's shape on a given device, the inset uses square corners. Record which devices do this during the build.
- **Transitions (both).** The web fades the imagery in. The apps use the entry transitions in *Native design* (00c: navigation is never a crossfade).

- **Android (16): built.** Fixtures: `pano` = `203898731975116` (spherical, 8000 × 4000, near I-277 north of uptown; no panorama exists within uptown itself), `photo` = `1157462398216913` (perspective, Tryon St). The panorama is a `TextureView` with its own EGL 3.0 context on a `HandlerThread`, drawing one full-screen triangle per layer only when the layers change; the three camera models are ported from mapillary-js into both Kotlin (`lib/streetview/StreetCamera.kt`, unit-tested) and the fragment shader. A panorama samples with `textureLod` at a level computed from the view, since the seam's jump in `u` would otherwise pick the coarsest mip. The rotation is `computed_rotation` by Rodrigues, else a level camera at the compass heading. Textures: 1024 px first, 2048 px next, the original above zoom 1 (downsampled at decode to `min(GL_MAX_TEXTURE_SIZE, 8192)`); the sequence neighbours are prefetched at 1024 px and everything else is freed. The imagery sits beside `MapCanvas` in the shell's `Box` (below it while large, above it in the inset), and the map is resized into the inset by a layout modifier; both animate with the swap on the expressive spatial spring. The token is read from `/integrations/configured`, which now decodes `config`, and a deep link waits up to 8 s for it. Moves crossfade over 350 ms while the old image narrows 15 % (200 ms crossfade with animations off).
- **Android (16): differences.** The map inset keeps square corners: the map is a `SurfaceView`, which Compose can't clip (checked on the Medium Phone API 35 emulator); the imagery inset is clipped to 16 dp. Entry from a photo dot or the Route preview is fade-through from 92 %. From the peek it's a container transform done by hand rather than `sharedBounds`, because the peek and the screen live in different routes: the peek records its frame and thumbnail, the imagery grows from that frame over everything (450 ms, fast-out-slow-in, corners 12 dp to 0) with the thumbnail on top until the first texture arrives (250 ms fade), and only then does the map move into the inset and the chrome fade in (250 ms). Closing runs it backwards: the map fills the screen, then the imagery shrinks into the peek's frame (300 ms, emphasized accelerate). Reduce Motion keeps the fades. On the Medium Phone API 35 emulator, the map's move into the inset is slow, since each frame resizes MapLibre's `SurfaceView`. The grow itself waits 3 frames so the street route's first, heaviest compositions don't make it skip. While the map is large (swapped), the step toolbar and the credit hide with the imagery's inset. A deep link waits for the integrations before deciding whether street view turned the coverage on. The compass dial is the `navigation` symbol in `primary`, turned to the heading.
- **Android (16): checked** through the throwaway proxy (Mapillary tiles forwarded, the Graph API called directly): the panorama (`light-`/`dark-street-view`), drag with momentum, swap both ways (`light-street-view-swapped`), Step back, tap to move, Close to the map with the coverage it turned on turned off again, a photo dot at uptown z17.5 opening the Tryon St photo with its black frame margins (`light-street-view-photo`, `light-street-layer` with the control on), the café peek above the sheet and opening from it facing the café, Back to the place (`light-street-peek`, `light-street-view-from-peek`), `/street/1` (`light-street-view-unavailable`), and TalkBack reading "Facing east". Not run: the Route preview step photo (built, not opened on the device), check 11 offline, check 13's memory profile, pinch and double tap (`adb input` can't pinch), predictive back's preview, and web reference shots.

- **iOS (16): built.** Same fixtures as Android (`pano` `203898731975116`, `photo` `1157462398216913`). The panorama is an `MTKView` drawn only on change (`isPaused` + `setNeedsDisplay`), with momentum, double-tap zoom and the crossfade on a display link that stops when nothing moves; the three camera models are in `lib/street-view/PanoramaCamera.swift` (unit-tested) and `PanoramaShaders.metal`. Street view is a route of its own over everything (`Router.street`), so moves replace it and Close returns to the place, the Route preview or guidance as they were; guidance and the preview stay mounted, hidden, underneath. The map moves into the inset with 16 pt continuous corners and a shadow; Close and Swap are glass circles on the inset, following the map's colour scheme over the map and dark over imagery. The toolbar is a glass capsule with Step back, a compass needle and Step forward; the credit opens a `Menu` with Open in Mapillary in `SFSafariViewController`. VoiceOver reads the panorama as one adjustable element ("Facing east", 45° per swipe) with a Move action per sector that has an image.
- **iOS (16): nothing in the style moves per frame.** The pegman is an annotation view (`PegmanView`), not a GeoJSON source: a drag turns one layer, and map moves rescale it from `metersPerPoint`, so it sits above every map layer. While it shows, the selected pin moves into an annotation view of the same `selected-poi` image above it and its style layer hides, so the pin stays on top. The view's angles aren't observed; only the compass needle and, at sector changes, the VoiceOver label redraw while you look around.
- **iOS (16): differences.** From the peek, the imagery grows out of the peek's recorded frame (0.45 s `.smooth`, corners 12 pt to 0) with the thumbnail over it until the first texture, and only then does the map fade into the inset (0.25 s); a moved MLNMapView resize would hitch mid-grow. Close reverses it: the map fades out of the inset, the imagery shrinks into the peek (0.35 s `.snappy`), and only then does the route go back, so the place's return doesn't hitch the shrink; the peek replaces it without a transition. With the map large, or the peek gone, Close is the scale-and-fade. A matched geometry isn't used because the peek and the screen are in different view trees. The status bar has light content while the imagery is large, set by the banner window's root controller, which is the topmost full-screen window. Hiding the sheets for guidance, the Route preview or street view no longer sends the app home, which also kept a Route preview opened from a trip from closing itself.
- **iOS (16): checked** through the throwaway proxy (Mapillary tiles forwarded, the Graph API called directly): the café peek above the sheet and opening from it facing the café (`light-street-peek`, `light-street-view-from-peek`), Swap (`light-street-view-swapped`), the credit menu (`light-street-view-attribution`), Step forward twice with the cone following, Close back to the place with the coverage it turned on turned off again, a photo dot at uptown z17.5 opening a Tryon St photo with its frame margins (`light-street-layer`, `light-street-view-photo`; a POI under the finger still opens the place), `/street/1` (`light-street-view-unavailable`), `dark-street-view`, and the Route preview step photo opening street view and Close returning to the same step (`light-route-preview-street`, `light-street-view-from-preview`). With building shadows on, that last check sometimes crashed in the engine's shadow pass, the same `RenderShading` crash guidance hits in the simulator (reported to the engine track). Shots in `/tmp/ios-16/shots/`.

## Known gaps

- **Motion between images.** Mapillary JS moves through 3D using each image's SfM mesh. The apps use a narrowing FOV with a crossfade. Porting the mesh transition needs the `mesh` field and a mesh renderer.
- **Sequence playback.** The web's Mapillary stepper can play a sequence. The apps leave it out of this phase.
- **High-resolution tiles.** Zoomed in, Mapillary JS loads image tiles (`/<id>/tiles?z=`). The apps use the downsampled original, which goes soft at zoom 3 on large panoramas.
- **Spatial neighbours without SfM clusters.** Mapillary JS restricts spatial arrows to the same reconstruction (`merge_cc`). The apps' tap-to-move uses distance and bearing only, so it can jump to an image from another capture.

## Open questions

These are mostly web bugs.

1. **Stale facing target.** `faceTarget` faces `currentPlace` whatever opened street view. Opening from a photo dot or the Route preview after visiting any place faces that old place. The apps pass the target with the request: the place for the peek, none otherwise. Should the web do the same, and should the Route preview face the step's direction of travel?
2. **Cone width.** The pegman uses `viewer.getFieldOfView()`, which is Mapillary's *vertical* FOV, as the cone's horizontal span. On a portrait phone the cone is too wide. The apps use the horizontal FOV.
3. **Hard-coded alt text.** `StreetImageryPeek.vue` has `alt="Street-level view near this place"` in English. Dependency 1 adds a key.
4. **Layer left on after a crash.** Turning the layer on when street view opens writes the persistent visibility override. If the app or tab closes while street view is open, coverage is on at the next launch. Should that switch be session-only?
5. **POI or photo dot first?** On the web, which handler wins when a POI and a photo dot are both under the pointer depends on registration order (`PoiTapController` takes the first handler for an event). The apps always let POIs win. Is that the intent?
6. **The control can't turn coverage on, on phones.** With the mobile default `while-active`, the Street view control appears only after the layer is already on, so it can only ever turn coverage off. Should the mobile default be `always`?
7. **Untranslated viewer chrome.** Mapillary JS's own controls and attribution text are English-only on the web.
8. **Bundled token fallback.** `StreetView.vue` falls back to `VITE_MAPILLARY_ACCESS_TOKEN`, which bakes a token into the web bundle and hides a missing server integration.
9. **Pegman ignores the accent.** The dot and cone are always Google blue (`#4285F4`), while the coverage dots follow the theme's primary. Should both follow the accent (09b)?
10. **Fragile desktop peek position.** On desktop the peek finds the side panel with `document.querySelector('.bg-muted-light')`, a styling class. It should read the panel's measured dimensions as the mobile branch does.
11. **Privacy.** The web, and now the apps, send each viewer's IP to Mapillary (Meta) on every Graph and CDN request. Should Graph metadata go through a server proxy, as the coverage tiles already do?
12. **Route preview bursts.** Stepping quickly through a long route fires a preview request per step. With 20 a minute signed out, it hits 429 quickly. The apps cache answers. Should the web debounce or cache too?
