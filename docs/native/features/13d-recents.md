# 13d · Library: recents

The places a user opens and the searches they run are kept as two small end-to-end encrypted lists, synced across their devices. They show on the dashboard under **Recents**, in search before you type, and as faint markers on the map.

Builds on [13](13-library.md) only: its personal blobs and the seed. It doesn't need collections. This phase clones:

- `web/src/services/recents/recents-blob.service.ts` and `recents.service.ts`
- `web/src/stores/recents.store.ts`
- `web/src/lib/recents/`: `recent-entries.ts`, `recent-subtitle.ts`, `recent-place-markers.ts` and `transit-route-recent.ts`, with their tests
- `web/src/services/place/place-display.ts`: `recentPlaceToDisplay`, `recentSearchToDisplay` and `recentSearchRoute`
- `web/src/components/dashboard/DashboardHome.vue` (the Recents section) and `components/recents/RemoveRecentButton.vue`
- `web/src/services/search/search-suggestions.service.ts` (the `recents` group and its dedupe)
- `web/src/services/layers/features/recent-places-layer.service.ts` and `recentPlacesPaint` in `lib/layers/core-layers.ts`
- `components/map/layers/LayerSelector.vue` (`recentPlacesNode`)
- `web/src/views/place/Place.vue` (`showPlace` recording)

## Scope

**In this phase:**

1. The two encrypted lists, `recent-places` and `search-history`: load, merge, record, cap, dedupe, save, forget, and a local copy for offline.
2. Recording: every place opened, and every committed search (the hook 12 left in `performSearch`).
3. The dashboard's Recents section, replacing 00's empty state.
4. The Recents group in search suggestions, empty and typed.
5. The recent places map layer, and its row in the layers sheet.
6. Seeding the place view from a recent.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Recording and opening Ask questions (`kind: ask`) | Ask | Shown like a text search until then; tapping one opens Ask once it exists |
| Recording transit lines (`recordTransitRoute`) and opening them | Transit | Entries the web recorded still show, with their bullet colour, and open the transit route once it exists |
| The desktop sidebar list (`SidebarRecents.vue`) | Not planned | Desktop only |
| A "Clear history" action | — | The web has `clearSearches` and `clearPlaces` but no UI calls them |

## The lists (`recents-blob.service.ts`)

Two blob types, one per kind, each a personal blob (13) holding:

```json
{ "version": 1, "entries": [ /* oldest → newest */ ] }
```

| Kind | Blob type | Entry | Identity (for dedupe) | Cap |
|---|---|---|---|---|
| Searches | `search-history` | `{ query, at, kind?: text\|category\|brand\|ask, threadId?, categoryId?, brandKey?, brandName?, brandLogoUrl?, iconName?, iconPack?, iconCategory? }` | `category:<categoryId>`, `brand:<brandKey>`, `ask:<lowercased query>`, else `text:<lowercased trimmed query>` | 100 |
| Places | `recent-places` | `{ id, title, subtitle?, icon?, iconPack?, category?, lat?, lng?, bullet?, at }` | `place:<id>` | 100 |

`at` is epoch milliseconds. Keep unknown fields when rewriting.

- **Load** (`hydrate`), once per user per launch:
  1. Paint the local copy first.
  2. Load the blob.
  3. Merge: the server's entries, then any recorded locally before this load. Dedupe by identity, keeping the **last** occurrence's payload and position, then cap to the newest 100.
  4. Save the result as the local copy.
  - Offline, or the blob won't open (keys not ready, `BlobUnreadableError`): keep the local copy and try again next time. Any other error is logged, and the next call retries.
- **Record:** remove any entry with the same identity, append the new one, cap, update the local copy, then save the whole blob **1.5 s** after the last change (debounced). A failed save is retried on the next change and when the app goes to the background.
- **Forget** (`forget(identity)`): drop the entry from whichever kind holds it, then save.
- **Signed out**, or on a different user, the lists are empty and nothing records.
- **Switching user:** start empty; the next load merges.
- **Local copy:** per user, in app-private storage with file protection (`NSFileProtectionCompleteUntilFirstUserAuthentication` / app-internal storage). Deleted at sign-out.

