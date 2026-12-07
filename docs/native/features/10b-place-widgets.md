# 10b · Place widgets and tabs

The second place phase. It fills in what the server attaches to a place beyond its own record: what's inside it or around it, its full OpenStreetMap details, live bike-share counts, links out to the brand and to nearby categories, and its reviews. Places with more than an overview gain a tab bar. Needs [10 · Place detail](10-place.md). This phase clones:

- `web/src/components/place/PlacePanel.vue`: the tabs, the `?tab=` query and the sticky tab bar
- `composables/place/usePlaceTabs.ts` and `useWidgets.ts`, `services/place/place-widgets.service.ts`
- `components/place/widgets/`: `PlaceWidgets.vue`, `RelatedPlacesWidget.vue`, `RelatedPlacesTab.vue`, `OsmTagsWidget.vue`, `BikeshareWidget.vue` and `PlaceBikeshare.vue`
- `components/place/details/`: `BrandSeeAllChip.vue`, `NearbyCategories.vue` and `PlaceTypeChip.vue`, and the what3words row in `DetailsList.vue`
- `components/place/card/`: `PlaceCard.vue` (the `row` variant), `PlaceListItem.vue` and `BadgedPlaceIcon.vue` (without the saved badge), with `services/place/place-display.ts` (`placeToDisplay`)
- `components/place/reviews/ReviewsSection.vue` (reading only) and `StarRating.vue`
- `components/map/markers/OffscreenMarkerHint.vue` with `lib/map-marker/edge-hint.ts`
- `components/ui/section-header/SectionHeader.vue`
- `lib/place/`: `osm-tag-display.ts`, `osm-tag-labels.ts` and `related-places.ts`
- `server/src/lib/whatfreewords/` (the what3words encoder) and the descriptor rules in `server/src/lib/place/widget-descriptors.ts`

## Scope

**In this phase:**

1. The tab bar and the `?tab=` query.
2. Widgets: related places (children, parent and admin), OpenStreetMap details, and bike share.
3. The See all brand chip and the Find nearby chips.
4. what3words in the address disclosure.
5. The off-screen pin hint.
6. The Reviews tab, reading only.
7. The `PlaceCard` row, which related places use and Search will reuse.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The transit widget (`TransitWidget.vue`, `PlaceTransitCard`, its departures tab) and the station bullets in the header | Transit | Departure boards, realtime and Portolan bullets are their own feature. Skip `transit` descriptors until then. |
| Writing a review, and the "Your review" card | 10c | Mangrove sign-in and signing |
| The saved-collection badge on `PlaceCard` icons (`BadgedPlaceIcon`) | Library | Encrypted user data |
| Opening a widget's data with no connection (`offlineWidget`) | Offline maps | |

## Tabs (`PlacePanel.vue`, `usePlaceTabs.ts`)

- **When:** the tab bar shows only when there is more than Overview: when the Reviews tab exists or any widget has registered a tab. A sparse place stays one flat page, as in 10.
- **Tabs, in order:**
  1. **Overview** (`place.tabs.overview`)
  2. **Reviews** (`place.tabs.reviews`), when `place.reviews` is non-empty, with the count as a badge. (10c also shows it when the user can write a review.)
  3. **Widget tabs**, by their `order`: related parent 20, admin 21, children 22. Each is labelled with its widget's heading.
- **Where it sits:** below the gallery, above the Overview content. Everything above it (header, actions, chips, gallery) stays on every tab; the sources box stays below every tab.
- **Sticky:** scrolling pins the bar under the sheet's top chrome. Once pinned, an opaque background fades in behind it over 200 ms.
- **Selecting** a tab scrolls the bar so the tab is centred, and replaces the route's `tab` query: no history entry, and `overview` drops the query.
- **Deep links:** `/place/node/<id>?tab=related:children` opens on that tab as soon as it registers. A tab that doesn't exist (yet) shows Overview.
- **Overview content**, in order: Details, the widgets in the server's order, the See all brand chip, then Find nearby. The widget content of Overview stays alive while another tab is selected, so widgets can keep their tabs registered.

## Widgets (`useWidgets.ts`)

The details response carries `widgets: WidgetDescriptor[]`. The server builds them (`resolveWidgetDescriptors`), in this order: transit, bike share, OpenStreetMap details, related children, then related admin or parent.

