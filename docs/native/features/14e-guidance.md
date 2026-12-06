# 14e · Route preview and turn-by-turn guidance

Start a walking, cycling or driving trip and the app takes over the screen: the next turn and how far away it is at the top, your arrival time at the bottom, a camera that follows you, spoken directions, and a new route when you go off it. Away from the route, Preview steps through the turns instead. Fifth of seven Directions phases ([14](14-directions.md)); needs [14b](14b-trip-detail.md).

The web's guidance engine is framework-free TypeScript (`lib/guidance/`, about 120 files with tests) written to be portable. The apps port it, not re-derive it: the same matcher, the same thresholds, the same announcement distances, tested against the web's fixtures.

It clones:

- `views/guidance/Guidance.vue`, `RoutePreview.vue`
- `stores/guidance/guidance.store.ts` (route trips; free roam is 14f, transit stages 14g), `route-preview.store.ts`
- `components/guidance/`: `layouts/GuidancePhoneLayout.vue`, `InstructionCard.vue` (maneuver path), `ManeuverBanner.vue`, `GuidanceSheet.vue`, `GuidanceSummary.vue`, `GuidanceEta.vue`, `ArrivalPanel.vue`, `GuidanceMapButtons.vue`, `CameraModeButton.vue`, `RoadNameLabel.vue`, `SignalLostChip.vue`, `StepRow.vue`, `GuidanceReturnBar.vue`, `BackgroundGuidance.vue`, `guidance-context.ts`, `panels/GuidancePanel.vue`, `GuidanceMenu.vue` (route items, camera, bearing, sound), `GuidanceSteps.vue`, `preview/PreviewStepCard.vue`, `PreviewStepList.vue`, `GuidanceSettingsSection.vue` (camera and bearing), `components/speech/SpeechSettings.vue`
- `composables/guidance/`: `useStartEligibility.ts`, `useGuidanceCamera.ts`, `useRoutePreviewCamera.ts`, `useGuidanceRouteLine.ts`, `useBackgroundGuidance.ts`, `useDistanceLabel.ts`, `useRoutePrefetch.ts`, `usePremiumNavigation.ts`
- `services/guidance/`: `guidance-engine.service.ts`, `position-source.ts`, `reroute.service.ts` (`reroute` only), `guidance-route-layer.ts`, `facing.service.ts`, `guidance-clock.ts`, `wake-lock.ts`, `route-prefetch.service.ts`; `services/speech/speech.service.ts`, `speech-player.service.ts`
- `lib/guidance/` for walking, cycling and driving: `guidance-engine`, `nav-route`, `route-matcher`, `off-route`, `reroute`, `relocation`, `dead-reckoning`, `heading-filter`, `facing`, `gps-cadence`, `motion`, `pedometer`, `announcements`, `phrases`, `instructions/`, `speech-delivery`, `speech-rate`, `turn-callout`, `turn-around`, `guidance-display`, `guidance-layout`, `camera-framing`, `camera-gesture`, `framing-speed`, `spring`, `frame-pacing`, `power-budget`, `mode-profiles`, `start-eligibility`, `leg-navigation`, `route-line`, `route-tiles`, `deck-lift`, `declutter`, `timeline-position`, `guidance-preferences`, `walk-steps`, `ramp-steps`, `handoff`
- `lib/directions/maneuver.ts`, `maneuver-icon.ts` (from 14b)

## Scope

**In this phase:**

1. Start / Go to / Preview on the trip page, chosen by where you are.
2. `/navigate/preview`: stepping through the turns with the camera.
3. `/navigate`: guidance for walking, cycling and driving legs, including multi-segment trips (walk → drive → walk) with the handoff between them.
4. The engine: location, matching, off-route, rerouting, dead reckoning, arrival.
5. The banner, the ETA sheet, the steps list, the menu (route items), the map buttons, the road-name pill, signal-lost chip.
6. Voice: announcements, sound modes, server speech with a device fallback, adaptive rate.
7. The camera: 3D follow, heading up, north up, overview, free with auto-resume.
8. The guidance route line, with the travelled part greyed and the 3D deck overlay (04b P7).
9. Leaving guidance running while you look at other screens (the return bar).
10. Settings → Navigation's Turn-by-turn and Voice sections.

