# 14g · Transit guidance

Guidance through a transit trip: walking to the stop with a countdown to the bus, waiting with where the bus is, riding with the stops left and when to get off, finding your way through a station, and what to do when you miss it. Last of seven Directions phases ([14](14-directions.md)); needs [14c](14c-transit-trips.md) and [14e](14e-guidance.md).

It clones:

- `components/guidance/transit/`: `TransitApproach.vue`, `ApproachRace.vue`, `TransitStageCard.vue`, `AfterRide.vue`, `RunPicker.vue`, `MissedRecovery.vue`, `VehicleQuestion.vue`, `StationStepCard.vue`; `LiveTripTimeline.vue`; the transit paths of `InstructionCard.vue` (`findAnotherWay`, `catchNextRun`) and `GuidanceReturnBar.vue` (the ride)
- `composables/guidance/`: `useRunChoices`, `useMissedRecovery`, `useVehicleSwitch`, `useBetterItinerary`
- `services/guidance/vehicle-candidates.service.ts`, `reroute.service.ts` (transit itineraries)
- `lib/guidance/`: `transit-progress`, `transit-stage-text`, `transit-announcement`, `vehicle-approach`, `vehicle-switch`, `ride-estimator`, `aboard`, `alight-watch`, `after-ride`, `run-choices`, `missed-recovery`, `better-itinerary`, `station-guide`, `station-progress`, `station-steps`, `line-sequence`, `timeline-position`, `pedometer`

## Scope