- **Static** descriptors (`dataType: static`) carry their response as JSON in `params.staticData`. Decode and show straight away.
- **Async** descriptors fetch `GET /places/widgets/<type>` with the descriptor's `params` as the query, all in parallel.
  - While loading: a skeleton with rounded corners and the descriptor's `estimatedHeight` as its minimum height.
  - On failure the widget doesn't show. There is no error state.
- **Key:** `type`, or `type:<strategy>` when the params have a `strategy`, so several related-places widgets coexist (`descriptorKey`).
- **Replacing:** a new place cancels the previous place's widget requests and clears their state.
- **Query passthrough:** the route's `?complex=1` is added to every async request (`urlParams`). Only the transit widget reads it; parse it now so the route keeps it.
- **Unknown or deferred types** (`transit` for now) are skipped.

### Related places (`RelatedPlacesWidget.vue`, `RelatedPlacesTab.vue`)

Response `RelatedPlacesData`: `{ strategy, children: Place[], parents: RelatedParent[], centerLat, centerLng, hasMore?, offset? }`.

| Strategy | When the server adds it | Heading |
|---|---|---|
| `children` | an area (way, relation or with bounds) that has `nearbyCategories` | `place.related.insideName` with the place's name, else `…insideThisPlace` |
| `admin` | the place is a city, town, village, suburb, neighbourhood, borough, county, state or country | `place.related.partOf` |
| `parent` | any other place, including coordinates | `place.related.locatedIn` |

- **Hidden** when it has no children and no parents. It then unregisters its tab.
- **In Overview:**
  - A section header with the heading, tappable, with a trailing chevron: it selects this widget's tab.
  - A count badge after the heading when `hasMore` or more than 3 items: children count (or parents count), with `+` when `hasMore`.
  - Then a horizontal scroller bleeding to the sheet's edges: up to 3 children, or every parent. Each is a 256 pt-wide `PlaceCard` row, 12 pt apart, snapping to their leading edge.
- **Its tab:** a vertical list of every item as `PlaceCard` rows. For children, scrolling near the end loads the next page: the same request with `offset` = the number loaded so far (pages of 20), appended, with three skeleton rows while loading. A failed page is ignored and stops nothing; it retries on the next scroll.
- **Parents to places** (`parentToPlace`): `id`, `name`, `placeType` and `icon` only.
- **Tapping** a row opens that place (`getPlaceRoute` on its id), seeding the panel with the row's place.

### PlaceCard row (`PlaceCard.vue`, `placeToDisplay`)

The related rows use `variant: row`, `size: sm`, `density: rich`. Port `placeToDisplay` with `place-display.test.ts` and the card with `PlaceCard.test.ts`'s cases. Search reuses this component unchanged.