**Deferred:**

| What | Waits for |
|---|---|
| Lanes, speed limit and speedometer, hazard chips and callouts, faster-route offers, Routes panel, search along the route, parking, dock watch, free roam, the 3D vehicle marker and picker | 14f |
| Transit legs, station steps, missed vehicle | 14g |
| Rich (premium) banner, cue, steps and voice text, and border announcements | 14f |
| Tile prefetch along the route | Offline maps (the apps' tile cache is the engine's) |

## Not in scope: platform capabilities the web lacks

The web runs guidance in a browser tab (and its Tauri shell). It has **none** of these; each is a separate decision, listed under *Open questions*:

| Capability | What the web does instead |
|---|---|
| Guidance with the screen off or the app in the background | A screen wake lock (`navigator.wakeLock`, re-acquired on visibility change). In a hidden tab, rendering stops, the 250 ms progress timer and the location watch are throttled by the browser, and nothing is spoken reliably. |
| Background location permission ("Always" / `ACCESS_BACKGROUND_LOCATION`), a foreground service, Live Activities / ongoing notification | None |
| CarPlay / Android Auto | None |
| Lock-screen or Dynamic Island turn card | None |
| Audio focus and ducking other audio | Plays through Web Audio, doesn't duck |

**In this phase** the apps match the web: guidance runs while the app is in the foreground, the screen is kept on (`isIdleTimerDisabled` / `FLAG_KEEP_SCREEN_ON`), and location uses when-in-use permission. Speech uses the platform's voice-prompt audio session so it ducks music (that's how the platform plays speech at all, not a new feature).

## Starting

### Buttons on the trip page (14b's hero)

- **Which leg:** `nextNavigableLeg(trip, completedLegs)` (`lib/guidance/leg-navigation.ts`): the first leg with more than one geometry point, or a zero-distance walk between two transit legs, not yet completed. No navigable leg → no button.
- **Eligibility** (`lib/guidance/start-eligibility.ts`, `useStartEligibility`, re-checked every 15 s): `unknown` with no fix, a fix older than 2 min, or no geometry; `navigate` when the fix is within any segment's corridor (walking 75 m, cycling 100 m, driving 150 m, transit 150 m, plus the accuracy capped at 100 m); else `preview`.
- **Button:** `preview` → **Preview** (map icon, `guidance.preview.action`). Otherwise **Start** (navigation icon): `directions.goTo` ("Go to {place}") when the leg's end stop has a name, else `guidance.start`.
- **Start:** request motion and compass access where the platform asks, prime speech, then `guidance.start(trip, leg)` and push `/navigate`.

Basic guidance and voice are **not** premium. `premium:navigation` gates only the rich text and border announcements (14f), dock watch (14f) and hazard counts (14b).

### Routes

| Path | View | Notes |
|---|---|---|
| `/navigate` | Guidance | Immersive: no rail, sheet or map chrome (`meta.immersive`). Opening it with no active guidance goes to `/directions`. |
| `/navigate/preview` | Route preview | Immersive. With nothing to preview goes to `/directions`. |

Both apps already parse both and mark them immersive.

## Route preview (`RoutePreview.vue`, `route-preview.store.ts`)

- **Built from** the leg's segments as a `NavRoute` (`legSegments(option, leg).map(withBoardingStep)`). `stepIndex` null = overview.
- **Card** at the bottom (`PreviewStepCard`):
  - **Overview:** the destination's name, total duration and distance.
  - **A step:** its `ManeuverIcon`, its text, and `guidance.preview.for` ("for {distance}").
  - **Street image** for the step's point (`useStreetImagery`), tapping opens street view: waits for Street view; hide until then.
  - **Controls:** Overview (`guidance.preview.overview`), Previous / Next (`.previous` / `.next`), "{n} of {total}" (`.stepOf`), and Close (`.close`).
