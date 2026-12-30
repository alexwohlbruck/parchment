# 18 · Timeline

Timeline shows where the user has been: the places they stopped, how they travelled between them, how far they went each day, and the whole day drawn on the map. The data isn't Parchment's. It comes from the user's own location tracker, today only a self-hosted [Dawarich](https://dawarich.app), whose address and token are end-to-end encrypted in their account. Parchment's server passes each request through without storing anything.

| Phase | Spec | What it adds |
|---|---|---|
| **18** | this file | The Timeline view: range, presets, daily distance chart, totals, the day-by-day list of stops and trips, and the day drawn on the map |
| 18b | [18b-place-visits](18b-place-visits.md) | "You've visited 12 times" on a place, and its Visits tab (deferred by [10](10-place.md)) |
| 18c | [18c-history](18c-history.md) | The rest of the web's history store: Redo, the undo stack and the hardware-keyboard shortcuts |
| 18d | [18d-location-recording](18d-location-recording.md) | Native only: the phone records stays and routes in the background and uploads them to the user's Dawarich, using Always location |

Needs [13](13-library.md) (the seed and the personal key, to open the tracker's config), [13a](13a-data-layer.md) (configured integrations) and the travel-mode colours and icons from [14](14-directions.md). This phase clones:

- `web/src/views/timeline/Timeline.vue`
- `components/timeline/`: `TimelineRangeNav.vue`, `DailyDistanceChart.vue`, `TimelineStopRow.vue`, `TimelineSegmentRow.vue` and `TimelineNoIntegration.vue`
- `stores/timeline.store.ts` and `services/timeline.service.ts` (`fetchLocationHistory`, `dawarichGet`)
- `lib/timeline/timeline-range.ts` and `timeline-days.ts`, with their tests
- `services/layers/features/timeline-layer.service.ts` and `components/map/markers/TimelineStopMarker.vue`
- from `stores/integrations.store.ts`: `isLocationHistoryActive` and `dawarichConfig`; from `services/integrations/integrations.service.ts`: `hydrateE2eeConfigs` for the Dawarich record
- `lib/integrations/integration-health.ts` (`INTEGRATION_FAILURE_STATUSES`, `markIntegrationDegraded`), as far as Timeline needs it
- the types in `server/src/types/location-history.types.ts`
- `lib/time-format.ts` `formatDurationCompact`

## Scope

**In this phase:**

1. Opening `/timeline` from the dashboard tile, with the access check, the no-tracker state and the loading, empty and error states.
2. Reading the Dawarich address and token from the user's encrypted integration config, into memory only.
3. The range: one day by default, previous and next, a date picker, and the Today / This week / This month presets. `?day=YYYY-MM-DD` opens a given day.
4. The daily distance chart, tappable to pick a day.
5. The totals: places, distance, time moving.
6. The list: stops and trips in order, grouped by day for a range longer than a day.
7. The map: every trip drawn in its mode's colour, a pin at every stop, the camera fitted to the day, and a fly-to when a stop is tapped. All cleared on leaving.
8. Marking the tracker as needing attention when it fails (502/503), with a button to Settings.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Visits on a place and the place's Visits tab | 18b | Separate endpoint and the place tabs |
| Connecting, editing or disconnecting Dawarich (`/settings/integrations?capability=locationHistory`) | Integrations settings | The apps' Integrations page is a placeholder. The no-tracker state's button still goes there. Until it lands, a user connects Dawarich on the web. |
| The integration health badge in Settings and `integration:degraded` / `:recovered` events | Integrations settings | 13a left those events to it. This phase only keeps the degraded flag Timeline itself reads. |
| The upgrade button on the no-access state | Billing | As 13b: the message without a purchase button |
| Recording location on the device | 18d | The web doesn't record. This phase asks for no background location; 18d's shared flow asks for Always when recording or sharing is turned on. |
| Desktop navigation entry and the command palette's Timeline command | Not planned | Desktop only (`DesktopNavigation.vue`, `navigation-commands.ts`) |
| Other trackers (OwnTracks, Home Assistant, Google Takeout import) | Server | None exists on the server; `location-history.service.ts` asks Dawarich only. A new provider needs no app change as long as it keeps the wire format. |

## What the web does, and doesn't

- **Reads only.** The web never records location for history. Points reach Dawarich from the user's own trackers (Dawarich's app, OwnTracks, Overland and the like), outside Parchment.
- **One provider.** The server's `LocationHistoryCapability` is generic, but `callProvider` hard-codes Dawarich. There is no Google Takeout import, no OwnTracks provider and no Parchment-side store of history.
- **Nothing at rest on Parchment.** The Dawarich address and token are a `user-e2ee` integration config: sealed with the user's personal key, stored as the personal blob `integration-config:dawarich`, and sent inline as `encryptedConfig` on `GET /integrations/configured`. The client opens it and sends the two values as headers on every history request. The server uses them in memory and scrubs them from logs (`requireIntegrationCredentials`, `SENSITIVE_HEADERS`).
- **The history itself is plain on the wire.** Stops, names and paths travel from Dawarich through Parchment's server to the client unencrypted (TLS only). The server doesn't log or keep them.

## What the apps have today

