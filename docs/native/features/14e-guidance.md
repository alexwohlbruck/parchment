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
6. Voice: announcements, sound modes, an on-device voice (the server voice when the device has only basic ones), adaptive rate.
7. The camera: 3D follow, heading up, north up, overview, free with auto-resume.
8. The guidance route line, with the travelled part greyed and the 3D deck overlay (04b P7).
9. Leaving guidance running while you look at other screens (the return bar).
10. Settings → Navigation's Turn-by-turn and Voice sections.
11. **Background guidance** (native only, see *Background guidance*): guidance keeps tracking, rerouting, speaking and arriving with the screen off or another app open, with the next turn on the lock screen (Live Activity and Dynamic Island on iOS, a navigation notification on Android).

**Deferred:**

| What | Waits for |
|---|---|
| Lanes, speed limit and speedometer, hazard chips and callouts, faster-route offers, Routes panel, search along the route, parking, dock watch, free roam, the 3D vehicle marker and picker | 14f |
| Transit legs, station steps, missed vehicle | 14g |
| Rich (premium) banner, cue, steps and voice text, and border announcements | 14f |
| Tile prefetch along the route | Offline maps (the apps' tile cache is the engine's) |
| CarPlay and Android Auto | [14h](14h-carplay-android-auto.md), built on this phase's background session |

## Beyond the web: platform capabilities

The web runs guidance in a browser tab. The apps go further, on purpose:

| Capability | Web | Apps (this phase) |
|---|---|---|
| Guidance with the screen off or another app open | A screen wake lock (`navigator.wakeLock`, re-acquired on visibility change). In a hidden tab, rendering stops, the 250 ms progress timer and the location watch are throttled, and nothing is spoken reliably. | Keeps guiding: location, matching, rerouting, voice and arrival all continue. See *Background guidance*. |
| Location permission | Browser geolocation | When In Use (iOS) / `ACCESS_FINE_LOCATION` (Android), extended to the background only while guidance runs. Guidance never asks for Always or `ACCESS_BACKGROUND_LOCATION`; those come only from [18d](18d-location-recording.md)'s shared flow, for recording and sharing. |
| Lock-screen turn card | None | Live Activity and Dynamic Island (iOS); navigation notification, promoted to a Live Update on Android 16 |
| Audio focus and ducking | Web Audio, doesn't duck | Voice-prompt audio session / transient-may-duck focus |
| Who reads the prompts | The server voice; the browser's voice as the fallback | iOS: the app's own neural voice once downloaded, else a premium system voice, else the server voice. Android: the best natural voice installed on the device, else the server voice (*On-device voice*) |
| CarPlay / Android Auto | None | [14h](14h-carplay-android-auto.md) |

The screen still stays on while the guidance view is visible (`isIdleTimerDisabled` / `FLAG_KEEP_SCREEN_ON`); locking the phone or switching apps no longer stops anything.

## Starting

### Buttons on the trip page (14b's hero)

- **Which leg:** `nextNavigableLeg(trip, completedLegs)` (`lib/guidance/leg-navigation.ts`): the first leg with more than one geometry point, or a zero-distance walk between two transit legs, not yet completed. No navigable leg → no button.
- **Eligibility** (`lib/guidance/start-eligibility.ts`, `useStartEligibility`, re-checked every 15 s): `unknown` with no fix, a fix older than 2 min, or no geometry; `navigate` when the fix is within any segment's corridor (walking 75 m, cycling 100 m, driving 150 m, transit 150 m, plus the accuracy capped at 100 m); else `preview`.
- **Button:** `preview` → **Preview** (map icon, `guidance.preview.action`). Otherwise **Start** (navigation icon): `directions.goTo` ("Go to {place}") when the leg's end stop has a name, else `guidance.start`.
- **Start:** run the permission flow (*Background guidance → Asking for permission*), prime speech, then `guidance.start(trip, leg)`, which also starts the background session, and push `/navigate`.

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

The web's wide "dash" layout (`GuidanceDashLayout.vue`, a left column) is for desktops and tablets; the apps use the phone layout on phones and the dash layout on iPad (regular width) and Android medium and expanded windows, in either orientation (24e).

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
- **Live timeline** at the top of the menu, above the actions, when the leg has more than one segment (below).

### Live timeline (`LiveTripTimeline.vue`)

The expanded sheet shows the leg as the trip page does, live. It isn't a summary list: it is 14b's trip timeline (`TripTimeline.vue`) and strip (`TripStrip.vue`) in their live mode, with the traveller riding the rail. Each app builds it by giving its existing trip-page timeline a live mode, never by drawing a second timeline.

**When:** `timelineSegments.length > 1`, where `timelineSegments` is `passedSegments` followed by the leg's current `segments`. A single-segment walk, ride or drive has no timeline; its menu starts with the actions.

**Inputs** (`GuidanceMenu.vue`):