- **Camera** (`useRoutePreviewCamera`): overview fits the route at bearing 0, pitch 0 over 900 ms; a step flies to it at the mode's max zoom − 0.5, pitch 50 × the mode's pitch scale, facing the bearing averaged over the 25 m before the turn.
- **Route line:** the guidance line (below), focused on the step.
- **Close** goes back. There's no Start in preview (see *Open questions*).

## Guidance view

### Layout (`GuidancePhoneLayout.vue`)

Top to bottom over a full-screen map:

1. **Banner** (`InstructionCard` → `ManeuverBanner`), a floating card at the top.
2. Map, with the **road-name pill** under the puck (`RoadNameLabel`), the **signal-lost chip** when estimating (`guidance.signalLost`), and the **map buttons** bottom-right.
3. **Sheet** (`GuidanceSheet`): a non-dismissable bottom sheet, peek 120 pt, otherwise fitted to its content. Its peek is the summary; expanding it opens the menu panel.

The web's wide "dash" layout (`GuidanceDashLayout.vue`, a left column) is for desktops and tablets; the apps use the phone layout on phones and the dash layout on iPad and Android tablets in landscape.

### Banner (`ManeuverBanner.vue`, `lib/guidance/guidance-display.ts`)

In order of precedence:

1. **No progress yet:** `guidance.waitingForLocation`.
2. **Status headline** (`bannerHeadline`): Arrived (`guidance.banner.arrived`), Away (`.away` + `.awayHint`), Rerouting (`.rerouting`), Off route (`.offRoute` + `.offRouteHint`). 28 pt display face, with the subline under it.
3. **Turn around** (`TurnAroundWatch`, `lib/guidance/turn-around.ts`): the U-turn icon, `guidance.banner.turnAround`, and `.head` / `.headOn` with the cardinal heading and road.
4. **The next maneuver:** a 48 pt `ManeuverIcon` (roundabouts with the exit number), the distance in 42 pt with its unit (`guidance.units.*`), the road (22 pt semibold, two lines).
5. Under it, when the maneuver after next is within 150 m (`THEN_WITHIN_METERS`): a row `guidance.banner.then` + that maneuver's icon.

**Distance rounding** (`bannerDistance`, port with its test): metric km at ≥ 950 m (one decimal below 9.5 km), else metres rounded to 50 (≥ 200 m) or 10; imperial miles at ≥ 0.19 mi, else feet rounded to 50 (≥ 300 ft) or 10.

**Away:** under the Away headline, a secondary capsule **Preview route** (`guidance.preview.previewRoute`) opens the preview for this leg, stops guidance and replaces the route with `/navigate/preview`. (Find another way, which re-plans from your position, is a transit action: 14g.)

### Summary (`GuidanceSummary.vue`)

- **Driving to the end** (`GuidanceEta`): the remaining duration in a 34 pt display face in forest-600 (forest-400 dark), then "arrival clock · distance unit" in 15 pt secondary; an **End** button (`guidance.exitShort`, label `guidance.exit`), secondary, capsule.
- **Arrived** (`ArrivalPanel`): a forest flag tile, the destination name (`guidance.arrival.destination` fallback) and `guidance.arrival.at`; **Continue** (`guidance.arrival.continue`) when there's a next leg; **Done** (`guidance.arrival.done`).

### Menu (`GuidanceMenu.vue`, expanding the sheet)

- **Actions** (this phase): **Steps** (`guidance.menu.steps`). 14f adds Search along route, Find parking, Other stations and Routes.
- **Map view** (`guidance.settings.cameraMode`): `guidance.camera.modes.follow-3d` / `heading-up` / `north-up`.
- **Map faces** (`guidance.settings.bearingMode`): `guidance.camera.bearing.look-ahead` / `straight`.
- **Sound** (`guidance.sound.title`): All / Alerts only / Silent, stored per travel mode.
- Header `guidance.menu.title`, back `guidance.menu.back`, close `guidance.menu.close`.
- **Steps panel** (`GuidanceSteps.vue`): the upcoming steps only, each a `StepRow` (icon, text, distance).

