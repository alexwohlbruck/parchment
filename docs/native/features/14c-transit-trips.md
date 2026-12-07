# 14c · Live transit trips

A transit trip changes by the minute. This phase makes Directions and the trip page say what to do now: "Leave in 4 min", "Hurry", "Run", "Missed"; shows the departures you could take instead and moves the trip when you pick one; marks live and late runs; and adds the station guidance, entrances, alerts and boarding hint the planner sends. Third of seven Directions phases ([14](14-directions.md)); needs [14b](14b-trip-detail.md) and the Transit feature's departures and alerts.

It clones:

- in `views/directions/TripDetail.vue`: `loadDepartures`, `boardWindow`, `pickDeparture` / `chooseDeparture`, the first-load and missed-run auto-pick, `loadAlerts` and `legAlerts`, the advice and switched note, and `tripFocusStore.setLegTripIds`
- `components/directions/AdviceStatusLine.vue`, `CrossoverTip.vue`, and the advice line in `TripMeta.vue`
- `components/transit/trip/`: `TransitLegCard.vue` (live parts), `StationGuidanceRows.vue`, `StationWalkSteps.vue`, `TransferChip.vue`, `BoardingHint.vue`
- `components/transit/departures/DepartureBoard.vue`, `RealtimeIndicator.vue`
- `composables/directions/useTripAdvice.ts` (`useTripAdvice`, `useTripListAdvice`), `composables/transit/useTransitClock.ts`
- `lib/directions/`: `trip-advice.ts`, `trip-advice-status.ts`, `trip-rebooking.ts`, `depCountdown` in `trip-display.ts`, `entrancePhrase`
- `lib/transit/`: `departure-board.ts`, `transit-reachability.ts`, `run-tracking.ts`
- on the map: the in-station walks layer in `trip-group.ts`

## Scope

**In this phase:**

1. The advice line under transit trips in Directions, and the crossover tip.
2. Keeping a leave-now list fresh: re-plan every 20 s while urgent, 60 s otherwise; drop missed trips.
3. On the trip page: the advice line, "no live times" and "may not run" in the hero, the departure board per transit leg, picking another run, the automatic move off a missed run, and the note that says so.
4. Live delay on the get-on row; "Only 2 min to make this change".
5. Station guidance: transfer chips, steps through the station, entrances and exits, the boarding-position hint.
6. Service alerts and detours on each transit leg.
7. In-station walks on the map, by floor.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Highlighting your vehicle on the map (`tripFocusStore.setLegTripIds`) and dimming the rest of the network | Transit (Portolan) | Portolan draws vehicles and the network |
| Station-step focus on the map (`useStationStepFocus`) inside indoor venues | Indoor maps | The floor filter needs the indoor level state |
| Guidance through the trip | 14g | |

## Advice (`lib/directions/trip-advice.ts`, `trip-advice-status.ts`)

Computed on the device from the trip's `departureProfile` (`runs[{ leaveBy, departAt, arriveAt, live, minTransferSlackSec, tightestTransferAt }]`, `plannedRunIndex`, `validUntil`). No extra request. Re-evaluated every 10 s (`useTransitClock(10_000)`). Port both files with `trip-advice.test.ts` and `useTripAdvice.test.ts`, with an injectable clock.

| Kind | Word | Detail (page header) |
|---|---|---|
| `by` | `status.leaveIn` ("Leave in {minutes} min"); `short.leave` under 1 min; `status.leaveAt` ("Leave at {time}") for a plan more than 20 min ahead | — |
| `frequent` | `status.every` ("Every {minutes} min") | — |
| `leave` | `short.leave` | spare, then `status.next` |
| `hurry` | `short.hurry`, amber | spare, then next |
| `run` | `short.run`, orange | spare, then next |
| `missed` | `short.missed`, or `short.tooFar` when it can't be reached; muted with a circle-slash | `status.nextAt` |
| `gone` | `status.gone`, muted with an icon | `status.finding` |

All keys under `directions.advice.`. **Spare:** `status.spare` / `spareNone`, or when late `status.short` / `shortWalking` (when running would make it).

