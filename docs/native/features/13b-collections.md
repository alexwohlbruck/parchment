# 13b · Library: collections

The Library opens in the content sheet with its five tabs. This phase fills the shell and the **Collections** tab:

- the collection list and a collection's page
- creating, editing, archiving and deleting collections
- private (end-to-end encrypted) collections and their places
- the Archive page
- saved places drawn on the map, and the layers sheet's Collections tab

Saving a place into a collection comes in 13c. Phase overview and the crypto: [13-library](13-library.md).

This phase clones:

- `web/src/views/library/Library.vue`, `Archive.vue` (the collections kind), `collections/Collections.vue` and `collections/Collection.vue`
- `components/library/LibraryEmptyState.vue` and `LibraryListToolbar.vue`
- `components/library/collections/`: `CollectionList.vue`, `CollectionCard.vue`, `CollectionContextMenu.vue` (minus Share, which is 13g), `CollectionForm.vue`, `collection-dialog.ts`, `CollectionLockedNotice.vue` and `PlaceTypeFilter.vue`
- `components/library/privacy/PrivacyPicker.vue` (create only; switching later is 13g)
- `components/library/bookmarks/BookmarkList.vue` and `BookmarkCard.vue` (rows and Remove from collection; the Edit and Add to collection items are 13c)
- `services/library/collections.service.ts`, `collection-envelope.ts` (owner paths; the share-envelope path is 13g), `bookmarks.service.ts` (fetch and remove), `archive.service.ts`
- `stores/library/collections.store.ts`, `bookmarks.store.ts`, `private-points.store.ts`
- `composables/library/useLibraryList.ts`, `useLibrarySort.ts`, `useArchivedItems.ts`
- `lib/library/`: `library-sort.ts`, `collection-display.ts`, `collection-order.ts`, `collection-markers.ts`, `collection-persistence.ts`, `collection-points.ts`, `collection-access.ts`, `display-metadata.ts`, `external-ids.ts`, `place-type-filter.ts`, `frequents.ts` (`frequentChipMeta`, for row looks) and their tests
- `lib/layers/saved-places-features.ts` and `saved-places-layers.ts` with their tests
- `services/layers/features/bookmarks-layer.service.ts` and `collection-markers-layer.service.ts`, and the saved-places parts of `lib/layers/core-layers.ts`
- `components/map/layers/LayerSelector.vue` (the Collections tab)

## Scope

**In this phase:**

1. **The Library shell:** title, tabs with counts, the Archived footer, and the no-permission state. The other tabs keep their placeholders until 13e and 13f.
2. **Collections tab:** search, the ownership filter, sort, create, and the list.
3. **A collection's page:** header, archived banner, locked notice, the places with the type filter, and the camera.
4. **Create, edit, archive and delete,** with undo.
5. **Private collections:** reading and writing metadata and points.
6. **Archive page** for collections.
7. **Map:** all saved places as dots and markers; an open collection's places as full markers with names.
8. **Layers sheet → Collections tab:** the master switch and one row per collection, plus Frequents and Unfiled.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The place's Save button, the collection picker, "Saved in", frequents (dashboard row and dialogs), editing a bookmark | 13c | |
| Share, collections shared with me (their envelopes), role badges and sender avatars, switching privacy after creation | 13g | Needs Friends' key pins |
| Public links and `/shared/:token` | 13h | |
| Routes, Trips, Layers and Canvases tabs and their archives | 13e, 13f | |
| Library import (Settings) | Library import | |

## Library shell (`Library.vue`)

- **Route:** `/library` redirects to `/library/collections`. Tabs are routes: `collections`, `routes`, `trips`, `layers`, `canvases`, in that order. 02 already draws them as scrolling capsules (iOS) or a scrollable tab row (Android); switching replaces the route.
- **Title:** "Library". It's hard-coded on the web; see *Dependencies*.
- **Counts:** each tab shows the number of its **unarchived** items, hidden at zero. For Layers, see 13f.
- **Archived footer:** a quiet button pinned to the bottom of the sheet, shown only while the current tab has archived items. It has an archive icon, `library.archived` and the count, and opens `/library/archive/<tab>`.
- **No permission** (the user lacks `library:read`): the web's upgrade banner (`UpgradeBanner feature="library" required-tier="basic"`) instead of the tabs. Use its copy and leave out any purchase button until Billing exists.