### Map buttons (`GuidanceMapButtons.vue`)

Bottom-right, vertical:

- **Sound** cycles All → Alerts → Silent, its icon showing the current mode.
- **Overview** (`guidance.camera.overview`) toggles the whole-route view.
- **Camera** (`CameraModeButton`): while following, cycles 3D → Heading up → North up (skipping 3D when the power budget forbids it); while the camera is free or in overview, reads **Resume** (`guidance.camera.resume`).

### Ending

- **End** (`guidance.exitShort`) stops guidance. When the trip has arrived with no next leg, replace the route with the destination's place page; otherwise go back.
- **Done** on arrival ends it; it also ends by itself **8 s** after the final arrival.
- **Leaving the view doesn't stop guidance.** Back first closes an open panel. Anywhere else in the app, a **return bar** (`GuidanceReturnBar`) floats over the map: a 56 pt capsule with the next maneuver icon, distance and road (or the status headline), and a chevron; tapping returns to `/navigate` (`guidance.resume`). While it shows, the route line and position keep drawing on the normal map (`BackgroundGuidance`, overview focus), and it ends 8 s after arrival.

## Engine

Port `lib/guidance/guidance-engine.ts` and everything it uses as framework-free code in `lib/guidance/` on each platform, with every `*.test.ts` and the fixtures in `web/src/test/fixtures/guidance` (recorded GPX drives, walks and rides). The test suites are the spec for this section; below is what each piece does and the constants that matter.

### Location (`position-source.ts`)

- **Source:** the platform's best-accuracy updates (Core Location `kCLLocationAccuracyBestForNavigation` with `activityType` by mode; Fused Location `PRIORITY_HIGH_ACCURACY`), every fix delivered, no cached fixes. The web asks `watchPosition` for `{ enableHighAccuracy: true, maximumAge: 0, timeout: 20000 }`.
- **Cadence** (`gps-cadence.ts`): 1 s by default; 3 s when driving ≥ 18 m/s for 20 s with the next maneuver more than max(1,500 m, 45 s) away (500 m hysteresis). The web's browser path ignores this (it can't set an interval); its Tauri path and the apps apply it.
- **Motion:** accelerometer and gyro (for the heading filter and still detection), the pedometer when walking, and the compass. The barometer is read for station climbs (14g) where present.

### Progress

