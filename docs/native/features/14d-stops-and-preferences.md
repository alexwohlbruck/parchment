# 14d · Stops, times and route preferences

Adds stops in between, a time on any stop ("arrive by 9", "stay 30 min"), the precise places to arrive at inside a big destination (an airport's terminals), and the route preferences: avoid highways, prefer lit paths, walking speed and the rest. Fourth of seven Directions phases ([14](14-directions.md)); needs 14, and 14b for the onward-leg card.

It clones:

- in `components/directions/WaypointInput.vue`: Add stop, removing a stop, the leg rows under each stop, the per-stop time control, arrival points, `updateTimeConstraint` / `cascadeConstraints`
- `components/directions/WaypointTimePopover.vue` (stop, origin and destination modes)
- the waiting state and onward leg in `Directions.vue` and `TripDetail.vue`; `composables/directions/useOnwardLeg.ts`
- `services/directions/leg-planner.ts`; `lib/directions/leg-plan.ts`, `leg-schedule.ts`, `leg-times.ts`, `waypoint-time.ts`
- `composables/directions/useArrivalPoints.ts`, `useDestinationArrivals.ts`; `lib/directions/arrival-points.ts`; `services/place/arrival-points.service.ts`
- `components/directions/preferences/`: `RoutingPreferences.vue`, `RoutingGeneralFields.vue`, `RoutingModeFields.vue`, `PreferenceRow.vue`, `PreferenceField.vue`, `PreferenceToggle.vue`, `PreferenceValueSlider.vue`, `TripModeToggles.vue`
- `composables/directions/useRoutingPreferenceControls.ts`
- `lib/preferences/navigation-preferences.ts`; the routing, sort and excluded-mode parts of `stores/preferences/navigation-preferences.store.ts`
- `views/settings/pages/NavigationPage.vue`, sections `modes`, `trip-preference`, `routing` and `routing-<mode>`
- `collectAvailableVehicles` and `locatedVehicles` (`trip-request.ts`), once Vehicles has shipped

## Scope

**In this phase:**

1. Add stop, remove, reorder any number of stops.
2. Planning a multi-stop trip a leg at a time, the leg rows, choosing each leg's option, the waiting state ("Leave {place} when you're ready"), and the onward-leg card on the trip page.
3. A time on each stop: leave after, arrive by, any time, and how long to stay; the cascade that keeps later stops possible.
4. Arrival points under a destination and under big places in suggestions.
5. The route preferences popover in Directions.
6. Settings → Navigation: Modes I use, Trip order, Routing (general and per mode).
7. Sending the user's located vehicles, and `heldVehicle` between legs.

**Deferred:**

| What | Waits for |
|---|---|
| Settings → Navigation's Vehicles section | Vehicles |
| Its Turn-by-turn, Voice and Location marker sections | 14e, 14f |
| Syncing these to the account (`navigation.excludedModes`, `.sortPreference`, `.routing.*`) and the per-setting device-only toggle | 11b's sync, extended to the `navigation` section here |

## Stops

- **Add stop** (`directions.addStop`): a full-width outlined button under the fields. Appends an empty stop and focuses it.
- **Remove:** Clear on a stop removes its row when there are more than two; with two it empties the field (14).
- **Reorder:** drag a stop's marker. Swap buttons sit between each adjacent pair.
- **Map taps** with every stop filled append a stop (`fillWaypoint`).
- **Labels:** the middle fields' placeholder is `directions.to`.

### Legs (`leg-planner.ts`, `lib/directions/leg-plan.ts`)

With three or more filled stops, each leg (stop *i* → *i + 1*) is planned on its own, once its start is known. Port `leg-plan.ts` with `leg-plan.test.ts` and the planner's logic with an injectable fetch.

**When a leg sets off** (`legTiming`):

| Leg | Sets off |
|---|---|
| First | the trip's time (14), else now; plus the next stop's arrive-by as a deadline |
| Rider pressed Leaving now on its stop | now, with the deadline |
| The stop has Leave after | the later of that time and (previous arrival + stay) |
| The stop has a stay | previous arrival + stay; **pending** while the previous leg is still planning, **waiting** if it has no pick |
| The next stop has Arrive by | planned backwards from it |
| Otherwise | **waiting**: nothing says when the rider leaves |

- Each leg's request is 14's, with its two stops untimed and the timing applied (`departAt` → `preferredDepartureTime`, `arriveBy` on the second stop). Legs after the first send `heldVehicle`: the previous pick's `vehicleInHand`, or `null`.
- A leg is re-planned only when its stops, preferences, timing or held vehicle change (`key`). Statuses: `waiting`, `pending`, `loading`, `ready`, `failed`. A ready leg's pick defaults to its recommended option.
- **The list shows the active leg** (`activeLeg`), each option stitched after the legs already chosen in the same stretch (`stretchResponse`, `stitchLegs`): durations, distances and costs add up, segment ids gain a `leg-<n>-` prefix and a `legIndex`.
- **Choosing an option** for the active leg (`choose`): records the pick and moves on to the next leg if it isn't waiting; otherwise opens the trip (14b) with the whole chosen journey (`chosenJourney`).

### Leg rows (`legInto`)

Under every stop after the first, a 32 pt row joined to the field's bottom edge:

- The chosen option's leg chips (14's `TripLegChips`) and its time range; or `directions.legs.whenReady`, `directions.noTrips` or `directions.legs.planning` by status.
- Tapping makes that leg active. The active row has the accent background and a 2 pt primary bar on its left edge.