| | iOS | Android |
|---|---|---|
| Route | `AppRoute.timeline`, parsed by `RouteParser.swift` (no query) | `Route.Timeline`, parsed by `RoutePath.kt` (no query) |
| Dashboard tile | `DashboardHome.swift`, amber, `clock.arrow.circlepath` | `DashboardHome.kt`, amber, `ic_history` |
| View | `views/timeline/TimelineView.swift`, built (18) | `views/timeline/Timeline.kt`, built (18) |
| Configured integrations | `LayersStore` hands each fetch to `stores/integrations/IntegrationsStore`, which keeps the records (ciphertext only) in the account database and opens the Dawarich config in memory (`lib/integrations/DawarichConfig`) | `LayersStore` hands each fetch to `stores/integrations/IntegrationsStore`, which keeps the records (ciphertext only) in the account database and opens the Dawarich config in memory |
| Personal-blob decryption | 13 (`personalBlobAad`, the personal key) | 13 |
| Travel-mode colours and icons | `lib/directions/TravelMode.swift`, `TravelModeIcons.swift` | `lib/directions/TravelMode.kt` |
| Trip line on the map | not yet (14) | `components/map/TripLayer.kt` |
| Duration formatting | `lib/directions/DurationFormat.swift` (parts, long) | the same in `lib/directions` |
| Location permission | When In Use (`NSLocationWhenInUseUsageDescription`); Always comes with 18d | `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`; background location comes with 18d |

**New in both apps:** the location-history types, service and store; opening the Dawarich config; the Timeline view and its components; the timeline map layers; `?day=` on the route; ports of `timeline-range` and `timeline-days` with their tests; `formatDurationCompact`.

## Access

Checked in this order (`Timeline.vue`):