- The store asks the engine for progress every 250 ms; drawing samples once per frame.
- **Matching** (`route-matcher.ts`): a windowed search along route distance, cost `(offset/σ)² + (|course error| × 0.6/σ)²`, σ = max(3, accuracy); course counts only above 3 m/s. Window from the prediction − 50 m − 2 × accuracy to max(prediction, reach) + 2 × accuracy.
- **Fix gating:** fixes worse than 50 m only nudge; 25 m is trusted; a jump needs a plausible speed (the mode's max, or when driving 1.5 × the posted limit, at least 15 m/s); relocating needs 5 agreeing fixes within 4 s (`relocation.ts`).
- **Off route** (`off-route.ts`): radius = max(min radius, accuracy + margin), halved in the maneuver zone; a fix outside adds 2 strikes, a wrong course 1; off route at max(min strikes, round(accuracy / 4)); back on after 2 fixes inside half the radius; a departure grace at the start.

  | | Drive | Cycle | Walk |
  |---|---|---|---|
  | min radius | 50 | 30 | 20 |
  | accuracy margin | 15 | 10 | 8 |
  | maneuver zone | 40 | 25 | 15 |
  | course limit | 45° | 90° | 120° |
  | min course speed (m/s) | 3 | 2 | 0.8 |
  | departure grace | 40 | 25 | 10 |
  | departure reach | 250 | 150 | 100 |
  | min strikes | 4 | 4 | 6 |

- **Dead reckoning** (`dead-reckoning.ts`): the signal is lost after max(5 s, 2.5 × the fix interval). Then coast: stopped if the motion sensors say still, pedometer speed when walking, else decaying toward the mode's coast speed (time constant 20 s), never more than 15 m past the next maneuver unconfirmed. The signal-lost chip shows.
- **Heading** (`heading-filter.ts`, `facing.service.ts`): gyro yaw rate (dt ≤ 0.2 s) corrected toward the route bearing (gain 1) on route, the GPS course (0.3) off route; blended with the compass when slow.

### Joining at the start (`joinPlan`)

On the first fix: follow the route; or join it (walking, cycling and driving within 5 km: reroute to the nearest point); or status **Away** with the banner's Away headline.

### Rerouting (`guidance.store.ts`, `reroute.service.ts`)

- When off route, at most every 10 s: speak the reroute prompt, `POST /directions/reroute` `{ position, heading, speed, destination: the segment's end, mode: walking|cycling|driving, routingPreferences }`, and splice the returned segment in place of the rest of the current segment.
- 404 = no route there; 502 = engine error. On a retriable network error, walking and cycling fall back to saved offline areas (Offline maps); driving doesn't.

### Arrival (`hasArrived`)

Snapped (not estimated) and within the mode's arrival radius (drive 30, cycle 20, walk 15, transit 40 m), with a fix of accuracy ≤ 30 m no older than 15 s, within radius + accuracy of the last point. Then the arrival prompt, the arrival panel, and the camera flies to the destination at the pitch and bearing the map had when guidance started.

### Multi-segment legs (`handoff.ts`)

A leg with several segments (walk to the car, drive, walk from the car park) runs as one route. At each segment end a **handoff** card shows for 10 s with what to do (`guidance.handoff.*`: Park, Lock up your bike, Get in your car, Get on your bike, Keep going) and what follows ("then drive 12 min to {place}"), and a Go button. (`SegmentHandoff.vue`; dock and unlock variants are 14f's.)

## Voice

### Announcements (`lib/guidance/announcements.ts`, `phrases.ts`, port with tests)

- Up to three prompts per maneuver, with v = max(base speed, current speed):
  - **prepare** at v × 115 s (none when walking)
  - **approach** at v × 22 s
  - **now** at max(12 m, v × min(√(3.6 v), 8))
- **Continue** is spoken for steps longer than 2,000 m (400 m walking). At least 8 s between prompts; a close following maneuver is chained with "then".
- Also: start (cardinal heading and road), arrive / arrived (with the side of the road), reroute, turn-around, handoff.
- Spoken distances use quarter and half miles and kilometres (`guidance.voice.*`).
- **Sound modes:** All speaks everything; **Alerts only** speaks everything except maneuver prompts (`isAlert`); Silent speaks nothing. Defaults: driving and cycling All, walking Alerts only. Stored per canonical mode (see *Open questions* 2).
- **Urgent** prompts (a "now" maneuver) interrupt whatever is playing and fire a haptic.

### Speech output (`speech.service.ts`, `speech-player.service.ts`)

- **Server voice first:** `POST /speech { text, language, voice, rate }` returns audio, played through the platform audio session for voice prompts. The voice catalogue is `GET /speech`. Both need sign-in, 60 requests a minute per user.
- **Device fallback** when the server misses its deadline (1.5 s urgent, 3 s otherwise) or fails: the platform synthesiser (`AVSpeechSynthesizer`, `TextToSpeech`) with a local voice for the language; a device utterance gives up after 20 s.
- **Queue:** at most 3; prompts past their age (`speech-delivery.ts`: 8–30 s, capped by the time available) are dropped.
- **Rate:** 0.75–1.5 × the user's rate; **adaptive** raises it so a prompt finishes before its maneuver, assuming 2.5 words a second (`speech-rate.ts`).

### Settings → Navigation (`GuidanceSettingsSection.vue`, `SpeechSettings.vue`)

| Setting | Key (`guidance-preferences` / `speech-preferences`) | Default | Label |
|---|---|---|---|
| Map view | `cameraMode` | `follow-3d` | `guidance.settings.cameraMode` |
| Map faces | `bearingMode` | `look-ahead` | `guidance.settings.bearingMode` |
| Speed up for close turns | `adaptiveSpeech` | on | `guidance.settings.adaptiveSpeech` (+ description) |
| Speaking speed | `speech.rate` | 1 | `guidance.settings.speechRate` (+ description) |
| Navigation voice | `speech.voices[<locale>]` | Automatic | `guidance.settings.speechVoice`, picker `guidance.settings.voice.*`, Listen `guidance.settings.speechPreview` with `speechSample` |
| Sound (in guidance only) | `sound.<mode>` | as above | `guidance.sound.*` |

Sections `guidance.settings.title` ("Turn-by-turn") and `guidance.settings.voiceTitle` ("Voice"). Stored on the device; synced as `navigation.guidance` / `navigation.speech` once 11b covers the `navigation` section. Port `guidance-preferences.ts` with its test (merge-with-defaults). The device fallback label is `guidance.settings.speechFallback` ("Uses your browser's voice"; see *Dependencies*).

## Camera (`useGuidanceCamera.ts`, `camera-framing.ts`, `camera-gesture.ts`)

- **States:** following, free, overview. A pan, pinch or rotate makes it free; free resumes following after 10 s. Overview stays until Resume.
- **Following:** springs (zoom 1.2 s, pitch 1 s, bearing 0.5 s). Shows 25 s ahead, or the maneuver and 100 m past it within 12 s of it. Pitch 55 cruising, 35 at a maneuver (× the mode's pitch scale; 0 in North up). The puck sits at 86 % down the screen (50 % for North up), at least 84 pt above the bottom obstruction for the road-name pill. Look-ahead bearing: 4 s ahead, at most 45° off the heading.
- **Zoom and look-ahead ranges** per mode from `mode-profiles.ts`.
- **Power** (`power-budget.ts`, from Low Power Mode / Battery Saver): off → every frame, 1.5 pt steps, 3D allowed; normal → 33 ms minimum frame time, 3 pt; extreme → 66 ms, 6 pt, no 3D (follow-3d falls back to heading-up, the marker to an arrow).
- **Position marker:** this phase draws the platform's own location puck in course mode, oriented by the facing above. 14f replaces it with the web's vehicle marker.

## Route line (`guidance-route-layer.ts`, `useGuidanceRouteLine.ts`, `lib/guidance/route-line.ts`)

Creating it hides 14's trip lines.

| Id | Paint |
|---|---|
| source `guidance-route` | the route's geometry, `lineMetrics: true` |
| `guidance-route-case` | width `["interpolate", ["exponential", 1.5], ["zoom"], 12, 6, 18, 22]`, `line-gradient` of the case colours |
| `guidance-route` | width 12 → 4, 18 → 16, `line-gradient` of the main colours |

- Both round join and cap, `line-rounded-corner-distance` 8, in the `middle` slot.
- **Gradient:** `step` stops by segment, each in its mode colour (14's table); the travelled part `#9ca3af` (case `#6b7280`). Repaint when the travelled distance moves ≥ 1 m.
- **Driving with no lane line:** `line-offset` of half a lane (1.8 m) to the driving side.
- **3D decks** (04b P7): when decks are on, hand the route to the engine (`setDeckRoute` with the segment colours as route and casing, `setDeckRouteTravelled` with the snapped distance, `onDeckRouteLaid` with the laid spans). Hide the flat line along the laid spans with transparent `step` stops so it isn't drawn twice.

## Data

| Call | Auth | Used for |
|---|---|---|
| `POST /directions/reroute` | Optional; premium adds comfort hazards. 60/min (the directions limit) | Rerouting and joining |
| `POST /speech` | Signed in, 60/min per user | Voice audio |
| `GET /speech` | Signed in | Voice catalogue |
| `GET` / `PUT /users/me/preferences` | Signed in | `navigation.guidance` and `.speech` (11b) |

## Copy

`guidance.*` has 622 keys; this phase uses: `guidance.start`, `.exit`, `.exitShort`, `.waitingForLocation`, `.resume`, `.signalLost`, `guidance.banner.*`, `guidance.arrival.*`, `guidance.menu.{title, back, close, show, hide, steps}`, `guidance.sound.*`, `guidance.camera.*`, `guidance.units.*`, `guidance.preview.*`, `guidance.handoff.*`, `guidance.settings.*`, `guidance.voice.*` (spoken phrases, 89 keys), and `directions.goTo`. All exist in both locales; port the spoken phrase builder (`phrases.ts`) so the apps assemble prompts from the same keys.

## Components

### iOS

- **Immersive layout:** the map fills the screen; the banner and summary are glass cards (`.glassEffect(.regular, in: .rect(cornerRadius:))`), the map buttons a `GlassEffectContainer` column. The summary sheet is a `.sheet` with `.presentationDetents([.height(120), .medium])`, `.interactiveDismissDisabled()`, `.presentationBackgroundInteraction(.enabled)`. HIG: [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials).
- **Location:** a `CLLocationManager` (or `CLLocationUpdate.liveUpdates(.automotiveNavigation / .fitness / .otherNavigation)`) owned by the guidance service, distinct from the map's puck; `CMMotionManager` for device motion, `CMPedometer`, `CMAltimeter` for pressure.
- **Speech:** `AVAudioSession` category `.playback`, mode `.voicePrompt`, options `.duckOthers, .interruptSpokenAudioAndMixWithOthers`; server audio through `AVAudioPlayer`, fallback `AVSpeechSynthesizer`. Haptics with `UIImpactFeedbackGenerator` on urgent prompts.
- **Screen:** `UIApplication.shared.isIdleTimerDisabled = true` while guidance is active.
- **Return bar:** a glass capsule over the map, above the dashboard sheet.

### Android

- **Immersive layout:** `Surface` cards with tonal elevation for the banner and summary, M3 Expressive [FAB menu](https://m3.material.io/components/fab-menu/overview)-sized icon buttons for the map controls, and a `BottomSheetScaffold` with `sheetPeekHeight = 120.dp`, `skipHiddenState`. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Location:** `FusedLocationProviderClient.requestLocationUpdates` with `Priority.PRIORITY_HIGH_ACCURACY` and the cadence as the interval; `SensorManager` rotation vector and step detector; pressure sensor when present.
- **Speech:** `AudioFocusRequest` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` and `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`; server audio through `MediaPlayer`/ExoPlayer; fallback `TextToSpeech`. Haptics through `HapticFeedbackConstants` on urgent prompts.
- **Screen:** `FLAG_KEEP_SCREEN_ON` on the window while active.

## Dependencies

1. **04b P7** (engine route overlay: `setDeckRoute`, `setDeckRouteTravelled`, laid-route events) for the deck overlay. **Not done yet** in the native fork; until it lands, the flat line draws everywhere.
2. **`line-rounded-corner-distance`, `line-gradient`, `line-offset`** in the native fork: done (FORK.md). `line-elevation-profile` is done on iOS only.
3. **Motion permission:** iOS `NSMotionUsageDescription` in `project.yml` (new). Android `ACTIVITY_RECOGNITION` for the step detector (new, runtime permission).
4. **Web i18n:** `guidance.settings.speechFallback` says "browser"; add a device-voice string for the apps. Done: `guidance.settings.speechFallbackDevice` ("Uses your device's voice"); the web keeps `speechFallback`.
5. **Fixtures:** the GPX and expected-progress fixtures in `web/src/test/fixtures/guidance` copied into each app's test resources by the export script.

## Acceptance checks

Use the dev simulator (debug builds, a `--simulate <fixture>` launch argument replaying a fixture's fixes at 1–16×, as the web's `GuidanceDevTools` does; gate the route and code to debug, per CLAUDE.md's dev-only rule).

1. **Start vs Preview.** Near the trip's start: Start. 2 km away: Preview. No fix: Start.
2. **Preview.** Next / Previous step through every turn with the camera flying to each; Overview fits the route.
3. **Drive fixture.** The banner counts down "500 ft → 400 ft…", speaks prepare / approach / now at the right distances, shows "Then" for close pairs, and arrives with the panel; guidance ends 8 s later on the place page.
4. **Wrong turn fixture.** Off route after the strikes, "Rerouting…", a new line, back on guidance, with one reroute prompt.
5. **Tunnel fixture.** Signal lost → the chip, the puck coasts and stops at most 15 m past the next turn; recovers on the next good fix.
6. **Start away.** Starting 3 km from a drive's start joins it with a reroute; on foot 10 km away shows Away with Preview route.
7. **Sound.** Alerts only on a walk speaks only arrival and reroute; Silent speaks nothing; the sound button cycles and is remembered per mode.
8. **Server voice down.** Prompts fall back to the device voice within 1.5 s for a "now" prompt.
9. **Camera.** A pan frees the camera and it resumes after 10 s; Overview stays until Resume; Low Power Mode drops 3D.
10. **Away from guidance.** Going to a place page shows the return bar with the next turn; tapping returns; guidance keeps announcing.
11. **Walk → drive → walk** shows "Get in your car" then "Park" handoffs.
12. **Unit tests** pass every ported `lib/guidance` suite listed above with the web's fixtures, and `bannerDistance`, `hasArrived`, `start-eligibility`, `leg-navigation`.

## Screenshots

From the simulator at fixed points of the recorded fixtures (record the fix index at first build):

| Name | State |
|---|---|
| `light-guidance-drive-turn` | drive, 300 ft before a right turn, 3D |
| `dark-guidance-drive-turn` | as above, dark |
| `light-guidance-drive-then` | a turn with a close "Then" |
| `light-guidance-walk-north` | walk, North up |
| `light-guidance-rerouting` | Rerouting… |
| `light-guidance-arrived` | arrival panel |
| `light-guidance-menu` | menu expanded |
| `light-guidance-steps` | steps panel |
| `light-guidance-return-bar` | the return bar over a place page |
| `light-route-preview-step` | preview on step 3 |

## Platform differences

- **Tablet layout (both):** the web picks its dash layout by window width; the apps by size class / window size class (regular width in landscape).
- **Location puck (both):** until 14f, the platform's own course-mode puck, not the web's marker.
- **Speech session (both):** prompts duck other audio through the platform's voice-prompt session; the web can't.

## Open questions

1. **Background guidance.** The web keeps the screen on and stops working when hidden. A native navigation app is expected to keep guiding with the screen off. Proposal for a later phase (14h): background location ("When in use" plus `allowsBackgroundLocationUpdates` and the `location` background mode on iOS, which shows the blue indicator; a `foregroundServiceType="location"` service with an ongoing notification on Android), spoken prompts while locked, and optionally a Live Activity / ongoing notification with the next turn. Needs a decision before 14e ships, because it changes the permission prompts.
2. **Sound mode keyed by raw mode.** `soundModeAt` reads `preferences.sound[modeAt(s)]` without canonicalising, so a `biking` segment ignores the cycling setting and writes `sound.biking`. The apps canonicalise; the web should too.
3. **Preview has no Start.** The only way from preview to guidance is to close it and tap Start again; from guidance's Away state, Preview route stops guidance, so getting back means going back to the trip page.
4. **Geolocation errors are swallowed.** A denied permission or a timeout leaves "Waiting for your location…" forever. The apps show the permission state and a Settings link; the web should too.
5. **Repeated reroute prompts.** A failing reroute is retried every 10 s and speaks "Rerouting" each time.
6. **Driving has no offline reroute.** Walking and cycling fall back to saved areas; driving doesn't.
7. **Arrival clock** uses the wall clock while countdowns use the guidance clock (`GuidanceEta.vue:15`), which diverge under the simulator.
8. **`dash` never passed** to `GuidanceEta` / `FreeRoamSummary`, so the web's dash layout never gets their larger sizes.
9. **Duplicate 8 s auto-end** in `Guidance.vue` and `useBackgroundGuidance.ts`.
10. **`line-rounded-corner-distance` on a LineString.** Both forks document it as rounding polygon rings; on the guidance route (a line) it likely does nothing. Confirm, and drop it or extend the fork.
11. **CarPlay / Android Auto** aren't on the web. Out of scope unless decided otherwise; they'd need their own spec.