- **Icon:** `ItemIcon`, `sm`, solid, circle, in the category colour; `imageURL` when the display has one.
- **Title:** the place's name (`getSearchResultName`), one line. **Trailing:** when rated, an amber star, the rating to one decimal and `(<reviewCount>)`.
- **Detail lines,** each 12 pt secondary, in order, each only when present:
  1. The type (capitalised, hidden when the title isn't a real name or the type is uninformative: `place`, `poi` and the geometry words) and the hours: a clock glyph and `hoursText`, forest-600 when open and coral-500 when closed.
  2. The server's `summary`.
  3. A pin glyph and the address (`formatAddress`), unless it repeats the title.
  4. A phone glyph and the phone number.
- **Surface:** a rounded card, pressed state, the whole row tappable.

### OpenStreetMap details (`OsmTagsWidget.vue`)

A static widget: `data.value` is the place's tags with everything shown elsewhere removed by the server (names, contact, hours, addresses, the type keys, import bookkeeping and Wikidata ids; `filterOsmTags`).

- **Grouping** (`groupOsmTags`, port with `osm-tag-display.test.ts`): a key without a colon is a root; `root:sub` keys group under their root. Groups sort by `KEY_PRIORITY`, then alphabetically.
- **Layout** of each group (`groupDisplay`):
  - A root with no value and one sub-tag: one row labelled with the sub-tag's own label if it has one, else `<root label> · <sub label>`.
  - A root with no value and several sub-tags: a caption with the root's label, then the sub-tags as nested rows.
  - A root with a value: its row, then its sub-tags as nested rows (indented 12 pt, 12 pt labels).
- **Labels:** `place.osmTags.labels.<key with : and - as _>`, else the English `TAG_LABELS` entry, else the key title-cased (`getOsmTagLabel`).
- **Rows:** label in the leading 40 % in secondary text, value in the rest, wrapping. Groups divided by hairlines, in one card.
- **Values** (`formatValue`):
  1. A safe URL: an accent link opening the in-app browser.
  2. `level` with one-based floor numbering: the number + 1. The apps have no floor-numbering setting yet, so this is zero-based (the web's default).
  3. Length keys (`height`, `ele`, `width`, …) with a bare metre value: formatted as an elevation in the user's units.
  4. Date keys: `formatOsmDate` (year, month and year, or a full date, in the user's locale).
  5. Lists separated by `;`: each part title-cased, joined with `, `.
  6. `maxspeed` with a bare number: `place.osmTags.speedLimit`.
  7. `yes`, `no`, `only`, `limited`, `designated` and `permissive`: `general.yes`, `general.no` and `place.osmTags.values.*`.
  8. Anything else: title-cased (`formatWord`).
- **Tapping a value** that isn't a link copies the raw value, confirming with `place.osmTags.copiedMessage` and the row's label.

### Bike share (`PlaceBikeshare.vue`)

An async widget for rental docks, giving `BikeshareStatus`.

- **Counts,** side by side in a card, each a glyph, a large number in the display face, and a caption:
  - a scooter dock (scooters and no bikes): Scooters with `Zap`
  - otherwise Bikes with `Bike`, and E-bikes with `Zap` when there are any
  - always Docks with `SquareParking`
  - available vehicles' glyphs are in the accent; docks' in secondary. A zero is drawn in secondary.
- **Footer** under a hairline, 12 pt secondary, parts joined by ` · `:
  - a warning in the destructive colour with a triangle: "Out of service" (not renting or returning), "Not renting", or "No open docks"
  - `place.bikeshare.updated` with `general.timeAgo.*` from `lastReported` ("Updated 5m ago"), refreshed every minute
  - the network (`systemName`, else `operator`)
- **Copy:** `place.bikeshare.*`: the four captions take the count for their plural; `outOfService`, `notRenting`, `noOpenDocks`; `updated` with `{time}`.

## Brand and nearby

### See all brand (`BrandSeeAllChip.vue`)

- **Brand:** `place.brand`, else built from `tags`: `brand:wikidata` as the key, else `name:<brand lowercased, spaces collapsed>`. No brand, no chip.
- **Chip:** `place.brand.seeAll` with the brand name, led by a 20 pt circular `ItemIcon` (Lucide `Store`, solid) showing `brand.logoUrl` when present.
- **Tap:** Search results with `brandKey`, `brandName`, and the place's `lat` and `lng`.

### Find nearby (`NearbyCategories.vue`, `PlaceTypeChip.vue`)

- **When:** `place.nearbyCategories` is non-empty.
- **Header:** `place.nearby.findNearby`, then the chips in a wrapping row.
- **Chip:** the category name led by a 20 pt circular solid `ItemIcon` (`icon` or `MapPin`, `iconPack` defaulting to Maki), in the category colour.
- **Tap:** Search results with `categoryId` = `presetId`, `categoryName` = name and `categoryIconCategory`.

## what3words

- Add a row to the address disclosure after Plus code: `Grid3x3`, `place.details.what3words`, value `///<three.words>`, with Copy and View on OpenStreetMap like the others.
- Compute it on the device with the ported encoder (`server/src/lib/whatfreewords/index.ts`: `createWhatFreeWords`, `decodeRegions`, `latLngToWords`), tested with `whatfreewords.test.ts`.
- Bundle `whatfreewords-words.txt` (365 KB) and `whatfreewords-regions.bin` (1.1 MB) as app resources, loaded off the main thread on first use and kept for the session.
- If loading or encoding fails, leave the row out. Drop a result that arrives after the place has changed.

## Off-screen pin hint (`OffscreenMarkerHint.vue`)

- **When:** the selected pin's point is outside the map area left visible by the sheet and controls (`edgeHint`, port with `edge-hint.test.ts`). Hidden while the point is inside it.
- **Where:** on the visible area's edge, inset 36 pt, on the line from its centre toward the pin. Repositioned on every camera move. Fades in and out over 150 ms.
- **Look:** a 44 pt circle in the pin's colour with a 3 pt white border and a white `MapPin`, and a small white arrowhead on its rim pointing at the pin.
- **Tap:** re-frames the place exactly as on opening (`returnToPlace`). Accessibility label `map.returnToPlace`.

## Reviews tab (reading)

The web shows reviews only inside the Reviews tab, always expanded (`ReviewsSection` with `expanded`).

- **Heading:** `place.reviews.title`.
- **Summary,** when `ratings.rating` is set: the rating × 5 to one decimal, large; five amber stars filled to the rounded rating; `place.reviews.ratings` with the review count (plural).
- **Each review** (`place.reviews[].value`):
  - stars when it has a `rating` (0–1, × 5), then the author's name in plain text
  - the text
  - a secondary line: the source's name (looked up in `place.sources` by `sourceId`), the relative date of `createdAt` in the user's locale, and a thumbs-up with `helpfulCount` when it's above zero
- **Empty:** `place.reviews.empty`. (Unreachable until 10c, since the tab only exists when there are reviews.)
- **Mangrove link:** when the place has a Mangrove source URL, a link `place.reviews.writeOnMangrove` opens it in the in-app browser. 10c replaces it with in-app writing when the integration allows.

## Data

| Call | Auth | Used for |
|---|---|---|
| `GET /places/widgets/:type` with the descriptor's params (+ `complex`) | None; the `/places` rate limit of 300 per client applies | Related places pages, bike share |

`:type` is `related_places`, `bikeshare` or `osm_tags` (`transit` deferred). An unknown type is a 400, a provider failure a 500 with `{ message }`.

**Types to add** (`server/src/types/place-widget.types.ts`, `place-transit.types.ts`): `WidgetDescriptor`, `WidgetResponse<T>`, `RelatedPlacesData`, `RelatedParent`, `BikeshareStatus`, and `Review` from `place.types.ts`.

**Stored state:** none. The tab is in the route; widget data lives with the place.

**Routes:** the place routes gain the `tab` and `complex` query parameters in the URL parser, both ways. Search results gains `brandKey`, `brandName`, `lat` and `lng` (the web's `SEARCH_RESULTS` query).

## Copy

| Key | English |
|---|---|
| `place.tabs.overview` / `.reviews` | Overview / Reviews |
| `place.related.insideName` / `.insideThisPlace` / `.locatedIn` / `.partOf` | Inside {name} / Inside this place / Located in / Part of |
| `place.brand.seeAll` | See all {name} |
| `place.nearby.findNearby` | Find nearby |
| `place.details.what3words` | what3words |
| `map.returnToPlace` | Return to place |
| `place.listItem.openNow` | Open now |
| `place.osmTags.labels.*` (106 keys), `place.osmTags.values.*`, `place.osmTags.speedLimit` | per `en-US.json` |
| `general.yes` / `general.no` | Yes / No |
| `place.reviews.title` / `.ratings` / `.empty` / `.writeOnMangrove` | Reviews / {count} rating \| {count} ratings / No reviews yet. / Write a review on Mangrove |
| `place.bikeshare.*` | Bike \| Bikes, E-bike \| E-bikes, Scooter \| Scooters, Dock \| Docks, Out of service, Not renting, No open docks, Updated {time} |

All exist in English and Spanish.

## Components

### iOS

- **Tabs:** a segmented control (`Picker` with `.segmented`) under the actions: Overview, Reviews (when the place has reviews) and About (when the OpenStreetMap details have rows). It shows only with more than Overview. Selecting a segment replaces the route's `tab` query and swaps the content below in place with a fade. Related groups don't get segments; they are sections in Overview whose See all pushes their list. HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Section header:** 14 pt semibold secondary text; tappable ones are buttons with a trailing `chevron.right`.
- **Scrollers:** `ScrollView(.horizontal)` with `.scrollTargetBehavior(.viewAligned)` and `.contentMargins(.horizontal, 12)`.
- **Chips:** capsule buttons with a leading `ItemIcon`.
- **OSM details:** a `Grid` per group in a rounded card; values are buttons copying with a success haptic.
- **Bike share:** three `Gauge`-free number columns; numbers in the display face, `.contentTransition(.numericText())` when they refresh.
- **Off-screen hint:** an overlay on the map container, positioned from `convert(_:toPointTo:)` on every region change.
- **Reviews:** a stars view built from `star.fill` / `star.leadinghalf.filled` / `star`, and `RelativeDateTimeFormatter`.

### Android

- **Tabs:** `PrimaryScrollableTabRow`, pinned with `stickyHeader` in the panel's `LazyColumn`; the container colour animates in once pinned. Counts are `Badge`s. M3: [Tabs](https://m3.material.io/components/tabs/overview).
- **Section header:** `titleSmall` in `onSurfaceVariant`; tappable ones carry `chevron_right`.
- **Scrollers:** `LazyRow` with `rememberSnapFlingBehavior` and 12 dp content padding.
- **Chips:** `AssistChip` with a leading `ItemIcon`. M3: [Chips](https://m3.material.io/components/chips/overview).
- **OSM details:** rows in an `OutlinedCard` with `HorizontalDivider`s between groups.
- **Bike share:** an `OutlinedCard` with three columns; `AnimatedContent` on the numbers.
- **Off-screen hint:** a composable over the map, positioned with `projection.toScreenLocation` on every camera move.
- **Reviews:** star glyphs `star`, `star_half` and `star_outline`; `DateUtils.getRelativeTimeSpanString`.

## Dependencies (outside the apps)

1. ~~**Web i18n for bike share.**~~ Done: `place.bikeshare.*` in both locales, used by `PlaceBikeshare.vue`.
2. ~~**Assets:**~~ Done: `scripts/export-native-assets.ts` copies the two what3words data files from `server/src/lib/whatfreewords/` into `ios/Parchment/Resources/whatfreewords/` and `android/app/src/main/assets/`.

## Acceptance checks

1. **Flat vs tabbed.** A café with no reviews or related tab shows no tab bar. A mall (an area with nearby categories) shows Overview and "Inside <name>".
2. **Related children.** On the mall, the Overview preview shows 3 cards and a `20+` badge. Tapping the header opens the tab; scrolling loads the next page; tapping a row opens that place with its pin and back returns to the mall on the same tab.
3. **Deep link.** `--url "/place/way/<mall>?tab=related:children"` opens on that tab once it loads. `?tab=nope` shows Overview.
4. **Parent and admin.** A shop inside a park shows "Located in" with the park. A neighbourhood shows "Part of" with its city.
5. **OSM details.** A bike rack shows Capacity, Covered and the rest grouped, sorted as on the web; tapping a value copies it.
6. **Bike share.** A dock shows bikes, e-bikes and docks matching the web at the same moment; "Updated N min ago" ticks.
7. **Brand and nearby.** A chain store shows See all <brand> with its logo; tapping opens Search with the brand. A park shows Find nearby chips that open Search.
8. **what3words** matches the web's for the same place.
9. **Hint.** Panning the pin off-screen shows the hint on the right edge pointing at it; tapping re-frames the place.
10. **Reviews.** With a premium account, a restaurant with Foursquare tips shows the Reviews tab with its count, the summary and each tip with source and relative date in Spanish when the app is in Spanish.
11. **Unit tests:** `groupOsmTags`, `formatOsmDate`, `getOsmTagLabel`, `placeToDisplay`, `parentToPlace`, `descriptorKey`, static-widget decoding, `edgeHint` and what3words, with the web's cases.

## Screenshots

As in 10, with the fixtures recorded there plus these, recorded here at the first build:

| Fixture | Needs | Id |
|---|---|---|
| `mall` | an area with nearby categories and children | `way/184145758` (Carolina Place Mall, Pineville): 20+ children, Located in |
| `dock` | a bike-share dock | `node/13241314012` (Citi Bike, Broadway & W 48 St, New York). The server's GBFS feeds don't cover Charlotte |
| `rack` | a bike rack with several tags | `node/836057242` (Manhattan, KS): capacity, access, operator and an `MHK:*` group. No rack found with `covered` |
| `reviewed` | a place with reviews (premium account) | *to record* |

| Name | State | Route |
|---|---|---|
| `light-place-tabs` | `mall`, Overview with the tab bar and the related preview | `/place/way/<mall>` |
| `dark-place-tabs` | as above, dark | same |
| `light-place-tab-related` | `mall`, the related tab, scrolled to show paging | `/place/way/<mall>?tab=related:children` |
| `light-place-tab-pinned` | `mall`, scrolled so the tab bar is pinned | `/place/way/<mall>` |
| `light-place-osm-details` | `rack`, scrolled to the details card | `/place/node/<rack>` |
| `light-place-tab-about` | `mall`, the About segment (iOS) | `/place/way/<mall>?tab=about` |
| `light-place-bikeshare` | `dock` | `/place/node/<dock>` |
| `light-place-nearby` | `park` (from 10), Find nearby and Located in | `/place/way/<park>` |
| `light-place-reviews` | `reviewed`, Reviews tab | `/place/node/<reviewed>?tab=reviews` |
| `light-place-offscreen-hint` | `cafe`, map panned so the pin is off the right edge | `/place/node/<cafe>` |

## Platform differences

- **Tab bar (iOS):** a segmented control with a fixed set of segments (Overview, Reviews, About) rather than a tab per widget, since a segmented control can't hold a variable number of long labels. Overview holds at a glance, photos, Details, the widgets, Saved in, See all brand and Find nearby; Reviews holds the reviews; About holds the OpenStreetMap details (`place.tabs.about`, added to both web locales). `?tab=reviews` and `?tab=about` select their segment; `?tab=related:<strategy>` pushes that list once it loads.
- **Relative dates (both):** formatted by the system in the app's language. The web always writes English (dayjs has no locale set).
- **iOS: related places are a grouped list, not a card scroller.** The Overview preview is an inset-grouped list of the first places under a heading that opens the tab, and the tab is the same list, as Maps lists the places inside a place. The rows (`PlaceRow`) carry `PlaceCard`'s content (icon, name, rating, type and hours, summary, address, phone) in system type ([Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables)).
- **iOS: OSM details are caption-over-value rows** in an inset-grouped section, like the place's Details, rather than a 40 % label column. Sub-tags indent 12 pt under their group's caption.
- **iOS: Find nearby is a scrolling row of glass capsules** and See all <brand> a grouped row with the logo and a chevron, rather than wrapping web chips ([Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons)).
- **iOS: bike share uses SF Symbols and SF Rounded** (`bicycle`, `bolt.fill`, `scooter`, `parkingsign`; `.largeTitle.bold()` numbers) instead of Lucide glyphs and the display face. The count captions are `place.bikeshare.<name>.one` / `.other`, because a String Catalog plural must print its number and "Bike | Bikes" doesn't.
- **iOS: long names truncate in the sheet title** (`.inlineLarge` navigation title, see 10), e.g. "Citi Bike - Broadway & W 48 St".
- **Android: the tab bar sits under the actions,** as the Native design section of 10 asks, so the photos follow it and stay on every tab. It pins under the drag handle.
- **Android: Overview sections are divided list groups, not cards.** OSM details are 48 dp label-and-value rows (40 % label column) under dividers; the related preview is a `LazyRow` of `OutlinedCard`s and its tab a list of rows with inset dividers ([Lists](https://m3.material.io/components/lists/overview), [Cards](https://m3.material.io/components/cards/overview)).
- **Android: bike share uses Material Symbols and `displaySmall`** (`pedal_bike`, `electric_bolt`, `local_parking`) instead of Lucide glyphs and the display face, with no card around it.
- **Android: review stars are whole** (`star` and its outline), since the web rounds the rating to whole stars and never draws a half.
- **iOS: related groups push their list.** Each related group is a section in Overview whose See all (`general.seeAll`) pushes the full, paged list as its own view (`placeRelated`). The name stays pinned above the content behind the system's hard scroll edge, which replaces the pinned tab bar in `light-place-tab-pinned` ([Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Scroll views](https://developer.apple.com/design/human-interface-guidelines/scroll-views)).
- **iOS: the place card is opaque.** It uses the system background instead of the default translucent sheet, so the map's colours don't show behind text ([Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets)).

## Open questions

1. **Bare OSM ids from related parents.** The Overpass fallback returns parent ids like `relation/123` without the `osm/` prefix. `getPlaceRoute` reads that as provider `relation`, which the details endpoint rejects, so the row opens Place unavailable. The apps treat a bare `node|way|relation/<n>` id as OSM. The fix belongs in the server (prefix the id) or in `getPlaceRoute`.
2. **English-only widget copy.** Bike share is all English literals (Dependency 1), and the server's descriptor `title`s are English (unused by the panel, so harmless).
3. **Tab badge counts the user's own review.** The Reviews badge counts `place.reviews`, which can include the user's own Mangrove review that the list hides (10c). Off by one once 10c lands.
4. **Floor numbering.** `level` respects a one-based floor setting on the web; the apps have no such setting and stay zero-based. Should it come with the indoor maps floor selector?
5. **A related page that fails** is swallowed, and the sentinel stays, so the next scroll retries. There's no visible error. Fine to keep?