1. **Signed out:** the route needs auth (`meta.auth`), as 02's other auth routes.
2. **No `location:sharing` permission** (the basic tier): the upgrade message, `subscription.upgradeBanner.title` / `.description` with `{tier}` = `settings.billing.plan.basic`, and a lock glyph. No purchase button until Billing (13b's rule). The web shows nothing at all here when billing is off (*Open questions*); the apps always show the message.
3. **No active location-history tracker** (`isLocationHistoryActive`: a Dawarich record whose `locationHistory` capability is active): the no-tracker state.
4. Otherwise, the timeline.

The server checks `location:sharing` on both history endpoints too.

### No tracker (`TimelineNoIntegration.vue`)

- Title `timeline.noIntegration.title`, description `timeline.noIntegration.description`, then `timeline.noIntegration.details` in secondary text.
- One primary button, `timeline.noIntegration.configure`, which opens Integrations settings with `capability=locationHistory`. Until that page exists it opens the placeholder.
- When the tracker becomes active while the view is open (an `integration:updated` refetch), the timeline loads. When it stops being active, the data clears.

## The tracker's credentials

Port the Dawarich half of `hydrateE2eeConfigs` and `dawarichConfig`:

- The configured-integrations list (13a) holds the Dawarich record with `scheme: "user-e2ee"` and `encryptedConfig`.
- Open it with the personal key and AAD `personalBlobAad(userId, "integration-config:dawarich")`, as any personal blob (13). It holds JSON `{ url, apiToken }`.
- **In memory only.** Keep the ciphertext where 13a stores the list; never write the opened values to disk. Open again on each launch, on an `integration:updated` refetch, and when the identity becomes ready.
- **Missing** (`url` or `apiToken` empty, the identity not ready, or the envelope won't open): there are no credentials. The history request isn't sent, and the view shows the error state (`MissingDawarichConfigError` on the web).

## Range (`timeline-range.ts`, `TimelineRangeNav.vue`)

A range is `{ start, end, mode: day | range }`, each end a local instant.

- **Default:** today, `00:00:00.000` to `23:59:59.999` local (`dayRange`). Re-opening the view starts from today again; the store isn't kept between visits.
- **`?day=YYYY-MM-DD`:** opens that day, then drops the query from the route (replace, no history entry). An invalid value is ignored and today loads. The place visits tab (18b) links here.
- **Label** (`formatRangeLabel`): one day reads `Mon, Jun 8`; a range in one month `Jun 1 – 7`; across months `May 28 – Jun 3`. The year is added only when either end isn't in this year. In the apps, build these from the platform's date-interval formatter in the app's language, not the web's English patterns.
- **Previous / next** (`timeline.previous` / `timeline.next`): shift both ends by the range's length in whole days, at least 1 (`shiftRange`).
- **Pick a day:** the label opens a calendar on the range's first day. Picking a day sets that single day and closes it.
- **Presets** (`timeline.today`, `timeline.thisWeek`, `timeline.thisMonth`): today; the locale's week containing today; this calendar month. A preset shows selected when the range's start and end fall on that preset's first and last days. After a shift, none is selected.

## Loading (`timeline.store.ts`, `timeline.service.ts`)

- **Request:** `GET /location-history` with
  - `start`, `end`: the range, as ISO 8601 UTC
  - `timezone`: the device's IANA zone (for the chart's day buckets)
  - `statsStart`, `statsEnd`: the chart window (`statsRangeFor`). The range itself when it spans at least 29 days; otherwise 14 days either side of the range's middle day, start of day to end of day.
  - headers `X-Integration-Endpoint: <url>`, `X-Integration-Token: <apiToken>`, plus the session bearer
- **Cache:** the last 8 ranges, by `start|end` (`cacheKey`), least recently used dropped first. A cached range paints at once with no request and no spinner. The cache clears on leaving the view, on sign-out (`timelineAccountScope`) and when the tracker is turned off.
- **Stale requests:** a new range cancels the request in flight. Only the newest response is applied.
- **Errors:**
  - 502 or 503: mark Dawarich degraded (`markIntegrationDegraded`, with the response's `message`), with no toast. The view shows the error state with its Settings button.
  - Any other failure: the error state, no Settings button, no toast.
  - Either way the old data clears.

## The view (`Timeline.vue`)

Top to bottom, in the content sheet:

1. **Title** `timeline.title`.
2. **Range bar:** previous, the label (opens the calendar), next.
3. **Presets.**
4. **Daily distance chart**, when `dailyStats` has rows.
5. **Totals**, when loaded with entries: three tiles, `timeline.stats.places` (the number of stops), `timeline.stats.distance` (the trips' distance summed) and `timeline.stats.moving` (the trips' duration summed, `formatDurationCompact`). Computed by `summarizeEntries` over the whole range.
6. **The list**, or:
   - **Loading:** a spinner, only when the range isn't cached.
   - **Error:** the History glyph and `timeline.loadFailed`. When Dawarich is degraded, a button `timeline.checkIntegration` opens Integrations settings.
   - **Empty:** the History glyph and `timeline.noEvents`.

The map keeps showing behind the sheet; Timeline is a map child route in the content sheet (02).

### Daily distance chart (`DailyDistanceChart.vue`)

- One bar per `dailyStats` row (`{ date, distance, duration }`, oldest first), all the same width.
- **Height:** square-root scale against the window's longest day, so quiet days still read: at least 8 % of the chart for any day with distance, 4 % for a day with none (`barHeight`).
- **Colour:** days inside the selected range in the primary colour; the rest at 20 % of it.
- **Month marks:** the month's short name under the first of each month.
- **Tap** a bar to pick that day.
- **Accessibility:** each bar reads its date and distance, in the user's units (the web's tooltip always says km; see *Open questions*).

### Day groups (`groupEntriesByDay`)

- Entries arrive in order, stops and trips interleaved.
- Each entry belongs to the local day it started on. One that started before the range (the drive home across midnight) belongs to the range's first day.
- **One day:** a single list, no header.
- **Longer ranges:** a header per day. Title: `timeline.today`, `timeline.yesterday`, or the weekday, month and day. Trailing, in small secondary numerals: `timeline.placeCount` (plural by `n`) and the day's distance, joined by ` · `, each only when non-zero (`dayMeta`).

### Rows

A thin vertical rail runs down each day's list, behind the glyphs.

| | Stop (`TimelineStopRow.vue`) | Trip (`TimelineSegmentRow.vue`) |
|---|---|---|
| Glyph | a small filled dot in the primary colour, ringed by the background | the mode's icon (14) in the mode's colour, on the background |
| Title | `name`, trimmed, else `timeline.unnamedStop`; medium weight, one line | `timeline.modes.<key>` with `{distance}`, in secondary colour, e.g. "Walked 1.2 km" |
| Second line | start – end time, then ` · ` and the duration (`formatDurationCompact`) | start time, then ` · ` and the duration |
| Tap | flies the map to the stop at zoom 16 | nothing |

- **Mode key** (`segmentModeKey`): driving, motorcycle and truck → `driving`; cycling → `cycling`; transit → `transit`; flight → `flight`; walking → `walking`; anything else, including `unknown`, → `unknown` ("Traveled 1.2 km", Lucide `Route`). Dawarich trips with no mode, `unknown` or a mode we don't map arrive as `unknown`. The icon and colour use the trip's own mode (flight: Lucide `Plane`, sky ramp).
- **Times:** the time alone when the entry started on the day it's listed under; otherwise the short weekday and the time (a stay that began yesterday). The end time is always the time alone. Use the platform's time format (12- or 24-hour by the user's setting).
- **Distances** use the user's units (11), with one decimal under 10 km (or mi) and whole numbers from there (`distancePrecision`).

## Map (`timeline-layer.service.ts`)

Whenever the loaded entries change, and only while the view is open:

- **Trips:** source `timeline-paths`, a feature per trip with at least two points, `LineString` from `geometry`, property `mode`.
  - Layer `timeline-paths-case`: line width 8, colour by `mode` from the travel-mode **case** colours (unknown → the fallback case colour).
  - Layer `timeline-paths-line`: line width 6, the **main** colours.
  - Both in the `middle` slot, round join and cap, opacity 1, `line-emissive-strength` 1 and `line-occlusion-opacity` 0.5 (fork property). Case below main. Reuse 14's trip line styling rather than a second copy of it.
- **Stops:** a pin at every stop's coordinate: the default `MapPin` POI marker in the `default` category colour (`TimelineStopMarker.vue`). Stops carry no category, so every pin looks the same. Draw them through the app's shared marker path (12's badge renderer on iOS, `PoiMarkers` on Android) as a source `timeline-stops` and a symbol layer `timeline-stops`, above the paths. They aren't tappable.
- **Empty:** no entries removes the sources and layers, rather than leaving empty layers behind.
- **Camera:** after each change with entries, fit to every stop and every path point, padding 40, max zoom 15, inside the visible map area (above the sheet), as 14 frames a trip.
- **Leaving** the view clears the store, which removes all of it.
- **Style reload** puts it back.

## Transit trips

Dawarich picks a trip's mode from speed and the phone's motion data, and a subway reads as a car to both: iOS reports `automotive` on a train, and underground there are no fixes, so the track is straight jumps between stations at car speed. The apps' own recording (18d) uploads to the same Dawarich, so it has the same problem, and the fix is on the server, where every client gets it.

**Which trips are checked.** Trips Dawarich labels driving or transit, and walking or unknown trips averaging over 3 m/s. At least 800 m and 4 minutes long, at most 8 per response. Cycling and walking are taken at their word.

**Evidence** (`server/src/lib/location/transit-trip-classifier.ts`, pure, tested):

1. **Schedule:** the transit router (MOTIS through Barrelman) is asked for rides from the trip's start to its end, leaving at its start time. A trip older than 2 days is asked at the same weekday and time in the coming week, since feeds don't keep past days; times are shifted back before scoring. An itinerary fits when the ride boards no earlier than 2 min before the trip starts, gets off no later than 3 min after it ends and no earlier than 15 min before. No fitting itinerary, no relabel: +1, +2 when boarding and alighting land within 5 min of where the trace puts them.
2. **Path:** at least 70 % of the fixes lie within 200 m of the itinerary's legs; +1 at 90 %. Below 70 % the itinerary is rejected.
3. **Underground gap:** two consecutive fixes at least 500 m apart, and at least 4× the trace's median spacing (so a sparse "Places only" track doesn't count), each within 150 m of the ride's route shape. +2, or +3 when the gaps cover a third of the ride.
4. **Stations:** a fix within 250 m of the boarding stop and of the alighting stop: +1.
5. **Walks** (timed fixes only): the trace walks (median ≤ 2.5 m/s, at least 60 s) to the boarding stop, and away from the alighting stop: +1 each.
6. **Dwells** (timed fixes only): at 50 % or more of at least 3 intermediate stops the trace passes, it stands still (under 0.7 m/s) within 50 m for 10 s or more: +2. A car's red lights rarely line up with half the stops.

**Decision:** a trip becomes transit when an itinerary fits, the path holds, the score reaches **5**, and there is mode evidence a car can't produce: an underground gap, or dwells at stops plus both walks. A trip Dawarich already called transit needs only the fit and the path, to gain its lines. Anything less keeps Dawarich's mode. Timed fixes come from Dawarich's points for the trip; when they can't be read, the track's geometry is used and the walk and dwell checks are skipped.

**Wire:** a relabelled segment has `mode: transit` and `transitLegs: LocationHistoryTransitLeg[]`, each `{ line: { name, color, textColor, routeType }, from, to: { name, coordinate }, startTime, endTime, geometry }`. Its `geometry` is snapped: the trace up to the boarding stop, the legs' route shapes, then the trace from the alighting stop.

**Cost:** one points request and one transit query per checked trip, low priority on Barrelman's gate, with a 10 s budget for the whole response; answers are cached in server memory, never on disk, per user and trip for 12 hours. Any failure leaves the trip as Dawarich had it.

**Rows:** a trip with `transitLegs` shows the lines' bullets (the app's route bullet, small) before `timeline.ride.stations` ("Atlantic Av–Barclays Ctr → 25 St"), the first leg's boarding stop to the last leg's alighting stop. The second line adds ` · ` and the distance. Its accessibility label is `timeline.ride.label` ("Rode the R from … to …"). A transit trip without legs keeps `timeline.modes.transit`.

**Map:** each leg also draws in its line's colour (layer `timeline-transit`, width 4, above `timeline-paths-line`, colour from the feature's `color`, the transit mode colour when it has none).