## Recording

- **Places** (`Place.vue` `showPlace`): once a place has loaded, its fallbacks included, record it, unless the user has already moved to another route. The entry is `toRecentPlaceEntry`:
  - **Title:** the name, else the formatted address, else `lat, lng` to 4 decimals, else `Location` (hard-coded; see *Dependencies*).
  - **Subtitle:** the address when there's a name, otherwise the description.
  - **Also kept:** `icon`, `iconPack`, `category` (`place.icon.category`), and `lat`/`lng` from `geometry.center`.
- **Searches**, at the hook 12 left in `performSearch`:
  - **Text** (`recordSearch`): the trimmed query, `kind: text`. Empty queries aren't recorded.
  - **Category** (`recordCategorySearch`): `kind: category`, `categoryId`, `query` = the category's name, plus `iconName`, `iconPack` and `iconCategory`.
  - **Brand** (`recordBrandSearch`): `kind: brand`, `brandKey`, `brandName`, `brandLogoUrl`, `iconName: Store`, `query` = the label.

## Dashboard: Recents (`DashboardHome.vue`)

This replaces 00's empty Recents section.

- **Title:** `general.recents`. The whole section is hidden when there are no recents, as on the web, so 00's empty-state line goes (see *Open questions*).
- **Rows:** places and searches merged and sorted by `at`, newest first. Each is a compact place row (`PlaceCard variant="row" size="sm"` with a ghost icon):

| | Place | Search |
|---|---|---|
| Title | `title` | `query` |
| Icon | `icon` (default `MapPin`), `iconPack`, in the category's colour (`getCategoryColor(category ?? default)`) | `iconName`, else `MapPin` for a category, `Store` for a brand, `History` for text; colour from `iconCategory`. A brand shows its logo (`brandLogoUrl`) as the icon image. |
| Second line | `recentSubtitle`: the subtitle, then ` · ` and the relative time ("3 hours ago") | the relative time |
| Opens | the place (`getPlaceRoute(id)`) | `recentSearchRoute`: a category re-runs that category, a brand re-runs that brand, text re-runs the query |

- **Transit-line entries** show their route bullet instead of an icon, in its colours.
- **Remove:** a 28 pt round `X` button trailing each row, labelled `recents.remove`. It forgets that entry.
- **Paging:** show 10, then 10 more each time the list scrolls within 200 pt of its end (`RECENTS_PAGE_SIZE`, `RECENTS_LOAD_MARGIN`). If a page doesn't fill the sheet, show the next one straight away.
- **Tapping a row** collapses the dashboard sheet to peek, then navigates.
- **Relative time** comes from the platform's relative date formatter, in the app's language.

## Search: Recents group (`search-suggestions.service.ts`)

- **Empty query:** after Frequents (13c) and the Categories chips, a **Recents** group (`general.recents`) of up to **8** entries, places and searches merged newest first. It doesn't wait for the lists to load; it fills in when they arrive.
- **Typed query:**
  - Recents whose label (a search's query, a place's title or subtitle) contains the query, but isn't exactly the query, ignoring case.
  - Up to 8, newest first, shown above Brands, Categories and Places.
  - A live result with the same identity as a shown recent is dropped from its own group.
- **Rows:** as on the dashboard, without the relative time, plus the place's saved badges (13c).
- **Remove:** each recent row has the same remove button.
- **Opening** a recent records it again, moving it to the top.

## Map: recent places (`recent-places-layer.service.ts`, `recent-place-markers.ts`)

- **Shown** only signed in, and while the `recent-places` row in the layers sheet is on (default on).
- **Contents** (`selectRecentPlaceMarkers`): newest first, at most **15**. Skip:
  - transit-line entries
  - entries without coordinates
  - the place currently open, which has the selected pin
  - anything already saved (matched by `isSamePlace` against bookmarks and decrypted points, once 13b is in; before that, nothing is skipped for being saved)
- **Source** `recent-places-source-internal`.
- **Layer** `recent-places-internal`, a symbol layer in the `poi` slot, minzoom 12:
  - **Badge:** a disc with the entry's icon (else `History`), in its category colour (`recentPlaceMarkerSpec`). Built with 12's badge renderer.
  - **Label:** the title, with the lettering borrowed from the basemap's POI labels (`collectionLabelPaint`).
  - **Opacity:** icon and text fade from 0 at z12 to 1 at z13. `text-optional` on.