### Waiting

When the active leg is waiting, the results area shows, centred:

- `directions.legs.waitingTitle` ("Leave {place} when you're ready") and `directions.legs.waitingBody`
- **Leaving now** (`directions.legs.leaveNow`), only once the previous leg's arrival has passed: adds the leg to `leavingNow` and plans it from now
- **Set a time** (`directions.legs.setTime`, clock icon): opens that stop's time control

### Onward leg (`useOnwardLeg`, on the trip page)

When the next leg after the opened trip is waiting: a card with `directions.legs.next` ("Then on to {place}"), `directions.legs.whenReady`, and **Plan it** (`directions.legs.planNext`), which makes that leg active and goes back to Directions.

## Times on stops (`WaypointTimePopover.vue`, `lib/directions/waypoint-time.ts`)

Each filled stop has a time control: a compact badge in the field (iOS/Android: in the `⋮` menu as "Set time" / "Edit time", which the web hard-codes) that opens a sheet.

- **Heading:** `directions.waypointTime.leave` (origin), `.arrive` (destination), else the stop's name or `.thisStop`. When the chosen trip reaches it: `.arriving` ("You'll get here at {time}").
- **Mode:** Leave after (`.leaveAfter`) / Arrive by (`.arriveBy`); the origin is always Leave after.
- **Day:** Today / Tomorrow / Other, as 14. **Quick offsets:** +15, +30, +60 min (`QUICK_OFFSETS`). **Time:** a picker bounded by the stop's window (`stopWindows`: earliest from the legs before, latest from deadlines after), times rounded up to 5 min.
- **Any time** (`.anyTime`) clears the time.
- **Stay** (`.stay`, "Time here"), stops only: 15 min, 30 min, 1 hr (`DWELL_OPTIONS`), sent as `dwellTime`.
- **Warnings** (`constraintWarning`): "That time has passed.", "The stop before this one isn't free until {time}.", "Leaving at {time} misses the next stop." (hard-coded on the web; see *Dependencies*).
- **Buttons:** Remove (`general.remove`) and Done (`general.done`).
- **Badge text** (`constraintSummary`): "From {time}" / "By {time}" (another day adds "D MMM, "), the stay ("30 min"), or the derived arrival in secondary tone. Hard-coded "From"/"By" on the web.
- **Cascade** (`cascadeConstraints`): setting a stop later pushes any later stop that's now impossible to its earliest workable time. The origin's time is the trip's `departureTime`.
- Port `waypoint-time.ts`, `leg-schedule.ts` and `leg-times.ts` with their tests.