### Shared list behaviour (`useLibraryList`, `LibraryListToolbar`, `useLibrarySort`)

Every Library list works the same way:

- **Loading:**
  - Fetch on appear and on foreground.
  - Show a spinner only while fetching **and** the list is empty; a refresh keeps the rows.
  - With an empty list and no connection, show the offline empty state (`offline.emptyState.*`, Try again).
- **Toolbar,** one row:
  - A search field.
  - Optional filters.
  - **Sort** (`general.sort`, an up-down arrows icon). Its menu lists the options; the active one has a check and an arrow for its direction.
  - Optional add button.
- **Sort:**
  - The default is `updatedAt`, newest first.
  - Choosing the active field flips the direction. A new field starts A→Z for name and newest first otherwise (`nextSort`).
  - Names compare with the locale's collation; empty names sort first (`LIBRARY_COMPARATORS`).
- **Search:** fuzzy over the listed fields, keeping the current order. Port the web's fuzzy matcher (`lib/fuzzy`), or use a substring match on folded text and record it under *Platform differences* if the results differ.
- **Empty states** (`LibraryEmptyState`):
  - **Nothing at all:** the entity icon, the title `library.empty.message` with `{entityPlural}`, capitalised ("No collections yet"), and a small outlined button with a plus, `library.empty.action` with `{entitySingular}`, capitalised ("Create collection").
  - **Nothing matches:** a search icon, `library.empty.searchResults` with `{entityPlural}`, and a **Clear search** button (`general.clearSearch`).

## Collections tab (`CollectionList.vue`)

Top to bottom:

1. **Toolbar:**
   - Search placeholder `library.search.collections`, matching name and description.
   - **Ownership filter,** shown only once any collection is shared with the user (13g fills them). A filter icon, highlighted when not "all". Its menu has check items `library.collections.filter.all`, `.mine` and `.shared`. Mine means no role or `owner`.
   - Sort by Name, Last modified and Date added (`general.name`, `general.lastModified`, `general.dateAdded`).
   - Add (`library.actions.newCollection`, a plus) opens Create.
2. *Frequents row:* 13c.
3. **Rows:** one per **unarchived** collection, in the chosen order.
4. **Empty states:**
   - No collections: a folder icon, "No collections yet" and **Create collection**.
   - All filtered out: `library.empty.searchResults` with Clear search, or `library.empty.noCollectionsFound` without a query.

### Collection row (`CollectionCard.vue`)

A compact row (density rule, parity.md step 4); tapping it opens `/library/collections/:id`.

- **Icon:** `ItemIcon` `md` from `collectionIcon`. A locked collection draws Lucide `Lock` in `parchment`; otherwise its `icon`, `iconPack` (default Lucide) and `iconColor` (default `cobalt`). Overlays:
  - **Last saved to:** a small clock badge at the top-right, labelled `library.entities.collections.lastSaved`, when it's the last collection a place was saved to on this device.
  - *The sharer's avatar:* 13g.
- **Title:**
  - Locked: `library.entities.collections.locked`.
  - Otherwise the name, or `library.entities.collections.untitled` when it's empty.
  - A 12 pt lock glyph after it for a private collection that's open.
- **Second line:** the description, up to two lines.
- **Trailing:** a More menu (see *Collection menu*).

### Collection menu (`CollectionContextMenu.vue`)

1. **Edit** (`general.edit`, pencil) opens Edit. Hidden when locked.
2. *Share:* 13g.
3. **Archive** or **Unarchive** (`general.archive` / `general.unarchive`):
   - Optimistic, through `PUT` or `DELETE /library/collections/:id/archive`.
   - Confirms with `services.archive.archived` / `.unarchived` and **Undo**. A failure rolls back and shows `services.archive.error`.
   - Archiving the last-saved collection clears that mark.
4. **Delete** (destructive):
   - Asks first: `library.dialog.deleteCollection.title` with `{name}`, `library.dialog.deleteCollection.description`, and a destructive **Delete** (`general.delete`) with Cancel.
   - Then `DELETE /library/collections/:id`.
   - Success: `services.collections.deleteSuccess`. Failure: `services.collections.deleteError`.

