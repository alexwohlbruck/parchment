# 10c · Place booking, reviews and listings

The third place phase: everything that sends the user, or their words, somewhere else. Booking links and hotel prices, writing a review on Mangrove, and (for editors) correcting which business listing a place is matched to. Needs [10](10-place.md) and [10b](10b-place-widgets.md) (the Reviews tab). This phase clones:

- `web/src/components/place/booking/`: `PlaceBooking.vue`, `BookingRow.vue`, `BookingRowSkeleton.vue`, `BookingLogo.vue` and `StayPrices.vue`
- `composables/place/usePlaceBooking.ts` and `useBookingData.ts`, `services/place/booking.service.ts`
- `lib/place/`: `place-booking.ts`, `place-stay.ts`, `booking-brands.ts` and `listing-providers.ts`
- `server/src/lib/place/booking/booking-kind.ts` and `booking-venues.ts` (shared with the web)
- `components/place/reviews/`: `ReviewsSection.vue` (writing), `ReviewForm.vue`, `StarRating.vue` and `MangroveSignIn.vue`
- `composables/place/useMangroveReview.ts` and `useCanReviewPlace.ts`, `services/place/mangrove-review.service.ts`, `stores/place/mangrove.store.ts`, `server/src/lib/place/mangrove.ts`
- `components/place/listings/`: `PlaceListings.vue` and `ListingPicker.vue`, `services/place/listings.service.ts`

## Scope

**In this phase:** the booking section with its plan picker and hotel prices, Mangrove review writing (sign in, post, edit, delete), and the business listings card.

**Deferred:** nothing. The web's in-app hotel booking ("Book in app") is only a label today; the row opens the seller's page like the others.

## Booking (`PlaceBooking.vue`, `usePlaceBooking.ts`)

### When it shows

First in the Overview content, above Details. It shows when the place is bookable and has at least one link, or has any delivery links.

**Kind** (`bookingKind` in `server/src/lib/place/booking/booking-kind.ts`, then `effectiveBookingKind` in `lib/place/place-booking.ts`):

| Kind | When |
|---|---|
| `stay` | `tourism` is hotel, motel, hostel, guest_house, apartment or chalet, unless `reservation=no` |
| `table` | `reservation`/`reservations` is yes, recommended or required, and the place is dining (`amenity` restaurant, cafe, bar, pub, biergarten or food_court, or any `cuisine`) |
| `ahead` | one of those reservation values on any other place |
| `table` / `stay` (inferred) | no kind from tags, but the dining or lodging place is "known elsewhere": `/places/booking-venues` returned venues, or `placeActions` has a reservation. Never with `reservation=no`. |

**Venues** are fetched only for dining or lodging places with an OSM id (`listingPlaceId`). A failed fetch counts as no venues, silently.

### Header

- Icon: `bed.double` / `bed` for stays, `calendar.badge.checkmark` / `event_available` otherwise. Delivery only: `bag` / `shopping_bag`.
- Title: `place.booking.title.table`, `.stay` or `.ahead`. With only delivery links: `place.booking.delivery`.
- Subtitle, not for stays: `place.booking.policy.recommended` or `.required`. (`yes` shows nothing.)
- While hotel prices show: title `place.booking.offers.title`, subtitle `…offers.subtitle`.

### Plan picker (`lib/place/place-stay.ts`)

Hidden for `ahead`. Three menu chips; nothing is stored, every place starts at the default (2 people, today, 1 night).

| Chip | Options | Label |
|---|---|---|
| Day | the next 14 days (`upcomingDays`) | `place.booking.day.tonight` for today (stays and tables), `…tomorrow`, else the locale's short weekday, month and day |
| Nights (stays only) | 1–7, 10, 14 | `place.booking.nights` |
| Party | 1–8 | `place.booking.guests` for stays, `place.booking.party` otherwise |