## Arrival points (`arrival-points.ts`, `useArrivalPoints`, `useDestinationArrivals`)

Precise places to arrive at inside a big one: an airport's terminals, a campus's car parks, by mode.

- **In suggestions:** for the first two results whose `arrivalPresetId` offers points in the current mode (`offersArrivalPointsIn`, shared with the server), fetch `GET /places/arrival-points?id=<result id>&mode=<mode>` once per mode, and list the points indented under their place (`PlaceCard` `xs`, no subtitle). More than 7 → the first 6 and a "{count} more" row (`directions.moreArrivalPoints`) that expands.
- **Under the destination:** when the destination field is untouched and focused, instead of searching its own name, list the parent place and its points with a check on the selected one (`useDestinationArrivals`: `GET /places/arrival-points?id=<osm id>&lat&lng&mode`, id only for `osm/…` places, coordinates to 5 decimals). Covers destinations set from a place page, a map tap or a link.
- Picking a point sets the stop to it.

## Route preferences

### In Directions (`RoutingPreferences.vue`)

The sliders button in the toolbar (title "Route preferences", hard-coded on the web) opens a panel:

1. **General** (`directions.preferences.general`).
2. Four icon tabs, Walking, Cycling, Transit, Driving (`directions.preferences.modes.*`). The tab follows the selected mode; with All modes, the last tab used (`routingPreferencesTab`, device), default Walking.
3. **Advanced** (`directions.preferences.advanced`), collapsed: a JSON text area for `customModelOverride`, with errors `directions.preferences.customModelObject` / `customModelInvalid`.
4. On wide layouts a Done button; on phones the sheet is dismissed by swipe.

Changes re-plan at once (14's watcher includes the preferences).

### Controls (`useRoutingPreferenceControls`, `PreferenceRow.vue`)

**Which controls show is decided by the routing engine,** not by premium. Engines are the integrations with an active `routing` capability (`integrationsStore`); each declares `metadata.supportedPreferences[key]` as `range`, `boolean` or `false` (no metadata = all `range`). A `range` key is a 0–1 slider (step 0.01) whose hint is `directions.preferences.hints.<key>.<round(v × 4)>`; a `boolean` key is a switch with the "directional" label; `false` hides it. Port `PreferenceRow` with `PreferenceRow.test.ts`.

Labels are `directions.preferences.fields.<label>`:

| Section | Field | Label | Control | Default |
|---|---|---|---|---|
| General | `routingEngine` | `routingEngine` | menu, only with more than one engine | the first |
| General | `useKnownVehicleLocations` | `knownVehicles` (+ `…Description` in Settings) | switch | on |
| General | `useKnownParkingLocations` | `knownParking` (+ description) | switch | on |
| General | `ferries` | `ferries` | slider | 0.5 |
| Walking | `hills` | `hills` / switch `avoidHills` | row; switch on = 0, off = 0.5 | 0.5 |
| Walking | `litPaths` | `litPaths` / switch `preferLitPaths` | row; on = 1, off = 0 | 0 |
| Walking | `walkingSpeed` | `walkingSpeed` | value slider 0.5–10 km/h or 0.5–6 mph, step 0.5, stored km/h | 5.1 |
| Walking | `wheelchairAccessible` | `wheelchair` | switch | off |
| Cycling | `bicycleType` | `bicycleType` | menu Road / City / Mountain (`bicycleTypes.*`) | City |
| Cycling | `safetyVsSpeed` | `safetyVsSpeed` ("Route priority"), ends `safest` / `fastest` | slider | 0.5 |
| Cycling | `hills` | as walking | | |
| Cycling | `surfaceQuality` | `surfaceQuality` / switch `preferPaved` | row; on = 1, off = 0.25 | 0.25 |
| Cycling | `cyclingSpeed` | `cyclingSpeed` | value slider 10–35 km/h or 5–22 mph, step 1, stored km/h | 18 |
| Transit | `maxWalkingDistance` | `maxWalking` | value slider 0.1–10 km or 0.1–6.2 mi, step 0.1, stored m | 1000 |
| Transit | `maxTransfers` | `maxTransfers` | stepper 0–10 | 3 |
| Transit | `transitBufferMinutes` | `arriveEarly` (+ description) | slider 0–5 min, step 1; hint `cutItFine` at 0, else `minutes`; always shown | 2 |
| Transit | `wheelchairAccessible` | `wheelchair` | switch | off |
| Driving | `highways` | `highways` / switch `avoidHighways` | row; on = 0, off = 0.5 | 0.5 |
| Driving | `tolls` | `tolls` / switch `avoidTolls` | as highways | 0.5 |
| Driving | `preferHOV` | `hov` | switch | off |

The engine-support key for max walking is `maxWalkDistance` while the stored and sent field is `maxWalkingDistance` (`server/src/types/integration/routing-capability.types.ts`).

**Sent** as 14 describes: general merged with the selected mode's slice (`multi` sends cycling's).

