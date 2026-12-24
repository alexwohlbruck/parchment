# Location accuracy in hard conditions

Research brief, 2026-12-24. Public sources only; no app was decompiled. Code was read at `049aeeea4` (the shared tip of `t3/car-location-fidelity` and `t3/corridor-reroute`), not run or measured on a device. "Not found" below means a web search turned up nothing official, not that it doesn't exist.

## Summary

Parchment already has most of the standard stack: a route-constrained Kalman filter, outlier gating, dead reckoning, and a timetable-based underground ride estimator. The largest gaps are in how that stack behaves with no fixes, not in raw positioning:

1. Android background motion sampling is too slow for stop detection.
2. The driving puck slows to 29 km/h in long tunnels.
3. Live delays don't reach the ride timetable once aboard.
4. A train held between stations can be read as having arrived.

## Ranked recommendations

Effort: S is days, M is one to two weeks, L is longer.

| # | Change | Impact | Effort |
|---|---|---|---|
| 1 | Android: sample motion fast enough underground and with the screen off | High | S |
| 2 | Hold speed through tunnels | High | S |
| 3 | Apply live trip updates to the ride while aboard | High | S–M |
| 4 | Don't count a mid-tunnel hold as a station | High | S |
| 5 | Record real sensor and GPS traces and replay them in tests | High (enables 6 and tuning) | M |
| 6 | Better train-motion detection: debounce first, then a classifier | High | S, then L |
| 7 | Send the train's stop and status, not a made-up coordinate | Medium | M |
| 8 | Use speed and bearing accuracy, and monotonic timestamps | Medium | S |
| 9 | Platform settings: iOS activity type by mode, Play services FLP on Android | Medium | S |
| 10 | Barometer as a second stop signal | Low–medium | M |
| 11 | Bluetooth tunnel beacons (road tunnels) | Low–medium | M |

### 1. Android background motion