## Stay names

The server names every stop when the timeline is read, so old history is fixed without rewriting what Dawarich stores (`server/src/lib/location/stop-name.ts`, pure, tested; `stop-names.service.ts`). In order:

1. **The user's saved place.** Home, Work and School match within 50 m, other bookmarks within 25 m; the closest relative to its radius wins, Home before Work before others on a tie. A bookmark whose OSM footprint holds the stop matches however far its pin is. The stop gets the bookmark's name, or the translated "Home", "Work", "School", and `bookmarkId`. Bookmarks in end-to-end encrypted collections can't be read by the server and never match.
2. **The venue or building the stop is inside:** the smallest named area whose polygon holds the stop. Destination-scale venues count up to 12 km across: airports (`aeroway=aerodrome`), terminals, malls, stations, campuses, hospitals, stadiums and sports centres, parks, museums. Other named buildings and named business areas count up to 2 km. Inside an airport the name is the airport, with the terminal when one holds the stop: "LaGuardia Airport · Terminal B". Footbridges and fixtures are never venues.
3. **A business that is clearly the destination:** a named point within 15 m that is a shop, food or drink, office, healthcare, leisure or similar, in the building holding the stop, and either the only such place in that building or, for a stay of 20 min or more, within 8 m. Stays under 10 min only take the first case. Fixtures never name a stop: ATMs, vending and ticket machines, toilets, chargers, parking, post boxes, benches, gates, entrances, platforms and info points. The policy is `server/src/lib/location/venue-category.ts`, by OSM tag, never by brand.
4. **The street address:** the building holding the stop, else the nearest address point within 40 m ("139 Rogers Avenue"), with the city as `address.formatted`.
5. Dawarich's own name.

A stop right before or after a flight, with at most 1 km of travel between and within 3 km of where it took off or landed, takes the airport's name unless it is a saved place or already names that airport.

Back-to-back stops at the same saved place merge into one. Lookups are one bookmarks query per response and, per stop, a reverse geocode plus Barrelman's `/contains` for the areas holding it, cached in server memory by 5-decimal coordinate for 7 days, 6 at a time within a 6 s budget; a stop not settled keeps Dawarich's name. Barrelman has no polygon for LaGuardia's Terminal B building, so stops there read "LaGuardia Airport".