### Create and edit (`collection-dialog.ts`, `CollectionForm.vue`)

| | Create | Edit |
|---|---|---|
| Title | `library.dialog.createCollection.title` (New collection) | `library.dialog.editCollection.title` (Collection details) |
| Description | `library.dialog.createCollection.description` | same text |
| Primary | **Create** (`general.create`) | **Save** (`general.save`) |

**Fields:**

- **Name** (`general.name`), required, placeholder `library.form.placeholders.collectionName` (Enter collection name). The primary stays disabled while it's empty, rather than showing the web's untranslated zod error.
- **Icon** (`general.icon`): the icon and colour picker. It defaults to Lucide `Bookmark` in `cobalt`. The picker (`IconPicker`) lists Lucide and Maki icons with a search and the theme colours. If 09 or Search already ported it, reuse that; otherwise it's new here.
- **Description** (`general.description`), three lines, placeholder `library.form.placeholders.collectionDescription`. Sent only when non-empty.
- **Privacy,** create only (`PrivacyPicker`, `library.privacy.label`). Two tiles side by side:
  - **Shareable** (`library.privacy.schemes.server-key.title` / `.description`, a globe icon). The default.
  - **Private** (`…user-e2ee.title` / `.description`, a lock). Disabled at half opacity while the identity isn't ready, with the description `library.privacy.needsIdentity`.
  - In edit, the current scheme shows as a read-only row until 13g adds switching.

**On create** (`collectionsService.createCollection`):

- **Shareable:** `POST /library/collections { name, description?, icon, iconPack, iconColor, scheme: "server-key" }`.
- **Private:**
  1. `POST /library/collections { scheme: "user-e2ee" }` with **no** plain text, to mint the id.
  2. `PUT /library/collections/:id { metadataEncrypted }`: the metadata sealed with the version 1 collection key (13).
- Confirm with `history.created` ("Created {name}") and **View** (`general.view`), which opens the collection, plus **Undo**, which deletes it. A failure shows `services.collections.createError`.

**On edit:** `PUT /library/collections/:id` with the changed fields. A shareable collection sends plain text. A private one sends only `metadataEncrypted`, re-sealed at its current `metadataKeyVersion` (the server returns 400 for plain text on a private collection). Confirm with `history.updated`; undo puts the old values back (`history.changedBack`).

## A collection's page (`Collection.vue`)

- **Open:**
  - Mark it as the open collection, so the map draws its markers (see *Map*).
  - `GET /library/collections/:id`, then hydrate it (*Private collections*).
  - A private collection that opens: fetch and decrypt its points.
  - Not found: go back to the Collections tab with `services.collections.fetchOneError`.
  - Unlike the web, reload when the id changes, so moving from one collection to another works (see *Open questions*).
- **Close:** clear the open collection and its filter.
- **Loading:** `library.loading.collection`, centred.
- **Header:**
  - The `ItemIcon` `sm`.
  - The name (semibold, one line), with a 14 pt lock after it when private and open.
  - The description in small secondary text.
  - The **Collection menu** trailing. Deleting returns to the Collections tab; editing refreshes the page.
- **Archived banner,** when `archivedAt` is set: a muted rounded box with an archive icon, `library.collections.archivedNotice` and a quiet **Unarchive**.
- **Locked notice** (`CollectionLockedNotice`), instead of the places:
  - A muted circle with a lock, the title `library.entities.collections.lockedNotice.title`, and then:
  - **Sharer known** (13g): `.reshare` with `{name}`, and no button.
  - **Otherwise:** `.description`, and an outlined **Unlock this device** (`.unlock`). It opens Restore (13), then re-hydrates and decrypts once the identity is ready.
- **Places** (`BookmarkList`):
  - **Toolbar:** search `library.search.bookmarks`, matching name, frequent type and address. Sort by Name, Last modified and Date added.
  - **Type filter** (`PlaceTypeFilter`, labelled `library.collections.filterByType`), under the toolbar:
    - A horizontal row of toggle chips: a circular `xs` `ItemIcon`, the label and a count.
    - Built by `placeTypeFacets`, keyed by each place's icon, with labels from `GET /search/categories/place-types` (Search's category store, 12).
    - Shown only when there are at least 2 types, sorted by count then label.
    - Multi-select: none selected shows all. It narrows the map markers too.
  - **Empty:** `library.empty.collectionBookmarks`, or the no-match state with Clear search.