### Settings → Navigation (`NavigationPage.vue`, `settings.navigation.*`)

| Section | Title | Contents |
|---|---|---|
| `modes` | `settings.navigation.modes.title` ("Modes I use") + description | `TripModeToggles`: a switch per `transit`, `biking`, `bikeshare`, `driving` (`directions.tripModes.*`; rideshare hidden). Stored as the excluded list. Walking is always on. |
| `trip-preference` | `settings.navigation.tripPreference.title` | `rankBy` / `rankByDescription` with the sort menu: the default sort |
| `routing` | `settings.navigation.routing.title` | General fields, with descriptions |
| `routing-<mode>` × 4 | `settings.navigation.routing.modes.<mode>` | each mode's fields |

The Advanced custom model is Directions-only. Register these sections with 11's settings index (`shippedSections`).

### Stored state (`navigation-preferences.store.ts`)

| Key | Holds |
|---|---|
| `excluded-modes` | `TripModeToken[]` |
| `trip-sort-preference` | a sort, or null for balanced |
| `routingPreferences` | `{ general, mode: { walking, biking, driving, transit } }`; `parseRoutingPreferences` migrates the old flat object |
| `routingPreferencesTab` | the popover's last tab |

Port `navigation-preferences.ts` and the store's parse and defaults with `navigation-preferences.store.test.ts`. Keep the shape `{ excludedModes, sortPreference, routing: { general, mode } }` so 11b can sync it as `navigation`.

### Vehicles

Once Vehicles has shipped, send `availableVehicles` = the active vehicles with a known location (`locatedVehicles`: `{ id, type, energyType, name, location }`), or `[]` when `useKnownVehicleLocations` is off. `knownAccessPoints` is never sent; leave it out.

## Data

| Call | Auth | Used for |
|---|---|---|
| `POST /directions/` | As 14 | Each leg |
| `GET /places/arrival-points?id&lat&lng&mode` | Optional (`/places` group); 400 without an id or a point | Arrival points |
| integrations (11's or 09's integration list) | Signed in | Which engines and preferences exist |

## Copy

| Key | English |
|---|---|
| `directions.addStop`, `directions.moreArrivalPoints` | Add stop / {count} more |
| `directions.legs.*` | Planning… / When you're ready / Leave {place} when you're ready / The best way on depends on when you go. / Leaving now / Set a time / Then on to {place} / Plan it |
| `directions.waypointTime.*` | Leave / Arrive / This stop / You'll get here at {time} / Leave after / Arrive by / Any time / Time here / Time for {place}: {time} / Set a time for {place} |
| `directions.preferences.*` | 77 keys: sections, fields, hints, bicycle types, custom model errors |
| `settings.navigation.*` | Navigation / Modes I use / Trips only use these. Walking is always on. / Trip order / Sort trips by / Unless you pick another in the planner / Routing / Walking routes … |
| `general.remove` / `.done` | Remove / Done |

## Components

