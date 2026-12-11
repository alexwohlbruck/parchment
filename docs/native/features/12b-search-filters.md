# 12b · Search filters and sort

The second search phase. The results view gains a bar of controls under its header: sort, Near me or This area, an hours filter, and a filters menu that grows with the category being browsed. Typed queries like "cafes with outdoor seating open now" offer a Browse suggestion that lands on those filters already set, and the filters live in the URL so a filtered search can be shared. Needs [12 · Search](12-search.md). This phase clones:

- `web/src/components/search/SearchFilterChips.vue` and `HoursFilter.vue`
- the filter, sort and context parts of `stores/search.store.ts` (`filters`, `sortBy`, `categoryFields`, `searchContext`, `activeFilterDefs`, `activeSortDefs`, `dynamicFilterOptions`, `filteredSearchResults`, `unlistedHoursStart`, `previewHoursFilter`, `serverFilterParams`)
- in `views/search/Search.vue`: `filtersToQuery`, `restoreFiltersFromQuery`, `syncFiltersToUrl`, `nearbyBounds` and the `unlistedHoursBreak` section header
- `lib/search/`: `search-filters.ts` (`FILTER_DEFINITIONS`, `SORT_DEFINITIONS`, `generateFiltersFromFields`), `hours-filter.ts`, `filter-query.ts` and `query-intent.ts` (`intentFilters`)
- `isPlaceOpenNow`, `isPlaceOpenAt` and `isPlaceOpenUntil` from `lib/place/place-hours.ts`
- `isFilterableField` from `server/src/lib/search/tag-filters.ts`
- `components/ui/time-picker/` (the dial the hours filter uses)
- the `browse` group in `services/search/search-suggestions.service.ts` (`browseItem`)

## Scope

**In this phase:**

1. The control bar: Sort, Near me / This area, Hours and Filters, with the removable chips row below.
2. The filters: hours, access, fee, and the ones generated from the category's preset fields.
3. Sorting: Best match, Distance and Top rated.
4. Near me: searching 5 km around the user instead of the map.
5. The `sort` and `f.<id>` route params, both ways.
6. The Browse suggestion, and the filters a browse intent carries into a committed search.
7. "Hours not listed": results without hours, split below the ones that match.

**Deferred:** nothing beyond 12's list.

## Controls (`SearchFilterChips.vue`)

A row under the header, wrapping, 6 pt apart. Every control is a small outlined capsule button (24 pt tall, 12 pt text, a 14 pt Lucide glyph, on the background colour):

| Control | Glyph | Label | Shows when | Opens |
|---|---|---|---|---|
| **Sort** | `ArrowUpDown` | the selected sort's label | always | a menu of the available sorts, the current one checked |
| **Context** | `Map` / `LocateFixed` | `search.context.thisArea` / `search.context.nearMe` | the app already has a location fix | nothing; tapping toggles between the two |
| **Hours** | `Clock` | `search.hours.label`, or the active filter (`hoursFilterLabel`) | always (the hours filter is always available) | the hours sheet |
| **Filters** | `SlidersHorizontal` | `search.filters.title` | any non-hours filter exists | the filters menu |

- An active hours filter tints its button: accent border at 60 %, accent fill at 10 %, accent text.
- **Filters badge:** the number of active non-hours filters, as a small accent badge on the button's top-trailing corner, when above zero.
- **Context** asks for no permission: it's offered only when a fix exists, as the web does.

### Active chips

When any non-hours filter is set, a second wrapping row, 6 pt apart:

- One chip per active value: a toggle's label; `<label>: <option label>` for a select; one chip per selected option for a multi-select.
- Chip: a capsule with a hairline border, 12 pt medium text and a trailing 12 pt `X`. Tapping it removes that value (a toggle off, a select cleared, one option out of a multi-select).
- Then **Clear all** (`search.filters.clearAll`) in 12 pt secondary text, which resets every filter, including hours, to its default. Sort is untouched.