**Constants:** `LEAVE_LEAD_MIN` 5, `COSTLY_MISS_COST_MIN` 8, `QUIET_MISS_COST_MIN` 4 (below this it's `frequent`), `TIGHT_TRANSFER_SEC` 120, `SAME_ARRIVAL_SEC` 60, `FUTURE_PLAN_MIN` 20, `RUN_MATCH_SEC` 60, `STEADY_HEADWAY_SPREAD_SEC` 90, `HEADWAY_SAMPLE` 3, `CROSSOVER_MARGIN_SEC` 60, default buffer 2 min.

**Reachability** (`transit-reachability.ts`, port with its test): lead < 0 → `departed`; lead < walk → `run` when lead × run factor ≥ walk, else `unreachable`; lead < walk + buffer → `hurry`; else `ok`. Run factor is 1.8 (`RUN_PACE_FACTOR`), and none for wheelchair users, a walking speed below the default, or a fix worse than 100 m.

**Walk left** (`remainingAccessWalkSec`): with a fix of 150 m or better, the straight distance to the stop × 1.3 at the plan's pace clamped to 0.7–2.2 m/s (default 1.35); otherwise from the schedule. Never more than the planned walk.

### In Directions

- **Advice line** under each transit trip's row text (`AdviceStatusLine`, card form).
- **Crossover tip** above the list when another mode beats the best transit trip after a time: `directions.advice.crossover` ("{mode} is faster if you leave after {time}"), with that mode's icon in its colour, on a muted rounded row.
- **Freshness** (`useTripListAdvice`), only for leave-now searches while the app is in the foreground: re-plan quietly every 20 s while any trip is `hurry`, `run`, `leave`, `missed` or `gone` or the profile is past `validUntil`, else every 60 s. Missed and gone trips leave the list at once (unless all would) and the search re-plans, at most once per 10 s.

### On the trip page

- **Advice line** under the hero's times, with the boarding run being the board's current run and the walk left (above).
- **Hero additions:** ` · ` `directions.advice.status.scheduled` ("no live times") when the boarded run is from the timetable; ` · ` `status.mayNotRun` in amber when it may not run.

## Departure board (`DepartureBoard.vue`, `lib/transit/departure-board.ts`)

Per transit leg with more than one departure, inside its card.

- **Fetch** every 30 s: `GET /transit/departures?lat&lng&radius=50&n=60&time=<ISO>` at the boarding stop, `time` = the earliest of the leg's start, now and the floor, minus 30 min. Keep the leg's line(s) and direction: by `directionId`, else by headsign when that leaves at least two. Group by departure minute.
- **Window:** the last 8 departed runs, then upcoming runs, at least 12 or through the planned run + 1. On first load, scroll to the first catchable chip.
- **Chip** (78 pt wide, horizontal scroll with edge fades):
  - the bullet, a pulsing live dot when the time is a prediction, and an alert badge when a run-specific alert applies
  - the countdown (`depCountdown`): "Nm ago", "departed" (≥ 60 min ago), "now", "N min", "Hh Mm"
  - a footnote, first that applies: `short.cancelled` (red, countdown struck through), `short.mayNotRun` (amber), `short.tooFar`, `short.missed`, `short.run`, `short.hurry`; else the struck scheduled time and the live time, red when ≥ 60 s late, sky blue when ≥ 60 s early
  - the planned run has a border in the line colour
- **"May not run"** (`run-tracking.ts`): a run that isn't tracked live while a later run of the same line is.

### Picking a run (`trip-rebooking.ts`)

Tapping another chip moves the trip to that run, by schedule arithmetic, with no re-plan (`applyDepartureChange`; port with its test):

- **First boarding:** everything before it shifts by the same amount.
- **Later boarding:** the walk before absorbs the change in its wait; you can't board earlier than that wait allows.
- **After it:** walks restart from the previous arrival, and each later transit leg rolls to its line's earliest catchable run, from the cached board or `GET /transit/departures` with `n=20`, never a cancelled run.
- Changes under 1 s are ignored; then start, end and duration are recomputed. The board dims while it works.
- **Copy, don't mutate.** The web edits the trip in place (see *Open questions*); the apps replace the trip in the store with the changed copy.

### Automatic moves

- **First load:** the first transit leg moves to the earliest catchable run (`ok`, `hurry` or `run`), then to the latest run with the same arrival (within 60 s).
- **Each tick:** when the current run has `departed` and you don't seem aboard (more than 400 m from both the stop and the trip's start), or it's `unreachable` and you didn't pick it, move to the next best run and show the note under the hero: `directions.advice.switched.missed` ("Moved to the {line} at {time}; the {from} has left") or `.tooFar`, on a muted pill with a refresh icon.
- **No fix:** the apps don't treat "no fix" as "not aboard" (see *Open questions*).

## Transit leg card, live parts (`TransitLegCard.vue`)

Adds to 14b's card:

