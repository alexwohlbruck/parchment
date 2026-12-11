# 13c · Library: saving places

The place view gets its **Save** button. It opens a picker to file the place into collections or mark it as Home, Work or School. A saved place shows where it's saved ("Saved in"). Frequent places get a row on the dashboard and the collection list, with a dialog to set them. Bookmarks can be edited and moved. Search gains the saved-place pieces 12 left out.

Builds on [13](13-library.md) and [13b](13b-collections.md). This phase clones:

- `web/src/components/place/header/PlaceActions.vue` (the Save button)
- `components/library/collections/CollectionPicker.vue` and `components/place/details/PlaceCollections.vue`
- `components/library/bookmarks/FrequentPlacesRow.vue`, `SetFrequentDialog.vue`, `BookmarkForm.vue` and the Edit and Add to collection items of `BookmarkCard.vue`
- `services/library/bookmarks.service.ts` (create, update, remove, private points, `setFrequent`, `clearFrequent`), `bookmark-mutations.ts` and `bookmark-requests.service.ts`
- `composables/library/usePlaceCollections.ts`
- `lib/library/`: `bookmark-fields.ts`, `bookmark-history.ts`, `frequents.ts`, `collection-order.ts` (already ported) and their tests
- `lib/color/theme-color.ts` (`closestThemeColor`)
- in Search: the `frequents` group and saved badges of `services/search/search-suggestions.service.ts`, bookmark results, `getBookmarkPlaceId` (`lib/place/place-route.ts`) and `composables/place/usePlaceBadges.ts`

## Scope

**In this phase:**

1. The Save button in the place's actions row, and its saved state.
2. The collection picker: frequent quick-set, collection search, toggling membership, creating a collection, Done.
3. "Saved in" chips on the place.
4. Frequent places: the row on the dashboard and above the collection list, Set Home/Work/School/custom, Remove, Directions.
5. Editing a bookmark (name and frequent type) and adding it to collections from its row.
6. Search: the Frequents tiles for an empty query, bookmark results, and saved badges on result rows.
7. Seeding the place view from a bookmark, so a saved place paints at once.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Saving while offline | Offline maps | |
| Bookmark results without a connection (`searchLocally`) | Offline maps | 12 defers local search |

## Saving a place

### The Save button (`PlaceActions.vue`)

10 left a slot between Directions and Share. Fill it:

- **Shown** when the place has `externalIds` and the user has `library:write`.
- **Not saved:** a `BookmarkPlus` icon (outlined icon button), labelled `general.save`.
- **Saved** (in any collection, a private point, or a frequent): `BookmarkCheck`, labelled `general.saved`.
  - In exactly one collection: that collection's `xs` `ItemIcon` as a badge at the top-right.
  - In two or more: a count badge instead.
- **Accessibility label and tooltip:** `library.entities.collections.manage` when saved, otherwise `general.save`.
- **Tap** opens the picker.

**Saved state** (`usePlaceCollections`): the union of `place.collectionIds` (sent by `/places/details` when signed in), the bookmark found for the place (`place.bookmark`, or a stored bookmark with any matching provider id, `isSamePlace`), and the private collections whose decrypted points match the place by `isSamePlace`. Decrypt points for collections not yet loaded when the picker or "Saved in" needs them.

### The picker (`CollectionPicker.vue`)

A sheet with a medium detent (iOS) or a modal bottom sheet (Android). Top to bottom:

1. **Title:** `library.actions.addToCollection`.
2. **Frequent quick-set:** three equal outlined buttons, **Home**, **Work** and **School** (`library.types.*`), each with an `xs` ghost `ItemIcon` in its fixed look (`FREQUENT_META`: `Home` cobalt, `Briefcase` iris, `GraduationCap` forest).
   - The place's current type is highlighted in the accent.
   - **Tapping the active one** clears it (`clearFrequent`). **Tapping another** sets it (`setFrequent`), creating a standalone bookmark (in no collection) when the place has none.