1. **Approach:** walking to the stop (`TransitApproach`): the countdown to departure, whether you'll make it (the 14c reachability word), and the later runs. `ApproachRace`: a timeline from +10 to −5 min with the spare-time zones and your walk at your run pace (`guidance.transit.*`, `directions.advice.race.label`).
2. **Waiting** (`TransitStageCard`): the countdown and where the vehicle is now (`vehicle-approach.ts`).
3. **Which vehicle you boarded** (`useVehicleSwitch`, `lib/guidance/vehicle-switch.ts`): `GET /transit/boarding-candidates?stopId&stops&departure&arrival&routes&directionId&earliest&latest` every 30 s, every 15 s while waiting or just after a miss; when unsure, ask (`VehicleQuestion`, `guidance.transit.*`); give up after 15 min.
4. **Riding:** stops left, the next stop, the get-off alert (`alight-watch.ts`), and after getting off what's next (`AfterRide`). The GPS cadence drops to 5 s while riding with more than one stop and 800 m left (`gps-cadence.ts`).
5. **Station steps** (`StationStepCard`, `station-guide.ts`, `station-progress.ts`): the in-station steps one at a time, advanced by Next or by the pedometer and, for climbs, the barometer.
6. **Run picker** (`RunPicker`, `useRunChoices`): up to 8 runs, including getting off early and walking.
7. **Missed** (`MissedRecovery`, `lib/guidance/missed-recovery.ts`): pending; retimed (the same line's next run taken automatically, `GET /transit/departures`); or choose. **Find another way** replans from your position to the end in `multi` and replaces the route with `/directions?…`.
8. **Better itinerary** (`useBetterItinerary`, `lib/guidance/better-itinerary.ts`): for a transit-only remainder, every 120 s `POST /directions/` with `selectedMode: transit`; offer one that gains at least 3 min and 10 %, with a 12 s countdown; never while riding, missed or recovering. Takes precedence over faster-route offers (14f).
9. **Live timeline** in the menu (`LiveTripTimeline`) for legs with more than one segment: 14e's full live timeline (*Guidance view → Live timeline*). For a ride it adds: the ride's stops open by themselves once the riding stage starts, faded up to the last stop reached, that stop in medium weight, the traveller's vehicle pinned between stop dots by `rideStops` distances (folded stops pin to the fold), and a ride behind the traveller shown with every stop passed. Waiting at the stop keeps the ride as planned, with the traveller at its boarding stop.
10. **Return bar** while riding shows the line's bullet and the stage text.
11. **Transit announcements** (`transit-announcement.ts`): boarding, stops left, get off, missed, vehicle question, station step.

## In the background

Transit guidance runs on 14e's background session; this matters most while riding, when the phone is usually in a pocket.

- **Keeps running:** the stage machine, boarding-candidate and departure polling, the get-off alert, missed detection with automatic retiming, and the transit announcements. The get-off prompt is urgent: with the phone locked it also posts a time-sensitive alert (iOS Live Activity `AlertConfiguration`; Android a heads-up on a high-importance `guidance-alerts` channel).
- **Lock-screen card:** the Live Activity / notification shows the stage instead of a maneuver: the line's bullet and the stage text, the departure countdown while walking or waiting, the stops left while riding.
- **Waits for the app:** the run picker, the vehicle question, Find another way and better-itinerary offers. A pending choice is spoken and shown on the card; its countdown doesn't run until you're back. Station steps advance on the pedometer and barometer in the background too.

## Underground rides

Both apps share the ride estimator (`RideEstimator` in `:core` and ParchmentKit). Off GPS it carries the timetable forward, snaps to a station on a sensed stop, and waits short of the next station until one is sensed. On top of the web's version (see [the research brief](../research/location-accuracy.md#subway-underground)):

- **Live delays aboard.** The boarded run's `calls` from `GET /transit/boarding-candidates` (polled every 30 s aboard) retime the estimate with `retime(calls, known, now)`. Each stop takes the delay predicted for it, or one interpolated by distance between two predictions. A train due later at the next stop leaves this one that much later. The estimate stays where its last sensed anchor put it and gives way to the feed's timing as that anchor ages (time constant 300 s). A stop in the leg's `known` list with no call, still ahead of a later call, is one the run passes through: no dwell matches it, and the estimate doesn't wait short of it.
- **Holds between stations.** A stop sensed sooner than 70 % of the scheduled run from the last station departure (sensed, else from the timetable) is a hold, not a station (`MIN_RUN_SHARE`, after SubwayPS). It still needs 12 s still between at least 3 s of movement on each side.
- **The feed's stop report.** A vehicle position with `stopId` and `status` (`STOPPED_AT`, `INCOMING_AT`, `IN_TRANSIT_TO`) places the ride by stop, up to 90 s old. Stopped at a stop puts the rider there. In transit to a stop keeps the estimate between it and the stop before, undoes a station matched since that report, and stops a later stop being matched by a dwell that began before it. A position marked `estimated` (the NYC subway, interpolated by Barrelman) is never used as a coordinate fix.
- **Motion with the screen off.** iOS reads device motion at 50 Hz in every state, stamped with Core Motion's own timestamps. Android asks for 50 Hz in front and 25 Hz behind (stillness needs 10 samples in 1.5 s; `SENSOR_DELAY_NORMAL` gives 5 Hz), batched up to 1 s by the sensor hub, stamped from `event.timestamp`. While riding a subway, rail or tram line, or once the estimate is off GPS, Android holds a partial wake lock (`RideWakeLock`, renewed hourly) so samples and the guidance tick keep coming; it is released when the ride ends. iOS needs none: the background location session keeps the app running.
- **Ride traces.** Debug builds record every ride as JSON lines (`RideTraceRecorder`): the stops, the start, every motion sample and each tick's observation and calls. Android writes `files/ride-traces/`, iOS `Documents/ride-traces/`, the latest 10 kept. `replayRide` / `RideTrace.replay()` runs one back through the stillness detector and the estimator as the app does. `RideReplayTest` and `RideReplayTests` replay synthetic rides on both platforms: station stops, a signal hold, an express held at a station it skips, a late train, surfacing at an outdoor station, and the feed undoing a held train taken for a station. Each platform also reads a trace the other wrote.

## Data

| Call | Auth |
|---|---|
| `GET /transit/boarding-candidates` (a candidate's `position` may carry `stopId`, `status` and `estimated`) | Optional, 300/min |
| `GET /transit/departures` | Optional, 300/min |
| `POST /directions/` (transit only) | Optional |
| `POST /directions/reroute` (walks between choices) | Optional |

## Copy

`guidance.transit.*` (66), `guidance.recovery.*` (9), `guidance.itinerary.*` (3), `guidance.voice.*` (the transit phrases), and `directions.advice.status.*`, `directions.advice.race.label`, `directions.goTo`, `directions.currentLocation`.

## Dependencies

1. **14c** (advice, reachability, departures, rebooking) and **14e** (engine, voice, layout).
2. **Transit feature** for vehicles on the map and bullets.
3. **Web i18n:** `guidance.background.alertChannel.{name, description}` for the Android alerts channel, added with 14e's background keys.
4. **Barometer:** `CMAltimeter` on iOS; `Sensor.TYPE_PRESSURE` on Android when present. The web never gets pressure (`position-source.ts` sets none), so its climb detection falls back to the pedometer; the apps use both.

## Acceptance checks

Using the simulator's transit scenarios (the web's `dev/guidance/miss-scenarios.ts` and `vehicle-scenarios.ts`, ported to debug builds):

1. Walking to the stop shows the countdown and "Hurry" as the margin shrinks; the race view shows the walk against the departure.
2. Boarding the planned run moves to riding with stops left; the wrong line triggers the vehicle question.
3. Missing the train retimes to the same line's next run automatically and announces it; with no later run, Find another way opens Directions from here.
4. A station transfer steps through the in-station steps, advancing on walking.
5. A better itinerary 5 min faster is offered with a 12 s countdown and taken on tap.
6. Unit tests port every `lib/guidance` transit file with the web's cases.

## Screenshots

| Name | State |
|---|---|
| `light-guidance-transit-approach` | walking to the stop, race view |
| `light-guidance-transit-waiting` | waiting, vehicle 2 stops away |
| `light-guidance-transit-riding` | riding, 3 stops left |
| `dark-guidance-transit-riding` | as above, dark |
| `light-guidance-transit-station` | a station step |
| `light-guidance-transit-missed` | missed, retimed |
| `light-guidance-timeline-transit` | riding, menu expanded: the ride's stops open with the passed ones faded (14e's shot) |