- **Camera:** fit all the places once, as soon as any are known, max zoom 15, with the padding from 10 (`calculateFitPadding`) and the sheet at its opening height.

### Place rows (`BookmarkCard.vue`)

A compact row in the place-card style (`PlaceCard variant="row"`):

- **Title:** the place's name.
- **Second line:**
  - The capitalised frequent type, when it has one (13c sets them).
  - The address, after a small map-pin glyph.
- **Icon:** `frequentChipMeta`. A frequent uses its fixed look (13c); everything else uses the place's own `icon`, `iconPack` and `iconColor`.
- **Badges** (`savedPlaceBadges`): tiny icons of the place's *other* collections at the icon's corner. A place in no collection that isn't a frequent gets a `Bookmark` `cobalt` badge.
- **Tap:** opens the place through `getPlaceRouteFromExternalIds` (osm first, then any id), seeded with the saved name and point so the panel paints at once (the bookmark seed 10 left a slot for).
- **Menu:** **Remove from collection** (`library.actions.removeFromCollection`, destructive, a folder-minus icon). Only for owners and editors (`canWriteCollection`).
  - **Shareable:** `DELETE /library/bookmarks/:id` with the JSON body `{ collectionIds: [<this collection>] }`. The server deletes the bookmark when it's left in no collection and isn't a frequent.
  - **Private:** `DELETE /library/collections/:id/encrypted-points/:pointId`.
  - Optimistic, with undo through the history (`history.removedFrom`). A failure shows `services.bookmarks.removeFromCollectionError`.

## Private collections

All of it is `collection-envelope.ts` and `collections.service.ts`, using the formats in 13.

- **Hydrating a collection** (`hydrateDecryptedMetadata`):
  - **Own collection:** the key source is the seed.
  - **Shared with me:** the key from its share envelope (13g). Until 13g, a private shared collection is locked.
  - **`metadataEncrypted` present:** open it with the fallbacks from 13 and fill `name`, `description`, `icon`, `iconPack` and `iconColor`.
  - **On failure:** a private collection is *locked*. A shareable collection just has no name; its places still show.
  - **A shareable collection the user owns that still carries `metadataEncrypted`** (legacy): after opening it, `PUT` its metadata as plain text, which drops the envelope (`moveMetadataToCleartext`). Fire and forget.
- **Unnamed starter:** the server makes a first collection it can't name in the user's language. When a shareable collection the user owns has no name and no envelope, `PUT { name: library.entities.collections.starterName }` ("Bookmarks").
- **Places of a private collection** (`decryptPoints`):
  - `GET /library/collections/:id/encrypted-points`, then open each point with the key at the collection's current `metadataKeyVersion`.
  - A point that won't open is skipped, not fatal.
  - Decrypt lazily: when the collection's page opens, or when its map row is switched on.
  - Concurrent requests for one collection share a single fetch.
- **Where decrypted data lives:** points in memory only (`private-points.store`), cleared at sign-out. The collection list may be cached on the device for a fast first paint, but strip the decrypted metadata of private collections before writing it (`persistableCollection`).
- **Places in shareable collections** come in `GET /library/collections/:id` as `bookmarks`, and for the map from `GET /library/bookmarks` (each with `collectionIds`, newest first).

## Archive page (`Archive.vue`, collections)

- `/library/archive/collections`, in the content sheet. Title `library.archive.title.collections`.
- **Rows:** the same collection rows; their menu offers **Unarchive** in place of Archive.
- **Empty:** an archive icon and `library.archive.empty`.
- Archiving is per user (`collection_archives`), so a share recipient's archive is their own.

## Map

### All saved places (`bookmarks-layer.service.ts`, `saved-places-features.ts`)