| Input | Value |
|---|---|
| `segments` | `[...passedSegments, ...segments]` |
| `passed` | `passedSegments.length`: segments travelled and dropped from the route by a reroute, a faster route, a new itinerary, a dock switch or park-and-walk (`reshape(next, passed)`) |
| `current` | `passed + segmentAt(route, puck.s).index` (0 with no route) |
| `stage` | the transit stage (14g), its `segmentIndex` shifted by `passed` |
| `waypoints` | the planned request's stops `waypoints.slice(legIndex, legIndex + 2)` when the guided trip is one of the directions store's trips; else the 14b fallbacks (`directions.leg.start`, the last segment's end label, `directions.leg.destination`) |

The stores keep `passedSegments` (empty at start and stop) and append `segments.slice(0, passed)` on every reshape that drops leading segments. The route stays built from `segments` only.

**Progress** (`progress`): metres into the current segment, `max(0, round((puck.s − span.startDistance) / 5) × 5)`, so cards redraw at most every 5 m. It updates only while the timeline is on screen; with the sheet at peek it holds its last value.

**Strip** (`TripStrip`, 14b) above the timeline, without Color by: at `stripX(model, segments, current, progress)`:

- a veil from that x to the strip's right end, the background colour at 55 %, over the part still ahead;
- a 14 pt dot on the bar's centre line, primary fill with a 2 pt background-coloured border;
- over the elevation silhouette (when drawn), a 1.5 pt dashed primary line (2 on, 2 off) from the top to the bar;
- each ride's bullet starts at its boarding point, as `TripBar.vue` lays it out. Where the dot would cover a bullet (closer than 9 pt to either edge), the bullet slides to start 9 pt past the dot, and it is hidden when the ride is too short to hold it there (`badgeLeading`). The web draws the dot over the bullet instead.

**Timeline** (`TripTimeline`, live props `current`, `progress`, `stage`):

- **Completed rows** (`isPastEntry(entry, current, segments.length)`): a stop, place stop or leg before the current segment; a pickup at or before it; never the destination. They are hidden, with a 44 pt text button at the top, `directions.leg.showCompleted` / `.hideCompleted`, shown only when any row is completed. Shown, they draw at 50 % opacity. So on opening, the current leg is the first row.
- **The current walking, cycling or driving leg** (`LegCard` with `progress`): opens by itself when it becomes current (and stays open after; the user can fold it). Its fold footer reads `directions.leg.left` ("{distance} left", the leg's distance less `progress`). Each stretch (`stretchAt(stretches, progress)`: the first whose `to` is past `progress`, else the last) before the current is at 40 % opacity; the current one has a muted background, its name in semibold, and under its tags a 3 pt rounded progress bar on a 10 % foreground track, filled in the leg's mode colour to `(progress − from) / (to − from)` (capped at 1). Every turn, All turns, warnings and the rest of 14b's card stay as on the trip page.
- **Other legs** are 14b's cards as planned, folded, and expandable as on the trip page.
- **Rides** (`TransitLegCard` with `passed`): `passed` is the riding stage's stops reached (counting the boarding stop) on the ride being ridden, every stop for a ride behind the traveller, and unset otherwise. With `passed` set the stops between open by themselves; stops before `passed − 1` are at 40 % opacity, and the stop just reached (`passed == index`) is in the foreground colour, medium weight.

**The traveller on the rail:** a vehicle thumbnail (`VehicleThumbnail.vue`, the guidance vehicle's indicator and colour, 48 pt wide, centred on the rail; the arrow turned 180° so it points down the timeline) placed with `timelineY(anchors, s)` (`lib/guidance/timeline-position.ts`, ported with its test):

- **Anchors** are every node drawn on the rail, top to bottom, each with the route distance it stands for and its centre's height in the timeline:
  - a leg's icon: its segment's `startDistance`;
  - each stretch dot of an open leg: `startDistance + stretch.from`;
  - a stop, place stop or pickup row: the start of the next segment on the timeline, or the end of the segment it follows when none does (the destination);
  - a ride's stops: `rideStops(route, i − passed, segment)[k].s` (`lib/guidance/transit-progress.ts`) at each drawn stop; while the stops are folded, every folded stop pins to the fold row.
- Rows not on screen (hidden completed rows, closed folds) give no anchors. Segments before `passed` aren't on the route and give none.
- `timelineY`: before the first anchor, its height; between two, linear by distance; two anchors at one distance jump between them; past the last, its height.
- **Sampling:** once per drawn frame while the timeline is on screen, from the engine's per-frame puck sample (`guidanceEngine.sample().s`, not the 250 ms progress), and never otherwise. Anchors are measured again whenever the timeline's layout changes (folds, completed rows, the ride's stops).
- It is hidden with no puck or no anchors, and draws above the rows without taking touches.

**Scrolling:** the timeline never scrolls itself. The current position is in view when the sheet opens because completed rows are hidden; after that the user's scroll position is left alone.

**Copy:** 14b's keys, plus `directions.leg.left`, `directions.leg.showCompleted`, `directions.leg.hideCompleted` (all exist in both locales).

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

Port `lib/guidance/guidance-engine.ts` and everything it uses as framework-free code in `lib/guidance/` on each platform, with every `*.test.ts`, the route fixtures in `web/src/test/fixtures/guidance/nav-routes.ts`, and the simulated fixes the tests build with `web/src/dev/gpx-simulator` (`route-drive.ts` drives a route the way a car, bike or walker would; `fix-model.ts` adds phone-like noise, latency and dropouts). The test suites are the spec for this section; below is what each piece does and the constants that matter.

The engine and the guidance store live at app scope (the iOS app's store graph, an application-scoped store on Android), never inside the guidance view, because in the background no view exists.

### Location (`position-source.ts`)

- **Source:** the platform's best-accuracy updates (Core Location `kCLLocationAccuracyBestForNavigation` with `activityType` by mode; Fused Location `PRIORITY_HIGH_ACCURACY`), every fix delivered, no cached fixes. The web asks `watchPosition` for `{ enableHighAccuracy: true, maximumAge: 0, timeout: 20000 }`.
- **Cadence** (`gps-cadence.ts`): 1 s by default; 3 s when driving ≥ 18 m/s for 20 s with the next maneuver more than max(1,500 m, 45 s) away (500 m hysteresis). The web ignores this (the browser can't set an interval); the apps apply it.
- **Motion:** accelerometer and gyro (for the heading filter and still detection), the pedometer when walking, and the compass. The barometer is read for station climbs (14g) where present.

### Progress

- The store asks the engine for progress every 250 ms; drawing samples once per frame.
- **Matching** (`route-matcher.ts`): a windowed search along route distance, cost `(offset/σ)² + (|course error| × 0.6/σ)²`, σ = max(3, accuracy); course counts only above 3 m/s. Window from the prediction − 50 m − 2 × accuracy to max(prediction, reach) + 2 × accuracy.
- **Fix gating:** fixes worse than 50 m only nudge; 25 m is trusted; a jump needs a plausible speed (the mode's max, or when driving 1.5 × the posted limit, at least 15 m/s); relocating needs 5 agreeing fixes within 4 s (`relocation.ts`). A trusted jump that lands farther than the off-route radius from every part of the route isn't a glitch along it: it counts toward off route, matched within reach, and breaks the relocation run.
- **Off route** (`off-route.ts`): radius = max(min radius, accuracy + margin), halved in the maneuver zone; a fix outside adds 2 strikes, a wrong course 1; off route at max(min strikes, round(accuracy / 4)); back on after 2 fixes inside the smaller of half the radius and the snap radius, with the course agreeing; a departure grace at the start. **Loose** (Android `OffRouteDetector.isLoose`): 2 fixes in a row beyond the snap radius (max(20 m driving, 15 m cycling and walking; 1.5 × accuracy + margin / 3)), or moving faster than walking pace with a course more than the course limit off the route's while clear of the line (max(8 m, 1.5 × accuracy)), draw the puck where the fixes are and facing their course (`PuckState.loose`, still `snapped` so nothing reroutes); 2 agreeing fixes snap it back. **Detour:** the distance moved while loose (60 m driving, 40 m cycling, 30 m walking) outside the snap radius is off route, so a car park or a parallel road reroutes without waiting for the 50 m radius. **Turned off** (driving, 14i): above 6 m/s, a course more than 50° off the route's bearing 30 m past the match, with the offset outside the snap radius and growing for 2 fixes, is off route, outside a maneuver's 40 m zone. A missed turn at 40 km/h is noticed in 3 s rather than 6.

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
- **Driving reroutes from the trip's corridor first** ([14i](14i-corridor-reroute.md)): a drive fetches the driving graph around its route when it starts (`POST /offline/corridor`), and when off route the app plans a local route back to the old one (or to the segment's end) from it at once, honouring one-ways and turn restrictions. The status returns to navigating as soon as it's spliced in. `/directions/reroute` still runs; its route replaces the local one only when it takes another way or is clearly faster (`RerouteSwap`), without stopping speech. With no connection, the local route stays.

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

The apps differ from the web here: each prompt is spoken by a **voice source**, chosen as in *On-device voice*.

- **Neural voice (iOS):** the app's Kokoro model renders the prompt on the device to audio, played like the server's. Same deadline and fallback as the server voice; a prompt rendered ahead with `SpeechService.prepare` plays at once.
- **Device voice** (the default whenever the device has a natural voice for the language): the platform synthesiser (`AVSpeechSynthesizer`, `TextToSpeech`) with that voice. No request is made; it works offline. An utterance gives up after 20 s.
- **Server voice** (picked, or Automatic with only basic device voices): `POST /speech { text, language, voice, rate }` returns audio, played through the platform audio session for voice prompts. The voice catalogue is `GET /speech`. Both need sign-in, 60 requests a minute per user. When the server misses its deadline (1.5 s urgent, 3 s otherwise) or fails, the best installed device voice reads the prompt.
- **Queue:** at most 3; prompts past their age (`speech-delivery.ts`: 8–30 s, capped by the time available) are dropped.
- **Rate:** 0.75–1.5 × the user's rate; **adaptive** raises it so a prompt finishes before its maneuver, assuming 2.5 words a second (`speech-rate.ts`). The server and `TextToSpeech.setSpeechRate` take the multiplier as is. `AVSpeechUtterance.rate` isn't linear (0.5 is normal and 0.6 is already 1.6×), so iOS maps the multiplier through durations measured on the simulator: 0.75× → 0.29, 0.91× → 0.4, 1× → 0.5, 1.3× → 0.55, 1.6× → 0.6, interpolating between them (`SpeechRate.synthesizerRate`).

### On-device voice

What the platforms allow, from their documentation (December 2026):

- **iOS.** `AVSpeechSynthesisVoice.speechVoices()` lists only installed voices, each with a `quality`: `.default` (compact), `.enhanced` or `.premium`. The enhanced and premium neural voices are free downloads of about 100–400 MB that the user gets in **Settings › Accessibility › Read & Speak › Voices** (called Spoken Content before iOS 26); they run offline. An app can't deep-link there (`openSettingsURLString` opens only the app's own page), can't start a download, and can't list voices that are available but not installed. **Siri voices are not available** to `AVSpeechSynthesizer`; asking for one gets another voice. **Personal Voice** needs `requestPersonalVoiceAuthorization` and is meant for apps that speak for the user, so guidance leaves it (and novelty voices) out. iOS 26 added no new text-to-speech API: `write(_:toBufferCallback:)` and `availableVoicesDidChangeNotification` are the relevant extras. The iOS simulator ships only compact voices.
- **Android.** `TextToSpeech.getVoices()` gives each `Voice` a `quality` (`QUALITY_VERY_HIGH` 500, `HIGH` 400, `NORMAL` 300, …), `isNetworkConnectionRequired()`, and `features`, where `notInstalled` means the voice data isn't downloaded yet. Speech Services by Google lists local neural voices (`en-us-x-tpf-local`) at 400, network twins (`-network`), and per-language aliases with the `legacySetLanguageVoice` feature. `Engine.ACTION_INSTALL_TTS_DATA`, sent to the engine's package, opens its voice download screen; `com.android.settings.TTS_SETTINGS` opens the system's engine settings. Android 11+ needs a `<queries>` entry for `TTS_SERVICE` to see the engines.

- **iOS: the app's own neural voice.** Since Apple's natural voices need a manual download in Settings, the iOS app brings its own: [Kokoro-82M](https://huggingface.co/hexgrad/Kokoro-82M) (Apache-2.0), the model the server voice also runs, through [FluidAudio](https://github.com/FluidInference/FluidAudio)'s Core ML port (Apache-2.0), pinned in `ios/Packages/NeuralVoices`, a local package that exists because Xcode doesn't turn on FluidAudio's default `TTS` trait. Pronunciation needs no espeak-ng (GPL-3.0, which an App Store app can't ship): English uses the Misaki lexicon with a small Core ML BART model for unknown words, Spanish rules plus an exceptions lexicon.
  - **Voices** (`NeuralSpeech.catalog`): Heart and Michael (en-US), Emma (en-GB), Dora and Alex (es-ES). One model serves English and Spanish.
  - **Route:** `KokoroAneManager(version: .v3, computeUnits: .aneTailCpu, foldedGenerator: false)`: Neural Engine and CPU, no GPU, because iOS doesn't let a backgrounded app use Metal and guidance speaks with the screen off. It's also the smallest route: about 155 MB to download, 165 MB on disk once compiled (`NeuralSpeech.install` deletes the `.mlpackage` sources after compiling, as FluidAudio allows) versus 425 MB for the GPU route.
  - **Download** (`NeuralVoiceStore`): starts on its own when guidance picks a voice or the Voice page opens, only on an unmetered network (`NWPathMonitor`: not expensive, not constrained). On cellular, the Voice page's **Download natural voices** row ("{size}, then works offline") starts it. Files go to Application Support `neural-voices/`, excluded from backup; FluidAudio fetches them from Hugging Face with pinned hashes. Apple-hosted asset packs (Background Assets, iOS 26) are the intended delivery once App Store Connect hosting is set up; see *Open questions*.
  - **Memory:** the model loads when guidance picks a neural voice (`SpeechService.source`), and unloads after 2 min without a prompt. Only one language is loaded at a time.
  - **Compiled-model cache:** Core ML keeps each compiled model in `Library/Caches/<bundle id>/com.apple.e5rt.e5bundlecache`, keyed by the model's absolute path. Every install moves the app's data container, so each one compiled the whole set again (10 entries, about 345 MB per language) and orphaned the last; a day of simulator installs reached 25 GB in 1,494 entries. Input shapes don't add entries: 50 different prompts in one session reuse the same 10. Before the first load `NeuralSpeech` empties the cache when the models' path differs from the one recorded in `neural-voices/compiled-path`, or when the cache is over 1.5 GB. Measured over repeated simulator installs: 10 entries and 345 MB after each install, against 10 more per install before. The first prompt after an install compiles again (about 3.2 s); later launches reuse the cache, and a prompt rendered ahead plays in under 5 ms (`NeuralVoiceCacheTests`).
  - **Loudness:** Kokoro peaks about 7 dB under the system voices, so prompts are peak-normalised to 0.9 (gain capped at 4×, `PromptAudio`).
  - **Rate:** the multiplier goes to Kokoro's `speed` as is, as on the server.
  - **Measured** on an M-series Mac under heavy load (the simulator runs the same Core ML stack): a 10-word prompt renders in 120–500 ms warm (about 10–35× real time), the first after loading in about 1 s; loading takes 1 s warm, 45 s the first time (on-device compile); peak footprint 333 MB. An iPhone 15-class device is estimated at 2–3× slower, so prompts render ahead where they can, and the deadline above covers the rest.

How the apps choose (`lib/speech/VoiceSelection`, pure and tested on both):

- **Ranking:** local, installed voices for the app language's base (`en` matches `en-GB`), best first: quality (premium > enhanced > default; 500 > 400 > lower), then the exact region, then the system's or engine's default voice, then name. Network, not-installed and alias voices are never chosen. iOS also drops the retro MacinTalk and Eloquence voices (`com.apple.speech.synthesis.voice.*`, `com.apple.eloquence.*`: Fred, Eddy…), which iOS lists as basic beside Samantha.
- **Automatic, iOS:** the app's neural voice once downloaded (the exact region first), else a premium system voice, else the server's default voice. A miss falls back to the best system voice: enhanced, then compact.
- **Automatic, Android:** the top-ranked voice that is better than basic (quality ≥ 400). When there is none, Automatic uses the server's default voice, with the best basic device voice covering a miss.
- **A picked device voice** (system or neural) wins while it is installed; if it is deleted, Automatic takes over. **A picked server voice** is an explicit choice and is always used.
- **Engine (Android):** the user's default engine; if it has no natural local voice for the language and Speech Services by Google is installed, the app uses Google's engine instead.
- **Storage:** the device voice (a system voice identifier or a neural voice id such as `af_heart`) is kept per locale on the device (`speech-device-voices`), not in the synced `navigation.speech`, since voice identifiers belong to one device. Picking a device voice clears the synced server choice for that locale.

### Settings → Navigation (`GuidanceSettingsSection.vue`, `SpeechSettings.vue`)

| Setting | Key (`guidance-preferences` / `speech-preferences`) | Default | Label |
|---|---|---|---|
| Map view | `cameraMode` | `follow-3d` | `guidance.settings.cameraMode` |
| Map faces | `bearingMode` | `look-ahead` | `guidance.settings.bearingMode` |
| Speed up for close turns | `adaptiveSpeech` | on | `guidance.settings.adaptiveSpeech` (+ description) |
| Speaking speed | `speech.rate` | 1 | `guidance.settings.speechRate` (+ description) |
| Navigation voice | device: `speech-device-voices[<locale>]` (this device only); server: `speech.voices[<locale>]` | Automatic | `guidance.settings.speechVoice`, picker `guidance.settings.voice.*`, Listen `guidance.settings.speechPreview` with `speechSample` |
| Sound (in guidance only) | `sound.<mode>` | as above | `guidance.sound.*` |

Sections `guidance.settings.title` ("Turn-by-turn") and `guidance.settings.voiceTitle` ("Voice"). Stored on the device; synced as `navigation.guidance` / `navigation.speech` once 11b covers the `navigation` section. Port `guidance-preferences.ts` with its test (merge-with-defaults).

**Voice picker.** The Navigation voice row shows the chosen voice's name as its value and opens the picker: a pushed page on iOS (`VoicePage`, Settings style), a bottom sheet on Android (`VoicePickerSheet`). Each row has Listen (play) and selects on tap; rows are 44 pt / 48 dp.

1. **Automatic**, captioned with what it uses: "Uses {voice}" (`voice.automaticUses`) or "Uses an online voice until you add a natural one" (`voice.automaticOnline`).
2. **Get more natural voices** (`voice.getMore`, `voice.getMoreDescription` "Free downloads that work offline"). iOS shows the steps in an alert (`voice.getMoreSteps`, with the language name). Android opens the engine's `ACTION_INSTALL_TTS_DATA` screen, or the system text-to-speech settings.
3. The device's voices, one section per quality: Most natural, Natural, Basic (`voice.qualities.*`), captioned with the region. On iOS, Most natural starts with the app's neural voices (captioned with region and gender) or, before they're downloaded, **Download natural voices** (`voice.neural.download`, caption `voice.neural.downloadCaption`; `.downloading` with a spinner, `.failed` to retry). Android's engine names are ids, so its voices read "Voice 1", "Voice 2"… in list order (`voice.numbered`).
4. **Online voices** (`voice.online`), captioned with region and gender, footer "Needs a data connection" (`voice.onlineCaption`). Hidden when the catalogue is empty (signed out or offline).

Both apps refresh the device list when they come back to the foreground (iOS also on `availableVoicesDidChangeNotification`), so a voice downloaded in Settings appears straight away.

## Camera (`useGuidanceCamera.ts`, `camera-framing.ts`, `camera-gesture.ts`)

- **States:** following, free, overview. A pan, pinch or rotate makes it free; free resumes following after 10 s. Overview stays until Resume.
- **Following:** springs (zoom 1.2 s, pitch 1 s, bearing 0.5 s). Shows 25 s ahead, or the maneuver and 100 m past it within 12 s of it. Pitch 55 cruising, 35 at a maneuver (× the mode's pitch scale; 0 in North up). The puck sits at 86 % down the screen (50 % for North up), at least 84 pt above the bottom obstruction for the road-name pill. Look-ahead bearing: 4 s ahead, at most 45° off the heading.
- **Zoom and look-ahead ranges** per mode from `mode-profiles.ts`.
- **The sheet covers the map; it doesn't re-pad it.** The guidance sheet obstructs the map only up to its peek (`GuidanceSheet.vue`: `max-obstructing-snap-index="0"`, so its obstruction is `min(visible height, peek) + the notices above it`). Pulling it up, dragging it or opening a panel leaves the camera's padding, the puck's place and the maneuver framing where they were; the open sheet simply covers the lower map. The follow camera, overview, arrival fly-to and the return to following all use the peek as the bottom obstruction. Panels that frame results on the map (search along the route, parking, docks) set their own framing while open, as before. Leaving guidance restores the normal map padding from the content sheet.
- **Power** (`power-budget.ts`, from the battery saver level, where the system's Low Power Mode / Battery Saver counts as normal): off → every frame, 1.5 pt steps, 3D allowed; normal → 33 ms minimum frame time, 3 pt; extreme → 66 ms, 6 pt, no 3D (follow-3d falls back to heading-up, the marker to an arrow).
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

## Background guidance

Native only; the web has no equivalent. Guidance keeps working when the phone is locked or another app is in front, as a navigation app is expected to. The web's `BackgroundGuidance.vue` / `useBackgroundGuidance.ts` are something else (the return bar's map drawing); name the OS-level piece `GuidanceBackgroundSession` on both platforms to keep them apart.

### Principle

Background mode is **one session tied to active guidance**: it starts in the Start tap, while the app is visible, and ends when guidance ends. It never starts from the background and never outlives guidance. Both platforms need it started in the foreground anyway: iOS only extends a When In Use grant into the background for a session begun while the app was in use, and Android 12+ forbids starting a foreground service from the background.

### Starts and stops

| Event | Background session |
|---|---|
| Start / Go to (`guidance.start`) | Starts, after the permission flow succeeds |
| Route preview (`/navigate/preview`) | Never starts one |
| Leaving `/navigate` for another screen (return bar) | Keeps running |
| Locking the phone, switching apps | Keeps running |
| End, Done, the 8 s auto-end after the final arrival, Away → Preview route | Stops |
| Arrived at a leg with a next leg, waiting for Continue | Keeps running for up to 15 min, then guidance ends (a native constant: the web's tab simply stays open) |
| Location turned off or permission lost mid-route | See *Losing permission mid-route* |

Starting and stopping go through one idempotent pair, `GuidanceBackgroundSession.start(session)` / `.stop()`, called only from the guidance store's `start` and `stop`.

### What keeps running and what doesn't

| Keeps running in the background | Stops in the background |
|---|---|
| Location at the mode's accuracy (below) | Map rendering: MapLibre pauses with the app (rendering in the background isn't allowed on iOS; Android's `MapView` stops with the activity) |
| Matching, off-route, dead reckoning, arrival detection | Camera springs, route-line repaints, the 3D deck overlay |
| Rerouting (`POST /directions/reroute`) and segment handoffs, spoken | Compass and the gyro-driven facing (display only); the accelerometer drops to the rate still detection needs, the pedometer stays on for walking |
| Voice prompts, in the device voice or the server's | Haptics |
| The Live Activity / notification, updated from progress | The 15 s start-eligibility check |
| The 8 s auto-end after the final arrival | |

In the background, the engine steps on each fix and on a 1 s ticker instead of the 250 ms poll (which exists to feed the drawn frame).

### Location and battery

Distance filter none in every mode: dead reckoning declares the signal lost after max(5 s, 2.5 × the fix interval), so a filter that withholds fixes while stopped would read as a tunnel. Battery is managed through accuracy and interval instead:

| Mode | iOS `desiredAccuracy` / `activityType` | Android priority / interval |
|---|---|---|
| Driving | `kCLLocationAccuracyBestForNavigation` / `.automotiveNavigation` | `PRIORITY_HIGH_ACCURACY` / `gps-cadence` (1 s, 3 s cruising) |
| Cycling | `kCLLocationAccuracyBest` / `.fitness` | `PRIORITY_HIGH_ACCURACY` / 1 s |
| Walking | `kCLLocationAccuracyBest` / `.fitness` | `PRIORITY_HIGH_ACCURACY` / 1 s in the foreground, 2 s in the background |

Core Location has no interval, so walking stays at 1 Hz on iOS. Low Power Mode and Battery Saver don't stop guidance; they only feed `power-budget` (rendering), as in the foreground. Most of the saving in the background comes from not rendering.

### Asking for permission

One flow, run from the Start tap. Directions ([14](14-directions.md)) asks for When In Use as soon as it opens, so by the time Start is tapped the location prompt has usually been answered; the flow asks the system only for what is still undecided, at that moment. There is no priming or explainer sheet and no one-time notice. No step asks for "Always" or background location: that is [18d](18d-location-recording.md)'s shared flow, run only when the user turns on location history or sharing. If Always is already held, guidance works the same way.

1. **Location:** iOS `requestWhenInUseAuthorization()`; Android `ACCESS_FINE_LOCATION` with `ACCESS_COARSE_LOCATION` in one `RequestMultiplePermissions`.
2. **Precise location**, when the grant is approximate: iOS `requestTemporaryFullAccuracyAuthorization(withPurposeKey: "Guidance")`; Android asks for `ACCESS_FINE_LOCATION` again, which the system shows as an upgrade to precise.
3. **Notifications**, Android 13+ only: `POST_NOTIFICATIONS`. iOS Live Activities need no notification permission.
4. **Motion:** iOS's motion prompt on first `CMMotionActivityManager` / `CMPedometer` use; Android `ACTIVITY_RECOGNITION` (*Dependencies* 3).

Outcomes:

- **Location denied:** Start doesn't happen. A small inline row where Start is, `guidance.background.permission.deniedTitle` with `guidance.background.openSettings`, never a sheet (iOS `UIApplication.openSettingsURLString`; Android `ACTION_APPLICATION_DETAILS_SETTINGS`). Preview still works.
- **Still approximate:** Start doesn't happen; the same inline row with `guidance.background.permission.preciseTitle` and Open settings. Kilometre-wide fixes can't be matched to a road.
- **Notifications denied (Android):** guidance starts with no notice of its own. The service still runs; its notification lives only in the task manager.
- **Motion denied:** guidance starts; dead reckoning falls back to the coast speed, as it does on devices without the sensors.
- **"Allow Once" (iOS) / "Only this time" (Android)** covers the whole guidance session: iOS counts a running background location session as in use, and Android keeps a one-time grant while a foreground service started from a visible activity runs.

### Losing permission mid-route

| Change | iOS | Android |
|---|---|---|
| Location set to Never / permission revoked | `locationManagerDidChangeAuthorization` fires; location stops. Guidance pauses with the banner headline `guidance.background.locationOff` + `.locationOffHint` and Open settings; the Live Activity shows the same. Re-granted within 30 min, it resumes through `joinPlan`; otherwise guidance ends. | The system kills the process (revoking any runtime permission does). The service and its notification go with it; next launch offers to resume (*Termination and relaunch*), re-running the permission flow. |
| Precise turned off | Fixes go coarse; fix gating treats them as nudges and the signal-lost chip shows. On return to the foreground, ask for temporary full accuracy again. | As revoked (process killed). |
| Location turned off system-wide | As Never. | `LocationAvailability.isLocationAvailable` false and `PROVIDERS_CHANGED_ACTION`: the same Location off pause as iOS; the service stays, its notification says Location off; ends after 30 min. |
| Notifications revoked (Android) | — | Process killed, as above. |
| Live Activities turned off (iOS) | The activity ends; guidance continues. | — |

### Returning to the app

On `scenePhase == .active` / `Lifecycle.Event.ON_START`:

1. Read the store's current progress (the engine never stopped) and **jump** the camera to the following frame without animation, so it doesn't fly from where you were when you left.
2. Repaint the route line's travelled gradient and the deck overlay once, then resume per-frame drawing and the 250 ms poll.
3. Drop queued prompts older than their age (`speech-delivery.ts` already does).
4. If guidance ended while away (auto-end after arrival, or 15 min at a leg end), show what End would have shown: the destination's place page, or the trip page.
5. If precision or permission changed, run the matching step of the permission flow.

### iOS

- **Background mode:** `UIBackgroundModes` `location` and `audio` in `project.yml`. Location stays **When In Use**: during guidance only, set `allowsBackgroundLocationUpdates = true` and `pausesLocationUpdatesAutomatically = false` on the guidance service's `CLLocationManager`, and back to `false` / default on stop. [Handling location updates in the background](https://developer.apple.com/documentation/corelocation/handling-location-updates-in-the-background), [`allowsBackgroundLocationUpdates`](https://developer.apple.com/documentation/corelocation/cllocationmanager/allowsbackgroundlocationupdates), [`UIBackgroundModes`](https://developer.apple.com/documentation/bundleresources/information-property-list/uibackgroundmodes).
- **Sessions:** at start, hold a [`CLServiceSession(authorization: .whenInUse, fullAccuracyPurposeKey: "Guidance")`](https://developer.apple.com/documentation/corelocation/clservicesession) and a [`CLBackgroundActivitySession`](https://developer.apple.com/documentation/corelocation/clbackgroundactivitysession); `invalidate()` both on stop. The background activity session is what shows the **blue location indicator** in the status bar while the app is out of the foreground; for a When In Use app it can't be hidden, and shouldn't be. Tapping it returns to the app.
- **Why not "Always":** nothing in 14e–14g needs location before guidance starts or after it ends; every location use here sits inside a session the user started on screen. The apps do ask for Always now, for location history ([18d](18d-location-recording.md)) and sharing after the app is closed ([20](20-lookout.md) 20e), through one shared flow that guidance never triggers. Guidance doesn't depend on the grant. Geofenced reminders ("Leave now") or silently resuming guidance after a force quit would be new uses of it, each needing its own spec and a line in that flow's explainer.
- **Speech:** the session in *Components* (`.playback`, mode `.voicePrompt`, options `.duckOthers, .interruptSpokenAudioAndMixWithOthers`): music ducks, spoken audio (podcasts, audiobooks) pauses. Activate it just before each prompt and `setActive(false, options: .notifyOthersOnDeactivation)` after, so other audio comes back between prompts. `AVSpeechSynthesizer.usesApplicationAudioSession = true`. The `audio` mode is needed because activating a session from the background fails without it; never play silence to stay alive. Skip activation entirely in Silent. On `AVAudioSession.interruptionNotification` (a call), don't play; queued prompts age out. [`voicePrompt`](https://developer.apple.com/documentation/avfaudio/avaudiosession/mode-swift.struct/voiceprompt), [`interruptSpokenAudioAndMixWithOthers`](https://developer.apple.com/documentation/avfaudio/avaudiosession/categoryoptions-swift.struct/interruptspokenaudioandmixwithothers).
- **Live Activity** (ActivityKit, updated locally, no push): a widget extension target `ParchmentWidgets` with an `ActivityConfiguration`, `NSSupportsLiveActivities = YES` on the app. [Displaying live data with Live Activities](https://developer.apple.com/documentation/activitykit/displaying-live-data-with-live-activities), HIG: [Live Activities](https://developer.apple.com/design/human-interface-guidelines/live-activities).
  - **Attributes** `GuidanceActivityAttributes` (shared by both targets): destination name, travel mode. **Content state:** maneuver icon id (kind, modifier, roundabout exit), distance to it in metres, road, status (`navigating | rerouting | offRoute | away | signalLost | locationOff | arrived`), arrival `Date`, remaining distance. Well under the 4 KB limit. The widget formats with the shared `bannerDistance` and the shared string catalogue, so its text matches the banner.
  - **Lock screen:** maneuver icon, distance large, road under it; arrival time and remaining time on the trailing side (`guidance.background.eta`). A non-navigating status replaces the maneuver with the banner's headline (`guidance.banner.*`, `guidance.background.locationOff`).
  - **Dynamic Island:** compact leading the maneuver icon, compact trailing the distance; minimal the maneuver icon; expanded adds the road (centre), the arrival time (trailing) and two buttons (bottom).
  - **Buttons:** End (`guidance.exitShort`) and Mute / Unmute (`guidance.background.mute` / `.unmute`, toggling this mode's sound between Silent and its previous value), as `Button(intent:)` with `LiveActivityIntent`s that run in the app's process. Tapping elsewhere opens `/navigate` (`widgetURL`).
  - **Updates:** `activity.update(ActivityContent(state:staleDate:))` only when the rendered content changes (a new maneuver, the distance crossing a `bannerDistance` step, a status change, the arrival minute), at most once a second, and at least every 60 s with `staleDate` 2 min ahead. A stale activity reads `guidance.background.stale`.
  - **End:** End → `end(dismissalPolicy: .immediate)`; final arrival → an Arrived state, `.after(.now + 120 s)`. If `ActivityAuthorizationInfo().areActivitiesEnabled` is false, guidance runs without one.
- **Termination and relaunch:**
  - A **guidance snapshot** (trip, leg, completed legs, the current route with spliced reroutes, sound mode, start time, Live Activity id) is written to the app's storage on start, reroute and leg change, and deleted on stop.
  - **Force quit** (swiped away in the app switcher): Core Location, audio and the app stop; this can't be prevented and isn't worked around. The Live Activity remains until it goes stale, then reads `guidance.background.stale`. On the next launch, end any activity not matching a live session (`Activity<GuidanceActivityAttributes>.activities`), and if the snapshot is under 30 min old and not arrived, show a return-bar-style offer `guidance.background.resume` ("Continue to {place}"), tap to resume through `joinPlan`, swipe to discard.
  - **System termination** while the background activity session was held: Core Location may relaunch the app in the background. In `application(_:didFinishLaunchingWithOptions:)`, before returning, recreate both sessions and the location updates, restore guidance from the snapshot silently and reattach the Live Activity by id. If the app isn't relaunched, the next launch offers to resume as above.

### Android

- **Foreground service** `GuidanceService` with `android:foregroundServiceType="location"`, started in the Start tap with `startForegroundService` and promoted at once with `ServiceCompat.startForeground(…, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)`; `stopForeground(STOP_FOREGROUND_REMOVE)` and `stopSelf()` on stop. Manifest: `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_LOCATION` (required since targeting 14). The service only keeps the app-scoped engine alive and owns the notification; it holds no guidance logic. [Foreground service types: location](https://developer.android.com/develop/background-work/services/fgs/service-types).
- **No `mediaPlayback` type.** FGS types gate restricted APIs and declare purpose; a process already in the foreground-service state can play speech without one, and Play requires every declared type to be justified in the Play Console. Playing navigation prompts is part of the location service's purpose.
- **Doesn't need `ACCESS_BACKGROUND_LOCATION`.** A location-type service started while the activity is visible keeps the while-in-use grant for as long as it runs. Background location is for access with no foreground service, or one started from the background. The manifest declares it for 18d and 20e, which ask for it in their shared flow and cover it in the Play declaration. Guidance never requests it. [Request location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions), [Play: location permissions](https://support.google.com/googleplay/android-developer/answer/9799150).
- **Starting from the background is forbidden** (Android 12+, [restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)), and Android 14+ throws `SecurityException` from `startForeground` with type `location` when the permission isn't held. Android 15 removed the `SYSTEM_ALERT_WINDOW` loophole and blocks some types from `BOOT_COMPLETED` ([Android 15 behaviour changes](https://developer.android.com/about/versions/15/behavior-changes-15)). None of these bite as long as the service starts only in the Start tap. Catch `ForegroundServiceStartNotAllowedException` and `SecurityException` anyway: guidance then runs foreground-only, with a chip `guidance.background.unavailable`.
- **Service lifetime:** `START_NOT_STICKY` (a sticky restart would come from the background, where a while-in-use grant gives no location), and `android:stopWithTask="false"` so swiping the app out of Recents keeps guiding; the notification's End stops it. If the process dies anyway, the next launch offers to resume from the same guidance snapshot as iOS (30 min, `guidance.background.resume`).
- **Notification:** channel `guidance` (`guidance.background.channel.name` / `.description`), `IMPORTANCE_LOW`, no sound; `setOngoing(true)`, `setOnlyAlertOnce(true)`, `setCategory(CATEGORY_NAVIGATION)`, `setVisibility(VISIBILITY_PUBLIC)` so it shows on the lock screen.
  - **Content,** mirroring the banner: large icon the maneuver glyph rendered to a bitmap; title the distance (`bannerDistance` + `guidance.units.*`); text the road; sub-text `guidance.background.eta` and the remaining time. Statuses replace title and text with the banner's headline and hint.
  - **Actions:** End (`guidance.exitShort`) and Mute / Unmute (`guidance.background.mute` / `.unmute`), as `PendingIntent`s (`FLAG_IMMUTABLE`) to the service; tapping the body opens `/navigate`.
  - **Android 16:** promote it to a **Live Update**: `setRequestPromotedOngoing(true)` with `POST_PROMOTED_NOTIFICATIONS` in the manifest, `Notification.ProgressStyle` with progress as travelled over total distance and points at leg and segment changes, and `setShortCriticalText` with the distance for the status-bar chip. Falls back to the plain notification when `canPostPromotedNotifications()` is false. [Live Updates](https://developer.android.com/develop/ui/views/notifications/live-update).
  - **Updates** on the same rule as iOS (on change, at most once a second), well under the system's per-app notification rate limit. On Android 14+ the user can swipe it away; the service keeps running and the next update re-posts it.
- **Speech:** `AudioFocusRequest` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` and `AudioAttributes` `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` / `CONTENT_TYPE_SPEECH`, requested before each prompt and abandoned after; the system ducks other audio. `TextToSpeech.setAudioAttributes` with the same attributes. A failed focus request (a call) skips the prompt; it ages out of the queue. [Audio focus](https://developer.android.com/media/optimize/audio-focus).
- **Doze and battery optimisation:** a process in the foreground-service state keeps network access and sensor events under Doze and App Standby, and a moving phone doesn't enter deep Doze. Don't use `AlarmManager` or WorkManager for guidance timing, don't take a wake lock (fixes wake the CPU; the 1 s ticker is best-effort), and don't ask for `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (the service is the sanctioned route). When `PowerManager.getLocationPowerSaveMode()` turns GPS off with the screen off, show `guidance.background.batterySaver` once per session. Some OEM battery managers still kill foreground services; that's a device-checklist item, not something to work around. [Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby).
- **Play Console:** declare the `location` foreground service type with its user-facing reason and a short video of guidance with the screen off ([foreground service requirements](https://support.google.com/googleplay/android-developer/answer/13392821)).

### Later: CarPlay and Android Auto (14h)

Specced in [14h](14h-carplay-android-auto.md). The car screens read this session: the same app-scoped engine, the same background location and audio session, and on iOS 26 the same Live Activity, which the system also shows in CarPlay.

## Data

| Call | Auth | Used for |
|---|---|---|
| `POST /directions/reroute` | Optional; premium adds comfort hazards. 60/min (the directions limit) | Rerouting and joining |
| `POST /speech` | Signed in, 60/min per user | Voice audio |
| `GET /speech` | Signed in | Voice catalogue |
| `GET` / `PUT /users/me/preferences` | Signed in | `navigation.guidance` and `.speech` (11b) |

Background guidance adds no server calls: the Live Activity and the notification are updated locally, never by push.

## Copy

`guidance.*` has 622 keys; this phase uses: `guidance.start`, `.exit`, `.exitShort`, `.waitingForLocation`, `.resume`, `.signalLost`, `guidance.banner.*`, `guidance.arrival.*`, `guidance.menu.{title, back, close, show, hide, steps}`, `guidance.sound.*`, `guidance.camera.*`, `guidance.units.*`, `guidance.preview.*`, `guidance.handoff.*`, `guidance.settings.*`, `guidance.voice.*` (spoken phrases, 89 keys), and `directions.goTo`. All exist in both locales; port the spoken phrase builder (`phrases.ts`) so the apps assemble prompts from the same keys.

Background guidance also uses `guidance.background.*` and `systemPermissions.*`, which don't exist yet (*Dependencies* 6).

## Components

### iOS

- **Immersive layout:** the map fills the screen; the banner and summary are glass cards (`.glassEffect(.regular, in: .rect(cornerRadius:))`), the map buttons a `GlassEffectContainer` column. The summary sheet is a `.sheet` with `.presentationDetents([.height(120), .medium])`, `.interactiveDismissDisabled()`, `.presentationBackgroundInteraction(.enabled)`. HIG: [Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials).
- **Location:** a `CLLocationManager` (or `CLLocationUpdate.liveUpdates(.automotiveNavigation / .fitness / .otherNavigation)`) owned by the guidance service, distinct from the map's puck; `CMMotionManager` for device motion, `CMPedometer`, `CMAltimeter` for pressure.
- **Speech:** `AVAudioSession` category `.playback`, mode `.voicePrompt`, options `.duckOthers, .interruptSpokenAudioAndMixWithOthers`, active only around each prompt; `AVSpeechSynthesizer` with the chosen `AVSpeechSynthesisVoice` (`DeviceVoices`, `VoiceSelection`), server audio through `AVAudioPlayer`. Haptics with `UIImpactFeedbackGenerator` on urgent prompts, in the foreground only.
- **Screen:** `UIApplication.shared.isIdleTimerDisabled = true` while the guidance view is visible; locking the phone hands over to the background session.
- **Background:** `GuidanceBackgroundSession` (`CLServiceSession`, `CLBackgroundActivitySession`, background updates on), `GuidanceLiveActivity` (requests, updates and ends the activity), and the `ParchmentWidgets` extension with `GuidanceLiveActivityWidget`. See *Background guidance → iOS*.
- **Return bar:** a glass capsule over the map, above the dashboard sheet.

### Android

- **Immersive layout:** `Surface` cards with tonal elevation for the banner and summary, M3 Expressive [FAB menu](https://m3.material.io/components/fab-menu/overview)-sized icon buttons for the map controls, and a `BottomSheetScaffold` with `sheetPeekHeight = 120.dp`, `skipHiddenState`. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Location:** `FusedLocationProviderClient.requestLocationUpdates` with `Priority.PRIORITY_HIGH_ACCURACY` and the cadence as the interval; `SensorManager` rotation vector and step detector; pressure sensor when present.
- **Speech:** `AudioFocusRequest` with `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` and `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`, held only around each prompt; `TextToSpeech` with the chosen `Voice` (`setVoice`), server audio through `MediaPlayer`. Haptics through `HapticFeedbackConstants` on urgent prompts, in the foreground only.
- **Screen:** `FLAG_KEEP_SCREEN_ON` on the window while the guidance view is visible.
- **Background:** `GuidanceService` (the location foreground service) and `GuidanceNotification` (builds the navigation notification and its Live Update form). See *Background guidance → Android*.

## Dependencies

1. **04b P7–P8** (engine route overlay: `setDeckRoute`, `setDeckRouteTravelled`, laid-route events; `deckStandOn` for the puck's lift) for the deck overlay: done in the native fork at terrain.27/28. The engine also raises and clips the bridge labels itself, so the apps never call `setSymbolClip` for bridges.
2. **`line-rounded-corner-distance`, `line-gradient`, `line-offset`** in the native fork: done (FORK.md). `line-elevation-profile` is done on iOS only.
3. **Motion permission:** iOS `NSMotionUsageDescription` in `project.yml` (new, text from `systemPermissions.motion`). Android `ACTIVITY_RECOGNITION` for the step detector (new, runtime permission).
4. **Web i18n:** `guidance.settings.speechFallback` says "browser", so the apps don't use it. Done: the picker strings under `guidance.settings.voice.*` (qualities, online, automaticUses, automaticOnline, getMore, getMoreDescription, getMoreSteps, numbered).
5. **Fixtures:** `nav-routes.ts` ported to each app's test resources by the export script. For simulator and emulator runs, the script also writes timestamped `.gpx` files from `route-drive.ts` + `fix-model.ts` for each fixture route (a drive, a walk, a ride, a wrong turn via `synthesizeDetour`, and a tunnel dropout), since none are committed on the web.
6. **Web i18n for background guidance** (a later web change, per [00b](00b-i18n.md); the apps hard-code none of it). Add to `en-US.json` and `es-ES.json`:
   - **iOS usage strings** (exported into a generated `InfoPlist.xcstrings`; the export script needs a key → `Info.plist` key map for this):
     - `systemPermissions.location` → `NSLocationWhenInUseUsageDescription`. Replaces today's hard-coded "Parchment shows where you are on the map."; it must now also say guidance keeps using location with the screen off, since iOS shows this text in the prompt.
     - `systemPermissions.preciseLocation.guidance` → `NSLocationTemporaryUsageDescriptionDictionary` › `Guidance`
     - `systemPermissions.motion` → `NSMotionUsageDescription`
   - **In-app:**
     - `guidance.background.permission.{title, body, notification, continue}`: Android's explainer, being removed there too
     - `guidance.background.permission.{deniedTitle, deniedBody, preciseTitle, preciseBody, notificationsOff}`
     - `guidance.background.openSettings`
     - `guidance.background.{locationOff, locationOffHint}`: the banner and lock-screen status
     - `guidance.background.{eta, stale, resume, unavailable, batterySaver}`
     - `guidance.background.{mute, unmute}`: Live Activity and notification actions
     - `guidance.background.channel.{name, description}`: the Android notification channel
7. **iOS project:** `UIBackgroundModes` (`location`, `audio`), `NSSupportsLiveActivities`, the `ParchmentWidgets` widget extension target, and an app group only if the extension needs shared storage (local updates don't).
8. **Android manifest:** `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS`, and the `GuidanceService` declaration with `foregroundServiceType="location"` and `stopWithTask="false"`.

## Acceptance checks

Use the dev simulator (debug builds, a `--simulate <fixture>` launch argument replaying a fixture's fixes at 1–16×, as the web's `GuidanceDevTools` does; gate the route and code to debug, per CLAUDE.md's dev-only rule).

1. **Start vs Preview.** Near the trip's start: Start. 2 km away: Preview. No fix: Start.
2. **Preview.** Next / Previous step through every turn with the camera flying to each; Overview fits the route.
3. **Drive fixture.** The banner counts down "500 ft → 400 ft…", speaks prepare / approach / now at the right distances, shows "Then" for close pairs, and arrives with the panel; guidance ends 8 s later on the place page.
4. **Wrong turn fixture.** Off route after the strikes, "Rerouting…", a new line, back on guidance, with one reroute prompt.
5. **Tunnel fixture.** Signal lost → the chip, the puck coasts and stops at most 15 m past the next turn; recovers on the next good fix.
6. **Start away.** Starting 3 km from a drive's start joins it with a reroute; on foot 10 km away shows Away with Preview route.
7. **Sound.** Alerts only on a walk speaks only arrival and reroute; Silent speaks nothing; the sound button cycles and is remembered per mode.
8. **Voice.** With a natural device voice installed, Automatic speaks it with no `POST /speech` (works in airplane mode). With only basic voices, or a server voice picked and the server down, prompts fall back to the device voice within 1.5 s for a "now" prompt.
9. **Camera.** A pan frees the camera and it resumes after 10 s; Overview stays until Resume; Low Power Mode drops 3D.
10. **Away from guidance.** Going to a place page shows the return bar with the next turn; tapping returns; guidance keeps announcing.
11. **Walk → drive → walk** shows "Get in your car" then "Park" handoffs.
12. **Unit tests** pass every ported `lib/guidance` suite listed above with the web's fixtures, and `bannerDistance`, `hasArrived`, `start-eligibility`, `leg-navigation`, `timelineY`, `stretchAt`, `isPastEntry` and `stripX`.
13. **Live timeline.** On a walk → drive → walk leg, pulling the sheet up shows the strip with its progress dot and the timeline from the current leg: that leg open with "{distance} left", the current street highlighted with its progress bar, and the vehicle on the rail between that street's dot and the next. Show completed brings back the finished walk at half strength. On a transit leg while riding, the ride's stops are open, the passed ones faded and the last reached in bold, and the vehicle moves between stop dots.
14. **The sheet doesn't move the map.** Following a drive, pull the sheet up and down and open the menu: the puck and the maneuver stay where they were on screen, with no jump at either end. End guidance: the map's padding follows the content sheet again.

### Background, on the simulator and emulator

The in-app `--simulate` replay feeds the engine directly and bypasses the OS location pipeline, so these checks drive location from outside the app with the exported `.gpx` files (*Dependencies* 5): on iOS an Xcode scheme location (GPX) or `xcrun simctl location booted start --speed=<m/s> <waypoints>`; on Android the emulator's Extended controls → Location → Routes, playing the GPX at 1–4×.

15. **Screen off.** Start the drive, lock the simulator (⌘L) / press the emulator's power button. Prompts keep speaking at the right distances, the wrong-turn GPX reroutes with one prompt, and arrival speaks and ends guidance 8 s later.
16. **Other app.** Start, go Home, open Settings. Same as 13; on return the camera jumps to the current position with no fly-in and the travelled line is up to date.
17. **Live Activity** (iPhone simulator with a Dynamic Island): the lock screen and the compact, minimal and expanded island show the next maneuver, distance and arrival time, matching the banner; Mute silences the next prompt; End ends guidance and the activity.
18. **Notification** (emulator API 34 and 36): the guidance notification shows the maneuver icon, distance, road and arrival time; Mute and End work; on API 36 it's promoted with the status-bar chip. `adb shell dumpsys activity services app.parchment` shows the service with type `location` only while guidance runs.
19. **Permission flow.** On a fresh install, Start shows only the system prompts still undecided (and notifications on Android 13+), with no sheet of the app's own, and guidance starts. With location denied, guidance doesn't start and an inline row with Open Settings appears where Start is; it goes once location is back on. Choosing approximate shows the same row for precise location.
20. **No background permission asked.** On a fresh install, starting guidance never shows an Always / "Allow all the time" prompt. Settings shows the app's location as While using until the user turns on location history or sharing. A device that already granted Always guides the same way.
21. **Doze** (emulator): during the drive with the screen off, `adb shell dumpsys battery unplug && adb shell dumpsys deviceidle force-idle`. Fixes keep arriving, prompts speak and a reroute succeeds over the network.
22. **Revoked mid-route** (emulator): `adb shell pm revoke app.parchment android.permission.ACCESS_FINE_LOCATION` kills the process and removes the notification; relaunching within 30 min offers "Continue to {place}", which re-asks and resumes. Turning location off in quick settings shows Location off in the banner and notification instead.
23. **Swipe from Recents** (emulator): guidance keeps speaking and the notification stays; End from the notification stops both.
24. **Force quit** (iOS simulator): the Live Activity goes stale within 2 min and reads the stale copy; relaunching ends it and offers to resume.
25. **Stop cleans up.** After End, Done or the auto-end: no location indicator, no activity or notification, no audio session or focus held, and `allowsBackgroundLocationUpdates` is false.

### Background, on a device

- [ ] A 20-minute drive with the phone locked in a mount: every turn spoken on time, reroutes work, arrival detected.
- [ ] A walk with the phone in a pocket and a ride with it in a bag: prompts on time, no false signal-lost.
- [ ] iOS: the blue location indicator shows while away from the app and disappears on End; tapping it returns to guidance.
- [ ] Music (Apple Music / Spotify / YouTube Music) ducks for each prompt and recovers after; a podcast pauses and resumes.
- [ ] Prompts over Bluetooth car audio and wired headphones.
- [ ] A phone call during a prompt: nothing plays over the call; guidance continues after.
- [ ] Low Power Mode / Battery Saver on: guidance still runs in the background. Android: with Battery Saver set to turn GPS off when the screen is off, the hint shows.
- [ ] Battery: the ported battery run (`web/src/dev/battery`, 20 min) drains less with the screen off than with the guidance view on screen; record both in the ticket.
- [ ] Android on a Samsung and a Pixel (OEM battery managers): the service survives 20 minutes screen-off.
- [ ] iOS: turning location to Never in Settings mid-route shows Location off; turning it back on within 30 min resumes.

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
| `light-guidance-timeline-drive` | menu expanded on a walk → drive → walk leg, driving, the current leg open |
| `dark-guidance-timeline-drive` | as above, dark |
| `light-guidance-timeline-walk` | menu expanded on the closing walk, Show completed on |
| `light-guidance-timeline-transit` | riding, the ride's stops open (14g) |
| `dark-guidance-timeline-transit` | as above, dark |
| `light-guidance-sheet-peek` / `light-guidance-sheet-open` | the same moment of a drive with the sheet at peek and pulled up: the puck in the same place |
| `light-guidance-steps` | steps panel |
| `light-guidance-return-bar` | the return bar over a place page |
| `light-route-preview-step` | preview on step 3 |
| `light-trip-location-off` | the inline Location is off row under Start |
| `light-guidance-live-activity` | iOS lock screen, drive, 300 ft before a right turn |
| `light-guidance-island-expanded` | iOS Dynamic Island expanded, same point |
| `light-guidance-notification` | Android notification shade, same point (API 36: the Live Update) |
| `light-guidance-location-off` | Location off banner |

## Platform differences

- **Tablet layout (both):** the web picks its dash layout by window width (≥ 768 px); the apps by size class: regular width on iPad, medium or expanded on Android, in either orientation. Built in 24e.
- **Location puck (both):** until 14f, the platform's own course-mode puck, not the web's marker.
- **Android: the web's marker.** In guidance a view over the map (`NavigationMarker`, like iOS's annotation view) draws `UserLocationMarker.vue`'s navigation mode, tilted to the pitch and lifted onto decks: the 46 dp disc (white r20, vehicle colour r16.5, the arrow in `inkOn`), laid on the map and turned to `FacingService` (the web's `facing.service.ts` over `FacingFilter`: route bearing, a fresh course, and the compass for walkers and dawdling cyclists, which also pulls the camera). An unknown facing cross-fades in 0.3 s to the 20 dp dot; estimated shows the arrow desaturated at 55 % with a 72 dp halo breathing over 3 s. It never touches the style: a GeoJSON source set every frame re-ran the engine's style sync each time and starved the main thread. The guidance camera's per-frame jumps count as one move that rests 250 ms after the last (`GuidedMove`), so camera-rest work (saving the camera, transit and search refreshes, building shading) doesn't run every frame. Outside guidance the location component wears the 14 dp primary dot, its ring pulsing 3 times, and the compass beam fanned by accuracy (`beamSpread`), hidden until there's a heading. The compass is the rotation vector sensor, corrected to true north with `GeomagneticField`, with its accuracy estimate or status; it runs only while the dot shows or guidance runs, and in the background only while guiding. Shots: `light-location-dot`, `light-location-dot-pulse`, `light-guidance-marker-moving`, `dark-guidance-marker-moving`, `light-guidance-marker-estimated`, `light-guidance-marker-walking-stopped`. The no-heading dot isn't shot, because the emulator always reports a compass.
- **Speech session (both):** prompts duck other audio through the platform's voice-prompt session; the web can't.
- **Voice (both):** the apps speak on the device where they can; the web defaults to the server voice. iOS can't open the voice downloads page, so it explains the steps; Android opens the engine's download screen.
- **iOS: the app's own neural voice.** Android's Speech Services by Google already ships local neural voices, so Android uses those; iOS's natural voices need a manual download, so iOS downloads Kokoro (*On-device voice*). The Automatic order differs accordingly: iOS neural > premium > server > enhanced > compact; Android natural device voice > server > basic.
- **Background guidance (both):** the apps keep guiding with the screen off; the web stops when its tab is hidden (*Background guidance*).
- **Lock-screen card:** a Live Activity with Dynamic Island on iOS; a navigation notification on Android, promoted to a Live Update on Android 16. Both show the same content and offer End and Mute.
- **The indicator users see:** iOS shows the blue location indicator only while the app is away from the foreground; Android shows the notification for the whole session, because a foreground service must have one.
- **Swiping the app away:** iOS stops everything (the system's rule); Android keeps guiding until End. Both offer to resume for 30 min after guidance was cut short.
- **iOS: Maps' guidance look.** The banner is a deep-green rounded card (a fixed green, darker in dark mode) with the arrow, the distance in 42 pt and the road in 22 pt, and Then as a darker strip under it. The map buttons are a glass column of circular buttons; the road name a glass capsule; signal lost an orange-tinted glass chip under the banner. The sheet's peek holds only the summary (or the arrival panel); the options (Steps, Map view, Map faces, Sound) appear when it is pulled up. End is a red prominent capsule ([HIG: Maps](https://developer.apple.com/design/human-interface-guidelines/maps)).
- **iOS: Start on the trip page** is a full-width green prominent capsule ("Go to {place}"), Preview a bordered one, under the trip's times.
- **iOS: leaving guidance keeps the screens under it.** `/navigate` and `/navigate/preview` cover the content sheet without clearing it, so back and the return bar go to the page you left. The return bar is a 56 pt green capsule at the top of the map. After the app was cut short mid-leg the same bar reads "Continue to {place}" and is swiped away to discard.
- **iOS: the Live Activity's text is formatted in the app** (the distance with `bannerDistance` and the unit word, the road, the headline) and sent in its content state, so the widget only lays out strings; End and Mute are `LiveActivityIntent`s run in the app's process. Tapping it opens `parchment:///navigate`, a URL scheme the app now registers.
- **iOS: the map is cleared while guiding,** as Maps does: symbol layers other than place names, road names and shields, and water names are hidden from Start to End (POIs, stations, bike share, pins). The web keeps them.
- **iOS: the camera button** shows a cube for 3D, and the heading-up and north-up symbols for the flat views, instead of the text "3D".
- **iOS: the follow camera** sets the map's content inset from `CameraFrame.topInset` and a bottom inset of the sheet's peek plus 60 pt, which keeps the puck clear of the road-name pill. Low Power Mode maps to the extreme budget (no 3D). Walkers' and dawdling cyclists' camera turns with the compass (`FacingFilter` fed by `CLHeading` and the phone's tilt from device motion), as the web's `facing.service.ts`; the course puck itself still follows the course.
- **iOS: the location marker is the web's** `UserLocationMarker.vue`, replacing the system puck.
  - **Dot:** outside guidance, the location dot (`UserLocationDotView`) draws the 14 pt dot, the 40 pt ring pulsing three times, and the compass beam. The beam is map-aligned, widened by compass accuracy, hidden without a heading, and redrawn only past 1° or 0.02 spread.
  - **Arrow:** while guiding with the arrow, `NavigationMarkerView` is laid on the map at the engine's puck and turned to the facing bearing, the same per-frame sample the camera uses (`FRAME_SEC`). Without a heading it fades to the 20 pt dot. While estimating, it's the 55 % desaturated arrow in the breathing 72 pt halo.
  - **Heading:** the dot's compass comes from the map's own location manager while it shows, so it stops in the background.
  - **Decks:** the arrow rides a bridge deck as the web's `setMarkerLift` does: the same `deckLift(at: puck.s)` the 3D vehicle and camera use, turned into points by `DeckLift.pixels` (`liftPixels`: metres ÷ metres per point × sin pitch) and set as the annotation's `centerOffset`. Seen on the Freedom Drive bridge (`light-guidance-arrow-on-deck`), with shadows off: with them on, the simulator crashed in the engine's object shadow pass (`RenderObjectLayer::drawCast`), unrelated to the arrow.
- **iOS: decks.** `GuidanceDeckRoute` lays the session's route with `setDeckRoute:forIdentifier:@"guidance"` (the drawn line, its route distances, the drawn offset and `DeckLift.bridgeSpans` as riding spans), sets the segment colours and travelled metres as the line repaints, and clears all three when the session ends. `-mapView:didLayDeckRoute:spans:` turns those stretches of the flat line transparent. The puck's lift is `DeckLift.profile` sampled every 5 m along the riding spans, `max(0, deckStandOn − terrain)`, rebuilt 400 ms after `-mapViewDidChangeDecks:`. Checked on a fixture drive over the Freedom Drive bridge across I-77, light and dark.
- **iOS: the route through buildings** draws at half strength, as on the web: `lineOcclusionOpacity` 0.5 on `guidance-route` and `guidance-route-case`, set before the layers are added (engine terrain.30).
- **iOS: the camera rides the deck with the puck,** as the web's `liftCenter` does: `FollowCamera` springs the deck lift (0.5 s, zero under 0.5 m) into `CameraFrame.lift`, and each frame turns off `centerClampedToGround` and calls `setCenterAltitudeKeepingView(terrain + lift)` before setting the camera; the clamp comes back when the lift drops to zero or the route clears. The engine ignores altitude changes under 1 m, so the centre climbs in 1 m steps where the web's is continuous; at street zoom that is about a point on screen.
- **iOS: nothing in the style changes per frame.** The arrow is an annotation view, the route's travelled grey moves with the 4 Hz tick, and your transit vehicles glide at 15 Hz while guiding (30 Hz otherwise), skipping ticks that moved nothing. As on Android, the camera's per-frame jumps count as one move that rests 250 ms after the last (`GuidedMove`), so shading, transit sweeps, the search refresh and camera saving don't run every frame. The camera writes its gesture state only when following resumes, so the guidance screen and sheet re-render at the tick, not the frame rate. `GuidanceTapTests` checks that sheet taps answer within 3 s during a simulated drive.
- **iOS: driving GPS cadence** relaxes to 3 s while cruising (`GpsCadence`, the same rule as Android). Core Location has no interval, so it is a `distanceFilter` of speed × 3 s (at least 10 m), back to none near a maneuver; the web stays at 1 s because it can't set an interval. Accepted as parity.
- **iOS: no explainer.** Start asks the system directly. When location is off or approximate, a 44 pt row under Start (and under Directions' free roam button) says so with an Open Settings button; it clears itself once Settings fixes it.
- **iOS: background session** is `CLServiceSession(authorization: .whenInUse, fullAccuracyPurposeKey: "Guidance")` plus `CLBackgroundActivitySession`, with `allowsBackgroundLocationUpdates` on only while guidance runs; `UIBackgroundModes` `location` and `audio`; no Always request anywhere in 14e.
- **iOS: usage strings** come from the web's `systemPermissions.*` keys, exported to a generated `InfoPlist.xcstrings`; `project.yml` keeps the English text as the base value.
- **iOS: not yet built** in this phase: relaunching in the background after system termination (the snapshot and resume offer are built). `--simulate` replays route-drive fixes through the realistic fix model (correlated error, dropouts, spikes, latency), as the web's simulator does.
- **iOS screenshots** were taken with `xcrun simctl location` driving the fixture route (the OS location pipeline, not the in-app replay), before and after. The design pass moved the sheet's options out of the peek, lifted the puck above the road-name pill, and fixed a crash when the route line had a single colour stop.
- **Android: Google Maps' guidance look.** The banner is a filled primary card (the theme's primary role, so it follows Wallpaper colours) with the 48 dp arrow, the distance in 40 sp bold and the road under it, and Then as a strip under a divider. The map buttons are the app's small FABs; the road name an inverse-surface pill; signal lost, Battery Saver and "Directions stop when you leave the app" are tertiary-container chips under the banner. The sheet is a `BottomSheetScaffold` with a 120 dp peek holding the summary (time left large in the primary colour, arrival · distance, a tonal End) or the arrival panel; pulling it up shows Steps and segmented Map view, Map faces and Sound. In dark the banner and the return bar take `primaryContainer` and `onPrimaryContainer`, so they stay deep at night as Google Maps' do.
- **Android: Start on the trip page** is a filled pill with the navigation icon ("Go to {place}"), Preview a tonal pill with the map icon, under the trip's times.
- **Android: leaving guidance keeps the screens under it.** `/navigate` and `/navigate/preview` sit on top of the stack, so Back returns to the trip page; the trip stays planned behind them. The history is saved state (each route as its web path), so a dark-mode or language change mid-guidance recreates the activity on `/navigate`. End, Done and the notification's End go to the destination's place page after the final arrival, otherwise back to the trip page (reopened from the session when it isn't in the history); a session that ends by itself while away does the same.
- **Android: the return bar** is a full-width 56 dp primary capsule under the status bar, as Google Maps' "return to navigation" bar. While it shows, the map screen's sheets stop below it at full height and the compass and other top controls move down, so it never covers content. After a lost session the resume offer reads "Continue to {place}" in the same place and is swiped away to discard.
- **Android: no explainer.** Start goes straight to the system's location, precise and notification prompts, only those still undecided. When location is off or approximate, a 48 dp row under Start (on the trip page and under Directions' free roam button) says so with Open Settings, and the resume offer turns into the same status; it clears itself when the app returns with location back on. Denied notifications leave guidance running with no notice. No step asks for background location; the manifest declares `ACCESS_BACKGROUND_LOCATION` for 18d's flow.
- **Android: location** comes from the platform's `LocationManager` fused provider (`QUALITY_HIGH_ACCURACY`, the cadence as the interval, no distance filter) rather than Play services' `FusedLocationProviderClient`, so the app doesn't take a Play services dependency.
- **Android: motion** is the accelerometer and gyroscope (and the barometer where present) at game rate in the foreground and normal rate in the background; the pedometer counts steps from the accelerometer as the web's does, so `ACTIVITY_RECOGNITION` isn't requested.
- **Android: the notification** is built by `GuidanceNotification` and posted by `GuidanceService` from the app-scoped store's state, at most once a second when its content changes; its large icon is the maneuver glyph drawn in the system accent colour. On Android 16 it asks to be promoted (`setRequestPromotedOngoing`) with a `ProgressStyle` and the distance as the status-bar chip.
- **Android: the puck** is MapLibre's location component in GPS render mode, fed the engine's position and bearing once a second so it animates between them, drawn as a navigation arrow in the mode's marker colour inside a white outline (a style image named through `gpsName`, with the disc and shadow images blank). The bearing was always right; the stock GPS icon's notched arrow read as pointing backwards, and NORMAL mode draws no course at all. A vehicle chosen for the mode draws as the engine fork's 3D `VehiclePuck` instead, posed every frame.
- **Android: a quieter map.** While `/navigate` shows, for a route or free roam, the basemap's places and transit labels, recent places and saved places stand down (`MapCanvasState.quietBasemap`), as Google Maps thins the map while navigating. The web keeps them.
- **Android: full-screen views report what they cover** with `Modifier.coversMapBottom(canvas)`; the map screen pads the camera by the largest of that and the content sheet. Route preview's card and guidance's sheet use it.
- **Android: the follow camera** places the puck with the map's top and bottom padding from the banner and the sheet's top less 56 dp for the road-name pill, every frame through `moveCamera`, with the springs reset on return to the app so the camera jumps rather than flies. Battery Saver maps to the normal budget (33 ms frames); Android has no extreme level. The compass-driven facing isn't fed yet, so the heading follows the course.
- **Android: a guidance snapshot** stores the trip, the leg, the segments being guided (with every reroute and faster route spliced in, as iOS) and the start time; resuming follows those segments and joins them through `joinPlan`. The web has no snapshot: a reload loses guidance.
- **Android: the deck overlay** lays the guided route over bridge decks (`setDeckRoute("guidance", …)` with the drawn line's route distances, offset and the bridge spans, colours per focus and the travelled metres), hides the flat line along the laid spans, and clears it all when guidance ends. Verified on GL ES over Brooklyn Bridge in light and dark with no GL errors (engine terrain.29). Where buildings stand in front of it, the route draws at half strength (`line-occlusion-opacity` 0.5, terrain.30).
- **Android: the debug simulator takes a script,** `--es simulate-script pause:15-35,deviate:50-70,end:90`: it stops (signal lost, then waiting), drives 80 m off the line (off route and rerouting), and hurries to the destination (arrival).
- **Android: not yet built** in this phase: relaunching guidance from the background after the process dies (the snapshot and resume offer are built), and `--es simulate <m/s>` drives the route's line at a steady speed without fix noise.
- **Android: the camera button** shows the web's icons (box for 3D, navigation for heading up, compass for north up, locate for resume), matching the sound and overview buttons above it. A status-bar scrim keeps the system icons legible over the map.
- **Android screenshots:** before and after, taken with the debug simulator and `adb emu geo fix` through a throwaway proxy. The design-pass states: `light-guidance-waiting`, `light-guidance-rerouting`, `light-guidance-signal-lost`, `light-guidance-arrival`.

- **Both: the live timeline** is each app's trip page timeline with a live mode: `TripTimelineContext.progress` (iOS) and `TripTimelineUi.progress` (Android) carry the current segment, the 5 m offset and the ride being ridden. Every node on the rail reports its centre (`TimelineNodeBounds` / `Modifier.timelineNode`) with the route point it stands for, and `LiveTripTimeline` places `VehicleThumbnail` with `TimelinePosition.y` / `timelineY` once per frame (`TimelineView(.animation)` / `withFrameNanos`) while the menu is open. `LegStretches.at` / `stretchAt` are ported with a test; the web has none.
- **iOS: the timeline lives in the sheet's `.medium` detent** and scrolls with the menu; the sheet keeps its two detents rather than fitting its content. The sheet already framed the camera from the peek (`bottomObstruction`), so opening it moved nothing; checked at the same moment at peek and open (`light-guidance-sheet-peek` / `-open`).
- **Android: the open sheet stops 20 dp under the banner** and its panel scrolls past that, as the web's snap point. Before this, the follow camera and `coversMapBottom` both used the sheet's live top, so pulling it up pushed the puck and the maneuver up the screen; both now use the peek (`coversMapBottom(cap =)`), checked mid-drag.
- **Android: `passedSegments`** is filled in the store's one `reshape`, as the leading run of segments behind the traveller's that the new leg leaves out, which matches each of the web's `reshape(next, passed)` call sites without threading counts through the transit and stop hosts (`GuidanceStoreTest`). iOS passes the count at each call site as the web does.
- **iOS: ride bullets on the strip** start at their boarding point (they were centred 9 pt in, which pushed a wide bullet like 501 over the start dot) and keep clear of the live dot through `TripStrip.badgeLeading`, laid out by `RideBadgeLayout` in `TripBar`, with tests. Rendered before and after in `/tmp/parchment-native/polish/` (`*-ios-*-strip-*`), light and dark, at boarding and mid-ride. Android's strip wasn't checked for the same overlap.
- **Live timeline screenshots** (`/tmp/parchment-native/guidance-timeline/`, real production plans through a no-auth proxy): iOS `light`/`dark-guidance-timeline-drive`, `light-guidance-timeline-transit-riding`, `light`/`dark-guidance-timeline-completed` (waiting at the stop with Show completed on); Android `light`/`dark-guidance-timeline-drive`, `light-guidance-timeline-transit-waiting`, and `light-guidance-sheet-peek` / `-drag` / `-open`. Not shot: Android riding (the debug simulator ends the trip before the run departs, and uiautomator hangs over the animating map).

## Open questions

1. **Background guidance.** Decided: guidance works in the background from 14e, under When In Use / while-in-use permission only, with a Live Activity on iOS and a navigation notification on Android. See *Background guidance*.
2. **Sound mode keyed by raw mode.** `soundModeAt` reads `preferences.sound[modeAt(s)]` without canonicalising, so a `biking` segment ignores the cycling setting and writes `sound.biking`. The apps canonicalise; the web should too.
3. **Preview has no Start.** The only way from preview to guidance is to close it and tap Start again; from guidance's Away state, Preview route stops guidance, so getting back means going back to the trip page.
4. **Geolocation errors are swallowed.** A denied permission or a timeout leaves "Waiting for your location…" forever. The apps show the permission state and a Settings link; the web should too.
5. **Repeated reroute prompts.** A failing reroute is retried every 10 s and speaks "Rerouting" each time.
6. **Driving has no offline reroute.** Walking and cycling fall back to saved areas; driving doesn't.
7. **Arrival clock** uses the wall clock while countdowns use the guidance clock (`GuidanceEta.vue:15`), which diverge under the simulator.
8. **`dash` never passed** to `GuidanceEta` / `FreeRoamSummary`, so the web's dash layout never gets their larger sizes.
9. **Duplicate 8 s auto-end** in `Guidance.vue` and `useBackgroundGuidance.ts`.
10. **`line-rounded-corner-distance` on a LineString.** Both forks document it as rounding polygon rings; on the guidance route (a line) it likely does nothing. Confirm, and drop it or extend the fork.
11. **CarPlay / Android Auto** aren't on the web. Specced as [14h](14h-carplay-android-auto.md) on top of the background session.
12. **Directions asks for location before guidance can.** Decided: Directions keeps asking on open; guidance has no explainer of its own, so Start only runs what's still undecided.
13. **Off route is slow on a clean wrong turn.** Fixed on the web, iOS and (to port) Android. The wrong turn itself was flagged within about 30 m; the slow part was the reroute that followed. A new route starting behind the traveller kept its match at the start, where the departure grace forgave every fix until the offset passed `departureReach`. The grace now holds only while the traveller isn't heading away from the start (the offset stays within `max(accuracyMargin, accuracy)` of its closest), so the second flag comes within about 55 m.
14. **iOS neural voice delivery.** The model comes from Hugging Face through FluidAudio's downloader. The intended delivery is an Apple-hosted asset pack (Background Assets, iOS 26) holding the compiled `.mlmodelc` layout, set to download on Wi-Fi after install; it needs App Store Connect setup and a copy into the writable `neural-voices/` folder, since FluidAudio writes caches beside the models.
15. **iOS neural voice on a phone.** Timings are from an M-series Mac; FluidAudio marks the v3 pipeline as unvalidated on physical iOS. Check render time, memory and background playback on an iPhone 15-class device, and have guidance call `SpeechService.prepare` for the next announcement so prompts render before they're due.
16. **Interstate numbers.** Kokoro reads "I-485" as "I four hundred eighty five", on the server as on the device. Announcements should spell road refs the way people say them ("I four eighty-five") before they reach any voice.