- **Tap** opens the place.
- **Layers sheet:** the Map tab's Overlays get **Recent places** (`layers.selector.recentPlaces`, Lucide `History`) after Labels, signed in only. This is the slot 09 left, and it's stored in 09's visibility overrides under `recent-places`.

## Place seed

10's seed list gains recents after bookmarks: an entry with the same place id seeds the title, icon and point.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /users/me/blobs/search-history`, `/recent-places` | `library:read` | Load (204 = empty) |
| `PUT /users/me/blobs/search-history`, `/recent-places { encryptedBlob, nonce: "", kmVersion }` | `library:write` | Save. 409 = keys moved on (13). |

Without `library:read`, recents stay local only and nothing syncs. That matches the web, where the blob calls fail silently and the mirror carries on.

### Stored state

| What | Where |
|---|---|
| Decrypted lists, per user | app-private storage with file protection; deleted at sign-out |
| `recent-places` layer visibility | 09's visibility overrides |

## Copy

| Key | English |
|---|---|
| `general.recents` | Recents |
| `recents.remove` | Remove from recents |
| `layers.selector.recentPlaces` | Recent places |

## Components

### iOS

- **Dashboard rows:** Apple Maps' Recents card. List rows whose backgrounds join into one 16 pt rounded card at the sheet's 12 pt inset. Each row has a 32 pt solid circular `ItemIcon` (`sm`), the title in `.body` and the second line in `.subheadline` secondary, one line each, 11 pt above and below. Separators are inset to the text. A trailing swipe (`general.remove`) and the context menu (Open, Remove) remove a row. There's no remove button. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Relative time:** `Date.RelativeFormatStyle(presentation: .named, unitsStyle: .wide)`.
- **Paging:** the card shows 5, with **See all** (`general.seeAll`) trailing the header when there are more. After that, `onAppear` of the last visible row reveals the next 10. Back at half height, the card returns to 5.
- **Motion (00c):** opening a recent zooms the content sheet out of the row's glyph (`.navigationTransition(.zoom)`), unless Reduce Motion is on. Removing a row uses the list's own delete animation. The relative time changes with `.contentTransition(.numericText())`.
- **Saving in the background:** flush pending saves in a `scenePhase == .background` task with `beginBackgroundTask`.

### Android