- **iOS:** the time control is a sheet (`.presentationDetents([.medium, .large])`) with a segmented mode, day chips, quick-offset buttons, a `DatePicker` and stay chips. The preferences panel is a sheet with a `Form`: `Slider`s with the hint as the value label, `Toggle`s, `Picker`s, `Stepper` for transfers, and a `TabView`-free segmented `Picker` for the mode tabs. Reorder stops with `List` `onMove` in edit mode or drag on the marker. HIG: [Sliders](https://developer.apple.com/design/human-interface-guidelines/sliders), [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles).
- **Android:** the time control and preferences are `ModalBottomSheet`s: `SingleChoiceSegmentedButtonRow`, `FilterChip`s, `TimePicker`, M3 `Slider`s with value labels, `Switch`es, and a `PrimaryTabRow` with icon tabs. Reorder with long-press drag on the marker. M3: [Sliders](https://m3.material.io/components/sliders/overview), [Switch](https://m3.material.io/components/switch/overview), [Tabs](https://m3.material.io/components/tabs/overview).

## Dependencies

1. **Web i18n** for the hard-coded strings: "Set time", "Edit time", the time warnings and "From"/"By" in `waypoint-time.ts`, and "Route preferences". Done: `directions.waypointTime.setTime` / `editTime` / `from` / `by`, `directions.waypointTime.warning.passed` / `previousBusy` / `missesNext`, and `directions.preferences.title`.
2. **Integrations list** in the apps (which routing engines are active and their `supportedPreferences`).
3. **11b** to sync the `navigation` section; until then these stay on the device.

## Acceptance checks

1. A → B → C with no times: leg 1 plans, the B row says "When you're ready", and the results area shows the waiting state; Leaving now plans leg 2 from now.
2. Setting "Stay 30 min" at B plans leg 2 from leg 1's arrival + 30 min with no prompt.
3. Arrive by 9:00 at C plans leg 2 backwards; setting B's leave-after past it shows "Leaving at … misses the next stop."
4. Choosing leg 1's second option re-plans leg 2 from its arrival and lists leg 2's options stitched after it.
5. Picking the last leg's option opens the whole journey on the trip page; an unplanned next leg shows "Then on to C".
6. Typing an airport name lists its terminals under it; an airport destination set from its place page offers its terminals when the field is focused.
7. Avoid highways re-plans a drive off the motorway; Walking speed in mph is stored in km/h; an engine without `litPaths` hides that row.
8. Turning Driving off in Settings → Modes I use leaves no driving trips.
9. Unit tests port `leg-plan`, `leg-schedule`, `leg-times`, `waypoint-time`, `arrival-points`, `navigation-preferences` and `PreferenceRow`'s mapping.

## Screenshots

| Name | State |
|---|---|
| `light-directions-three-stops` | A → B → C with leg rows |
| `light-directions-waiting` | the waiting state |
| `light-directions-stop-time` | B's time sheet with Stay 30 min |
| `light-directions-arrival-points` | an airport with terminals |
| `light-directions-preferences` | preferences, Cycling tab |
| `dark-directions-preferences` | as above, dark |
| `light-settings-navigation` | Settings → Navigation |

## Platform differences

- **iOS: Add Stop is the stops card's last row**, a plus in a tinted circle as Maps lists it, instead of a full-width outlined button under the fields ([HIG: Maps](https://developer.apple.com/design/human-interface-guidelines/maps)).
- **iOS: reordering** is a drag on a stop's marker (system drag and drop, with a 2 pt line where it will land) plus Swap between every adjacent pair; there is no edit mode. Swap sits on the divider between two stops, at the card's trailing edge.
- **iOS: the time control** is a sheet (`.medium`, `.large`): a segmented Leave after / Arrive by on stops only, a segmented Today / Tomorrow / Other with a date picker for Other, a wheel `DatePicker` bounded by the stop's window, bordered +15 / +30 / +1 hr buttons led by Any time on stops, and Time here as three toggling bordered buttons (a segmented control can't be cleared). Warnings are the section footer in orange. Remove is a destructive row, shown only when a time is set; Cancel and Done are toolbar buttons.
- **iOS: the waiting state** is a `ContentUnavailableView` with Leaving now as the prominent button and Set a time bordered.
- **iOS: the onward-leg card** is a rounded secondary row after the timeline; Plan it makes the leg active and goes back.
- **iOS: route preferences** are a `Form` sheet: General, then a segmented icon picker for the four modes with the mode's name under it, then that mode's fields, and Advanced as a `DisclosureGroup` around a monospaced text field. Weights are `Slider`s with the hint as the trailing value, switches are `Toggle`s, the bike type a menu `Picker`, transfers a `Stepper`. Speeds and distances use `Measurement` formatting ("5.1 km/h", "0.6 mi") where the web writes "5.1 kph".
- **iOS: an untouched destination's arrival points** show when the field is focused; iOS doesn't open the field by itself the first time a big destination's points arrive (the web opens its combobox once), since that would raise the keyboard unasked.
- **iOS: Settings → Navigation** lists the routing fields as settings rows with their icon tiles and descriptions, the modes as switches with the description as the section footer.
- **iOS: preferences stay on the device** in `NavigationPreferencesStore`, kept in the `{ excludedModes, sortPreference, routing }` shape for 11b.
- **iOS screenshots** come from a throwaway fixture API (synthesised trips with turns, an airport with eight concourses, an engine declaring no `litPaths`) with basemap tiles passed through from production; before and after in `/tmp/ios14-shots/before/` and `/tmp/ios14-shots/after/`. The design pass clipped the stops card so the active leg's bar and tint stay inside its corners, kept the leg row's time clear of the Swap button, and fixed preference labels that rendered as their keys.
- **Android: Add stop is a row under the stops** (a primary plus in the marker column and "Add stop"), as Google Maps lists it, instead of a full-width outlined button.
- **Android: reordering** is a long-press drag on a stop's marker, moving the stop by the rows it crosses. With two stops a swap button sits beside the fields; with more, the `⋮` menu's Clear reads Remove, and there are no swap buttons between pairs.
- **Android: the time badge** sits at the trailing end of each filled field ("From 9:00 AM", a stay, or the derived arrival in a secondary tone), and the `⋮` menu offers Set time / Edit time.
- **Android: the time control** is a `ModalBottomSheet`: a segmented Leave after / Arrive by on stops only, Today / Tomorrow / Other `FilterChip`s (a `DatePickerDialog` for Other, out-of-window days disabled), the M3 `TimePicker` dial, Any time (stops) and the quick offsets as chips, Time here as toggling `FilterChip`s, the warning in the error colour, then Remove (text button) and Done.
- **Android: leg rows** are 32 dp strips joined under their stop's field, whose bottom corners square off; the active one is on the secondary container with a 2 dp primary bar.
- **Android: the waiting state** is centred text with Leaving now as a filled button (once the previous leg's arrival has passed) and Set a time outlined.
- **Android: the onward-leg card** is a tonal surface above the timeline with Plan it as a tonal button; Plan it makes the leg active and goes back.
- **Android: route preferences** are a `ModalBottomSheet` with a `PrimaryTabRow` of four icon tabs; sliders write when released, so a drag re-plans once. Settings → Navigation lists the same fields as settings rows, each slider under its row's heading.
- **Android: preferences stay on the device** in `NavigationPreferencesStore`, which Directions and guidance share, in the `{ excludedModes, sortPreference, routing }` shape for 11b.
- **Android screenshots** come from a throwaway proxy passing production's directions and tiles through, in `/tmp/parchment-android-agent/shots/14d/`.

## Open questions

1. **Hard-coded strings** in the time control and warnings (above).
2. **`multi` uses the cycling slice** (14 *Open questions* 6): a mixed trip's walking and driving legs ignore their own preferences.
3. **`shortest`** is in the driving defaults but no control sets it.
4. **Legacy booleans** (`avoidHighways` and others) are still in the request type but never sent; the server should drop them.
