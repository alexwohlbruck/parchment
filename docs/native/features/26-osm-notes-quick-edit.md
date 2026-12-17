# 26 · OpenStreetMap notes and quick edit

Contributing back to OpenStreetMap from the app: notes on the map, a note's thread with comments and resolve, a new note at a point, and quick edit of a place's tags (or a new place). Both write as the user's own OpenStreetMap account, which this feature also connects. Needs [10](10-place.md) (the place's More menu already offers **Suggest an edit**), [10d](10d-map-context-menu.md) (the hidden **Add note** and **Add a place** rows) and [09](09-layers.md) (the OSM Notes layer). It finishes [19b](19-ask.md)'s "Not on the map yet" card.

This feature clones:

- Notes: `web/src/views/notes/CreateNote.vue`, `NoteDetail.vue`; `components/notes/CreateNotePanel.vue`, `NoteDetailPanel.vue`, `NoteComment.vue`; `components/map/markers/NoteMarker.vue`; `services/notes.service.ts`, `stores/notes.store.ts`, `lib/notes/note-tiles.ts` (with its test); `services/layers/features/notes-layer.service.ts`
- Quick edit: `views/quick-edit/QuickEditElement.vue`, `QuickEditNew.vue`; `components/quick-edit/` (`QuickEditHeader`, `PresetPicker`, `QuickEditForm`, `FormSection`, `TagFieldRow`, `ComboField`, `MultiValueField`, `FeatureChips`, `RawTagEditor`, `ClosedForm`, `TagDiff`, `DuplicateList`, `ConnectPrompt`, `PresetIcon`); `services/quick-edit.service.ts`; `lib/quick-edit/` `field-groups.ts`, `preset-tags.ts`, `lifecycle.ts`, `tag-diff.ts` (with their tests)
- Account: `ConnectPrompt.vue`, and the OSM part of `services/integrations/integrations.service.ts` and `stores/integrations.store.ts` (`osmProfile`, connected = an `openstreetmap-account` record)
- Entry points: `components/map/ContextMenu.vue` (`add-note`, `edit-quick-add`), `components/place/header/PlaceActions.vue` (`quickEdit.editPlace`), `components/place/details/UnmappedPlaceCard.vue` (its buttons)
- Server (read only, for the shapes): `controllers/osm/osm-notes.controller.ts`, `osm-edit.controller.ts`, `osm-account.controller.ts`, `lib/osm/osm-note.ts`, `types/osm-note.types.ts`, `types/osm-edit.types.ts`

## Scope

**In this feature:** the OSM Notes layer's markers, note detail (thread, comment, resolve, comment and resolve, reopen, View on OpenStreetMap), new note at a point, quick edit of an existing element (form, Change type, Mark as closed, All tags, conflict reload, pending notice), adding a new place (type picker with chains, duplicates, form), connecting the OpenStreetMap account in place, the context menu rows, and the Unmapped card's buttons.