## Flights

`mode: flight` is a recorded mode only, never a routing mode (`server/src/lib/location/flight-detection.ts`, pure, tested; `flights.service.ts`).

**Which trips are checked:** Dawarich's `flying` trips and any trip of 100 km or more, at most 6 per response. Their timed fixes are loaded from Dawarich.

**Detection:** consecutive fixes are airborne when the ground speed between them is at least **250 km/h**, or both are at **3,000 m** or higher and the speed is at least 100 km/h. Airborne runs within 20 min of each other join; a run counts as a flight when its first and last fixes are **100 km** apart. With airplane mode on, that's the gap from the last fix at the departure airport to the first after landing. A whole trip also counts from its ends alone when they are 100 km apart at 250 km/h or more, or Dawarich said `flying`. This is decided before the fixes load, so a trip is a flight even when its fixes are slow, missing or past the 8 s budget; fixes that arrive in time only split off the ground either side. A trip with no path uses the stops either side as its ends, and an ongoing trip with no end yet uses its recorded length: it reads as a flight from the departure airport, with `to: null` until it lands.

**Split:** the trip becomes the ground before (keeping its mode, dropped under 300 m), the flight, and the ground after. The flight's `geometry` is a great-circle arc (a point every 25 km, a straight line under 75 km), never snapped to roads or rails. Flights are never transit candidates.

**Wire:** `flight: { from, to }`, each `{ name, code }`: the nearest `aeroway/aerodrome` within 8 km (IATA code, else ICAO; one with an IATA code first), else the city from reverse geocoding (`code: null`), else null.