- **Source** `bookmarks-source-internal` (GeoJSON), from the shareable bookmarks plus the decrypted points of private collections that are switched on.
- **Look** (`selectSavedPlaceFeatures`): a place takes the look of its parent collection, the first *visible* one in `collectionIds` (most recently added). A frequent uses its fixed look. Otherwise `Bookmark` in `cobalt`. `iconColor` is resolved to a hex colour for the paint.
- **`bookmarks-circles-internal`** (circle, minzoom 10):
  - **Colour:** the feature's colour.
  - **Radius:** interpolated by zoom: 1 at z10.5, 2.5 at z13.5, 6 at z14, and 9.5 (half of `MARKER_PLATE_SIZE`) at z15.
  - **Opacity:** fades in from 0 at z10 to 1 at z10.5, for the fill and the stroke.
  - **Stroke:** width 0.5 at z13.5 to 1.5 at z15, in `MARKER_CONTRAST_COLOR` (`#0D0D0D` when the light's brightness is ≤ 0.25, `#FFFFFF` from 0.3).
- **`bookmarks-icons-internal`** (symbol, minzoom 13.5):
  - **Image** `bm-<iconPack>-<icon>`: the glyph alone, in the contrast colour, rendered at run time from 09a's Lucide font or Maki art.
  - **Size** follows the circle (`markerGlyphSizeForRadius`).
  - **Opacity:** 0 at z13.5 to 1 at z14.
  - Overlap allowed.
- **Order:** both draw above the basemap's POIs and below the selected-place pin (10).
- **Visibility** comes from the layers sheet's Collections tab. A place in several collections draws if any of them is on.
- **Tap** opens the place, before the basemap POI tap from 10.

### An open collection (`collection-markers-layer.service.ts`, `collection-markers.ts`)

- **Contents:** while a collection's page is open, its places after the type filter, in list order.
- **Source** `collection-markers-source-internal`.
- **Markers,** `collection-markers-internal` (symbol):
  - A full-size disc badge with the place's **own** icon, tinted with its colour (`collectionMarkerSpec`, `poiBadgeTint`).
  - Built with the badge renderer from 12. Full size at every zoom, overlap allowed, `symbol-sort-key` = list index.
- **Labels,** `collection-labels-internal`, filtered to features with a name:
  - The name in the marker's ink colour with a halo.
  - The lettering is borrowed from the basemap's POI label layer (`basemapPoiLook`, as 12 does).
- **POIs:** hide the basemap's POIs while a collection is open (`effectivePoiLabels` gains `!openCollection`, as 12 noted).
- **Tap** opens the place.

### Layers sheet → Collections tab (`LayerSelector.vue`, `saved-places-layers.ts`)

This replaces 09's empty state whenever the user has any collection.

- **Master row:**
  - A ghost `xs` `Bookmark` in `parchment`, `layers.selector.savedPlaces` ("Show saved places"), and `layers.selector.placeCount` with `{count}`.
  - A switch for the virtual group `virtual:saved-places`.
- **Rows** (`buildSavedPlacesGroup`), in the 09 row style:
  - One per unarchived collection (`virtual:collection:<id>`), in its own icon and colour.
  - **Frequents** (`virtual:collection:frequents`, `layers.savedPlaces.frequents`).
  - **Unfiled** (`virtual:collection:uncategorized`, `layers.savedPlaces.uncategorized`).
  - Each with a switch.
- **Storage:** visibility is stored through 09's layer-visibility overrides, under the same ids as the web.
- **Locked private collections** draw no places and their switch is disabled.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/collections` | `library:read` | Owned collections, with `archivedAt` |
| `GET /library/collections/shared-with-me` | `library:read` | Listed here; opened in 13g |
| `GET /library/collections/:id` | `library:read`, owner or recipient | The collection with `role` and `bookmarks` (empty for private) |
| `GET /library/collections/:id/encrypted-points` → `{ points: [{ id, collectionId, userId, encryptedData, nonce, createdAt, updatedAt }] }` | `library:read`, owner or recipient | Private places |
| `POST /library/collections` → 200 `Collection` | `library:write` | Create. 400 when plain text is sent for a private collection. |
| `PUT /library/collections/:id` | `library:write`, owner or editor | Edit. Plain text for shareable, only `metadataEncrypted` (+ `metadataKeyVersion`) for private. |
| `DELETE /library/collections/:id` → 204 | `library:write`, owner | Delete. Places stay saved. |
| `PUT` / `DELETE /library/collections/:id/archive` → `{ id, archivedAt }` | `library:write`, per user | Archive |
| `GET /library/bookmarks` → `BookmarkWithCollections[]` | `library:read` | Shareable saved places, for the map and rows |
| `DELETE /library/bookmarks/:id` with JSON body `{ collectionIds }` → 204 | `library:write`, editor on each | Remove from collection. **A body on DELETE:** both HTTP clients must send it. |
| `DELETE /library/collections/:id/encrypted-points/:pointId` → 204 | `library:write`, owner or editor | Remove from a private collection |
| `GET /search/categories/place-types` | none | Type filter labels |

- **Ids** are 24-character alphanumeric strings.
- **Concurrency:** none beyond last write wins.
- **Errors:** `{ message }`.

**Signed out:** the Library is behind sign-in, as every map route is (01). Only 13h's link views open signed out.

### Stored state

| What | Where |
|---|---|
| Collection list (private metadata stripped) and shareable bookmarks | the device, keyed by server and user, for first paint |
| Decrypted points, opened share keys | memory |
| `last-saved-collection-id` | per device (13c sets it; this phase reads and clears it) |
| Saved-places visibility | 09's layer visibility overrides |

## Copy

| Key | English |
|---|---|
| `library.archived` | Archived |
| `library.empty.message` / `.action` / `.searchResults` / `.collectionBookmarks` / `.noCollectionsFound` | no {entityPlural} yet / create {entitySingular} / No {entityPlural} match your search / No bookmarks in this collection yet / No collections found |
| `library.entities.collections.title.singular` / `.plural`, `library.entities.bookmarks.title.*` | collection / collections, bookmark / bookmarks |
| `library.entities.collections.untitled` / `.locked` / `.lastSaved` / `.starterName` | Untitled collection / Locked collection / Last saved to / Bookmarks |
| `library.entities.collections.lockedNotice.title` / `.description` / `.unlock` / `.reshare` | End-to-end encrypted / Only your devices can open this collection, and this one hasn't been set up yet. / Unlock this device / {name} shared this collection… |
| `library.search.collections` / `.bookmarks` | Search collections... / Search bookmarks... |
| `library.collections.filter.label` / `.all` / `.mine` / `.shared` | Filter collections / All collections / My collections / Shared with me |
| `library.collections.archivedNotice` / `.filterByType` | This collection is archived. / Filter by type |
| `library.actions.newCollection` / `.removeFromCollection` | New collection / Remove from collection |
| `library.dialog.createCollection.*`, `library.dialog.editCollection.*` | New collection / Collection details / Give it a name and decide who can read it. |
| `library.dialog.deleteCollection.title` / `.description` | Delete "{name}"? / Its places stay saved. Anyone you shared it with loses access. |
| `library.loading.collection` | Loading collection... |
| `library.privacy.label`, `library.privacy.schemes.*`, `library.privacy.needsIdentity` | Privacy / Shareable… / Private… / Needs your recovery words on this device. |
| `library.archive.title.collections` / `library.archive.empty` | Archived collections / Nothing archived |
| `services.collections.createError` / `.deleteSuccess` / `.deleteError` / `.fetchOneError` | Failed to create collection / Collection deleted successfully / Failed to delete collection / Collection not found |
| `services.archive.archived` / `.unarchived` / `.error` | Archived / Unarchived / Couldn't update the archive |
| `services.bookmarks.removeFromCollectionError` | Failed to remove bookmark from collection. |
| `layers.selector.savedPlaces` / `.placeCount`, `layers.savedPlaces.frequents` / `.uncategorized` / `.locked` | Show saved places / {count} places / Frequents / Unfiled / Locked collection |
| `general.sort`, `.name`, `.lastModified`, `.dateAdded`, `.edit`, `.archive`, `.unarchive`, `.delete`, `.create`, `.save`, `.view`, `.icon`, `.description`, `.clearSearch` | |
| `history.created` / `.updated` / `.changedBack` / `.removedFrom` / `.putBackIn` / `.undoFailed` | Created {name} / Updated {name} / Changed {name} back / Removed {name} from {collection} / Put {name} back in {collection} / Couldn't undo that |
| `library.form.placeholders.collectionName` / `.collectionDescription` | Enter collection name / Add a description (optional) |

Tab labels come from `palette.commands.goto.pages.{collections,routes,trips,layers,canvases}`. 
## Components

### iOS

- **Lists:** `List` with `.listStyle(.plain)` and compact 44 pt rows. Search is `.searchable` on the Library page, with sort and filter in toolbar `Menu`s. Archive and Delete are also trailing swipe actions, Delete destructive. The More menu is a `Menu` with `ellipsis`. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Searching](https://developer.apple.com/design/human-interface-guidelines/searching).
- **Archived footer:** a `.safeAreaInset(edge: .bottom)` bar with a borderless button.
- **Create and edit:** a `Form` in a sheet with Cancel and Create/Save in the toolbar. The privacy tiles are two selectable cards in a `HStack`. The icon picker is a pushed page with `.searchable` and a `LazyVGrid`. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets).
- **Delete confirmation:** `.confirmationDialog` with a destructive button.
- **Undo:** the transient banner (10) with an **Undo** button, for about 4 seconds; the system shake-to-undo is not used.
- **Type filter:** a horizontal `ScrollView` of toggle capsules.

### Android

- **Lists:** `LazyColumn` of 48 dp `ListItem`s with `headlineContent`, `supportingContent` and `leadingContent` (`ItemIcon`). Search is a `SearchBar` (docked) above the list; sort and filter are `DropdownMenu`s from icon buttons. The More menu is a `DropdownMenu` from `more_vert`. M3: [Lists](https://m3.material.io/components/lists/overview), [Search](https://m3.material.io/components/search/overview).
- **Archived footer:** a `TextButton` in a bottom bar.
- **Create and edit:** a full-screen dialog with a close icon and a Create/Save text button in the top app bar. The privacy tiles are two `OutlinedCard`s with selection. M3: [Dialogs](https://m3.material.io/components/dialogs/overview).
- **Delete confirmation:** an `AlertDialog`.
- **Undo:** a `Snackbar` with an **Undo** action, anchored above the sheet.
- **Type filter:** a `LazyRow` of `FilterChip`s with a leading icon and a trailing count `Badge`. M3: [Chips](https://m3.material.io/components/chips/overview).

## Dependencies (outside the apps)

1. **Web i18n:** a key for the Library title (`library.title`, "Library"), used on the web too. Done: the key already existed (Biblioteca in Spanish); `Library.vue` now uses it.
2. **Search (12):** the badge renderer, the category store (place-type labels) and `basemapPoiLook`. This phase reuses them.
3. **Layers (09):** the visibility overrides and the Collections tab slot.

## Acceptance checks

1. **Web data.** Collections created on the web (shareable and private) appear with their names, icons, colours and descriptions. A private collection's places open.
2. **Locked.** On a device without the identity, a private collection shows "Locked collection" with the lock look. Its page shows the notice; Unlock this device, with the right words, opens it in place.
3. **Create private.** A private collection made in the app shows its name on the web. The server holds only `metadataEncrypted` and no name (check with `GET /library/collections`).
4. **Edit, archive, delete** each show on the web after a refresh. Undo restores the previous state.
5. **Remove a place** from a shareable and from a private collection. In a shareable collection, a place left in no collection disappears from Saved places.
6. **Sort and search.** Name A→Z, then again for Z→A. A query that matches nothing shows Clear search.
7. **Type filter.** A collection with cafés and parks shows two chips. Choosing Cafés narrows the list and the map markers.
8. **Map.** Saved places show as dots at z11, markers with glyphs at z15, and fade out below z10.5. Switching a collection off in the layers sheet hides its places unless another visible collection holds them.
9. **Open collection.** Its markers and names show at every zoom, the basemap POIs hide, and the camera fits them. Closing restores the POIs.
10. **Archive page** lists archived collections; Unarchive returns one to the tab.
11. **No permission:** a user without `library:read` sees the upgrade message.
12. **Unit tests** port `library-sort`, `collection-display`, `collection-order`, `collection-markers`, `collection-persistence`, `display-metadata`, `external-ids`, `place-type-filter`, `saved-places-features` and `saved-places-layers` with the web's cases.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-library-collections` | Collections tab with several collections, one private | `/library/collections` |
| `dark-library-collections` | as above, dark | same |
| `light-library-collections-empty` | No collections | same |
| `light-collection` | A collection with places and the type filter | `/library/collections/<id>` |
| `light-collection-locked` | A private collection on a device without the identity | same |
| `light-collection-map` | The same collection at peek: markers and names | same |
| `light-collection-create` | Create, with Private selected | `/library/collections` → New collection |
| `light-collection-menu` | The More menu | same, More |
| `light-library-archive-collections` | Archive page | `/library/archive/collections` |
| `light-layers-collections-tab` | Layers sheet, Collections tab | the Layers control → Collections |
| `light-saved-places-dots` | Saved places at z12 and z15, side by side | `/` |

## Platform differences

- **Swipe actions (iOS):** Archive and Delete are also trailing swipe actions, as iOS lists expect. Android keeps them in the menu.
- **Undo (both):** a banner (iOS) or snackbar (Android) with Undo replaces the web's history toast.
- **Collection page reloads when its id changes** (both). The web keeps the first id (see *Open questions*).
- **Compact rows (Android):** collection and place rows use the `ListItem` slots and type roles at the web's density, 48 dp for one line and only as tall as the text for two, because `ListItem`'s two-line minimum is 72 dp (parity.md step 4). M3: [Lists](https://m3.material.io/components/lists/overview).
- **Undo snackbar (Android):** View and Undo share the snackbar's action slot, View first. It stays 6 seconds with an action and 4 without, and errors use the error-container colours. M3: [Snackbar](https://m3.material.io/components/snackbar/overview).
- **Icon picker (Android):** a page pushed inside the full-screen create dialog, with the theme colours in a row over Lucide and Maki tabs. Its search matches icon names only; the web also matches Lucide's alias tags.
- **Not found vs. offline (Android):** only a 404 or 403 leaves the page with `services.collections.fetchOneError`. A cold launch waits for the account to open before fetching, and an offline fetch paints the cached row and places.
- **Archived footer (Android):** a `TextButton` under a divider at the foot of the Library sheet's content, so it's in view at full height and below the fold at half.
- **Chrome glyphs (Android):** sort, filter, archive and unarchive use the web's Lucide glyphs (`ArrowUpDown`, `ListFilter`, `Archive`, `ArchiveRestore`) where the app has no Material symbol for them yet.
- **Search (iOS):** every word of the query, folded for case and accents, has to appear in one of the listed fields. The web's fuzzy matcher also forgives typos, so a misspelt query can match there and not here.
- **Long press (iOS):** a collection row and a place row also open their menu as a context menu, beside the More button. HIG: [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus).
- **Banner above the sheets (iOS):** the Undo banner sits in its own pass-through window over every sheet, so a confirmation raised inside the content sheet or the create sheet stays visible. It stays 4 seconds when it has an action, 2.5 otherwise.
- **Collection page title (iOS):** the header row carries the name, so the page sets no navigation title of its own and the sheet's toolbar holds only Sort, More and Close.
- **Icon search (iOS):** matches icon names only; the web also matches Lucide's alias tags (`home` finds `House`).
- **Not found vs. offline (iOS):** only a 404 leaves the page with `services.collections.fetchOneError`. Opening a collection offline, or before the account has opened, paints its cached row and places instead of redirecting.

## Open questions

1. **`Collection.vue` doesn't follow its route.** It reads `id` once, so going from one collection to another without unmounting shows the first. The apps reload; should the web watch the id?
2. **Viewers see Edit and Delete** on collections shared with them. Edit only disables privacy, and the server rejects the save. The apps hide Edit and Delete for viewers (shown once 13g lands); should the web?
3. **The name error is untranslated.** `CollectionForm` passes the zod message through `t()`, which isn't a key. The apps disable the button instead of showing an error.
4. **Default icon mismatch.** The form schema defaults to `Folder`, but the initial value is `Bookmark`. The apps use `Bookmark`.
5. **`isPublic` round-trips with no UI** on collections. The apps never send it.
6. **"Collection not found" toasts and then redirects.** The apps redirect and show it once.
7. **Fuzzy search.** Collections, routes and bookmarks use fuzzy search; trips and canvases use substring. The apps keep each list's web behaviour.