**Deferred (web has them, the apps don't yet):**

| Web piece | Why later | Apps show instead |
|---|---|---|
| Guided opening hours editor (`OpeningHoursField.vue`, `opening-hours-editor.ts`) | Its own day grid with time pickers; worth a pass of its own | The raw text field with `quickEdit.hours.rawPlaceholder`, which is also the web's fallback for advanced syntax |
| Brand suggestions under Name (`BrandSuggestions.vue`) | One more server round trip per keystroke | Chains are still offered in the type picker (`quickEdit.brand.chainsHeading`), and the upgrade card offers a chain the name matches |
| Tag key and value suggestions (`TagSuggestInput.vue`, taginfo) | Autocomplete UI | Plain fields |
| Wiki links next to fields and tags (`WikiLink.vue`) | Low value on a phone | Nothing |
| Duplicate markers on the map (`useDuplicateMarkers.ts`) | Map overlay | The list, with distances |
| Dragging the pin (`CreateNoteMarker`, `QuickEditMarker` `onDragEnd`) | Draggable annotations | The map moves under a fixed centre pin instead; see *Location* |

## Account (`ConnectPrompt.vue`)

- **Connected** means the configured integrations (`GET /integrations/configured`, already loaded by 09's layer sources) include `openstreetmap-account`. The display name and avatar come from that record's `config` (`osmDisplayName`, `osmProfileImageUrl`) when the server sends them.
- **Not connected:** create note, quick edit (both) and the note detail's composer show the connect prompt instead of the form: a `link` icon, `quickEdit.connectTitle`, `quickEdit.connectHereDescription` (new: the web's text says "in settings", which isn't where the apps connect) and a prominent `quickEdit.connectAction` button.
- **Signed out** counts as not connected; the authorize call needs a session, so Connect goes through the app's usual sign-in on a 401.
- **Connect** (hosted server only, as 19e):
  1. `GET /integrations/osm/authorize` → `{ url, manualCallback }`. With `manualCallback: true` the registered redirect isn't this server, so the app can't finish: say `settings.integrations.osm.authError`.
  2. Open `url` in the system auth browser. OpenStreetMap returns to the server's `/integrations/osm/callback`, which redirects to `<web origin>/oauth/osm.html?status=connected|error&message=…`.
  3. On that callback: `status=connected` → refresh the configured integrations, then `GET /integrations/osm/profile`, toast `settings.integrations.osm.connected`, and the view re-renders as connected with whatever the user had typed intact. `status=error` → toast `message`, else `settings.integrations.osm.authError`. Cancelled → nothing.
- **Both apps** go through 28a's shared `OsmConnectService` (see 28 *OpenStreetMap sign-in*): iOS's system web authentication session returning on `https://map.parchment.app/oauth/osm.html`; Android's Custom Tab with that path in 13h's App Link filter, handed to `OsmConnectService.callbacks` and consumed by the open Connect button. Nothing needs to survive process death: the server holds the state token and the result lives in the account.
- **Off the hosted server** the button isn't offered and the description is the web's `quickEdit.connectDescription` (connect on the web).

## Notes on the map (`notes-layer.service.ts`, `notes.store.ts`, `note-tiles.ts`)

- Drawn while the **OSM Notes** layer (`default:osm-notes`, `configuration.id == "osm-notes"`) is visible. It's off by default.
- On each settled camera: if the visible bounds cover more than **25 square degrees**, remove all note markers. Otherwise split the bounds into **0.5° tiles** (`getTilesForBbox`), fetch each tile not loaded in the last **24 h** with `GET /notes?bbox=<w,s,e,n>` in parallel (the server's default `limit` 100 and `closed` 7 apply per tile), mark them loaded, and merge by id.
- **Cache:** at most **500 notes**, keeping the newest by `createdAt`; the notes and tile stamps persist for 24 h (the web's `notes-cache`). Cleared when the OpenStreetMap account is connected or disconnected.
- **Marker** (`NoteMarker.vue`): a 22 pt / dp primary-coloured disc with a 1.5 white (dark: near-black) ring and a `message-square` glyph; a closed note adds a small green check badge at its bottom trailing corner. Tapping opens `/note/:id`.
- A note changed in the detail view (comment, resolve) updates its marker.

## Note detail (`/note/:id`, `NoteDetailPanel.vue`)

- Loads `GET /notes/:id` (public). Puts the selected-place pin on the note and moves the camera there.
- **Header:** title `notes.noteTitle` (`Note #{id}`) with a 28 pt / dp primary disc and `message-square` glyph (check badge when closed); trailing: a status badge, `notes.open` (green) or `notes.closed` (secondary), and an icon button `notes.viewOnOsm` opening `<OSM server>/note/:id` (`GET /osm/config`'s `serverUrl`, else `https://www.openstreetmap.org`).
- **Loading:** two comment-sized skeletons.
- **Thread** (`NoteComment.vue`), oldest first:
  - A comment whose `action` is `closed` or `reopened` and has **no text** is a centred caption between two hairlines: `<user> notes.actionClosed` or `<user> notes.actionReopened`.
  - Every other comment is a card: a small avatar (the OSM avatar when the comment's user is the connected account, else the initial), the user (`notes.anonymous` when none) linking to `https://www.openstreetmap.org/user/<user>`, the date (the locale's medium date with short time; OSM sends `YYYY-MM-DD HH:mm:ss UTC`), and the text, wrapping.
- **Composer**, pinned to the bottom, only when the account is connected:
  - Open note: a 2-line text field (`notes.commentPlaceholder`), **Comment** (`notes.comment`, prominent, disabled while the text is blank) and **Resolve** (`notes.resolve`, which reads `notes.commentAndResolve` once there is text).
  - Closed note: **Reopen** (`notes.reopen`), sending the text if any.
  - `POST /notes/:id/comment {text}`, `POST /notes/:id/close {text?}`, `POST /notes/:id/reopen {text?}` each return the updated note. Success toasts `notes.commentAdded`, `notes.noteClosed`, `notes.noteReopened`; failure `notes.commentError`, `notes.closeError`, `notes.reopenError`. The field clears on send; one action at a time, the pressed button shows progress.
- Not connected: the composer shows nothing (the web shows nothing either), except a compact `quickEdit.connectAction` row on the hosted server.

## New note (`/note/create?lat&lng&text&place`, `CreateNotePanel.vue`)

- **Header:** `notes.createNote` with the primary disc; subtitle the coordinates to 5 decimals.
- `notes.createDescription`, then a multi-line field (`notes.createPlaceholder`) prefilled with `text`, at least 4 lines and growing with its content up to 20, and **Submit note** (`notes.submitNote`, prominent, disabled while blank or sending).
- **Location:** see below. The coordinates subtitle follows it.
- `POST /notes {lat, lng, text, webPlaceId?}` (`place` → `webPlaceId`). Success: toast `notes.noteCreated`, add the note to the cache, replace the route with `/note/:id`. Failure: toast `notes.createError`.

## Location (create note, new place, existing node)

The web drags a marker. The apps follow Apple Maps' and Google Maps' "report an issue" idiom instead: the map's centre carries a fixed pin while these views are open, the camera starts on the point, and moving the map moves the point. `notes.createDescription` and `quickEdit.dragHint` still read correctly ("Drag the marker…" is what the user does with the map under it). Ways and relations have no pin and show `quickEdit.geometryNotice`; only a node's move is sent (`lat`/`lon` only when it moved).

## Quick edit, existing element (`/edit/:type/:id?place`, `QuickEditElement.vue`)

- Loads `GET /osm/element/:type/:id` → `{ element, preset }` and `GET /osm/config` together. When connected, `GET /osm/edits?osmType&osmId`: a pending edit's tags replace the element's and `quickEdit.pendingNotice` shows (clock icon, muted box).
- With `place`: if the place's `unmapped.replaces` is this element, its tags replace the form's and its `presetId` is applied (`takeOver`). If the element is gone (404 or 410), replace the route with `/edit/new?lat&lng&place` at the place's centre.
- **Errors:** `quickEdit.loadErrorTitle` with the server's message, else `quickEdit.loadError`.
- **Header** (`QuickEditHeader.vue`): the preset's icon (the app's POI icon from `iconName`/`iconPack`/`iconCategory`, 09a), title = `name`, else the preset's name, else `<type>/<id>`; caption `quickEdit.editingElement` with `"<type> <id>"`; then two text buttons: `quickEdit.changeType` (toggles the type picker; reads `general.cancel` while open) and, only for a business (`isBusiness`: any of amenity, shop, office, craft, leisure, tourism, healthcare, club), `quickEdit.closed.action` (toggles Mark as closed).
- **Notice:** `quickEdit.geometryNotice` (info box) for ways and relations, `quickEdit.dragHint` (caption) for nodes.
- **Type picker:** see below, with `geometry=point` for nodes. Choosing a type runs `retagForPreset(tags, old, new)`; choosing a chain does that and then applies the brand's tags.
- **Form:** see below; submit `quickEdit.submitEdit`.
- **Submit:** `POST /osm/edits` with `action: modify`, `element: { type, id, version, lat?, lon?, tags }`, `comment` (the field, else `quickEdit.defaultEditComment` with the display name), `webPlaceId` from `place`. Success: toast `quickEdit.submitted` with a `quickEdit.viewChangeset` action opening `<serverUrl>/changeset/<id>`, then back. **409:** toast `quickEdit.conflictError`, reload the element from `GET /osm/element` (the web reads the 409 body's `live`; same result), close Mark as closed. Other failure: the server's message, else `quickEdit.submitError`.

### Mark as closed (`ClosedForm.vue`, `lifecycle.ts`)

- `quickEdit.closed.title` with the name (medium weight), `quickEdit.closed.description`, a text button `quickEdit.closed.replaced` that opens the type picker, a collapsed section `quickEdit.closed.tagChanges` (count = changes) listing `tagDiff(tags, markClosed(tags, today))` as `key: from → to` with removals struck through, the change note field, the sandbox notice, and **Mark as closed** (`quickEdit.closed.submit`, `door-closed`).
- `markClosed`: business keys move under `disused:`; building, level, height, min_height, layer, area, indoor, entrance, note, fixme and the `addr:`, `building:`, `roof:`, `level:` prefixes stay, as do `disused:` keys; `old_name` gains the name (`;`-joined, de-duplicated); `check_date` is today (`YYYY-MM-DD`, local). Comment default `quickEdit.closed.defaultComment`.

## Quick edit, new place (`/edit/new?lat&lng&place`, `QuickEditNew.vue`)

- **Before a type:** header title `quickEdit.addTitle` (pencil on green), caption the coordinates; `quickEdit.addDescription`; the type picker (`geometry=point`).
- **After a type:** header title = the chain's name when branded, else the preset's name; caption button `quickEdit.changeType` (back to the picker, the draft kept). Tags = `retagForPreset(draft, nil, preset)`; then `GET /osm/duplicates?lat&lng&presetId`.
- With `place`: the place's `unmapped.tags` become the draft and its `presetId` is chosen at once.
- **Duplicates** (`DuplicateList.vue`): a warning box titled `quickEdit.duplicatesTitle`, `quickEdit.duplicatesHint`, then one row per candidate: name, else place type, else the OSM id, `· N m`, and an `quickEdit.editThisInstead` button that replaces the route with `/edit/<type>/<id>`.
- **Submit** `quickEdit.submitAdd`: `POST /osm/edits` with `action: create`, `element: { type: node, lat, lon, tags }`, comment default `quickEdit.defaultAddComment` (name, else preset name). Success: the same toast, then replace with the map. Failure: message or `quickEdit.submitError`.
- A new `lat`/`lng` on the same view (a second long press) resets the type, draft and duplicates.

## Type picker (`PresetPicker.vue`)

- A search field (`quickEdit.presetSearchPlaceholder`, focused). From 2 characters, after 200 ms: `GET /osm/presets/search?q&geometry` → `{ results, brands }`, with a spinner in the field while it runs.
- Results: icon, the preset's name, and its tags as `key=value` in a monospaced caption. Then, when there are any, a `quickEdit.brand.chainsHeading` section: the chain's logo (initial when none) and name, the preset's name as caption.
- No results and no chains: `quickEdit.presetSearchEmpty`.
- Choosing: `GET /osm/presets/:id` for the full preset with fields.

## Form (`QuickEditForm.vue`, `field-groups.ts`, `TagFieldRow.vue`)

- `groupFields(preset.fields, tags)` sorts the fields into sections (`basics`, `features`, `hours`, `address`, `contact`, `more`) and hides dependent fields (`isFieldVisible`). Port `field-groups.ts` with its test.
- **Details** (`basics`) open, without a header; then a divider; then each other section collapsed by default: icon, title (`quickEdit.section.*`), the filled count, and the one-line `sectionPreview` when closed.
- **Features:** each check field is a tri-state chip cycling unset → yes → no → unset (dashed outline / filled with a check / muted with an x and struck through).
- **Field widgets** by type: `opening_hours` key → text field (deferred editor); `combo`, `typeCombo`, `networkCombo`, `access`, `radio` with options → a menu of the options' labels plus the free text (the value is the option key); without options → text; `semiCombo`, `manyCombo` → multi-select of options writing `a;b`; `multiCombo` → multi-select writing `<key><option>=yes` per selected option; `number`, `roadspeed`, `roadheight` → number keyboard; `tel`, `url`, `email` → their keyboards; `textarea` → 2-line field; `address` → the four `addr:` fields; anything else → text. Each field writes to its active key: the first of `keys` already present, else `key`. Clearing a field removes its tag.
- **All tags** (`quickEdit.allTags`, `tag` icon, count): one row per tag, key `=` value, both editable (a key edit renames on commit; a value edit sets on commit), and a remove button (`general.remove`); then a blank row (`quickEdit.rawKey`, `quickEdit.rawValue`) with an add button (`general.add`), enabled once the key isn't blank.
- **Footer:** the change note field (`quickEdit.commentPlaceholder`); when `GET /osm/config`'s `server` isn't `production`, `quickEdit.sandboxNotice` with the server's host (flask icon); and the submit button, disabled while sending or with no tags.

## Entry points

- **Context menu (10d):** **Add note** (`notes.addNote`, `message-square-plus`) after Ask about this spot → `/note/create?lat&lng`. The Edit submenu gets **Add a place** (`quickEdit.addPlace`, `map-pin-plus`) first, then a separator, then the editors → `/edit/new?lat&lng`.
- **Place (10):** **Suggest an edit** in the More menu is already built and now opens a real view.
- **Not on the map yet (19b):** **Update map** (`place.unmapped.update`) when `replaces` is set, else **Add to map** (`place.unmapped.add`), prominent; **Tell mappers** (`place.unmapped.note`) → `/note/create?lat&lng&text=<noteText>&place=<id>`; and `place.unmapped.autoNote` as a caption when the account is connected.

## Data

| Call | Auth | Used by |
|---|---|---|
| `GET /notes?bbox` | public | layer |
| `GET /notes/:id` | public | detail |
| `POST /notes`, `/notes/:id/comment`, `/close`, `/reopen` | session + `notes:write` + account | create, detail |
| `GET /osm/config`, `/osm/element/:type/:id`, `/osm/presets/search`, `/osm/presets/:id`, `/osm/duplicates` | public | quick edit |
| `GET /osm/edits?osmType&osmId`, `POST /osm/edits` | session + account | quick edit |
| `GET /integrations/osm/authorize`, `/integrations/osm/profile` | session | connect |

## Copy

All keys exist in both locales except **`quickEdit.connectHereDescription`**, added by this feature. Used: every `notes.*` key; `quickEdit.addPlace`, `editPlace`, `addTitle`, `addDescription`, `presetSearchPlaceholder`, `presetSearchEmpty`, `changeType`, `editingElement`, `dragHint`, `geometryNotice`, `pendingNotice`, `duplicatesTitle`, `duplicatesHint`, `editThisInstead`, `allTags`, `commentPlaceholder`, `sandboxNotice`, `submitAdd`, `submitEdit`, `submitted`, `submitError`, `conflictError`, `loadError`, `loadErrorTitle`, `defaultAddComment`, `defaultEditComment`, `connectTitle`, `connectDescription`, `connectHereDescription`, `connectAction`, `rawKey`, `rawValue`, `viewChangeset`, `address.housenumber|street|city|postcode`, `hours.rawPlaceholder`, `brand.chainsHeading`, `section.*`, `closed.*`; `place.unmapped.add|update|note|autoNote`; `settings.integrations.osm.connected|authError`; `general.add|remove|cancel`.

## Components

### iOS

- `services/osm/NotesService.swift`, `services/osm/QuickEditService.swift`, `services/osm/OsmAccountService.swift` (authorize, profile, connected state).
- `stores/notes/NotesStore.swift` (cache, tiles), `lib/notes/NoteTiles.swift`, `lib/quick-edit/` (`FieldGroups.swift`, `PresetTags.swift`, `Lifecycle.swift`, `TagDiff.swift`, `FieldWidget.swift`).
- `views/notes/CreateNoteView.swift`, `NoteDetailView.swift`; `components/notes/NoteCommentRow.swift`, `NoteBadge.swift`; `components/map/NoteMarkers.swift` (annotation views, like `TrackerMarkers`); `components/map/CentrePin.swift`.
- `views/quick-edit/QuickEditElementView.swift`, `QuickEditNewView.swift`; `components/quick-edit/` (`QuickEditHeader`, `PresetPicker`, `QuickEditForm`, `TagField`, `FeatureChips`, `RawTagEditor`, `ClosedForm`, `DuplicateList`, `ConnectPrompt`).
- Forms are SwiftUI `Form` sections in the sheet, with `DisclosureGroup` for the collapsed sections, `Menu`/`Picker` for combos and a multi-select list pushed for semi- and multiCombos.

### Android

- `services/osm/NotesService.kt`, `QuickEditService.kt`, `OsmAccountService.kt`; `stores/notes/NotesStore.kt`; `lib/notes/NoteTiles.kt`; `lib/quickedit/` (`FieldGroups.kt`, `PresetTags.kt`, `Lifecycle.kt`, `TagDiff.kt`, `FieldWidget.kt`).
- `views/notes/CreateNote.kt`, `NoteDetail.kt`; `components/notes/`; note markers as Compose views over the map, like 20's tracker plates.
- `views/quickedit/QuickEditElement.kt`, `QuickEditNew.kt`; `components/quickedit/`. Outlined text fields, `ExposedDropdownMenuBox` for combos, `FilterChip`s for features and multi-selects, expandable section rows.

## Acceptance checks

1. Turn on OSM Notes over a city: markers appear; panning far loads more; zoomed out past 25 square degrees they disappear. Closed notes carry the check badge.
2. Tap a note: the detail shows its thread, status badge and View on OpenStreetMap. Closed/reopened actions without text read as captions.
3. Not connected: the composer is absent; create note and quick edit show the connect prompt. Connect on the hosted server completes in the system browser and returns to the form with typed text intact (not run live without an OSM account).
4. Connected (fixture): Comment, Resolve with and without text, and Reopen send the right calls and update the thread and marker.
5. Long-press → Add note: the create view opens at the point; moving the map changes the coordinates; Submit opens the new note. Text prefilled from the Unmapped card's Tell mappers.
6. Long-press → Edit → Add a place: type picker; "caf" finds Cafe and chains; picking Cafe shows duplicates nearby and the form; Submit sends `create`.
7. Place → Suggest an edit on a node: the form fills from the live element; Change type retags; Mark as closed shows the diff and sends the closed tags; a 409 reloads and toasts.
8. All tags: rename a key, change a value, remove a tag, add a tag.
9. Sections: Features chips cycle; dependent fields (`internet_access/fee`) appear once `internet_access` is set; previews summarise a closed section.
10. Unit tests: `NoteTiles` (the web's `note-tiles.test.ts`), `FieldGroups` (`field-groups.test.ts`), `PresetTags` (`preset-tags.test.ts`), `Lifecycle` (`lifecycle.test.ts`), `TagDiff` (`tag-diff.test.ts`), `FieldWidget`'s type table, and the notes cache cap.

No test or screenshot writes to openstreetmap.org: writes run against fixtures (`osm-fixture` launch option), which answer without a request.

## Screenshots

Under `/tmp/parchment-native/26/<platform>/`, light and dark:

| Name | State |
|---|---|
| `notes-layer` | notes on the map over a city centre |
| `note-detail-open` | an open note with comments, connected (composer) |
| `note-detail-closed` | a resolved note with the action caption, Reopen |
| `note-create` | new note with the centre pin |
| `connect-prompt` | quick edit, not connected |
| `quick-edit-element` | a café's form, Details open |
| `quick-edit-sections` | Features chips and a section open |
| `quick-edit-all-tags` | All tags open |
| `quick-edit-closed` | Mark as closed with the diff |
| `quick-edit-new-picker` | type picker with results and chains |
| `quick-edit-new-form` | new place form with duplicates |
| `context-menu` | the long-press card with Add note and Edit → Add a place |

## As built (2026-12-11)

Built on both apps from this spec, merged with `feature/native-apps`, and checked on the iPhone 17 Pro simulator (iOS 26.2) and a Pixel 7 AVD (API 35) against production's public reads through a screenshot proxy that fakes the session and refuses every write. Writes ran on `osm-fixture`, so nothing reached OpenStreetMap.

- **Shared sign-in:** both apps connect through 28a's `OsmConnectService` (iOS `services/integrations/OsmConnectService.swift`; Android `services/integrations/OsmConnectService.kt` with `OsmCallback` and the one `/oauth/osm.html` App Link branch in `MainActivity`). 26's own authorize, callback and profile code is gone; `OsmAccountService` keeps only what editing needs: connected (`IntegrationsStore.osmDisplayName`), name, avatar and `GET /osm/config`. Connecting clears the notes cache.
- **Layer selector:** OSM Notes is now offered on both apps (it was hidden as undrawable).
- **Fixture and hooks:** `osm-fixture` (iOS `-osm-fixture YES`, Android `--ez osm-fixture true`) makes the account read as connected, seeds three Charlotte notes and two duplicates, and answers every write locally. Screenshot states open from iOS `-expand` / Android `--es osm-expand`: section ids (`features`, `contact`, `all`), `closed`, `changes`, `query:<text>` and `preset:<id>`.
- **Tests:**
  - iOS: `OsmEditingTests` (tiles, cache, comments, field groups, widgets, tag edits) and `RouteParserTests` pass, 32 tests together, as do `ContextMenuItemsTests`.
  - iOS `ParchmentUITests/OsmEditingTests` runs the acceptance flows: comment, resolve and reopen; Add note from the long-press card and submit; a feature chip cycling and Save; Mark as closed; a new place found by type, with duplicates.
  - Android `OsmEditingTest`, `OsmServicesTest` (request paths against MockWebServer), `UnmappedPlaceTest`, `RoutePathTest` and `ContextMenuItemsTest` pass, with the whole Android unit suite (2,506 tests).
  - The same acceptance flows were driven on the AVD through uiautomator and passed.
- **Fixed in the design pass:**
  - iOS: the status pill moved out of the toolbar, where it was truncated, into the note header.
  - iOS: the wordless resolve caption no longer wraps into a column, and multi-select labels read in the primary colour.
  - iOS: the collapsed form sections share one grouped list, as Settings does, instead of a card each.
  - iOS: the type picker's search task had been attached to an `EmptyView` and never ran.
  - Android: every query (`notes?bbox`, preset search, duplicates, pending edits) lacked its `?`, so notes came only from the fixture and searches found nothing.
  - Android: the note composer is pinned to what shows of the sheet (`LocalSheetHiddenBottom`), and focusing any field raises the sheet above the keyboard (`LocalSheetRaise`).
  - Android: the camera now waits for the style before flying to a note or point, and the centre pin falls back to a symbol until the style's pin image loads.
- **Screenshots:** `/tmp/parchment-native/26/ios/` and `/tmp/parchment-native/26/android/`, light and dark: `notes-layer`, `note-detail-open`, `note-detail-closed`, `note-create`, `context-menu`, `connect-prompt`, and `quick-edit-element`, `-sections`, `-all-tags`, `-closed`, `-new-picker` and `-new-form`. The connect prompt shows the off-hosted-server wording, because the proxy isn't the hosted server.
- **Not run live:**
  - the OpenStreetMap sign-in round trip (no OSM account, and the proxy isn't the hosted server)
  - real writes
  - a 409 conflict
  - the place's "Not on the map yet" buttons (no web-found place to open)
  - TalkBack and VoiceOver passes
- **Server note:** `GET /osm/duplicates` returned no results anywhere tried in Charlotte, even next to existing cafés, so the duplicates list was shot from the fixture.

## Platform differences

- **Location by moving the map** under a fixed centre pin, not by dragging a marker (*Location*). Apple Maps' and Google Maps' own report flows work this way, and a draggable annotation fights the map's pan on a phone.
- **Connecting happens in place**, through the system auth browser, because the apps have no Integrations page yet. The web sends the user to Settings → Integrations. `quickEdit.connectHereDescription` replaces `quickEdit.connectDescription` for that reason.
- **Combo option order:** Android keeps the server's order; iOS sorts options by label, because Swift's `JSONDecoder` drops a JSON object's key order.
- **Custom combo values** are typed under All tags; the combo menus offer only the schema's options (plus the current value when it's custom).
- **Conflicts** reload the element with a second `GET` instead of reading the 409 body's `live`; the user sees the same thing.
- **Toasts** are the apps' banner (iOS) and snackbar (Android), with View as their action.
- Deferred pieces are listed under *Scope*.

## Address search and tag upgrades (2026-12-16)

Both apps now build the address field and the upgrade card, which were deferred.

- **Address** (`AddressField.vue`, `lib/quick-edit/address-tags.ts`; iOS `components/quick-edit/AddressField.swift`, `lib/quick-edit/AddressTags.swift`; Android `components/quickedit/AddressField.kt`, `lib/quickedit/AddressTags.kt`):
  - A search field: the address summary as its placeholder, else `quickEdit.address.searchPlaceholder`. From 3 characters, after 300 ms, it calls `GET /geocoding/forward?query&lat&lng&limit=5` near the pin and keeps results with a street or a formatted line.
  - Picking a result writes `addressToTags` (house number and street split from `street1`, city, state, postcode, upper-cased country).
  - `quickEdit.address.usePin` does the same with `GET /geocoding/reverse` at the pin. `quickEdit.address.editManually` shows the four fields, which also show whenever the feature has an address.
- **Upgrades** (`TagUpgradeCard.vue`, `useTagUpgrades.ts`; iOS `components/quick-edit/TagUpgradeCard.swift` with `TagUpgradeCheck`, `lib/quick-edit/TagUpgrades.swift`; Android `components/quickedit/TagUpgradeCard.kt`, `lib/quickedit/TagUpgrades.kt`):
  - 400 ms after the tags change, the form calls `POST /osm/tags/upgrades { tags }` → `{ changes, brand }`. The server does the matching (deprecated tags, implied preset tags, Name Suggestion Index chains), so the apps hold no tag data.
  - The card sits at the top of the form and shows the changes as `TagDiff` rows. Its copy is `quickEdit.upgrade.title`/`hint`, or `brandTitle`/`brandHint` with the chain's logo.
  - **Apply** writes every change and shows the chain's logo in the header. **Not {brand}** appends the chain's `wikidata` to `not:brand:wikidata`. **Ignore** hides that exact set of changes until they differ.
- **Tests:** `address-tags.test.ts` ported to iOS `AddressTagsTests` and Android `AddressTagsTest`, with `TagUpgradesTests`/`TagUpgradesTest` for the shown, ignore and decline rules and the response's decoding.
- **Platform difference:** Apply is a secondary button on both apps (Android tonal, iOS borderless), because the form's one primary action is Submit.