## Platform differences

- **iOS: status.** Built:
  - the race view (1): walking to the stop, a glass card under the turn banner with the departure, the reach word and the timeline from 10 min early to 5 min late;
  - where the booked vehicle is while waiting (2), and which run you boarded from `GET /transit/boarding-candidates`, with the question when it can't tell (3);
  - the stages from the planned stop times, with their prompts, once per stage;
  - the ride estimate, the get-off watch with I got off, and the 5 s riding cadence (4);
  - the get-off alert: a warning haptic in the foreground, and an `AlertConfiguration` update on the Live Activity when the phone is locked;
  - what's next after getting off;
  - missed recovery (7): the line's next run taken automatically, a sooner plan offered beside it, Next run on the missed card, and Find another way;
  - better itineraries (8);
  - the stage on the lock-screen card and in the return bar (10).

  Every transit library is ported with the web's tests (`TransitProgress`, `TransitStageText`, `TransitAnnouncement`, `VehicleApproach`, `VehicleSwitch`, `RideEstimator`, `Aboard`, `AlightWatch`, `AfterRide`, `RunChoices`, `MissedRecovery`, `BetterItinerary`, `StationGuide`, `StationProgress`, with `LineSequence` folded into `TransitStageText`).

  - station steps (5): the walk through a station one step at a time in the banner's place, the stage card shrinking to the line and countdown under it; advanced by Next, by steps counted from Core Motion's device motion (50 Hz, in the web's `devicemotion` frame) and, on climbs, by `CMAltimeter` pressure. Turn prompts and rerouting pause while it shows, as on the web;
  - the run picker (6): the race view's header and the waiting card's "From {stop} · time" row open the runs from `GET /transit/boarding-candidates`, refreshed every 30 s, as 52 pt rows (bullet, how soon or when you'd get there, the reach word, a tick on the booked run); the race view's header lists the next two after the booked run;
  - the live timeline (9): the leg's timeline at the top of the menu for legs with more than one segment, with the traveller's dot riding the rail between each leg card's top and bottom by distance along the route.

  - getting off early (6): when only a walk follows the ride, runs that leave the route before the planned stop are listed with "Get there 5:44 PM" and "5:23 PM · {stop} + 13 min walk" once the walk from that stop comes back from `POST /directions/reroute`, and taking one ends the ride there and walks on (`Reroute.alightEarly`);
  - the station's own level names (5): a step leading to a level the venue's signs name (`indoor_venues` `level_names`, read from the loaded indoor tiles at the walk's start) says that name, as "LL" at 42 St–Port Authority, else "Down 1 level";
  - the ride's stops as anchors on the live timeline (9): each stop row pins the traveller's dot, folded stops pin to the fold, as the web's `data-stop` nodes.
- **iOS: riding cadence.** Core Location takes no update interval, so `GpsCadence`'s longer intervals become a distance filter of the distance covered in one interval at the current speed (at least 10 m); every second is no filter. Driving cruise relaxes the same way.
- **iOS: retiming** keeps the route and progress: a run moved by the feed, a boarding caught early or late, or the next run after a miss changes the leg's times and trips in place (`TimelineSegment.ride`, then `TripRebooking.cascade`), without re-laying the route.
- **iOS: recovery and the vehicle question** are glass cards under the stage card, rows 44 pt: Finding the next way with a spinner; "Next Blue in 6m" with the arrival and how much later; "From {stop}, take the Gold" with a green Switch; or up to 3 plans to pick from, and Other routes. The question lists the likely runs as bullet, time and headsign, then None of these.
- **iOS: the stage card** takes the turn banner's place while waiting, riding or past the plan. It is the banner's green card, turning amber once it's time to get off or the plan has slipped. While waiting it shows the line's bullet → where it's heading, "Departs in 3m" large, and "From {stop} · 7:32 AM". Riding, "Get off at {stop}" is large, with "Next: {stop}" and "4 stops · 17m", then a divider and what follows ("Then walk 4 min to {place}"). Missed shows "The Blue has left" or "You passed {stop}" with an Another route capsule. Walking to the stop keeps the turn banner, with a glass chip "Departs in 3m · {stop}" under it. The road-name pill hides aboard. Riding, the divider row ends with an I got off capsule, and a signal-bars glyph beside the stops count marks a position estimated from the timetable. Waiting, a fourth line with the vehicle's glyph says "0.3 mi away" or "At the stop" from a position under 2 min old.
- **iOS screenshots, leftovers pass** (real production plans through the no-auth proxy): `light-guidance-transit-runs-early`, `dark-guidance-transit-runs-early`, `light-guidance-transit-runs-early-es` (the proxy adds one boarding candidate built from the plan's own stops that stops two short), `light-guidance-transit-early-taken`, `light-guidance-transit-station-level` (a real NYC plan into 42 St–Port Authority, LL), `light-guidance-transit-timeline` (the menu opened to a large detent for the shot only). The fixes: run rows let the bullet and the spare-time word keep their size and the detail wrap to 2 lines; a walk card's hazard chip inside the guidance menu's list collapsed to a tall empty capsule and now stays on one line.
- **iOS: Find another way** stops guidance, sets From to Current location and To to the leg's end, selects All and opens Directions.
- **iOS: better itinerary offer** uses the faster-route card ("Arrive 5m sooner", "Take the Gold", a green Switch and a 12 s ring). It pauses in the background like the other offers, and it shows in place of a faster-route offer.
- **iOS: entrance and door signs** (the `Fixture dots`, `Fixtures` and `Indoor fixtures` layers) stay hidden with the rest of the decluttered map while guiding, and come back for a station step (`GuidanceDeclutter`), as on Android and the web. A sign the indoor setting hides stays hidden. Not seen on the simulator: it needs a plan with a station walk.
- **iOS: the vehicle question** is shot as `light-guidance-vehicle-question` (see 15d, *iOS as built*).
- **iOS: a station step shares the banner's card** with the waiting line under a divider (the line, where it's heading and the countdown), as the web's `InstructionCard` stacks them.
- **iOS screenshots** of the design pass, on real production plans (the LYNX Blue Line, route 501, from 7th St Station) passed through a proxy without auth: `light-guidance-transit-waiting`, `light-guidance-transit-runs`, `light-guidance-transit-station`, `light-guidance-transit-riding` (with I got off), `light-guidance-transit-missed` (the next-run recovery card), `dark-guidance-transit-waiting`, `dark-guidance-transit-riding` and `light-guidance-transit-riding-es`; the race view (light, dark, and late), with before shots. Production can't be asked for some states, so the proxy nudges the real plan: the run moved to leave soon (missed, hurry), a station walk added to the ride (station steps), and boarding candidates built from the plan for those runs. The vehicle question wasn't reached in a shot: it needs two candidate runs the feed can't tell apart at boarding. The fix: the run picker's bullets were clipped to "…" and grey (the feed sends no colour), so they now take the booked line's colours; the booked row is no longer dimmed; the race view's header lists later runs instead of the stop; the compact stage card keeps its countdown on one line.
- **Android: status.** Built: the stages and their prompts; the race view; where the vehicle is; which vehicle you boarded, with the question; the ride estimate and get-off watch with "I got off" and what's next; the 5 s riding cadence; station steps on Next, the pedometer and the barometer; the run picker; retiming onto the same line's next run, and Find another way; better itineraries; the live timeline; the stage on the notification and the get-off heads-up. Debug builds stage states with `--es transit-scenario missed|station|vehicle|itinerary`.
- **Android: the stage card** takes the banner's place while waiting, riding or past the plan: a filled primary card (tertiary once it's time to get off or the plan has slipped). Waiting adds a "From {stop} · 7:32 AM" row that opens the other runs and "{distance} away" or "At the stop". Riding shows "Next: {stop}" and "4 stops · 17m", then what follows and an outlined "I got off". The road-name pill hides aboard.
- **Android: walking to the stop** keeps the turn banner with a card under it: the bullet, "in 4m, 9m 14m", the reach word, and the race track. The track matches the web's: full width from 10 min early to 5 late, one gradient over the web's light and dark zone colours, a departure tick, a 14 dp primary marker with a white border and a primary/25 ring moving over 0.7 s, the spare-time label clamped above it, and the clock ticks below. Tapping the card lists the runs inline.
- **Android: missed** retimes onto the line's next run as one row ("Next 16 in 9m", "arrive 3:00 PM (+13 min)") with Other routes beside it, or offers a clearly sooner plan or a list to choose from. Find another way works as on iOS.
- **Android: station steps** show as a filled primary card: the step icon, the floor change, the step, "2/4 · 30 m to go", and Next or Done.
- **Android: better itinerary offer** uses the faster-route card ("Arrive 5m sooner", "Take the Gold", Switch, a 12 s ring) and shows in its place; the ring runs only while the app is open.
- **Both: the live timeline** is the trip page's timeline in its live mode (14e). It replaced Android's compact rail list and iOS's planned-only timeline with a dot, which didn't show each leg's steps, the current street, the passed stops or the completed rows.
- **Android: entrance and door signs** (`Fixture dots`, `Fixtures`, `Indoor fixtures`) hide while guiding and come back for a station step, where they mark the way. The web shows them throughout; this is a change for it to follow.
- **Android: notification** shows the line's bullet and the stage text. The get-off prompt is a heads-up on the high-importance "Get-off alerts" channel (`guidance.background.alertChannel.*`), posted only when the app isn't in front.
- **Android screenshots:** earlier set (`light-guidance-transit-riding`, `dark-guidance-transit-riding`). This pass: `light-guidance-transit-approach`, `dark-guidance-transit-approach`, `light-guidance-transit-missed` (with before shots), on real LYNX plans from production. Then, on the LYNX 501 from uptown to Scaleybark: `light-guidance-transit-waiting` (the stop and time now wrap to two lines rather than cutting the time), `light-guidance-transit-vehicle` (the vehicle question, from `--es transit-scenario vehicle`), `light-guidance-transit-timeline` (the live timeline in the menu), `light-guidance-transit-notification` (now on a default-importance silent channel, so it sits at the top of the shade expanded with End and Mute instead of folded under Silent), and `light-guidance-transit-getoff` (the get-off heads-up in the tertiary banner). Not shot: a station step, which needs a rail plan with an entrance walk.

## Open questions

1. **`AT_STOP_METERS`** is 60 in `TransitStageCard.vue` and 40 in `transit-progress.ts`. Which is right? The apps use the lib's 40 until decided.
2. **Station steps without indoor maps** draw no floor context on the map; they wait for Indoor maps for that.