- **Live indicator** (`RealtimeIndicator`) on the get-on row when the run has real-time data, with "N min late/early" when the delay is ≥ 60 s (`DELAY_NOTICE_SEC`). Hard-coded on the web; see *Dependencies*.
- **Boarding hint** (`BoardingHint.vue`): a five-car diagram with the car to board highlighted and `directions.station.boardToward` ("Board near the {section}") or `waitWalk`, with `for.exit` / `for.transfer`, or "saves {duration}".
- **Leg alerts:** alerts not scoped to one run and in effect now, by relevance, as rows; one expands at a time into the full card. Fetched per transit leg: `GET /transit/alerts` for the leg (its trip ids plus the board's) and for the route (detours), merged (`withRouteDetours`).
- Above the card, amber: `directions.advice.tightChangeHere` ("Only {minutes} min to make this change") when the slack after the walk between rides is under 120 s (`tightChanges`).

## Station guidance (`StationGuidanceRows.vue`, `TransferChip.vue`, `StationWalkSteps.vue`)

From `transitDetails` (`StationGuidance`: `transfer`, `entrance`, `exit`, `boardingPosition`) and `segment.stationEntrance` / `streetTransfer`:

- **Entrance / exit row** on the walk into or out of a station: `directions.entrance.enterAt` / `exitAt` / `enterToward`, with an elevator, log-in or log-out icon (`entrancePhrase`).
- **Transfer chip:** `directions.station.transfer.<crossPlatform|inStation|passageway|reenter>`, "≈ duration", `viaStreet`, and `reentryFree` / `reentryPaid` / `reentryUnknown`.
- **Through the station:** `directions.station.insideStation` with `directions.station.steps` (plural), level changes `levelUp` / `levelDown`.

### In-station walks on the map

Walks inside a station replace the street walking segment they stand for (`replacedTransferWalks`):

| Id | Paint |
|---|---|
| source `trip-<id>-station-walks` | `FeatureCollection` from `stationWalkFeatures()`, a `level` per run |
| `trip-<id>-station-walk-case` | walking case colour, width 6, opacity 0.35 × op, cap butt |
| `trip-<id>-station-walk` | walking colour, width 4, `line-dasharray [1.4, 1]`, opacity op |

No slot (on top). `op` is 0.3 for a run on another floor than the indoor level shown, else 1. Until indoor maps land, `op` is always 1.

## Data

| Call | Auth | Used for |
|---|---|---|
| `POST /directions/` | As 14 | Quiet re-plans |
| `GET /transit/departures?lat&lng&radius&n&time` | Optional, 300/min | The board, rolling later legs |
| `GET /transit/alerts?feedId&routeIds&stopIds&tripIds` | Optional, 300/min | Leg alerts and detours |

Alerts are cached by the Transit feature's alerts store with its TTL.

## Copy

All exist in both locales except where noted.

| Key | English |
|---|---|
| `directions.advice.short.*` | Leave now / May not run / Hurry / Missed / Canceled / Too late / Run |
| `directions.advice.status.*` | Leave in {minutes} min / Leave at {time} / Every {minutes} min / None you can catch / {minutes} min to spare / under 1 min to spare / {minutes} min late / {minutes} min late if you walk / next {minutes} min later / next at {time} / finding a later one / {minutes} min to change / no live times / may not run |
| `directions.advice.crossover` / `.modes.*` | {mode} is faster if you leave after {time} / Cycling, Walking, … |
| `directions.advice.switched.missed` / `.tooFar` | Moved to the {line} at {time}; the {from} has left / … is out of reach |
| `directions.advice.tightChangeHere` | Only {minutes} min to make this change |
| `directions.entrance.*`, `directions.station.*` | entrances, transfers, station steps, boarding hints |

## Components

### iOS

- **Board:** a horizontal `ScrollView` of chips with `.scrollPosition(id:)` to land on the first catchable one, edge fades with `.mask`. Chips are buttons; the planned one `.accessibilityAddTraits(.isSelected)`.
- **Clock:** a `TimelineView(.periodic(from:by: 10))` for advice; the 30 s board refresh is a `.task` loop cancelled with the view and paused in the background (`scenePhase`).
- **Live dot:** a pulsing `Circle` with `.symbolEffect`-style opacity animation, off under Reduce Motion.

### Android

- **Board:** a `LazyRow` with `rememberLazyListState().animateScrollToItem` to the first catchable chip, fades with `drawWithContent` gradients.
- **Clock:** a `produceState` ticking every 10 s; the 30 s refresh is a `LaunchedEffect` loop under `repeatOnLifecycle(STARTED)`.

## Dependencies

1. **Transit feature:** `RouteBullet`, the departures service, the alerts store and `ServiceAlertRow` / `ServiceAlertCard`.
2. **Web i18n:** keys for the chip countdown and tooltips (`trip-display.ts`, `departure-board.ts`), "N min late/early" (`RealtimeIndicator.vue`, `departure-board.ts`), and "Switch to the {name} at {label}". Done: `directions.departure.now` / `departed` / `minutes` / `hours` / `hoursMinutes` (and `general.timeAgo.minutesAgo`), `directions.departure.late` / `early` via `delayPhrase` in `transit-departures.ts`, and `directions.departure.title.<state>` with `{line}` and `{time}`. `depCountdown` now also returns `now`.
3. **Location:** when-in-use only, for the walk left and the aboard check.

## Acceptance checks

With an injected clock and recorded fixtures for departures and the trip:

1. A bus 9 min away with a 4 min walk shows "Leave in 3 min" (buffer 2) in the list and on the page; at 2 min to the bus it's "Run" with "1 min late if you walk"; after it leaves, "Missed · next at 10:42".
2. A leave-now list re-plans every 60 s, every 20 s once a trip says Hurry, and drops a missed trip at once.
3. The board shows recent and upcoming runs with the planned one outlined; tapping a later run moves every time on the page and the strip, and later legs roll to catchable runs.
4. Opening a trip whose planned run has left (and you're far from the stop) moves it to the next run and shows "Moved to the 7 at 10:42; the 7 has left".
5. A cancelled run is struck through and never picked automatically.
6. A late run shows "4 min late" and the struck scheduled time.
7. A subway transfer shows the transfer chip, the steps, and "Board near the front".
8. An active alert on the line shows under the leg and expands.
9. Unit tests port `trip-advice`, `trip-advice-status`, `transit-reachability`, `trip-rebooking`, `departure-board`, `run-tracking` and `depCountdown`.

## Screenshots

| Name | State |
|---|---|
| `light-directions-advice` | A → C transit list with advice lines and the crossover tip |
| `light-trip-transit-board` | trip page, board scrolled to the planned run |
| `dark-trip-transit-board` | as above, dark |
| `light-trip-transit-switched` | after an automatic move, the note under the hero |
| `light-trip-transit-station` | a transfer with station guidance and the boarding hint |
| `light-trip-transit-alert` | a leg alert expanded |

## Platform differences

- **Background (both):** the web keeps refreshing departures every 30 s in a hidden tab. The apps pause the board refresh and the list re-plans in the background and refresh on return.
- **iOS: Maps' trip idioms.** The advice is a line under each result's text and under the trip page's times, its word in amber for Hurry, orange for Run and a likely miss, secondary with `circle.slash` for Missed; the crossover tip is a rounded secondary row above the list with the mode's icon in its colour. The board is a horizontal `ScrollView` of 78 pt chips with `.scrollPosition(id:)` landing on the first catchable run, edge fades by `.mask`, a pulsing live dot that holds still under Reduce Motion, and the planned run outlined in the line's colour and marked `.isSelected` ([HIG: Maps](https://developer.apple.com/design/human-interface-guidelines/maps), [Scroll views](https://developer.apple.com/design/human-interface-guidelines/scroll-views)). Steps through a station sit behind a `DisclosureGroup` with SF Symbols for each step type ([Disclosure controls](https://developer.apple.com/design/human-interface-guidelines/disclosure-controls)); leg alerts reuse 15b's tiers (disruptions as tinted rows that open in place, notices in a line).
- **iOS: a moved trip is a copy** put back in the store (`replaceTrip`) and in the page's stored trip (*Open questions* 2); its calls, the planner object and the snapshot move with it.
- **iOS: no fix is not "not aboard."** A departed run is moved off only when a fix says the rider is more than 400 m from both the stop and the start (*Open questions* 3); an out-of-reach run the rider didn't pick moves as on the web.
- **iOS: the list keeps fresh only while it's on top.** Pushed pages stay mounted, so the 20 s / 60 s re-plans and dropping missed trips run only while Directions is the top page; the web unmounts the list on the trip page.
- **iOS: one set of alerts per leg.** When the feed has alerts for a ride, the planner's own `transitDetails.alerts` aren't listed beside them (*Open questions* in 15, 17).
- **iOS: board runs read `tripId`.** `/transit/departures` sends the run's id as `tripId`, not `trip.id` as `boardRuns` reads, so the web's run alerts never find their chip; the app reads either.
- **iOS: "s" for seconds is the new key `directions.duration.seconds`**, where `formatDurationShort` writes a hard-coded "s".
- **iOS: in-station walks** draw on top in the walking colours and hide the street walks they stand for; every floor is at full opacity until indoor maps.
- **iOS screenshots:** a captured production plan (Trade & Tryon to UNC Charlotte, and Penn Station to Flushing for station guidance) replayed by a throwaway proxy with every time shifted to the minutes before now, and `/transit/departures` fetched from production at the matching original time and shifted the same way; alerts are 15c's fixture. `ParchmentUITests/TransitTripScreenshots` takes `light-directions-advice`, `light-directions-hurry`, `light-trip-transit-board`, `dark-trip-transit-board`, `light-trip-transit-picked`, `light-trip-transit-alert`, `light-trip-transit-station` and `light-trip-transit-switched` (with a fix at the start, so the move reads "out of reach"). No run was live overnight, so the live dot and delay footnote are covered by unit tests and the boarding hint by its test (Penn Station's plan carries no `boardingPosition`).
- **iOS design pass** (parity step 5; before in `/tmp/parchment-native/ios/14c-before/`): a three-glyph line on the leg's rail ("501") drew clipped to the 28 pt rail; it now draws whole over it, as the web's does.
- **Android: Google Maps' trip idioms.** The advice is a line under each result (list and timeline views) and under the trip page's times; Hurry and "may not run" take the scheme's `tertiary`, Run, a likely miss and Cancelled its `error`, Missed and Gone `onSurfaceVariant` with a circle-slash, so Wallpaper colours tint them as 00c asks (the web's amber and orange aren't scheme roles). The crossover tip is a 40 dp `surfaceContainerHigh` row above the list. The board is a `LazyRow` of 78 dp chips on `surfaceContainerHighest`, scrolled to the first catchable run on first load, edge fades by a `DstIn` gradient, the planned run outlined 2 dp in the line's colour and `selected` for TalkBack, the live run with 15b's pulsing `sensors` mark and an early run's time in `tertiary` ([M3: Lists](https://m3.material.io/components/lists/overview), [Carousel](https://m3.material.io/components/carousel/overview)). Station steps open in place under a 40 dp row with a chevron and a Lucide glyph per step; leg alerts reuse 15b's `ServiceAlerts`.
- **Android: a moved trip is a copy** put back in the store (`replaceTrip`) and the page's stored trip; no fix is not "not aboard"; leave-now freshness runs only while Directions is the top page (lower pages aren't composed) and the app is started (`repeatOnLifecycle(STARTED)`), as do the 30 s board refresh and the 10 s advice tick.
- **Android: one set of alerts per leg,** as on iOS: the planner's own alerts hide when the feed has alerts for the ride.
- **Android: in-station walks** draw on top in the walking colours and hide the street walks they stand for; every floor at full opacity until indoor maps.
- **Android screenshots** (`/tmp/parchment-native/android-15c/shots/`): live production plans through the throwaway proxy at about 03:30 local, so every run was hours away and timetabled (Trade & Tryon to UNC Charlotte for the board, Penn Station to Flushing for station guidance); alerts are 15c's fixture. `light-directions-advice`, `light-trip-transit-board`, `dark-trip-transit-board`, `light-trip-transit-picked` (a later run picked; the trip moved to 5:24–6:09) and `light-trip-transit-station`. Not taken: Hurry/Run, the automatic move and its note, a live delay, and the boarding hint, which need runs within minutes or a plan carrying `boardingPosition`; the unit tests cover them.
- **Android design pass** (parity step 5): the first list shot showed no advice in the timeline view, which is the view Directions opened in, so the line now sits under the timeline rows' text as well as the list rows'; the board's chips start at the card's content edge rather than the screen gutter. Light, dark, the picked run and station guidance were shot again and looked at.

## Open questions

1. **Opening a saved or shared trip rebooks it.** The first-load auto-pick moves a `pt` trip to the earliest catchable run from now, so a shared "exact" trip changes on open, and its `savedTripKey` changes, so it shows as unsaved and a new snapshot is made. Should a `pt` / `st` trip open as planned and only offer the board?
2. **Rebooking mutates the trip in place** (`trip-rebooking.ts`, `TripDetail.vue` `chooseDeparture`). The apps copy.
3. **No fix reads as "not aboard."** With no location, `seemsAboard` is false, so the page may move a rider who is on the train to the next run.
4. **The board refresh never pauses,** even with no trip or a hidden tab; alerts are re-requested on every refresh.
5. **A single departure hides the board** (`> 1`), so a leg with one run left shows no countdown at all.
6. **"Canceled" vs "Cancelled":** the chip says Canceled, the tooltip Cancelled.
7. **`pickedRunMs` survives a trip change,** so a pick on one trip can stop the auto-move on the next.