- **Dashboard rows:** 48 dp `ListItem`s with a trailing `IconButton` (`close`), and swipe to dismiss (`SwipeToDismissBox`). M3: [Lists](https://m3.material.io/components/lists/overview).
- **Relative time:** `DateUtils.getRelativeTimeSpanString`.
- **Paging:** a `LazyColumn` whose last visible index reveals the next 10.
- **Saving in the background:** flush in `ON_STOP` through a short `WorkManager` one-off job if the network call can't finish in time.

## Dependencies (outside the apps)

1. **Web i18n:** a key for the `Location` fallback title in `toRecentPlaceEntry` (`recents.untitledPlace`), used on the web too. Done: `recents.untitledPlace` (Ubicación). `toRecentPlaceEntry(place, untitled)` takes the label, and the recents store passes it.
2. **12's hook** in `performSearch`, and its suggestion groups in `SEARCH_GROUP_ORDER` order.

## Acceptance checks

1. **Web to app.** Places opened and searches run on the web appear in the app's Recents, newest first, with relative times.
2. **App to web.** Opening a place in the app shows it at the top of the web's Recents after a reload. The server holds only ciphertext.
3. **Dedupe.** Opening the same place twice keeps one entry, moved to the top. Searching "Cafe" then "cafe" keeps one text entry.
4. **Category recent.** Tapping a recent category search re-runs the category, not a text search for its name.
5. **Remove.** The X removes an entry, and it stays removed on the web after the save.
6. **Offline.** With no connection, Recents still lists the last loaded entries. A place opened offline is recorded, and syncs when back online.
7. **Locked.** On a device whose identity isn't ready, Recents shows the local copy only, and nothing is overwritten on the server.
8. **Search.** An empty search shows up to 8 recents under the Categories chips. Typing "caf" lists the matching recents above live results without duplicating them.
9. **Map.** The last 15 viewed places show as faint markers from z12, minus saved ones and the open place. Switching Recent places off hides them.
10. **Unit tests** port `recent-entries` (identities, `toRecentPlaceEntry`), `recent-place-markers`, `transit-route-recent` and the blob store's merge, dedupe, cap and debounce behaviour (`recents-blob.service.test.ts`), with the web's cases.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-dashboard-recents` | Dashboard at full with mixed recents | `/` |
| `dark-dashboard-recents` | as above, dark | same |
| `light-search-recents` | Empty query: Frequents, Categories, Recents | `/` → search field |
| `light-search-recents-typed` | "caf" with a matching recent | same, typed |
| `light-recent-places-map` | Recent place markers at z14 | `/` |

## Platform differences

- **Swipe to remove (both):** recents rows can also be swiped away, the platforms' list idiom. On Android the X stays.
- **No X (iOS):** dashboard and search recents remove by swipe or the context menu, as in Apple Maps, so rows carry no trailing button. HIG: [Context menus](https://developer.apple.com/design/human-interface-guidelines/context-menus).
- **Recents card (iOS):** the dashboard shows 5 recents in an inset card and then **See all**, as Apple Maps does. The web lists 10 and pages on scroll; the app pages the same way once See all is tapped.
- **Local copy (both):** kept in app-private storage with file protection; the web keeps it in plain `localStorage`.
- **Background flush (both):** pending saves are flushed when the app goes to the background; the web flushes on the next change or before unload.
- **Background flush (Android):** the flush runs on the app's coroutine scope from `ON_STOP`, without a `WorkManager` job; the save is one small request and usually lands before Android 15 cuts a background app's network (13a). One that doesn't stays pending for the next change or foreground.
- **Swipe to remove (Android):** `SwipeToDismissBox` in either direction, over the error container; the 28 dp X stays. M3: [Lists](https://m3.material.io/components/lists/overview).
- **Paging (Android):** the dashboard is one scrolling column, so the next 10 rows appear when its scroll comes within 200 dp of the end rather than from a `LazyColumn`'s last visible index.
- **Re-running a search (both):** a run that doesn't know the category's icon or the brand's logo yet keeps the ones an earlier record of the same search had; the web overwrites them until its category data or brand header arrives.
- **No save before the merge (iOS):** a list recorded before the server's copy has loaded (offline, or the identity not ready here) is merged first and only then saved, so it never replaces entries other devices saved. The web saves its local list as it stands. When the identity is restored on this device, the lists load and anything waiting is sent.
- **No realtime owner (iOS):** personal blobs have no event in 13a's catalogue, so recents load once per account per launch, as the spec says, and there is no `RecentsRealtime`.
- **Dashboard list (iOS):** the dashboard is one plain `List`, so recents rows get the system swipe and context menu. The tile grids sit in list rows without separators, 24 pt apart, with every header, tile and card at the sheet's 12 pt inset.
- **Zoom into the place (iOS):** opening a recent or a frequent zooms the content sheet out of its glyph (00c). The dashboard collapses to peek only once the content sheet's presentation has finished (UIKit's `viewDidAppear` on the presented sheet, which SwiftUI doesn't report), so the glyph stays on screen while the sheet grows out of it, however long the zoom runs.
- **Transit lines (iOS):** `transitRouteToRecentPlace` isn't ported yet; the app has no transit route type to build one from. Entries the web recorded still show with their bullet.

## Open questions

1. **Decrypted recents in plain `localStorage`** on the web (13, *Open questions*).
2. **No way to clear history.** `clearSearches` and `clearPlaces` exist but nothing calls them. Settings could offer "Clear recents".
3. **Recents section hidden when empty.** 00 gave the apps an empty-state line, "Places and searches you open show up here"; the web shows nothing, so the apps drop it. Would the line help new users on the web too?
4. **Typed query skips exact matches.** A recent whose label equals the query is left out of the Recents group (`l !== q`), so typing a past search in full hides it. Intended?