### Filters menu

- One row per non-hours filter, in definition order (built-ins first, then the category's fields).
- **Toggle** rows check and uncheck in place; the menu stays open.
- **Select** and **multi-select** rows open their options as a submenu, the selected ones checked. Picking a select's option sets it, or clears it if already selected; a multi-select's option toggles. The submenu stays open. With more than 15 options the submenu gets a search field.
- An active filter's row is marked as active.

## Filters (`search-filters.ts`)

A filter has an id, a type, a label, a default, a `match(place, value)` that runs on the device, and optionally a `toServerFilter(value)` that narrows category searches on the server.

### Built in (`FILTER_DEFINITIONS`)

| Id | Type | Label | Default | Options | Matches | Server |
|---|---|---|---|---|---|---|
| `hours` | custom | `search.hours.label` | none | — | below | `{ hasHours: true }` when set |
| `access` | multi-select | `place.osmTags.labels.access` | `[]` | Public `yes`, Private `private`, Permissive `permissive`, Customers `customers`, Permit only `permit`, Destination only `destination` (`search.filters.access.*`) | `tags.access` is one of them | `{ access: [...] }` |
| `fee` | select | `place.osmTags.labels.fee` | none | Free, Paid (`search.filters.fee.*`) | `tags.fee` is `no` / `yes` | `{ fee: 'no' \| 'yes' }` |

### From the category (`generateFiltersFromFields`)

A category search's response carries `fieldDefinitions` (the preset's fields, localised). Each becomes a filter when:

- it's filterable (`isFilterableField`): type `check`, or `combo`, `semiCombo` or `radio` with options;
- its key isn't `access` or `fee`;
- no earlier field had the same key.

| Field type | Filter | Id | Label | Matches | Server |
|---|---|---|---|---|---|
| `check` | toggle, off | `tag:<key>` | the field's label, else `getOsmTagLabel(key)` | `tags[key] == "yes"` | `tags: { key: "yes" }` |
| `combo`, `radio` | select | `tag:<key>` | `getOsmTagLabel(key)` | `tags[key] == value` | `tags: { key: value }` |
| `semiCombo` | multi-select | `tag:<key>` | `getOsmTagLabel(key)` | any `;`-separated value of `tags[key]` is selected | none: device only |

Options are the field's `options` in order: label the option's string or `title`, else the key title-cased with `_` as spaces.

Text and brand searches have no fields, so they get the built-ins only. Fields reset with each new search.

### Applying them (`filteredSearchResults`)

1. Keep the results every filter matches (unset filters match everything).
2. Sort, unless the sort is Best match (below).
3. With an hours filter: results whose hours match come first, then those with no hours to check (`matchesHoursFilter` is null), in the same relative order. Results whose hours don't match are already gone.

The map layer (12) shows this filtered list, not the raw one.

**Server side:** a category search sends `sort` (the sort's `serverValue`), `filter` (`access`, `fee`, `hasHours`) and `tags` (the `tag:` filters with a server form), each only when non-empty (`serverFilterParams`). Changing a filter or the sort doesn't re-run the search on the web: it filters and sorts what's loaded, and the next search or page carries the new params. The apps match; see *Open questions*.

## Hours (`hours-filter.ts`, `HoursFilter.vue`)

### The value

One string, stored under the `hours` id:

| Value | Means |
|---|---|
| `now` | open now |
| `at@HH:mm` | open the next time the place's clock reads that time |
| `at@HH:mm@d` | open at that time on weekday `d` (0 = Sunday) |
| `until@HH:mm` | open now and staying open until that time |
| `until@HH:mm@d` | hours on weekday `d` that run until that time or later |

Port `parseHoursFilter`, `serializeHoursFilter`, `hoursFilterLabel` and `matchesHoursFilter` with `hours-filter.test.ts`, and `isPlaceOpenNow`, `isPlaceOpenAt` and `isPlaceOpenUntil` with their cases in `place-hours.test.ts`, on the injectable clock from 10. Each answers in the place's own time zone, and null when the place has no schedule to check. Permanently or temporarily closed is false for every mode; open 24/7 is true.

**Label** (`hoursFilterLabel`): `search.hours.openNow`; `search.hours.at` / `.until` with the time; with a day, `search.hours.dayAt` / `.dayUntil` with the weekday's short name and the time. Times drop `:00` (`omitZeroMinutes`) and follow the locale (10's *Platform differences*).