3. **Search field:** placeholder `library.actions.searchCollections`, filtering by name.
4. **Collections** (scrolls when long):
   - **Which:** only those the user can write to (`canWriteCollection`) and that aren't locked. Archived ones only when the place is already in them.
   - **Order** is frozen when the picker opens (`collectionPickerOrder`): last saved to first, then by `updatedAt`, newest first. Collections created during this visit go at the end.
   - **Each row:** a 28 pt tinted square holding the `ItemIcon` (with the last-saved clock badge), the name, a lock glyph for private, and a check in the accent when the place is in it.
   - **Empty:** `library.empty.noCollections`, or `library.empty.searchResults` for a query.
5. **Create new collection** (`library.actions.createNewCollection`, a plus in a muted square): opens Create (13b). When a collection is made, the place is filed into it straight away.
6. **Done** (`general.done`), the primary action, closes the picker.

**Tapping a collection** (`CollectionPicker` `toggle`):

- **Private collection:**
  - When the place has a point there: `DELETE …/encrypted-points/:pointId`.
  - Otherwise: seal a new point (13) with a client-minted UUID, then `POST /library/collections/:id/encrypted-points { id, encryptedData, nonce: "" }`. The point holds the fields below, or the stored bookmark's fields when there's no fetched place.
- **The place already has a bookmark:** `PUT /library/bookmarks/:id { collectionIds: <new set> }`.
  - A 204 means the server deleted it: it's in no collection and isn't a frequent. The picker stays open and the next tap creates a new bookmark.
- **No bookmark yet:** `POST /library/bookmarks { externalIds, name, address, lat, lng, icon, iconPack, iconColor, collectionIds: [id] }` → 201.

**What a saved place records** (`placeFields`, `bookmarkFields`):

| Field | Value |
|---|---|
| `externalIds` | the place's `externalIds`. If it has none, show `services.bookmarks.saveErrorNoOsmId` and stop. |
| `lat`, `lng` | `geometry.center`. If it has none, show `services.bookmarks.saveErrorNoCoordinates` and stop. |
| `name` | the place's name, or `""` |
| `address` | `address.formatted` |
| `icon`, `iconPack` | `place.icon` |
| `iconColor` | the category colour (light flavour), snapped to the nearest theme colour (`closestThemeColor`); `cobalt` without a category |

These are stamped once and never edited, except the name.

**After each change:**

- **Optimistic:** the check and the Save button update straight away; a failure rolls them back.
- **Confirmation with Undo** (`describeSavedChange`, `lib/library/bookmark-history.ts`):
  - `history.savedTo` with **View** (`general.view`), which opens that collection.
  - `history.addedTo`, `history.removedFrom` or `history.removed`.
  - Undo labels: `history.putBack`, `history.putBackIn`, `history.changedBack`.
- **Last saved:** set `last-saved-collection-id` to the collection just saved to.
- **Errors:** `services.bookmarks.saveError`, `.updateError`, `.updateErrorNotFound`, `.removeFromCollectionError`.

### "Saved in" (`PlaceCollections.vue`)

- **Where:** in the Overview tab (10b), after the details, visits and widgets, and before See all brand and Find nearby (`PlacePanel.vue`). Before 10b lands, directly after the details cards. Shown when the place is in at least one collection.
- **Header:** `place.collections.savedIn`.
- **Chips:** wrapping, one per collection: a circular solid `xs` `ItemIcon` and the collection's display name.
- **Tap** opens the collection.

## Frequent places

### Row (`FrequentPlacesRow.vue`)

- **Where:** on the dashboard directly under the Library tiles (02), as part of the Library block (it counts toward the half height and fades with the Library), and at the top of the Collections tab.
- **Shown** once the bookmarks have loaded.
- **Tiles:** one per bookmark with a `frequentType`, then the add tile, in one sideways-scrolling row.

| Type | Icon and colour | Title | Subtitle |
|---|---|---|---|
| `home`, `work`, `school` | `Home` cobalt, `Briefcase` iris, `GraduationCap` forest | `library.types.<type>` | the address, else the name |
| `custom` | `Star` amber | the bookmark's name | the address, else nothing |

