# 18b · Place visits

When the user's location tracker has seen them at a place, the place says so: "You've visited 12 times", when they were last there, since when, and how long they've spent there in all. Tapping it lists every visit by day, and each visit opens that day in Timeline. This is the "Visits on this place" row that [10](10-place.md) deferred.

Needs [18](18-timeline.md) (the tracker's credentials, the service and the Timeline route) and [10b](10b-place-widgets.md) (the place's tabs). It clones:

- `web/src/components/timeline/PlaceVisitHistoryWidget.vue` and `PlaceVisitHistoryTab.vue`
- `web/src/composables/timeline/usePlaceVisitHistory.ts`
- `web/src/services/timeline.service.ts` `fetchPlaceVisitHistory`
- its slot in `components/place/PlacePanel.vue` (Overview, after Details) and the `visits` tab through `composables/place/usePlaceTabs.ts`
- `PlaceVisitHistory` and `PlaceVisitSummary` in `server/src/types/location-history.types.ts`

## Scope

**In this phase:**

1. The visits summary in the place's Overview, shown only when there are visits.
2. The Visits tab (Android) or page (iOS): totals and every visit grouped by day.
3. Opening a visit's day in Timeline.

**Deferred:** nothing. Booking (10c) and Saved in (13c) sit around it in Overview and don't depend on it.

## When it shows