Port `addNights`, `defaultPlan`, `upcomingDays`, `tableTime` (19:00, or the next half hour once that's past), `dayLabelKey`, `guestMarket`, `nightlyPrice` and `groupOffers` with `place-stay.test.ts`.

### Link rows (`bookingLinks`, `deliveryLinks`, `BookingRow.vue`)

Port `place-booking.ts` with `place-booking.test.ts`, `booking-brands.ts`, `listing-providers.ts` with its test, and the server's `venuePageUrl`, `parseVenueUrl` and `venueProviderOf` with `booking-venues.test.ts`. The functions decide every row; the order is:

1. Venue pages from `/places/booking-venues` (OpenTable, Resy, Tock and SevenRooms for tables; Booking.com, Expedia and Hotels.com for stays), prefilled with the plan.
2. A booking page tagged on the place (`reservation:website` and the like): labelled as its site when known, else `place.booking.providers.venue` with a globe.
3. Reservation `placeActions`, named by brand or site.
4. Only when none of those exist: a `place.booking.notLinked` line, then searches.
   - Tables: OpenTable, Resy (US only, needs a state and city), a web search.
   - Stays: Booking.com, Expedia, Google Hotels.
   - Ahead: a web search.
   - Sites in the venues' `unlisted` list are skipped.

**Each row:** a 20 pt logo (`BookingLogo`: the brand's drawn tile from `booking-brands.ts`, else the server's image, else a letter tile), the label (`place.booking.providers.*`, `…searchOn` with `{site}`, or `…searchWeb`), an optional detail line, and a trailing external-link glyph.

- **Detail:** the site for venue and other links. For booking-site links, `place.booking.seeTimes` (`{party}`, `{when}` from `place.booking.when.*`) or `…seeRooms` (`{guests}`, `{nights}`).
- **Tap:** opens the link in the in-app browser.
- **Delivery** rows (`placeActions` of kind `delivery`) follow, under a `place.booking.delivery` sub-label when there are booking rows too.
- **Loading venues:** two skeleton rows.

### Hotel prices (`StayPrices.vue`)

For stays with an OSM id. Replaces the link rows while it has offers; if it gets none, the link rows return.

- **Request:** `GET /places/stay-offers` with the plan's checkin, checkout and adults, and currency and nationality from `guestMarket(locale)`. Re-request when the plan changes.
- **Free cancellation only** (`place.booking.offers.freeCancellationOnly`): a switch at the top, filtering the list. Nothing left: `…noneFree`.
- **Loading:** three skeleton rows.
- **Order** (`groupOffers`): featured sellers first, then an `…allOptions` sub-label and the rest cheapest first. Three of the rest show, then a button `…morePricesFrom` with `{price}` or `…morePrices` with `{n}`.
- **Row:** the seller (the app's short name for `bookHere`), its markers (`…inApp` in the accent, `…official`, and `…freeCancellation` in forest green), and the nightly price with taxes and fees (`nightlyPrice`: total ÷ nights, rounded, currency with no decimals), or `…seePrice`. Tap opens the seller's page.
- **Footer:** `…moreOnGoogleHotels`, opening Google Hotels for the plan.

## Writing reviews (`ReviewsSection.vue`, `useMangroveReview.ts`)

### Who can write (`useCanReviewPlace`)

All of:
- the place has a name, a centre and an OSM id
- the Mangrove integration's `reviews` capability is active
- its configuration has a `signerClientId`

Read both from `GET /integrations/configured` (public fields only). The Reviews tab (10b) now also exists when the user can write, even with no reviews, and shows `place.reviews.empty` then. Without the right to write, the 10b "Write a review on Mangrove" link stays.

**Subject:** `mangroveSubject` (`server/src/lib/place/mangrove.ts`, port with `mangrove.test.ts`): `geo:<lat>,<lng>?q=<name>&u=50`.

### Flow

1. **Write a review** (`place.reviews.write`) under the summary opens the form inline:
   - stars, 1–5, required, stored as 0–100 (× 20)
   - opinion (`…form.opinion`), up to 4,000 characters
   - nickname (`…form.nickname`), up to 80, defaulting to the Mangrove account's name
   - `…form.publicNotice` under the fields
   - **Post review** (`…form.post`) or, editing, **Update review** (`…form.update`) and **Delete** (`…form.delete`, destructive); and `general.cancel`
2. **Signed out of Mangrove:** the action waits and the sign-in panel shows: `…signIn.title`, `…signIn.description`, and one button per provider: OpenStreetMap, Bluesky, Google, GitHub and `…signIn.passkey`. While the browser is open: `…signIn.waiting`.
3. **Sign-in** opens Mangrove's signer at `loginUrl(clientId, redirectUri, provider, state)` in an authentication browser session. The signer returns to `<web origin>/oauth/mangrove.html#…` with the session token, reviewer id, DID and `state` in the fragment. Check `state`, then `getAccount(token)` for the public key and account name. Then run the waiting action.
   - Cancelling the browser is silent. A failure shows `…signIn.failed`.
   - The session lasts 24 hours from sign-in.
4. **Posting:** `signAndSubmitReview` with `{ sub, rating, opinion, metadata: { client_id: "https://parchment.app", nickname, osm_id } }`, or `editReview` / `deleteReview` against the original review's signature. Confirm with `…form.posted`, `…updated` or `…deleted`; on failure `…form.failed`. Then refresh the place so the list updates.
5. **Expired session** (a 401): forget the session, show `…signIn.expired`, and hold the action for the next sign-in.
6. **Your review:** with a session, fetch the user's latest review on this subject (`getReviews` by `did`, else by key id). Show it as a "Your review" card (`place.reviews.yours`) above the others with an **Edit** button (`…form.edit`), and drop it from the main list by signature.

**Mangrove API.** The web uses the `mangrove-reviews` package 0.8.1 (`loginUrl`, `getAccount`, `signAndSubmitReview`, `editReview`, `deleteReview`, `revokeSession`, `getReviews`). Port those calls as plain HTTP from the package's source (`web/node_modules/mangrove-reviews/dist/signer.js.map` holds it), against the same default signer and `https://api.mangrove.reviews`. There's no private key on the device: the signer signs.

**Stored:** the session (`token`, `reviewerId`, `did`, `publicKey`, `accountName`, `expiresAt`) in the Keychain / encrypted preferences, under `mangrove-session`. Clear it on sign-out of Parchment.

## Business listings (`PlaceListings.vue`, `ListingPicker.vue`)

- **Who:** users with `places:listings:write`, on places whose OSM id is `node|way|relation/<n>`. No role has it by default.
- **Where:** below the sources box, outside the tabs.
- **Card:** `place.listings.title`, one row per provider from `GET /places/listings`:
  - matched: the listing's title (its name, or a tidied slug), then provider · address
  - unmatched: the provider, then `…notListed` (confirmed none) or `…none`
  - a `…change` button
- **Picker** (`…pickerTitle` with `{provider}`, `…pickerDescription`):
  - **Search** (searchable providers): a field prefilled with the place's name, 300 ms debounce, `GET /places/listings/candidates`; rows show title and address · distance, with a check on the current one. None: `…noCandidates`.
  - **Paste a link** (booking providers): `…pasteUrl`, validated with `parseVenueUrl`; invalid shows `…invalidUrl`. **Save** (`…save`).
  - **Not on {provider}** (`…noneOption`) as the last row, saving none.
  - **Saving:** `PUT /places/listings`. `…saved` on success, then reload the listings and refetch the place skipping the cache (`refreshPlaceDetails`). `…failed` otherwise.

## Data

| Call | Auth | Notes |
|---|---|---|
| `GET /places/booking-venues?source=osm&id=` | None | `{ venues: { provider: id }, unlisted: [provider] }`. 502 on failure. |
| `GET /places/stay-offers?source&id&checkin&checkout&adults&currency&nationality` | None | 30 a minute signed in, 6 per IP signed out. Server cache 30 min. 400 for stays outside 1–30 nights. `{ offers }`, null when nothing matched. Allow 30 s. |
| `GET /places/listings?source&id` | `places:listings:write` | `{ listings }` |
| `GET /places/listings/candidates?source&id&provider&q` | `places:listings:write` | Within 500 m, nearest first |
| `PUT /places/listings` `{ source, id, provider, providerPlaceId \| null }` | `places:listings:write` | 204; 400 `listingInvalid` / `listingUnsupported` |
| `GET /integrations/configured` | Session | Mangrove's `signerClientId` and capability state |
| Mangrove signer and `api.mangrove.reviews` | Mangrove session token | Outside Parchment's server |

## Copy

All keys exist in English and Spanish: `place.booking.*` (titles, policy, providers, party, guests, nights, day, when, offers, delivery, searchOn, searchWeb, seeTimes, seeRooms, notLinked), `place.reviews.*` (write, yours, form, signIn) and `place.listings.*`, plus `general.cancel`. See `en-US.json` for the English.

## Components

### iOS

- **Booking:** a rounded card with `Menu` chips for the plan (`.menuStyle(.button)`, `.buttonBorderShape(.capsule)`). Rows are buttons opening `SFSafariViewController`. The free-cancellation switch is a `Toggle`. HIG: [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons), [Web views](https://developer.apple.com/design/human-interface-guidelines/web-views).
- **Review form:** inline in the Reviews tab; a tappable star row (accessible as an adjustable control), a multi-line `TextField(axis: .vertical)`, and a nickname field. Delete asks for confirmation with a `confirmationDialog`. HIG: [Text fields](https://developer.apple.com/design/human-interface-guidelines/text-fields), [Action sheets](https://developer.apple.com/design/human-interface-guidelines/action-sheets).
- **Mangrove sign-in:** `ASWebAuthenticationSession` with an `.https(host:path:)` callback on the web origin's `/oauth/mangrove.html` (the app already has the domain's associated domains for passkeys). HIG: [Managing accounts](https://developer.apple.com/design/human-interface-guidelines/managing-accounts).
- **Listings picker:** a sheet with a `.searchable` list.

### Android

- **Booking:** an `OutlinedCard`; plan chips are `FilterChip`s opening `DropdownMenu`s. Rows open Custom Tabs. The switch is a `Switch` row. M3: [Chips](https://m3.material.io/components/chips/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Review form:** inline; a star row (`Modifier.selectableGroup()` with radio semantics), `OutlinedTextField`s, and an `AlertDialog` to confirm delete. M3: [Text fields](https://m3.material.io/components/text-fields/overview), [Dialogs](https://m3.material.io/components/dialogs/overview).
- **Mangrove sign-in:** an Auth Tab (`androidx.browser` `AuthTabIntent`) with the https redirect, verified by the domain's Digital Asset Links; fall back to a Custom Tab plus an App Link on `/oauth/mangrove.html`.
- **Listings picker:** a modal bottom sheet with a `SearchBar` and list. M3: [Search](https://m3.material.io/components/search/overview).

## Dependencies (outside the apps)

1. **Mangrove redirect:** the signer must accept `<web origin>/oauth/mangrove.html` as the redirect for the native apps' sign-ins (it does for the web), and the domain's `apple-app-site-association` and `assetlinks.json` must cover that path so the app, not the browser page, receives it.

## Acceptance checks

1. **Table.** A restaurant tagged `reservation=recommended` with an OpenTable venue shows "Book a table", "Reservations recommended", the plan chips, and OpenTable first; changing the party to 4 updates the detail line, and tapping opens OpenTable for 4.
2. **Search fallback.** A dining place with no venues shows "No booking page found yet" and the search rows.
3. **Hotel.** A hotel shows "Compare prices" with sellers and nightly prices for tonight, 1 night, 2 guests. Changing to 3 nights re-requests; Free cancellation only filters; "More prices" expands. With no offers it shows the link rows.
4. **Delivery.** A place with a delivery action and no booking kind shows "Order delivery" alone.
5. **Review.** With Mangrove configured, a café with no reviews shows the Reviews tab with "No reviews yet." and Write a review. Posting without a Mangrove session opens sign-in, returns, and posts; the review then shows as Your review. Editing and deleting work; the session survives a relaunch and expires after 24 hours.
6. **Listings.** An account with `places:listings:write` sees Business listings; picking a candidate saves it and the row updates. An account without it sees nothing.
7. **Unit tests:** the ported `place-booking`, `place-stay`, `listing-providers`, `booking-venues` and `mangrove` cases, and the review service's request shapes against `mangrove-review.service.test.ts`.

## Screenshots

| Fixture | Needs | Id |
|---|---|---|
| `restaurant` | `reservation` tag and a known venue | `way/323192233` (Supperland, Charlotte); the proxy adds `reservation=recommended`, an OpenTable venue and a DoorDash action |
| `hotel` | a hotel with offers | `way/985188329` (The Ivey's Hotel, Charlotte); the proxy stands in seven sellers, since production returned none |

| Name | State | Route |
|---|---|---|
| `light-place-booking-table` | `restaurant`, booking card | `/place/node/<restaurant>` |
| `light-place-booking-plan` | the party menu open | same |
| `light-place-booking-stay` | `hotel`, price list | `/place/node/<hotel>` |
| `dark-place-booking-stay` | as above, dark | same |
| `light-place-review-form` | `cafe`, the form open | `/place/node/<cafe>?tab=reviews` |
| `light-place-review-signin` | the Mangrove sign-in panel | same |
| `light-place-listings` | `restaurant`, listings card (editor account) | `/place/node/<restaurant>` |
| `light-place-listings-picker` | the Google listing's picker, searching | same |

iOS records them with `ParchmentUITests/PlaceBookingScreenshots` (plan menu, review form and sign-in, listings and picker) against a throwaway proxy that stands in the fixtures above, Mangrove's configuration and the `places:listings:write` permission; the table and stay cards are launch screenshots (`-url /place/way/<id> -sheet full`).

## Platform differences

- **iOS: captions sit inside their row.** "No booking page found yet" sits under the plan chips in the header row, and "Order delivery" and "All options" above the first row they introduce, so the card's dividers only separate rows a person can tap. Rows end in `arrow.up.right` rather than an external-link glyph.
- **iOS: the card hosts Details below it.** `PlaceBooking` wraps Details, so its venue and price lookups run even while it shows nothing (an untagged restaurant waiting on `/places/booking-venues`) without adding an empty block's spacing.
- **iOS: sign-in providers are stacked full-width buttons**, OpenStreetMap with its mark and Passkey with `person.badge.key`, since "OpenStreetMap" doesn't fit half a phone's width. There's no Cancel beside the waiting line: the authentication sheet has its own.
- **iOS: the Mangrove callback is always `https://map.parchment.app/oauth/mangrove.html`**, the domain in the app's associated domains, whichever server the app talks to.
- **iOS: Post drops the keyboard**, so the sign-in panel it may open is in view.

- **Android: the booking card stands alone above Details**, so its lookups run only while it's composed; nothing is drawn while an untagged restaurant waits on its venues.
- **Android: no Cancel is hidden while signing in;** the sign-in panel keeps Cancel, which drops the held review, since a Custom Tab has no cancel the app can see.

- **Mangrove session storage (both):** in the Keychain / encrypted preferences, since the token can sign reviews as the user. The web keeps it in plain `localStorage`.
- **Sign-in window (both):** the system authentication browser instead of a popup and a `BroadcastChannel`.

## Android as built

- **Logic** (`lib/place/booking/`): `BookingKind`, `VenuePages`, `BookingBrands`, `PlaceBookingLinks`, `PlaceStay` and `ListingProviders`; `lib/place/reviews/MangroveSubject.kt`; `lib/web/WebLink.kt` builds links as `URLSearchParams` does. Types in `types/BookingTypes.kt`. Tests: `PlaceBookingLinksTest` and `PlaceStayTest` (the web's `place-booking`, `place-stay`, `listing-providers` and `booking-venues` cases) and `MangroveReviewServiceTest` (`mangrove` and the review service's request shapes on MockWebServer).
- **Booking:** `components/place/booking/PlaceBooking.kt` is the first Overview item, an `OutlinedCard` with `FilterChip`s opening `DropdownMenu`s (the current option checked). Rows are 48 dp with a 20 dp logo in the 24 dp icon column, so titles line up with Details; captions and chips start at the titles. The plan is kept per place with `rememberSaveable`. `StayPrices.kt` has the free-cancellation `Switch` row; free cancellation is forest green (600, 400 on dark) as the open-now status, *Book in app* the theme primary.
- **Reviews:** `components/place/reviews/MangroveReviewState.kt` (`useMangroveReview` and `useCanReviewPlace`), `ReviewForm.kt` (stars as a radio group, `OutlinedTextField`s, delete confirmed in an `AlertDialog`) and `MangroveSignIn.kt` (full-width outlined buttons, OpenStreetMap with its mark and Passkey with the key). Outcomes go to the app's snackbar through `HistoryStore`. Afterwards `PlaceStore.refresh` refetches the place. The Reviews tab now exists when the person can write, with no count badge while there are no reviews.
- **Mangrove sign-in:** `services/place/MangroveSignInFlow.kt` opens the signer in a Custom Tab. `MangroveCallbackActivity` holds the App Link for `https://map.parchment.app/oauth/mangrove.html` (auto-verified with the domain's other paths), hands the URL over and returns to the app with `CLEAR_TOP | SINGLE_TOP`, closing the tab. Coming back without a callback counts as a cancel. No Auth Tab: the app is on `androidx.browser` 1.8.0, which predates `AuthTabIntent`.
- **Session:** `stores/place/MangroveStore.kt` keeps it in the Keystore-wrapped `secrets` store under `AccountSecrets.mangrove`, wiped with the account; at sign-out `UserCacheService` revokes it first (open question 4).
- **Listings:** `components/place/listings/PlaceListings.kt` below the sources for `places:listings:write` (`PermissionId.PLACES_LISTINGS_WRITE`); `ListingPicker.kt` is a modal bottom sheet with a search field, the paste field for booking providers, 48–56 dp choice rows with a check, and *Not on {provider}* last.
- **Design pass** (Pixel emulator, light and dark, through a fixture proxy standing in the session, Mangrove's configuration, venues, seven sellers and listings): table, plan menu, stay light and dark, loading, empty and error for both kinds, the review form, the sign-in panel, listings and the picker, in `/tmp/parchment-native/10c-android/`. Fixed after the first shots: the free-cancellation green on dark, and the listings card's inset dividers (the booking card has none).
- **Not run live:** the Mangrove signer (sign-in, posting, editing, deleting, *Your review*) needs a real Mangrove account and the App Link verified on a release signing key; the request shapes are unit-tested.

## Open questions

1. **Prices hide the links while loading.** For a hotel, the link rows disappear while offers load and come back if there are none, so the card jumps. Show the links until offers arrive?
2. **"Book in app" opens externally.** The marker promises in-app booking, but the row opens the seller's page like the others.
3. **Duplicate venues request.** The web calls `usePlaceBooking` twice per place (the command palette and the section), fetching `/places/booking-venues` twice. The apps fetch once.
4. **No Mangrove sign-out.** The web never revokes the session; it lingers for 24 hours. The apps revoke it (`revokeSession`) on sign-out of Parchment. Should the web offer a sign-out too?
5. **Listings without a role.** No role grants `places:listings:write` by default, so the card appears only for accounts given it by hand. Intended?