- **Tile tap:** starts Directions to the place (it becomes To; From becomes Current location when empty).
- **Tile menu** (long press on touch, secondary click with a pointer; titled with the tile's title):
  1. **Directions** (`directions.directions`).
  2. **Open** (`general.open`): the place.
  3. **Remove** (`general.remove`, destructive): `clearFrequent`, with `services.bookmarks.frequentRemoved` and **Undo**.
- **Add tile:** a dashed tile after the last one, with a plus and `dashboard.yourPlaces.add` while there are 0 or 1 frequents; with 2 or more, a square with the plus only. Its menu lists **Home**, **Work**, **School** and **Custom**, each with its `xs` ghost icon, and opens *Set frequent*.

### Frequents row design (all platforms)

One design on the web, iOS and Android; only fonts, materials and colour tokens are the platform's own. Units are px on the web, pt on iOS, dp on Android.

| Part | Value |
|---|---|
| Position | 8 below the Library grid |
| Row | Scrolls sideways under the sheet's side padding to its edges; the first tile starts at the dashboard inset (web 8 on phones, 12 in the panel; iOS 16; Android 12). Snaps tiles' leading edges to that inset. No scroll indicator |
| Gap between tiles | 8, as the Library grid |
| Tile | 160 wide, at least 60 tall, 12 padding on every side. Surface and corner radius of the Library tiles above it: web `Card` (`rounded-lg`, border, `depth`), iOS `.fill.quaternary` at 16 continuous, Android `surfaceContainerHigh` at `shapes.large` |
| Icon | `ItemIcon` `sm` (32), ghost, square, the frequent's colour from the table above; 12 from the text |
| Title | 1 line, truncated. Web `text-sm font-medium`, iOS `.subheadline.weight(.medium)`, Android `titleSmall` |
| Subtitle | 1 line, truncated, secondary colour. Web `text-xs text-muted-foreground`, iOS `.footnote` `.secondary`, Android `bodySmall` `onSurfaceVariant`. Left out when empty; the title then centres on the icon |
| Overflow | No visible button on touch. iOS: the context menu. Android: a `DropdownMenu` on long press, with a long-press haptic and *More* as the TalkBack long-click label. Web: long press or right-click, and a 28 More button over the tile's trailing edge on hover or keyboard focus |
| Add tile | Same height and radius as a tile; 1 dashed border in the border colour (Android `outlineVariant`, iOS `.separator`); a 16 (Android 18) plus and the label in the title style, secondary colour; 160 wide with the label, square (60) without |
| Press | The platform's own: web `hover:bg-secondary/40` as the Library tiles, iOS the plain button press, Android the card ripple |

### Set frequent (`SetFrequentDialog.vue`)

- **Header:** the type's icon, then:
  - Home, Work or School: `dashboard.yourPlaces.setTitle` and `.setDescription`, with `{label}`.
  - Custom: `.setCustomTitle` and `.setCustomDescription`.
- **Custom only:** a **Name** field (`dashboard.yourPlaces.customName`, placeholder `.customNamePlaceholder`).
- **Search field** (`dashboard.yourPlaces.searchPlaceholder`), focused on open except for Custom:
  - Uses 12's autocomplete request around the map centre, 150 ms after the last keystroke, cancelling the previous one.
  - Category suggestions are left out.
- **States:**
  - A spinner while the first results load.
  - `dashboard.yourPlaces.searchHint` for an empty query.
  - `dashboard.yourPlaces.noResults` when nothing matches.
- **Rows:** a ghost `sm` `ItemIcon` in the result's look, the title, and the description in small secondary text.
- **Tapping a row** runs `setFrequent(place, type, { name })` and closes.
  - The address is the part of the description after ` · `.
  - The external ids come from the result id (`deriveExternalIds`: split on the first `/`).
  - Confirms with `services.bookmarks.frequentSet` with `{label}` (the custom name, or the type), and **Undo**.

**`setFrequent`:**

- **The place already has a bookmark:** `PUT /library/bookmarks/:id { frequentType, name? }`.
- **Otherwise:** `POST /library/bookmarks` with `collectionIds: []` and `frequentType`.

**`clearFrequent`:** `PUT /library/bookmarks/:id { frequentType: null }`. The server deletes the bookmark when it's then in no collection.

## Editing a bookmark (`BookmarkCard.vue` menu, `BookmarkForm.vue`)

The place rows from 13b gain two menu items above **Remove from collection**. Rows in private collections don't get them.

1. **Edit** (`general.edit`): a sheet titled `library.dialog.editBookmark.title`, with **Save** and Cancel.
   - **Name**, required. Placeholder `library.form.placeholders.bookmarkName`. Save is disabled while it's empty.
   - **Frequent** (`library.form.frequent`): a clearable picker with the placeholder `library.form.placeholders.bookmarkType` and the options Home, Work, School and Custom.
   - Saving sends `PUT /library/bookmarks/:id { name, frequentType }` (`null` to clear), and confirms with `history.updated` and **Undo**.
2. **Add to collection** (`library.actions.addToCollection`): opens the picker for that bookmark, without the frequent quick-set.

## Search

12 left these to Library:

- **Frequents tiles.** For an empty query, a `frequents` group of tiles above the Categories chips, in the order of `SEARCH_GROUP_ORDER`: `frequents`, `suggestedCategories`, `recents`. One tile per frequent, at most 8, in the frequent look; tapping one opens the place.
- **Bookmark results.** Signed in, `GET /search` returns `type: bookmark` results. Show them as place rows in the saved look (`frequentChipMeta`). Opening one goes through `getBookmarkPlaceId` → `getPlaceRoute`, seeded from the bookmark.
- **Saved badges** (`usePlaceBadges`, `savedPlaceBadges`): place result rows whose id matches a bookmark show its collections' icons at the icon's corner, as in 13b.

## Place seed

10's seed list gains the bookmarks: when no current place matches, a bookmark whose external ids give the place id seeds the panel with its name, icon and point, and the pin shows straight away.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/bookmarks` | `library:read` | Bookmarks with `collectionIds` (also 13b) |
| `POST /library/bookmarks { externalIds, name, address?, lat, lng, icon?, iconPack?, iconColor?, frequentType?, collectionIds }` → 201 | `library:write`, editor or owner on each collection | Save. 400 for empty `externalIds` or a private collection id (`privateCollectionBookmark`); 404 or 403 for a collection the user can't write to. |
| `PUT /library/bookmarks/:id { name?, address?, lat?, lng?, frequentType?, collectionIds? }` → 200, or 204 when deleted | `library:write`, editor on every collection added or removed | Change membership, name or type. Icon fields are ignored. |
| `DELETE /library/bookmarks/:id { collectionIds }` → 204 | as 13b | |
| `POST /library/collections/:id/encrypted-points { id, encryptedData, nonce }` → 200 | `library:write`, editor or owner | Save into a private collection |
| `DELETE /library/collections/:id/encrypted-points/:pointId` → 204 | same | |
| `GET /places/details` | as 10; signed in it includes `bookmark` and `collectionIds` | Saved state |
| `GET /search?…&autocomplete=true` | as 12; signed in it includes `bookmark` results | Set frequent search, bookmark results |

`GET /library/bookmarks/frequents` exists but the web never calls it; the apps take frequents from the full list as the web does. `PUT …/encrypted-points/:pointId` is also unused: edits delete and re-create.

### Stored state

| What | Where |
|---|---|
| `last-saved-collection-id` | per device |
| Bookmarks | as 13b |

## Copy

| Key | English |
|---|---|
| `general.save` / `general.saved` / `general.done` / `general.open` / `general.remove` | Save / Saved / Done / Open / Remove |
| `library.entities.collections.manage` / `.lastSaved` | Manage collections / Last saved to |
| `library.actions.addToCollection` / `.searchCollections` / `.createNewCollection` | Add to collection / Search collections... / Create new collection |
| `library.empty.noCollections` | No collections yet |
| `library.types.home` / `.work` / `.school` / `.custom` | Home / Work / School / Custom |
| `place.collections.savedIn` | Saved in |
| `dashboard.yourPlaces.add` / `.setTitle` / `.setDescription` / `.setCustomTitle` / `.setCustomDescription` | Add frequent / Set {label} / Search for a place to use as your {label}. / Add a frequent / Name it, then search for a place. |
| `dashboard.yourPlaces.customName` / `.customNamePlaceholder` / `.searchPlaceholder` / `.searchHint` / `.noResults` | Name / e.g. Gym, Mom's house / Search for a place / Start typing to find a place. / No places found. |
| `library.dialog.editBookmark.title` / `.description` | Edit bookmark / Modify bookmark details |
| `library.form.frequent`, `library.form.placeholders.bookmarkName` / `.bookmarkType` | Frequent / Enter bookmark name / Not a frequent |
| `history.saved` / `.savedTo` / `.addedTo` / `.removedFrom` / `.removed` / `.putBack` / `.putBackIn` / `.changedBack` / `.updated` | Saved {name} / Saved {name} to {collection} / Added {name} to {collection} / Removed {name} from {collection} / Removed {name} / Put {name} back / Put {name} back in {collection} / Changed {name} back / Updated {name} |
| `services.bookmarks.saveErrorNoOsmId` / `.saveErrorNoCoordinates` / `.saveError` / `.updateError` / `.updateErrorNotFound` / `.frequentSet` / `.frequentRemoved` | Cannot bookmark place without an OSM ID / Cannot bookmark place without coordinates / Failed to save bookmark / Failed to update bookmark / Bookmark not found. It may have been deleted. / Set as {label} / {label} removed |

**Hard-coded on the web:** the bookmark form's "Name is required". The apps disable Save instead, so no key is needed.

## Components

### iOS

- **Save button:** a `.bordered` capsule icon button like Share, with SF Symbols `bookmark` / `bookmark.fill`. The single-collection badge is an `ItemIcon` `.xxs` overlay; the count is a small capsule. HIG: [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons).
- **Picker:** a `.sheet` with `.presentationDetents([.medium, .large])` and a `NavigationStack`, Done as the confirmation toolbar item. The quick-set row is three `.bordered` buttons, the active one `.borderedProminent`. Collections are a `List` with `.searchable`, rows toggling a checkmark. Tapping triggers `sensoryFeedback(.selection)`. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Saved in:** a flow of capsule buttons (the `Layout` from 10).
- **Frequents row:** *Frequents row design* above: a horizontal `ScrollView` with `.scrollTargetBehavior(.viewAligned)`, tiles styled as the dashboard's Library tiles, actions in each tile's `.contextMenu`, Add as a `Menu`.
- **Set frequent:** a `.sheet` at `.large` with `.searchable` in a `NavigationStack`, the list of results below; Custom adds a `TextField` section above.
- **Edit bookmark:** a `Form` sheet with a `Picker` for Frequent including a "Not a frequent" option.

### Android

- **Save button:** an `OutlinedIconButton` with `bookmark_add` / `bookmark_added`, the badge from `BadgedBox`. M3: [Icon buttons](https://m3.material.io/components/icon-buttons/overview), [Badges](https://m3.material.io/components/badges/overview).
- **Picker:** a `ModalBottomSheet`. The quick-set row is a `SingleChoiceSegmentedButtonRow` that allows no selection (or three `OutlinedButton`s with the active one `FilledTonalButton`). Collections are 48 dp `ListItem`s with a trailing `check`, under a search `OutlinedTextField`. Done is a filled `Button` at the bottom. M3: [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview), [Segmented buttons](https://m3.material.io/components/segmented-buttons/overview).
- **Saved in:** `AssistChip`s in a `FlowRow`.
- **Frequents row:** *Frequents row design* above: a `LazyRow` with a start-snapping fling, `Card` tiles in the Library tiles' colours with `combinedClickable` (long press opens the `DropdownMenu`), a dashed add tile.
- **Set frequent:** a full-screen dialog with a `SearchBar` and the results; Custom adds an `OutlinedTextField`.
- **Edit bookmark:** a dialog with an `OutlinedTextField` and an `ExposedDropdownMenuBox` for Frequent, with a clear item.

## Acceptance checks

1. **Save shareable.** Saving an unsaved café into a shareable collection checks it in the picker, turns the button to Saved with that collection's badge, and shows "Saved Café to Food" with View. The web shows it in that collection.
2. **Save private.** Saving into a private collection writes an encrypted point that opens on the web, with the same name, icon, colour and coordinates.
3. **Unsave.** Removing the last collection from a place that isn't a frequent deletes the bookmark; the button returns to Save, and the next tap creates it again.
4. **Two collections** give a count badge on Save and two "Saved in" chips. Each chip opens its collection.
5. **Undo** of a save removes it everywhere; Undo of a removal puts it back.
6. **Frequents.** Home from the picker creates a standalone bookmark that shows as a Home tile on the dashboard and in the Collections tab, and in the web's Frequents. Remove clears it, with Undo.
7. **Set custom.** Custom "Gym", then picking a result, gives a Star tile titled Gym.
8. **Edit bookmark.** Renaming a bookmark and setting it to Work updates the row and the dashboard.
9. **Search.** With Home set, the empty query shows the Home tile first. Typing the saved café's name lists it with its collection badge.
10. **Seed.** Opening a saved place from a collection shows its name and pin before the details load.
11. **Errors.** A place without coordinates can't be saved and shows the message. A viewer's collection is missing from the picker.
12. **Unit tests** port `bookmark-fields`, `bookmark-history`, `frequents` (`frequentChipMeta`, `deriveExternalIds`) and `closestThemeColor`, and cover the membership union in `usePlaceCollections`.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-place-saved` | A saved place: Saved with a badge, and Saved in | `/place/node/<cafe>` |
| `light-place-picker` | The picker with Home set and two collections checked | same → Saved |
| `dark-place-picker` | as above, dark | same |
| `light-dashboard-frequents` | Dashboard with Home, Work and a custom tile | `/` |
| `light-set-frequent` | Set Home with results | `/` → Add frequent → Home |
| `light-bookmark-edit` | Edit bookmark | a collection → row More → Edit |
| `light-search-frequents` | Empty search with the Frequents tiles | `/` → search field |

## Platform differences

- **Picker container:** a medium-detent sheet on iOS, a modal bottom sheet on Android. The web uses a popover on desktop and a sheet on mobile.
- **Saved colour (both):** a place's saved `iconColor` is snapped from the category's light-flavour colour; the web uses the flavour showing at the time (see *Open questions*).
- **Save button glyphs:** SF Symbols `bookmark` / `bookmark.fill` and Material `bookmark_add` / `bookmark_added`, the platforms' own bookmark symbols, instead of Lucide `BookmarkPlus` / `BookmarkCheck`.
- **Save button (Android):** a tonal pill labelled Save or Saved, like the other buttons in the place's action row (Google Maps' place sheet), rather than an `OutlinedIconButton`; the collection icon or count sits on its glyph through `BadgedBox`. M3: [Buttons](https://m3.material.io/components/buttons/overview), [Badges](https://m3.material.io/components/badges/overview).
- **Quick-set (Android):** three `OutlinedButton`s, the active one with a primary outline on `primaryContainer`, since a segmented row can't be left with nothing selected.
- **Picker taps (Android):** the check flips on tap and falls back if the request fails, with a selection haptic; one tap runs at a time.
- **Set frequent results (Android):** each result's icon takes its category's colour from the palette when the result carries none.
- **Save button (iOS):** a button in the place's glass action row, symbol over its label (Save or Saved), like Call, Website and Share beside it, rather than a lone bordered icon button. The badge sits on the symbol.
- **Saved state (iOS):** once the bookmark list has loaded, the place's collections come from its bookmark there, so a change made on this device or pushed over realtime shows at once; `collectionIds` from `/places/details` is used only until the list loads.
- **Frequents row menu (iOS):** a context menu, the platform's long-press idiom; the web shows a More button on hover. HIG: [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus).
- **Set frequent and Edit bookmark (iOS):** Cancel is the system's close button in the sheet's toolbar.

## Open questions

1. **Several Homes.** Nothing stops two bookmarks both being Home: setting Home on a second place keeps the first. Should setting a canonical type clear it from the previous place? The apps match the web.
2. **Picking Custom in Edit bookmark** sets `frequentType = custom` without asking for a name, so the tile shows the bookmark's name. Fine, or should it prompt?
3. **`{ id } as any`.** `PlaceActions` passes a fake bookmark to the picker. The apps pass the real place and bookmark.
4. **Saved colour depends on the theme at save time.** `placeFields` snaps the category colour for the *current* flavour, so the same place saved in dark mode can get a different theme colour. The apps always use the light flavour; should the web?
5. **"Modify bookmark details"** describes the mechanism. Suggest "Rename it or make it a frequent place".