- **Only with an active tracker** (18's `isLocationHistoryActive` and credentials), and only for a place that has a centre (`geometry.center`). Otherwise nothing is requested and nothing shows.
- **Requested** when the place opens, again when its centre changes, and again when the tracker is turned on or off. A newer request cancels the older one; only the newest answer is applied.
- **Hidden** when `totalVisits` is 0, when the request fails (silently: no toast, no error row, no degraded mark), and while there's no answer yet except for the loading placeholder below.
- **Signed out**, or without `location:sharing`: never requested.

## Request

`GET /location-history/place` with the 18 credential headers and:

| Param | Value |
|---|---|
| `lat`, `lng` | the place's `geometry.center` |
| `minLat`, `minLng`, `maxLat`, `maxLng` | the place's `geometry.bounds`, when it has them |
| `recentLimit` | 100 for the tab or page; left out for the summary (the server returns 5) |

The server sizes the search area from the bounds (a house gets about 75 m, a park or stadium up to 5 km), asks Dawarich for visits in that box and keeps those whose place lies within the radius. The answer:

```
PlaceVisitHistory { totalVisits, lastVisit?, firstVisit?, totalDuration, recentVisits: PlaceVisitSummary[], source }
PlaceVisitSummary { id, startTime, endTime, duration }
```

`recentVisits` is newest first and may be empty even when `totalVisits` > 0.

**Sharing the request:** the summary and the tab each request on the web, the tab with `recentLimit=100`. The apps send one request with `recentLimit=100` when the place opens and use it for both (see *Platform differences*).

## Summary in Overview (`PlaceVisitHistoryWidget.vue`)

- **Where:** in Overview after Details, before the widgets and Saved in (`PlacePanel.vue`).
- **Loading:** a placeholder block about 120 pt tall while the first answer is pending.
- **Content**, one tappable row:
  - Leading: the History glyph in the primary colour, on a 36 pt round tint of it.
  - Title: `timeline.visits.count` with `{n}` = `totalVisits` ("You've visited once" / "You've visited 12 times").
  - Second line, joined by ` · `, in small secondary numerals:
    - `timeline.visits.lastVisit` with `{time}` = `lastVisit` as relative time ("Last visit 3 days ago"), when present
    - `timeline.visits.since` with `{date}` = `firstVisit` as month and year ("Since Mar 2024"), only when present and `totalVisits` > 1
    - `timeline.visits.total` with `{duration}` = the total-time label below ("6 hr total")
  - Trailing: a chevron.
- **Tap** opens the visits list (below).

**Total-time label** (`totalDurationLabel`): under an hour, minutes (`{n} min`); under 48 hours, whole hours (`{n} hr`); otherwise whole days (`timeline.visits.days`, "{n} day | {n} days"). Minutes and hours use `directions.duration.minutes` / `.hoursLong`.

## Visits list (`PlaceVisitHistoryTab.vue`)

- **Title** `place.tabs.visits` (the web's standalone header reads "Visit History", hard-coded; the tab is what users see).
- **Loading:** a placeholder block about 200 pt tall.
- **Totals card:**
  - Hero: `totalVisits` in large tabular numerals, then `timeline.visits.unit` ("visit | visits") beside it.
  - Three facts under a divider, each a small caption over a value: `timeline.visits.lastVisitLabel` (relative time), `timeline.visits.sinceLabel` (month and year) and `timeline.visits.totalTime` (the total-time label). A missing value shows `—`.
- **By day:** `recentVisits` grouped by the local day they started, newest day first, in one card with a rail down the leading edge and a ringed dot at each day.
  - **Day title:** `timeline.today`, `timeline.yesterday`, the weekday, month and day, or with the year when it isn't this year.
  - **Each visit:** start – end time, and the duration trailing in small secondary numerals: under a minute in seconds, under an hour in minutes, otherwise hours and minutes (`visitDurationLabel`). Uses the server's `duration`, else end minus start.
  - **Tap** a visit: opens Timeline on that day (`/timeline?day=YYYY-MM-DD`).
- **Nothing to list** (`totalVisits` 0): the tab doesn't exist, so this can't show.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /location-history/place?lat&lng[&minLat&minLng&maxLat&maxLng][&radius][&recentLimit]` + `X-Integration-Endpoint`, `X-Integration-Token` | `location:sharing` | The summary and the list |

400 (`errors.locationHistory.coordinatesRequired`, or the credential errors in 18), 502 and 503 all hide the row. Unlike Timeline, a failure here doesn't mark the tracker degraded in the apps (*Open questions*).

**Stored state:** none. The answer lives with the open place and goes when it closes.

## Copy

| Key | English |
|---|---|
| `place.tabs.visits` | Visits |
| `timeline.today` / `.yesterday` | Today / Yesterday |
| `directions.duration.minutes` / `.hoursLong` | min / hr |

New keys, see *Dependencies*:

| Key | English |
|---|---|
| `timeline.visits.count` | You've visited once \| You've visited {n} times |
| `timeline.visits.lastVisit` | Last visit {time} |
| `timeline.visits.since` | Since {date} |
| `timeline.visits.total` | {duration} total |
| `timeline.visits.unit` | visit \| visits |
| `timeline.visits.lastVisitLabel` | Last visit |
| `timeline.visits.sinceLabel` | Since |
| `timeline.visits.totalTime` | Total time |
| `timeline.visits.days` | {n} day \| {n} days |

## Components

### iOS

Present the list the way iOS lists Significant Locations (Settings → Privacy → Location Services → System Services): a place's visits as plain rows grouped by date.

- **Summary:** a row in its own inset-grouped section, as the place's other Overview sections: a 32 pt `ItemIcon`-sized circle with `clock.arrow.circlepath` in `.tint`, the title in `.body`, the second line in `.subheadline` secondary with monospaced digits, and a disclosure chevron. The whole row is a `NavigationLink`.
- **List:** a pushed view, not a segment. The segmented control keeps its fixed Overview / Reviews / About (10b), and Visits pushes like a related group's See all. An inset-grouped `List`: the totals as the first section (the count in `.largeTitle` with monospaced digits, the facts as three `LabeledContent`-style columns in `.caption` / `.subheadline`), then one `Section` per day with its title as the header. Rows 44 pt: the time range in `.body`, the duration trailing in `.subheadline` secondary. Drop the web's rail and dots; section headers carry the days. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Relative time:** `Date.RelativeFormatStyle(presentation: .named, unitsStyle: .wide)`; month and year with `.dateTime.month(.abbreviated).year()`.
- **Motion (00c):** the push is the navigation stack's. Opening a visit's day pops back to the map stack and pushes Timeline, which flies the map to that day.

### Android

Present it as Google Maps does on a place you've been to ("You've been here 12 times", then your visits by date).

- **Summary:** a 56 dp row in Overview's divided list group (10b's Overview idiom): a 36 dp `primaryContainer` circle with the `history` symbol in `onPrimaryContainer`, title `bodyLarge`, second line `bodySmall` `onSurfaceVariant`, trailing `chevron_right`. Tapping it selects the Visits tab.
- **Tab:** `place.tabs.visits`, after the related tabs (the web's order 30, after 20–22). It registers when the answer has visits and unregisters when it hasn't. `?tab=visits` opens it.
- **List:** a totals block (count `displaySmall` with tabular figures, the unit `bodyMedium` `onSurfaceVariant`, three facts `labelMedium` over `bodyMedium`), then a sticky header per day (`titleSmall`) and 48 dp rows: the time range `bodyLarge`, the duration trailing `bodyMedium` `onSurfaceVariant`. Keep the rail and dots (`outlineVariant`, `primary`) in a 24 dp gutter, as Google Maps Timeline draws days. M3: [Lists](https://m3.material.io/components/lists/overview).
- **Relative time:** `DateUtils.getRelativeTimeSpanString`; month and year from `DateTimeFormatter.ofPattern` via the locale's best pattern for `MMMyyyy`.
- **Motion (00c):** selecting the tab is shared axis X like the other place tabs. Opening a day in Timeline is the sheet's shared axis.

## Dependencies (outside the apps)

1. **Web i18n:** the keys above. The widget and tab are hard-coded English today ("You've visited {n} times", "Last visit", "Since", "Total time", "visit/visits", "Visit History", "Yesterday", "{n} min/hr/days"). Move them to `web/src/lib/i18n/*.json` (both locales) and use them on the web.
2. **18** for the credentials, the service and `/timeline?day=`.

## iOS build notes

- **Files:** `lib/timeline/PlaceVisits` (labels and grouping), `stores/timeline/PlaceVisitsStore` (one request with `recentLimit=100`, newest answer wins, failures hide the row), `components/timeline/PlaceVisitsSummary` (the Overview row, after Details), `views/place/PlaceVisitsView` (the pushed list, route `AppRoute.placeVisits(of:)`, path `?tab=visits`).
- `PlacePanel` runs the request in a `.task(id:)` keyed to the place's centre and bounds, since the row has no view until the answer comes.
- `?tab=visits` opens the place and then pushes the list once it has visits.
- **Not run live:** the request runs only signed in with a tracker. It's covered by `PlaceVisitsStoreTests` with a fake fetcher. The screenshots show a real place (Independence Hall, from production through an auth-stripping proxy) with fixture visits (`--timeline-fixture`).

## Android build notes

- **Files:** `lib/timeline/PlaceVisits` (labels and grouping), `stores/timeline/PlaceVisitsStore` (one request with `recentLimit=100`, newest answer wins, failures hide the row), `components/timeline/PlaceVisits` (`rememberPlaceVisitRequest`, the Overview row, the tab's items), wired into `components/place/PlacePanel`.
- `PlacePanel` asks in a `LaunchedEffect` keyed to the request (centre, bounds, and whether a tracker and `location:sharing` are there), so a newer place cancels the older answer.
- **Tab:** `visits`, after the related tabs, registered while the answer has visits. The summary row selects it. Day titles are plain rows on the rail rather than sticky headers, because the place's tab bar is already the panel's pinned header.
- **Not run live:** covered by `PlaceVisitsStoreTest` with a fake fetcher. Seen on emulator-5554 with Independence Hall from production through the throwaway proxy and fixture visits (`--ez timeline-fixture true`): the Overview row, the Visits tab, and a visit opening Timeline on its day.

## Acceptance checks

1. **Shown.** A place the user has been to shows "You've visited N times" with the same N, last visit and total as the web.
2. **Hidden.** A place never visited, and every place for an account without a tracker, shows no visits row and sends no request (for the latter).
3. **Big places.** A park or stadium with bounds counts visits anywhere inside it; a house counts only visits at the house.
4. **List.** Tapping the row lists visits by day, newest first, with the same days, times and durations as the web's Visits tab.
5. **To Timeline.** Tapping a visit opens Timeline on that day, with the map framed on it.
6. **One request.** Opening a place sends one `/location-history/place` request, not two.
7. **Failure.** With Dawarich unreachable, the place opens normally, with no visits row and no error.
8. **Unit tests** cover the total-time label, the visit-duration label and the day grouping with the web's thresholds.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-place-visits-summary` | A visited place's Overview with the summary row | `/place/node/<visited place>` |
| `dark-place-visits-summary` | as above, dark | same |
| `light-place-visits-list` | The visits list with several days | `/place/node/<visited place>?tab=visits` |

## Platform differences

- **One request (both):** the apps fetch with `recentLimit=100` once and use it for the summary and the list. The web fetches twice (5, then 100) as soon as the tab registers.
- **Visits page (iOS):** a pushed list rather than a tab, because the segmented control holds a fixed set of short segments (10b). HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **No rail (iOS):** days are section headers, as in Significant Locations, rather than a rail with dots.
- **Dates from the platform (both):** relative time, month-year and day titles come from the system in the app's language; the web uses English dayjs patterns.

## Open questions

1. **Hard-coded English.** The whole widget and tab bypass i18n, including "Yesterday" while `timeline.yesterday` exists (*Dependencies*).
2. **Two requests per place.** The widget fetches 5 visits; as soon as it registers the tab, the tab's own `usePlaceVisitHistory` fetches 100 (`force-mount` keeps it alive). One request would do.
3. **Stale tab props.** The tab registers with `props: { place: props.place }` once. If the place object is replaced without `hasContent` flipping, the tab keeps the old place.
4. **Failures are silent everywhere.** `usePlaceVisitHistory` swallows every error, but `dawarichGet` still passes `integrationId`, so a 502 on a place marks Dawarich degraded on the web without telling the user why. The apps don't mark it from here; should the web match?
5. **Three duration formats.** The summary (`min / hr / days`), the visit rows (`s / min / h m`) and Timeline (`formatDurationCompact`) each format durations differently. One shared formatter would read more consistently (CLAUDE.md's duplication rule).