**Rows:** with both ends, the title is `timeline.ride.stations` ("LGA → CLT") and the accessibility label `timeline.flight.label` ("Flew from LGA to CLT"); otherwise `timeline.modes.flight` ("Flight"). The second line adds the distance, as rides do.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /integrations/configured` | session | The Dawarich record and its `encryptedConfig` (13a) |
| `GET /location-history?start&end&timezone&statsStart&statsEnd` + `X-Integration-Endpoint`, `X-Integration-Token` | `location:sharing` | The range's entries and the chart's daily totals |

`GET /location-history` responses:

| Status | Meaning | App does |
|---|---|---|
| 200 | `LocationHistory { range, entries, dailyStats, source }` | Show it |
| 400 | Headers missing or the endpoint isn't an `http(s)` URL (`errors.integration.credentialsMissing`, `.endpointInvalid`); range missing or not ascending (`errors.locationHistory.rangeRequired`, `.rangeInvalid`) | Error state |
| 403 | No `location:sharing` | The upgrade message |
| 502 | Dawarich answered with an error | Mark degraded; error state with Settings button |
| 503 | No provider registered on this server | Same |

The server fetches Dawarich's `/api/v1/timeline` for the chart window in 31-day chunks and `/api/v1/tracks` for the entries window (up to 20 pages of 500), with a 15 s timeout and a 32 MB cap.

### Types

Mirror `server/src/types/location-history.types.ts`: `LocationHistoryStop { type: "stop", id, name?, address?, coordinate, startTime, endTime, duration, category? }`, `LocationHistorySegment { type: "segment", id, mode, startTime, endTime, duration, distance, geometry: Coordinate[], fromStopId?, toStopId? }`, `LocationHistoryDailyStats { date, distance, duration }` and `LocationHistory`. Distances in metres, durations in seconds, times ISO 8601. `mode` is a `TravelMode` (14). Decode leniently: keep unknown fields, and skip an entry whose `type` isn't known.

### Stored state

| What | Where |
|---|---|
| Dawarich `url` and `apiToken` | memory only |
| Loaded ranges (8) | memory; cleared on leaving, sign-out and tracker off |
| Degraded flag for Dawarich | 13a's account `settings` row for degraded integrations |

## Copy

| Key | English |
|---|---|
| `timeline.title` | Timeline |
| `timeline.today` / `.yesterday` | Today / Yesterday |
| `timeline.thisWeek` / `.thisMonth` | This week / This month |
| `timeline.previous` / `.next` | Previous / Next |
| `timeline.stats.places` / `.distance` / `.moving` | Places / Distance / Moving |
| `timeline.placeCount` | {n} place \| {n} places |
| `timeline.modes.driving` / `.cycling` / `.walking` / `.transit` / `.unknown` | Drove {distance} / Cycled {distance} / Walked {distance} / Rode transit {distance} / Traveled {distance} |
| `timeline.ride.stations` / `.label` | {from} → {to} / Rode the {lines} from {from} to {to} |
| `timeline.unnamedStop` | Unnamed location |
| `timeline.noEvents` | No location history for this range |
| `timeline.loadFailed` | Couldn't load timeline |
| `timeline.checkIntegration` | Check your location history integration in Settings |
| `timeline.noIntegration.title` / `.description` / `.details` / `.configure` | Connect a location tracker / Configure a location history integration to view your timeline. / Your config is end-to-end encrypted — your credentials never leave your device unencrypted. / Configure integration |
| `subscription.upgradeBanner.title` / `.description` | Upgrade to {tier} / This feature requires a {tier} subscription. |
| `settings.billing.plan.basic` | (the tier's name) |
| `directions.duration.hours` / `.hourMinutes` | h / m (for `formatDurationCompact`) |

New key, see *Dependencies*: `timeline.lessThanMinute` ("<1m").

## Components

### iOS

Present it the way Health and Fitness present a period of activity, and the list the way Maps' own place lists look.

- **Container:** the content sheet's `NavigationStack`, large title `timeline.title`, opening at half height so the day shows on the map above it.
- **Range bar:** a toolbar row: `chevron.left` and `chevron.right` buttons (labelled Previous / Next), and between them the label as a plain button that opens a `DatePicker` with `.graphical` style in a popover (a sheet on iPhone, `.presentationDetents([.medium])`). HIG: [Date pickers](https://developer.apple.com/design/human-interface-guidelines/pickers).
- **Presets:** a `Picker` with `.segmented` style under the range bar, as Health's D / W / M control. When the range matches no preset, no segment is selected. HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Chart:** Swift Charts, `BarMark` per day, 56 pt tall, the selected range in `.tint` and the rest at 20 %. `chartXSelection` picks a day on tap; month initials as the x-axis marks; no y-axis. Each bar has an accessibility label of the date and distance. HIG: [Charts](https://developer.apple.com/design/human-interface-guidelines/charts).
- **Totals:** one inset-grouped card with three equal columns: the value in `.title3` semibold, monospaced digits, the label in `.caption` secondary above it.
- **List:** a plain `List` with one `Section` per day (header: day title, trailing meta in `.caption` secondary). Rows are 44 pt minimum: the title in `.body` (stops) or `.subheadline` secondary (trips), the second line in `.caption` secondary with monospaced digits. The rail is a 1 pt `separator`-coloured line in a 20 pt leading gutter; the stop glyph is a 10 pt filled circle, the trip glyph a 14 pt SF Symbol from `TravelModeIcons` in the mode colour. No separators between rows. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Empty, error, no tracker, no access:** `ContentUnavailableView` with `clock.arrow.circlepath` (History) or `lock`, the title, description and the button as its actions.
- **Motion (00c):** changing the range keeps the list in place and swaps its content with the system list animation, not a crossfade of the whole page. The totals change with `.contentTransition(.numericText())`. Opening and closing Timeline are the sheet's push and pop.

### Android

Present it the way Google Maps Timeline does: the date across the top with arrows and a calendar, a strip of days, then a vertical rail of places and the moves between them.

- **Container:** the content sheet, a `LargeTopAppBar`-style title `timeline.title` that collapses into the sheet's pinned header as the list scrolls (02).
- **Range bar:** `IconButton`s (`chevron_left`, `chevron_right`) either side of a `TextButton` with the label, which opens a `DatePickerDialog` (M3 `DatePicker`). M3: [Date pickers](https://m3.material.io/components/date-pickers/overview).
- **Presets:** a `SingleChoiceSegmentedButtonRow` of three `SegmentedButton`s, none selected after a shift. M3: [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview).
- **Chart:** a 56 dp Compose `Canvas` of rounded bars, `primary` and `primary` at 20 %, month labels in `labelSmall` `onSurfaceVariant`. Tap picks a day; each bar has a `semantics` content description of the date and distance.
- **Totals:** three equal columns in a `surfaceContainer` card: value `titleMedium` with tabular figures, label `labelMedium` `onSurfaceVariant`.
- **List:** one `LazyColumn` with a sticky header per day (`titleSmall`, trailing meta `labelMedium`). Rows 48 dp minimum, not M3's 56–72 dp `ListItem` defaults: a 24 dp leading gutter with the rail (`outlineVariant`, 1 dp), a 10 dp `primary` dot for stops and an 18 dp mode icon for trips; title `bodyLarge` (stops) or `bodyMedium` `onSurfaceVariant` (trips); second line `bodySmall` `onSurfaceVariant`. M3: [Lists](https://m3.material.io/components/lists/overview).
- **Empty, error, no tracker, no access:** a centred icon, `titleMedium` and `bodyMedium` text, with a `FilledTonalButton` for Settings or a `Button` for Configure.
- **Colour (00c):** every colour from the theme except the travel-mode colours, which are data. **Motion:** range changes animate rows with `animateItem()`; screen moves are the sheet's shared axis; predictive back pops the view.

## Native recording (decided, see 18d)

The apps record history themselves, which the web can't. That's [18d](18d-location-recording.md), which settles the open questions this section used to list:

| Question | Decided in 18d |
|---|---|
| Where do the points go? | Straight from the phone to the user's own Dawarich (`POST /api/v1/overland/batches`), so Parchment's server never holds history. An end-to-end encrypted Parchment store is specified as a later option. |
| Opt-in surface | Settings → Behavior → Location history, plus a "Record on this phone" entry in Timeline's menu when a tracker is active |
| Shared permission | One flow for recording and friends' sharing (20e), asking for Always once: iOS shows its system prompt directly; Android shows only Play's required disclosure (title, one line, Continue) |
| Battery and accuracy | Two levels, Places and routes (default) and Places only, with automatic fallback under Low Power Mode, Battery saver and low battery |
| Web parity | Native only, with an explicit exception in `parity.md` |

Timeline itself still reads only: nothing in this phase asks for background location.

## Dependencies (outside the apps)

1. **Web i18n:** `timeline.lessThanMinute` ("<1m") for `formatDurationCompact`, whose units are hard-coded English on the web. Make `formatDurationCompact` use `directions.duration.hours` / `.hourMinutes` and the new key on the web too, so both platforms and the web read the same.
2. **Web i18n, dates:** the web formats day titles, range labels, chart tooltips and month marks with fixed English dayjs patterns (`'ddd, MMM D'`, `'MMM'`). The apps use platform formatters. Switching the web to `Intl` formatting would make them match in every language.
3. **Integrations settings** to connect Dawarich from the app.

## iOS build notes

- **Files:** `types/LocationHistory.swift`; `lib/timeline/` (`TimelineRange`, `TimelineDays`, `TimelineDrawing`); `lib/integrations/DawarichConfig`; `services/timeline/TimelineService`; `stores/timeline/TimelineStore`, `stores/integrations/IntegrationsStore`; `components/timeline/` (`TimelineHeader`, `TimelineRows`, `DailyDistanceChart`); `components/map/TimelineLayers`; `views/timeline/TimelineView`.
- **Map:** `MapCanvas` takes `timeline: TimelineDrawing?`, which `TimelineStore` builds once per answer. The camera uses `MapStore.fit(_, maxZoom: 15)` and `frame(.fly(_, zoom: 16))`. `line-emissive-strength` has no Native property yet, so only `lineOcclusionOpacity` 0.5 is set.
- **Degraded flag:** kept by `IntegrationsStore` in the account database document `integrations:degraded` until Integrations settings exists.
- **Debug:** `scripts/preview.sh --timeline-fixture` answers every range from `views/debug/TimelineFixture` (a Philadelphia day, as the web's showcase).
- **Transit trips:** `LocationHistorySegment.transitLegs` drops a leg that doesn't read. `lib/timeline/TimelineRide` builds the row's title and accessibility label; the row puts ParchmentKit's `RouteBullet` (`.sm`) before it. `TimelineDrawing.rides` feeds the `timeline-transit` layer, colour from `TravelModeColors.segmentColor(mode: "transit", lineColor:)`. The fixture ends each day with the R from Atlantic Av–Barclays Ctr to 25 St.
- **Not run live:** signed-in flows can't be exercised against production without auth, so the request, 502/503 handling, cache and stale-request rules are covered by `TimelineTests` (store tests use a fake fetcher). The Dawarich envelope test opens an envelope sealed by the web's own `encryptEnvelopeString`. The screenshots use the fixture.

## Android build notes

- **Files:** `types/LocationHistory.kt`; `lib/timeline/` (`TimelineRange`, `TimelineDays`, `TimelineDrawing`); `lib/integrations/DawarichConfig`; `services/timeline/TimelineService`; `stores/timeline/TimelineStore`, `stores/integrations/IntegrationsStore`; `components/timeline/` (`TimelineHeader`, `TimelineRows`, `DailyDistanceChart`); `components/map/TimelineLayer`; `views/timeline/Timeline`. `Route.Timeline` carries `day`.
- **Credentials:** `LayersStore` hands each configured-integrations answer to `IntegrationsStore` as soon as it arrives (before the templates, so a failing template fetch can't hide the tracker). The records go to the account document `integrations:configurations`; the opened `{ url, apiToken }` is cached in memory per envelope and seed, and `DawarichCredentials.toString()` never prints them. `ApiClient.request` gained `headers` for the two `X-Integration-*` headers.
- **Map:** `MapCanvasState.timeline` takes the `TimelineDrawing` the store builds once per answer. One `timeline-paths` source with data-driven case and main colours, and a `timeline-stops` symbol layer with the `default` MapPin badge from `PoiMarkers`. The camera fits once the style has loaded, with 40 dp padding above `bottomPadding`, and a stop row flies to zoom 16. `line-emissive-strength` has no Native property, so only `line-occlusion-opacity` 0.5 is set.
- **List:** one `LazyColumn` with the controls as its first item, `stickyHeader` per day for ranges, 48 dp rail rows and `animateItem()`. The bar chart is a row of weighted bars, each a button with its date and distance as its content description.
- **The view reloads when the account opens,** since opening an account closes every account-scoped store, Timeline's included.
- **Degraded flag:** the account document `integrations:degraded`, as on iOS.
- **Debug:** `--ez timeline-fixture true` answers every range from `views/debug/TimelineFixture` (the Philadelphia day).
- **Transit trips:** `LocationHistory.decode` reads `transitLegs` one leg at a time, dropping any that don't read. `lib/timeline/TimelineRide` gives the row its lines, stations and label; the row shows `RouteBullet`s at 18 dp, and the title's semantics are replaced by `timeline.ride.label`. `TimelineDrawing.rides` feeds a `timeline-transit` source and layer added after `timeline-paths-line` in the `middle` slot. The fixture adds the R from Atlantic Av–Barclays Ctr to 25 St at 16:33.
- **Not run live:** checked on emulator-5554 through a throwaway no-auth proxy to production that answers the session and permissions and adds an active Dawarich record to `/integrations/configured`, with the day from the fixture. The request, the 502/503 handling, the cache and stale-request rules are covered by `TimelineStoreTest` with a fake fetcher, and `DawarichConfigTest` opens the web's sealed envelope. Seen: one day at half height framed on the map, This week with day headers, the chart picking a day, dark mode.

## Acceptance checks

1. **Web to app.** With Dawarich connected on the web, the app's Timeline shows today's stops and trips, the same totals and the same chart as `/timeline` on the web, with no setup in the app.
2. **Credentials stay in memory.** No file, database row or log in the app's container holds the Dawarich URL or token after use (check the app's data directory and the device DB).
3. **No tracker.** An account without Dawarich sees "Connect a location tracker" and the Configure button opens Integrations settings.
4. **No access.** An account without `location:sharing` sees the upgrade message and no request is sent.
5. **Range.** Previous and next move a day at a time; This week shows the locale's week and Previous moves a whole week; the calendar picks a day; the chart's bar picks a day; a link to `/timeline?day=2026-11-02` opens that day.
6. **Cache.** Going back to a range loaded a moment ago paints at once without a spinner or a request.
7. **Midnight.** A trip that started at 23:40 yesterday appears at the top of today when today is shown.
8. **Map.** The day's trips draw in their mode colours with a casing, a pin sits at every stop, and the camera frames them above the sheet. Tapping a stop row flies to it at zoom 16. Leaving Timeline removes every timeline layer.
9. **Tracker down.** With Dawarich unreachable, the view shows "Couldn't load timeline" with the Settings button, and no error toast or banner.
10. **Units.** With imperial units, distances read in miles with the precision rule; the chart's accessibility labels do too.
11. **Unit tests** port `timeline-range.test.ts` and `timeline-days.test.ts` with the web's cases, plus the Dawarich config opening (a fixture envelope from the web) and the store's cache, LRU and stale-response rules.

## Screenshots

Use a Dawarich instance seeded with a day of data, or the data in `web/src/embed/showcase/timeline.ts`.

| Name | State | Web route |
|---|---|---|
| `light-timeline-day` | One day with stops and trips, sheet at half, map framed | `/timeline` |
| `dark-timeline-day` | as above, dark | same |
| `light-timeline-week` | This week, day headers with meta | `/timeline`, This week |
| `light-timeline-calendar` | The date picker open | `/timeline`, label tapped |
| `light-timeline-empty` | A day with no history | `/timeline?day=<empty day>` |
| `light-timeline-no-integration` | No tracker connected | `/timeline` (no Dawarich) |
| `light-timeline-error` | Dawarich unreachable | `/timeline` (bad URL) |

## Platform differences

- **The day stays in the route (iOS):** `/timeline?day=` is read when Timeline opens and isn't removed from the route afterwards (*Open questions* 4). Rewriting the route in place would rebuild the view.
- **A cached range cancels the request in flight (iOS):** the web lets an older request finish and overwrite a cached range painted after it; the app cancels it, so only the newest range ever shows.

- **Presets as a segmented control (both):** the web's toggle chips become a segmented control (iOS) or segmented buttons (Android), the platforms' idiom for picking a period, as in Health and Google Fit. HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls); M3: [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview).
- **Chart with platform tools (both):** Swift Charts on iOS and a Compose canvas on Android, with accessibility labels per bar in place of the web's hover tooltip.
- **Dates from the platform (both):** labels come from the platform's date and interval formatters, in the app's language, instead of the web's English patterns.
- **Credentials in memory only (both):** the opened Dawarich config is never written to disk. The web keeps it in `localStorage` (*Open questions*).
- **Upgrade message without billing (both):** shown even when billing is off, so the screen is never blank.
- **First day of the week (both):** This week starts on the locale's first weekday. The web uses dayjs's default, Sunday, in every language.
- **Stop pins as a symbol layer (both):** stops are drawn by the map as one layer, not one view per stop like the web's DOM markers. They look the same.

## Open questions

1. **Decrypted tracker token in `localStorage`.** `hydrateE2eeConfigs` drops `encryptedConfig` but puts the plaintext `{ url, apiToken }` into `integrationConfigurations`, which `useStorage` persists to `localStorage` (`integration-configurations`). The comment says "Don't persist the ciphertext alongside plaintext in Pinia". The intent seems to be the opposite. The token for the user's whole location history then sits unencrypted in the browser.
2. **Blank page without access when billing is off.** `UpgradeBanner` renders nothing unless `billingEnabled`, so a self-hosted user without `location:sharing` sees an empty Timeline. Its `feature="timeline"` prop is unused too.
3. **Shifting a month isn't a month.** `shiftRange` moves by the range's length in days, so This month (31 days in January) moves to Feb 1 – Mar 3, and February moves 28 days. Should a month range move by calendar month, and a week by a week (it does, by luck of rounding)?
4. **Range lost on reload.** Only `?day=` is read, and then removed from the URL, so back, reload and share drop the range. Should `day` (or `start`/`end`) stay in the URL?
5. **Error text never shown.** The store keeps the server's message and the `MissingDawarichConfigError` text, but the view always says `timeline.loadFailed`. A config that won't open (identity not ready) reads as "Couldn't load timeline" with no hint to restore the identity.
6. **Chart tooltip always in km** (`DailyDistanceChart.vue` `tooltip`), ignoring the units setting; it also uses an English date pattern.
7. **Numbered stops that aren't.** `timeline-layer.service.ts` numbers stops "so 1, 2, 3 matches the reading order" and passes `index`, but `TimelineStopMarker` ignores it and draws a plain pin. Should pins be numbered, or should the comment and prop go?
8. **Stop pins and trip rows do nothing on tap.** Should a pin select its row, or open the place there; should a trip row fit the map to that trip?
9. **Two time zones.** Day buckets use the zone the client sends, but Dawarich groups its timeline by the Dawarich user's zone. While travelling, the chart and the list can split days differently.
10. **Unused store field.** `TimelineRange.mode` is set but nothing reads it.