### The sheet

Opens from the Hours button.

1. **Mode:** a three-way segmented control: Open now, Open at, Open until (`search.hours.modes.*`).
2. **Day,** for Open at and Open until: a row of seven choices. The first is **Today** (or **Tomorrow** when Open at's dialled time has already passed today), standing for "no day"; then the next six weekdays by short name. Selected: accent fill.
3. **Time,** for Open at and Open until: a time dial in 5-minute steps.
4. **Footer:** a live preview, then the buttons.
   - **Preview** (`previewHoursFilter`): what the dialled filter would leave of the current results with the other filters applied: `search.hours.preview.open` with the count ("8 open"), or `…none` ("None open"), then ` · ` and `…noHours` with the count of results without hours, when any. 12 pt secondary, tabular numbers.
   - **Clear** (`search.hours.clear`), a quiet button, only when a filter is set: removes it and closes.
   - **Apply** (`search.hours.apply`), the primary button: sets the dialled filter and closes.
- **On opening,** the sheet loads the current filter. With none, it starts on Open now with the time at the next whole hour. A saved day that is today shows as Today. A saved time off the 5-minute grid rounds to the nearest step.
- Swiping the sheet away discards the draft.

### Hours not listed

While an hours filter is set and some kept results have no hours, a section header `search.hours.notListed` sits above the first of them in the list (`unlistedHoursStart`), with 12 pt above it unless it's first.

## Sort (`SORT_DEFINITIONS`)

| Id | Label | Available | Order | Server |
|---|---|---|---|---|
| `relevance` | `search.sort.relevance` | always | the server's | `relevance` |
| `distance` | `search.sort.distance` | always | nearest first from the map centre, or from the user in Near me (great-circle distance) | `distance` |
| `rating` | `search.sort.rating` | any result has a rating | highest `ratings.rating` first; unrated last | none |

The default is Best match. A sort that stops being available stays selected until the user changes it (as on the web).

## Near me (`searchContext`)

- **This area** (`map`, the default): searches as in 12.
- **Near me** (`nearby`): searches a box reaching 5 km each way from the user's location (`boundsAround`), centred on the user for text and brand searches, and sorts Distance from the user.
  - The camera doesn't follow, and moving the map never refreshes or offers Search this area.
  - Without a location fix it falls back to the map, as the web does.
- Switching re-runs the search.
- The choice lasts for the session across searches (the store doesn't reset it). See *Open questions*.

## Route params (`filter-query.ts`)

- **Writing** (`filtersToQuery`): `sort=<id>` unless Best match; `f.<id>` for each filter not at its default: `1` for a toggle, values joined with `,` for a multi-select, the value for a select or hours. Every change replaces the route's query (no history entry), keeping the other params.
- **Reading** (`parseFilterParam`), on the first load of each search, after the category's fields have arrived so `tag:` filters exist:
  - `f.openNow` (old links) reads as `hours=now`
  - an unknown filter id is ignored
  - a toggle is on for `1` or `yes`; a multi-select splits on `,`; anything else is the raw value
- **A new search** (`q`, `categoryId` or `brandKey` changes) resets filters and sort first, without writing the reset to the route, then reads the new route's params.
- Port `filtersToQuery` and `parseFilterParam` with `filter-query.test.ts`. Add `sort` and `f.*` to both URL parsers. Unknown `f.` keys parse and are ignored; the next filter change rewrites every `f.` key, dropping them, as on the web.

## Browse suggestion (`browseItem`)

When the autocomplete response's `intent` is `browse` and carries a `category`:

- **Group:** Browse (`palette.commands.search.groups.browse`), first, above Brands.
- **Row:** a `ListFilter` `ItemIcon` `sm` solid circle in the `default` colour. Title: the category's name, then each attribute's name, then Open now / Open until {time} / Open at {time} (`palette.commands.search.browse.*`), joined by ` · `. No second line.
- **Opens** category results with the category's id and name and the intent's filters (`intentFilters`, port with `query-intent.test.ts`): `f.hours` from `openUntil` (`until@HH:mm`), else `openAt` (`at@HH:mm`), else `openNow` (`now`); and `f.tag:<key>` for each of `tags`.
- A committed search whose intent is `browse` lands on the same route (12's match handling), now with its filters.

## Data

No new endpoints. The category search body gains `sort`, `filter` and `tags` (12's table). Its validation accepts `sort` of `relevance`, `distance` or `name` and `filter` with `access`, `fee` and `hasHours`; anything else is a 422.

**Stored state:** none. Filters and sort live in the route; the context in memory for the session.

## Copy

All **new** unless noted; the web's English literals become these keys in both locales (see *Dependencies*).

| Key | English |
|---|---|
| `search.sort.title` / `.relevance` / `.distance` / `.rating` | Sort / Best match / Distance / Top rated |
| `search.context.thisArea` / `.nearMe` | This area / Near me |
| `search.filters.title` / `.clearAll` | Filters / Clear all |
| `search.filters.access.public` / `.private` / `.permissive` / `.customers` / `.permit` / `.destination` | Public / Private / Permissive / Customers / Permit only / Destination only |
| `search.filters.fee.free` / `.paid` | Free / Paid |
| `search.hours.label` | Hours |
| `search.hours.modes.now` / `.at` / `.until` | Open now / Open at / Open until |
| `search.hours.openNow` / `.at` / `.until` | Open now / At {time} / Until {time} |
| `search.hours.dayAt` / `.dayUntil` | {day} at {time} / {day} until {time} |
| `search.hours.today` / `.tomorrow` | Today / Tomorrow |
| `search.hours.preview.open` / `.none` / `.noHours` | {count} open / None open / {count} no hours |
| `search.hours.clear` / `.apply` | Clear / Apply |
| `search.hours.notListed` | Hours not listed |
| `palette.commands.search.groups.browse` | Browse (exists) |
| `palette.commands.search.browse.openNow` / `.openUntil` / `.openAt` | Open now / Open until {time} / Open at {time} (exist) |
| `place.osmTags.labels.access` / `.fee` | Access / Fee (exist) |

Weekday short names come from the platform's locale (`shortWeekdaySymbols` / `DayOfWeek.getDisplayName(SHORT)`), not `WEEKDAY_LABELS`.

## Components

### iOS

- **Control bar:** a wrapping flow (10's `Layout`) of `.bordered` capsule buttons at `.controlSize(.mini)`. Sort and Filters are `Menu`s; Sort is a `Picker` with `.pickerStyle(.inline)` inside the menu so the current choice shows a checkmark. Filter submenus are nested `Menu`s; toggles are `Toggle`s inside the menu. A submenu with more than 15 options opens a sheet with a `List` and `.searchable` instead, since menus can't search. HIG: [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons), [Menus](https://developer.apple.com/design/human-interface-guidelines/menus).
- **Filters badge:** a small capsule with the count, overlaid on the button's corner.
- **Hours sheet:** a sheet with `.presentationDetents([.height(<fitted>)])`: a segmented `Picker`, a row of capsule toggles for the day, a `DatePicker` with `.datePickerStyle(.wheel)` and `displayedComponents: .hourAndMinute` with a 5-minute `minuteInterval` (through `UIDatePicker.appearance` or a wrapped `UIDatePicker`), and a footer with the preview, Clear (`.borderless`) and Apply (`.borderedProminent`). HIG: [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers), [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Active chips:** `.bordered` capsule buttons with a trailing `xmark`.

### Android

- **Control bar:** a `FlowRow` of `FilterChip`s (Hours selected when set) and `AssistChip`s (Sort, Context, Filters), at the compact chip height. Sort and Filters open `DropdownMenu`s with checked items; a filter with options opens a nested `DropdownMenu`, or with more than 15 options a `ModalBottomSheet` with a search field and a list. M3: [Chips](https://m3.material.io/components/chips/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Filters badge:** a `Badge` in a `BadgedBox` on the Filters chip.
- **Hours sheet:** a `ModalBottomSheet` holding a `SingleChoiceSegmentedButtonRow`, a row of day `FilterChip`s, a `TimeInput` or `TimePicker` snapped to 5 minutes on change, and a footer with the preview, a `TextButton` Clear and a `Button` Apply. M3: [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview), [Time pickers](https://m3.material.io/components/time-pickers/overview).
- **Active chips:** `InputChip`s with a trailing `close` icon.

## Dependencies

1. **12** (results view, store and route parsing) and 10's hours port and clock.
2. **Web i18n:** the keys under *Copy* in both locales, used by `SearchFilterChips.vue`, `HoursFilter.vue`, `search-filters.ts` (labels, options, sorts), `hours-filter.ts` (`hoursFilterLabel`, `WEEKDAY_LABELS`) and `Search.vue` ("Hours not listed"). Today all of them are English literals.
   - *Done:* every new key under *Copy* is in `en-US.json` and `es-ES.json`. `search-filters.ts` now exports `filterDefinitions(t)` and `sortDefinitions(t)` in place of `FILTER_DEFINITIONS` and `SORT_DEFINITIONS`; Access and Fee take `place.osmTags.labels.*`. `hours-filter.ts`: `hoursFilterLabel(filter, t, locale)`, and `weekdayLabel(day, locale)` (`Intl`, short weekday) replaces `WEEKDAY_LABELS`. Generated combo filters still label from `getOsmTagLabel` (English), not the server's `field.label`.
3. **Category field labels** come from the server in the request language already (`getPresetFields(preset, language)`), so the generated filters are localised without app work.

## Acceptance checks

1. **Bar.** Category results for cafes show Sort (Best match), This area (with a location fix), Hours and Filters. Text results show the same without category filters.
2. **Category filters.** Cafes' Filters menu lists Access, Fee and the cafe preset's fields (Outdoor seating, …). Turning Outdoor seating on narrows the list and the map at once, shows a removable chip and a "1" badge, and writes `f.tag:outdoor_seating=1` to the route.
3. **Hours.** Open at, Saturday, 9:00 previews the count before applying; applying labels the button "Sat at 9 AM" (in the locale's time format), keeps matching places, and lists the ones without hours under Hours not listed.
4. **Sort.** Distance reorders by distance from the map centre; Top rated appears only when a result is rated.
5. **Near me.** With a fix, switching to Near me re-searches around the user, and panning no longer offers Search this area.
6. **Deep link.** `--url "/search?categoryId=amenity/cafe&f.hours=now&sort=distance"` opens with Open now and Distance set. `f.openNow=1` reads as Open now. An unknown `f.nope=1` is ignored.
7. **Browse.** Typing "cafes with outdoor seating open now" shows a Browse row "Cafe · Outdoor seating · Open now"; tapping it opens cafes with both filters set. Committing the same query lands on the same view.
8. **Reset.** Opening a different category from results clears the filters and sort.
9. **Unit tests:** `filtersToQuery`, `parseFilterParam`, `intentFilters`, the hours filter's parse, serialise, label and match, `isPlaceOpenAt` / `isPlaceOpenUntil`, `generateFiltersFromFields`, each filter's `match` and `toServerFilter`, the sorts, `filteredSearchResults` with the hours split, and `previewHoursFilter`, with the web's cases.

## Screenshots

As in 12, plus:

| Name | State | Web |
|---|---|---|
| `light-search-filters-bar` | cafes, a filter and Open now set, chips row showing | `/search?categoryId=amenity/cafe&categoryName=Cafe&f.hours=now&f.tag:outdoor_seating=1` |
| `dark-search-filters-bar` | as above, dark | same |
| `light-search-filters-menu` | Filters menu open | `/search?categoryId=amenity/cafe&categoryName=Cafe` |
| `light-search-hours-sheet` | Hours sheet, Open at, a day and time dialled, preview showing | same |
| `light-search-hours-unlisted` | an hours filter with Hours not listed in the list | `/search?categoryId=amenity/cafe&categoryName=Cafe&f.hours=now` |
| `light-search-sort-menu` | Sort menu open | same |
| `light-search-browse` | `--search "cafes with outdoor seating open now"` | `/`, the same typed |

## Platform differences

- **Long option lists (both):** a submenu over 15 options becomes a searchable sheet, because neither platform's menus hold a search field. The web's mobile layout already uses sheets for these menus.
- **Time dial:** each platform's own time picker in 5-minute steps, in the locale's 12- or 24-hour clock, in place of the web's custom wheel.
- **Weekday names** come from the locale; the web always writes English (`WEEKDAY_LABELS`).
- **Android: submenus replace the menu in place.** Compose's `DropdownMenu` doesn't cascade, so a filter with options swaps the menu's contents for its options under a back row ([Menus](https://m3.material.io/components/menus/guidelines)). The menu stays open while values are picked.
- **Android: the time is a `TimeInput`,** the compact form of Material's [time picker](https://m3.material.io/components/time-pickers/guidelines), and snaps to 5 minutes when applied rather than while typing.
- **Android: chips keep their 48 dp touch targets,** so wrapped rows of the control bar sit 16 dp apart rather than 6.
- **iOS: the controls are one horizontally scrolling row** of small `.bordered` capsule pull-down buttons, as Apple Maps filters its results, rather than a wrapping flow; the active chips are a second scrolling row with Clear all at its end ([Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons)). Sort is an inline `Picker` in a `Menu`; Filters is a `Menu` whose toggles and submenus stay open while values are picked (`menuActionDismissBehavior(.disabled)`), with the count as a small accent badge on its corner.
- **iOS: the hours sheet** is a fitted-height sheet with a segmented control, a scrolling row of day capsules, the system time wheel (`UIDatePicker` in `.wheels` at a 5-minute interval) and a footer with the preview, Clear and Apply ([Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers), [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls)).

## Open questions

1. **Filters don't re-query.** Changing a filter or sort narrows only what's loaded. For a paged category that means "Outdoor seating" filters the first 30 cafes, and the next page (sent with the filter) may be widened differently. Should a server-side filter change re-run the search?
2. **Multi-value tag filters are device-only.** A `semiCombo` filter (cuisine, say) has no server form, so it only filters loaded pages while paging keeps loading unfiltered ones.
3. **Near me is sticky.** `searchContext` survives `clearSearchResults` and `resetFilters`, so after one Near me search every later search in the session is Near me too, with the control showing it. Should a new search start on This area?
4. **Near me without a fix.** The control only shows with a fix, but the fix can be lost afterwards; the search then silently searches the map while the control still says Near me.
5. **Server sort `name`** is accepted by `/search/category` but no client sort sends it, and Top rated has no server form, so it only orders what's loaded.
6. **A sort that disappears stays selected.** Top rated stays chosen, and the button shows "Sort", when a new page or refresh has no rated places.
7. **English labels.** Every label in this phase is an English literal on the web (*Dependencies* 2), including `hoursFilterLabel`'s "Sat at 9 AM" and the access options.