- `GuidanceMotionSource` switches to `SENSOR_DELAY_NORMAL` in the background, which is [200,000 µs, or 5 Hz](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview).
- `StillnessDetector` needs 10 samples in 1.5 s; 5 Hz gives at most 8. If a device delivers at the requested rate, `isStill()` is always `null` with the screen off, so no station stop is ever sensed. The pedometer also degrades. Android treats the rate as a suggestion, so some phones deliver faster and hide this.
- No wake lock is held. Non-wake-up sensor events are [buffered or lost while the processor sleeps](https://source.android.com/docs/core/interaction/sensors/suspend-mode).
- Samples are stamped with `System.currentTimeMillis()` at delivery, so a buffered batch collapses in time.

Fix: request about 25–50 Hz while riding transit, use `event.timestamp`, and hold a partial wake lock (or use batched wake-up delivery) for the ride only. Check battery use. iOS samples at 50 Hz in all states.

### 2. Tunnels

- After 5 s without a fix, `coastSpeed` decays toward `ModeProfiles.coastSpeed` (8 m/s driving) with a 20 s time constant.
- Entering a tunnel at 30 m/s, after 60 s the puck has moved about 900 m; the car has moved 1,800 m.
- The route already carries `roadEnvironment == "tunnel"` on its edges. On those edges, hold the entry speed (capped by the plausible speed), and keep today's decay elsewhere.
- Keep the maneuver limit, so the estimate never runs past an exit unconfirmed.
- Use car speed when the car sensor work lands (`t3/car-location-fidelity`).
- A smooth cruise with a mounted phone might read as "still" and set the speed to 0. Verify with traces (5).

For comparison, OsmAnd simulates movement along the route through tunnels; a [public issue](https://github.com/osmandapp/OsmAnd/issues/27551) describes a 2 s trigger and a 27 m/s cap. Mapbox documents [tunnel signal loss as a case its enhanced location handles](https://docs.mapbox.com/android/navigation/guides/device-location/), without saying how.

### 3 and 4. Ride estimator

See [the subway section](#subway-underground).

### 5. Traces

Debug-build recorder for fixes (with all accuracy fields), accelerometer, gyro, pressure and the rider's "stopped here" taps, replayed through the engine in unit tests. Every threshold in this document is currently tuned on synthetic data (`sim/MotionSynth`) or untuned. Ride a subway line, a long road tunnel and a downtown grid.

## Highway and city driving

**Android Fused Location Provider.** Phone guidance uses the platform `LocationManager` fused provider with `QUALITY_HIGH_ACCURACY`; Wear uses Play services. Google recommends [Play services FLP](https://android-developers.googleblog.com/2020/12/improving-urban-gps-accuracy-for-your.html) to get its urban corrections, and the app already depends on it. The Play builder also offers [`setWaitForAccurateLocation`](https://developers.google.com/android/reference/com/google/android/gms/location/LocationRequest.Builder) to hold back early rough fixes. Keep `PRIORITY_HIGH_ACCURACY` at 1 s while maneuvering; [balanced power is about 100 m](https://developer.android.com/develop/sensors-and-location/location/change-location-settings).

**3D-mapping-aided GNSS.** Google uses 3D building models in Play services to [correct reflected signals](https://android-developers.googleblog.com/2020/12/improving-urban-gps-accuracy-for-your.html). Apps get it through FLP with no extra API. At launch it covered walking only, in 3,850+ cities; driving was promised without a date. Don't build this ourselves.

**Dual frequency.** [Most Android flagships receive L1 and L5](https://developer.android.com/develop/sensors-and-location/sensors/gnss), as does [iPhone 14 Pro](https://www.macrumors.com/2022/09/10/iphone-14-pro-dual-frequency-gps/). It works without app changes. Raw `GnssMeasurement` would mean writing our own position solver; not worth it.

**Map matching.** The reference method is [Newson and Krumm's hidden Markov model](https://www.microsoft.com/en-us/research/publication/hidden-markov-map-matching-noise-sparseness/), which weighs GPS noise against road connectivity; [Valhalla Meili](https://valhalla.github.io/valhalla/contributing/architecture/meili/algorithms/) derives from it. During guidance Parchment matches to the route only, within a reachable window and penalising course error (`RouteMatcher`, `GuidanceEngine`). That is enough while on route. An HMM would pay off for off-route road snapping (owned by the other branch) and for cleaning recorded history.

**Car sensors.** `CarSensors` offers [location, compass, gyroscope and accelerometer](https://developer.android.com/training/cars/apps/library/car-hardware-api) and `CarInfo` offers speed (needs `CAR_SPEED`). Availability depends on the carmaker, so check each value's status. On Android Automotive `CarSensors` is unimplemented; use the platform APIs. Owned by `t3/car-location-fidelity`.

**Tunnel beacons.** Waze's Bluetooth beacons broadcast Eddystone IDs, and [Waze says other navigation apps may use them free](https://support.google.com/waze/partners/answer/9416071). Google Maps on Android [added support in 2024](https://9to5google.com/2024/01/15/google-maps-tunnel-navigation-beacons/). Open question: where to get each beacon ID's coordinates; no public list was found.

## Subway underground

### What's publicly known

- **Google:** [Location Accuracy](https://support.google.com/android/answer/3467281) combines GPS, Wi-Fi, cell, accelerometer, barometer and gyroscope, including indoors. Nothing official was found on how Maps tracks a train between stations.
- **Apple:** iPhone positioning uses [GPS, Bluetooth, Wi-Fi and cell](https://support.apple.com/en-us/102647). Transit stations can join the [Indoor Maps Program](https://register.apple.com/resources/indoor/program), which [surveys 2.4 GHz Wi-Fi](https://register.apple.com/resources/indoor/Apple-Indoor-Maps-Program.pdf) for Core Location. Nothing official was found on estimating a train's progress.
- **Transit app:** the clearest public design. A [classifier on accelerometer frequencies](https://blog.transitapp.com/go-underground/) tells a moving train (about 5 Hz vibration) from walking (about 2 Hz); a second model mixes that with the last fix, its age and the schedule. It runs offline; they report 90% correct predictions, without defining "correct".
- **[SubwayPS](https://arxiv.org/pdf/1904.01675):** linear acceleration averaged over 2 s, threshold 0.2 m/s², with several seconds of agreement required in each direction; schedule interpolation between stops; a stop earlier than about 70% of the scheduled run time counts as a hold between stations. 85.8% of stations correct, against about 55% for an earlier method.
- **Barometer:** elevation changes can [locate a train along a line](https://dl.acm.org/doi/10.1145/2996913.2996999); pressure plus magnetometer has been [matched to tunnel profiles](https://arxiv.org/pdf/2003.10531). Both need surveyed reference data.

### What Parchment does

`RideEstimator` (both platforms) carries the timetable forward, snaps to a station after 12 s of stillness, waits short of the next stop until a dwell is sensed, takes rough fixes (station Wi-Fi, up to 1 km) and the run's live position, and lowers confidence with age. The UI marks the position as estimated. `AlightWatch` and the pedometer detect getting off. This is close to the public designs.

### Gaps

| Gap | Detail | Fix |
|---|---|---|
| Screen-off sensing on Android | Recommendation 1 | Faster sampling, wake lock |
| Live delays ignored aboard | `BoardingWatch` (iOS `VehicleSwitchStore`) retimes only before boarding, and the estimator builds its timetable once. Aboard, only the run's position is used. | Feed updated stop times into the live estimator without resetting its anchor |
| Mid-tunnel holds | `matchDwell` accepts the next stop within ±240 s (±120 s with realtime). A 12 s signal hold early in a segment can jump the rider to the next station. | Require a minimum share of the scheduled run time (SubwayPS uses 70%), allowing for late running |
| Stillness is one threshold | Standard deviation under 0.15 m/s² over 1.5 s. A hand-held phone on a stopped train is likely above it; a smooth cruise might fall below it. Unmeasured. | Longer window and hysteresis, tuned on traces; then a small frequency-domain classifier |
| Live position is synthetic | No NYC subway feed carries coordinates. Barrelman interpolates one from stop status and predictions (`subway-interpolation.service.ts`), and the client treats it as a ±200 m fix, losing "stopped at" versus "in transit". [MTA marks `position` unused](https://www.mta.info/document/134521) (2012 spec). | Send stop ID, status and predicted times; anchor on them directly. Also helps other feeds without coordinates |
| Barometer unused for rides | Read for station stairs only | Pressure transients and depth changes as a second moving/stopped vote; measure first |

### Station entrances, Wi-Fi, cell, beacons

- **Entrances and stations:** NYC's [underground stations have had cell service for years](https://www.mta.info/press-release/mta-announces-universal-subway-wireless-connectivity-plan), and tunnel coverage is being added, so station fixes and realtime polls often work. The estimator already uses such fixes. Keep polling while riding, and keep the last predictions for gaps.
- **Own Wi-Fi or cell fingerprints:** not worth it. [iOS has no general Wi-Fi scan API](https://developer.apple.com/documentation/technotes/tn3111-ios-wifi-api-overview); the platform location services already use these signals.
- **BLE in subways:** no NYC subway beacon network usable by apps was found. Skip.
- **Exit:** the first fixes at street level are often poor. The engine's accuracy gate and relocation vote cover this; verify with traces.

## Outliers and smoothing

Already in place:

- Along-route Kalman filter over position, speed and acceleration, gating at 3.5σ and re-seeding after 3 rejections (`AlongRouteFilter`).
- Fixes worse than 50 m only nudge; a fix the traveller couldn't have reached is rejected until 5 consistent fixes agree (`Relocation`).
- Speed caps by mode and speed limit (`DeadReckoning`), still-holding, backward-jump damping, camera and marker springs.
- Off-route hysteresis, tighter near maneuvers, plus the newer "loose" puck that leaves the line when fixes diverge.

Still missing:

- **Speed and course accuracy.** Neither platform reads them; the filter assumes speed σ = 0.5 m/s. Use `speedAccuracy`/`courseAccuracy` and Android's equivalents, so a bad Doppler reading in a canyon counts for less.
- **Monotonic time.** Android fixes use wall-clock `time`; prefer `elapsedRealtimeNanos`.
- **Parking lots.** Snapping and unsnapping there belong to `t3/car-location-fidelity`. Suggested rule to check against it: don't snap below walking pace when the fix is inside a parking area or farther from any road than its accuracy, and rejoin only after several agreeing fixes.

## Platform APIs

**iOS**

- Driving uses `.automotiveNavigation` with best-for-navigation, which [adds sensor data and expects external power](https://developer.apple.com/documentation/corelocation/kcllocationaccuracybestfornavigation). Fine; consider plain `Best` on low battery.
- Everything else on the phone uses `.fitness`, including transit. Apple describes [`.otherNavigation`](https://developer.apple.com/documentation/corelocation/clactivitytype) as covering trains and cycling; the watch already does this for transit. The effect on reported positions is undocumented, so compare traces.
- [`CLLocationUpdate.liveUpdates` and `CLBackgroundActivitySession`](https://developer.apple.com/videos/play/wwdc2023/10180/) are a cleaner API with built-in stationary detection. Parchment already holds the background session; moving to live updates wouldn't improve accuracy.
- Core Motion is used well (50 Hz device motion, altimeter). `CMMotionActivity` drives recording, not guidance; its "automotive" flag could help confirm boarding.

**Android**

- Sources: FLP priorities above; [`GnssMeasurement`](https://developer.android.com/develop/sensors-and-location/sensors/gnss) is not needed.
- Activity Recognition transitions already drive recording; reuse them as a weak signal for getting on and off.
- Motion sensors need a [foreground service to deliver in the background](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview), which guidance has.

## Not recommended

- Our own raw-GNSS or 3D-mapping solution.
- Wi-Fi or magnetic fingerprint databases.
- Replacing the route-constrained filter with an HMM for on-route guidance.
