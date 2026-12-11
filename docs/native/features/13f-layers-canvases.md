# 13f · Library: layers and canvases

The **Layers** tab manages the user's map layers: the ready-made ones from the layer store and their own. They can turn rows on or off in the layers sheet, group them, reorder them, archive them and remove them. The **Canvases** tab lists the user's canvases: their own maps, built in the canvas editor. Here they can be created, renamed, archived and deleted.

Layers are plain text; canvases can be private. The layer editor and the canvas editor are their own features. Builds on [13](13-library.md) and [13b](13b-collections.md). This phase clones:

- `web/src/views/library/layers/Layers.vue`, `views/library/canvas/Canvases.vue` and `views/library/Archive.vue` (layers and canvases)
- `components/library/layers/`: `LayerList.vue`, `LayerItem.vue`, `LayerGroupItem.vue`, `ArchivedLayerRow.vue`, `LayerGroupForm.vue`, `LayerStoreDialog.vue`, `LayerStoreCard.vue` and `LayerStoreDetail.vue`
- `composables/library/useLayerDelete.ts` and `useArchivedItems.ts`
- `stores/layers/layers.store.ts`: `addStoreItem`, `removeLayer`, `removeLayerGroup`, `setArchived`, `addLayerGroup`, `updateLayerGroup`, `updateLayer` (`showInLayerSelector`), the reorder and move handlers, and `userLayers`
- `services/layers/core/layer-crud.service.ts`
- `lib/layers/`: `layer-tree.ts` (`getGroupTotalLayerCount`), `layer-templates.ts` (store bundles), `layer-archive.ts`, already partly ported in 09
- `components/library/canvas/CanvasCard.vue`, `CanvasDialog.vue` (create and rename) and `CanvasPrivacySection.vue` (the read-only scheme only; switching is 13g, links are 13h)
- `services/library/canvases.service.ts` (list, create, rename, archive, delete) and `canvas-envelope.ts`
- `stores/library/canvases.store.ts`
- `lib/canvas/canvas-body.ts` (`emptyCanvasBody`)
- `types/canvas.types.ts`

## Scope

**In this phase:**

1. **Layers tab:** the grouped list, search, show-in-selector switches, reorder by drag, groups (new, rename, ungroup), archive, remove, and the layer store.
2. **Canvases tab:** the list, search, create, rename, archive and delete, with private canvases.
3. **Archive pages** for layers and canvases.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| New layer and Edit layer (`/layers/new`, `/layers/:id/edit`, `LayerEditor.vue`, `SourceForm`, `StyleForm`, `ImportStyleDialog`) | Layer editor | Built in [27](27-route-builder-layer-editor.md) |
| Opening a canvas (`/canvases/:id`) and drawing canvases on the map: the row's **Show on the map** switch, and the layers sheet's Canvases tab rows | Canvas editor | Canvas rendering (`useCanvasRendering`, the layer stack, annotations) is the editor's engine. Until then the route keeps its placeholder, and the Canvases tab of the layers sheet keeps 09's empty state. |
| Switching a canvas's privacy, and canvas share links | 13g, 13h | |

## Layers tab (`Layers.vue`, `LayerList.vue`)

**What it lists** (`layersStore`, merged in 09):

- the default templates the user has added, with their sidecar state from `/library/layers/default-state`
- the user's own layers and groups from `/library/layers` and `/library/layers/groups`

Each is in its group by `order`. Archived items are left out. The virtual groups (Saved places, Canvases) are left out; they have their own tabs. The tab's count is the number of these layers.

- **Toolbar:**
  - Search `layers.search.placeholder`. No sort menu.
  - **Layer store** (`layers.store.title`, a store icon) opens the store.
  - **New** (`layers.actions.new`, a plus) menu: *New layer* (`layers.actions.newLayer`; Layer editor, hidden until it exists) and **New group** (`layers.actions.newGroup`).
- **List:** top-level groups and loose layers mixed, by `order`.
  - **Searching:** rows that don't match are hidden, every group is expanded, and dragging is off.
  - **Drag to reorder** moves a row among its siblings or into or out of a group. On drop:
    - Reorder: `PUT /library/layers/reorder { items: [{ id, order, groupId? }] }`.
    - A layer changing group: `PUT /library/layers/:id/move { targetGroupId?, targetOrder }`.
    - A group moving: `PUT /library/layers/groups/:id/move { targetOrder, targetParentGroupId? }`.
    - For a template, the same fields go to `PUT /library/layers/default-state` (`order`, `groupId`, `parentGroupId`).
    - Optimistic; a failure reloads the list.
- **Loading:** a spinner while empty and fetching.
- **Empty:**
  - Nothing added at all: a `Layers3` icon, `layers.empty.title` / `.description`, and an outlined **Layer store** action.
  - Search finds nothing: `layers.search.noResults` with a search icon.
  - Only virtual or hidden items left: `layers.empty.message` with a folder icon.

### Layer row (`LayerItem.vue`)

- A compact row: the layer's Lucide icon (`ItemIcon` `sm` ghost), the name, and a small accent dot for custom layers (`origin === 'custom'`), labelled `layers.badges.custom`.
- **Switch:** `showInLayerSelector`, which decides whether the layer appears in the layers sheet, not whether it draws. It isn't shown for layers inside a group (the group's switch governs).
  - Templates: `PUT /library/layers/default-state { templateId, type: "layer", showInLayerSelector }`.
  - Own layers: `PUT /library/layers/:id { showInLayerSelector }`.
- **Tap:** opens the Layer editor for custom layers once it exists; otherwise nothing.
- **Menu:**
  1. *Edit layer* (`layers.actions.editLayer`): custom only, with the Layer editor.
  2. **Ungroup layer** (`layers.actions.ungroupLayer`): inside a group, moves it to the top level.
  3. **Archive** (`general.archive`).
  4. **Delete layer** (`layers.actions.deleteLayer`, destructive). It asks first: `layers.delete.title` with `{name}`, and **Delete**.
     - **A template:** hide it (`PUT /library/layers/default-state { templateId, type: "layer", hidden: true }`).
     - **Own layer:** `DELETE /library/layers/:id`.
     - Confirms with `history.deleted` and **Undo**: a template is unhidden; an own layer is re-created from its fields.

### Group row (`LayerGroupItem.vue`)

- Collapsible: a chevron, the icon, the name, a count chip (`getGroupTotalLayerCount`, every layer below it), the custom dot, and a `showInLayerSelector` switch.
- **Menu:**
  1. **Edit group** (`layers.actions.editGroup`, custom groups): the group form.
  2. **Archive**.
  3. **Delete group** (`layers.actions.deleteGroup`, destructive). It asks first: `layers.delete.title`, with `layers.delete.groupDescription` ("The layers inside move out of the group.").
     - A template group is hidden.
     - An own group: `DELETE /library/layers/groups/:id`.
- Children are indented under it and can themselves be groups.

### Group form (`LayerGroupForm.vue`)

- **Title:** `layers.groups.create` or `layers.groups.edit`, with **Save**.
- **Fields:**
  - **Name** (`layers.groups.fields.name`, placeholder `.namePlaceholder`), required.
  - **Icon** (`layers.groups.fields.icon`, placeholder `.iconPlaceholder`), from the Lucide picker.
  - **Visible** (`layers.groups.fields.visible`), a switch for `showInLayerSelector`.
- **New:** `POST /library/layers/groups { name, icon, showInLayerSelector, order: <after the last> }`.
- **Edit:** `PUT /library/layers/groups/:id`.

### Layer store (`LayerStoreDialog.vue`, `LayerStoreCard.vue`, `LayerStoreDetail.vue`)

- **Bundles** come from the templates in `GET /library/layers/defaults` (09), grouped into store items by `layer-templates.ts`. A bundle is a template group, or a loose template.
- **Opens** titled `layers.store.title`, with `layers.store.description`, and a grid of bundle cards. Each card has:
  - A `md` ghost `ItemIcon`, with a check when added.
  - The name, a two-line description, and the layer count (`layers.store.layers`, plural).
  - **Add** (`layers.store.add`), or **Added** (`layers.store.inLibrary`) when it's in the library.
- **Tapping a card** opens its detail in place:
  - The title becomes the bundle's name, with a back button `layers.store.back`.
  - A large icon and the description.
  - **Add**, or `layers.store.inLibrary` with a check.
  - Its layers listed by subgroup, under `layers.store.includes` (plural).
- **Nothing to add:** `layers.store.allAdded`, or `layers.store.empty` when there are no templates.
- **Add** (`addStoreItem`):
  - A single template: `PUT /library/layers/default-state { templateId, type: "layer", hidden: false }`.
  - A group: the same for the group (`type: "group"`), then clear `hidden` on every template and subgroup inside it that the user had hidden.
  - Confirms with `layers.store.added` and `{name}`.
  - A second tap while adding does nothing (the guard is per `templateId`).

## Canvases tab (`Canvases.vue`, `CanvasCard.vue`)

- **Loading:**
  - A spinner while empty.
  - Fetch on appear and on foreground.
  - With no connection and nothing cached, the offline empty state.
- **Toolbar:** search `canvases.search.placeholder`, a substring match on name and description. A **New canvas** button (`canvases.actions.new`, a plus). No sort menu: newest `updatedAt` first.
- **Rows** (unarchived), compact:
  - **Icon:** `ItemIcon` `md`, `icon` (default `Map`), colour `iconColor` (default `iris`).
  - **Title:**
    - The name, else "Untitled canvas" (hard-coded on the web; see *Dependencies*).
    - A lock after it for private.
    - A private canvas that won't open (`undecryptable`) shows the locked look instead.
  - **Second line:** `canvases.layerCount`, plural by `body.layers.length`, then ` · ` and the description.
  - **Tap:** opens `/canvases/:id`, the Canvas editor's placeholder until then.
  - *Show on the map switch* (`canvases.showOnMap`): Canvas editor.
  - **Menu:**
    - **Rename** (`canvases.actions.rename`): the dialog in edit mode.
    - **Archive** / **Unarchive**.
    - **Delete** (destructive). It asks first: `canvases.delete.title` / `.description` with `{name}`, and **Delete**.
- **Empty:**
  - A `Map` icon, `canvases.empty.title`, `canvases.empty.description`, and **New canvas**.
  - Search finds nothing: `canvases.search.noResults`.

### Canvas dialog (`CanvasDialog.vue`)

- **Title:** `canvases.dialog.newTitle` (New canvas) or `canvases.dialog.editTitle` (Canvas details), with the description `canvases.dialog.description`.
- **Fields:**
  - **Icon and name** on one row: the icon and colour picker (default `Map`, `iris`), then the name (placeholder `canvases.dialog.namePlaceholder`). Return submits.
  - **Description,** two lines, placeholder `canvases.dialog.descriptionPlaceholder`.
  - **Privacy:**
    - Create: the Shareable / Private picker from 13b, defaulting to Shareable. Private needs the identity.
    - Edit: the current scheme, read-only until 13g.
- **Primary:** **Create** or **Save**, disabled while the name is empty or saving.

**Create** (`canvasesService.replayCreate`):

1. For a private canvas, check the identity is ready *before* anything is sent, so no unnamed row is left behind.
2. `POST /library/canvases { scheme }` mints the row.
3. `PUT /library/canvases/:id` fills it:
   - **Shareable:** `{ name, description, icon, iconColor, metadataEncrypted: null, body: { layers: [], annotations: [] }, bodyEncrypted: null }`.
   - **Private:** `{ metadataEncrypted, name: null, description: null, icon: null, iconColor: null, bodyEncrypted, body: null }`. Both envelopes are sealed with the canvas keys (13), the body being the empty body.
4. Open the new canvas (the editor's placeholder until it exists).

**Rename:** `PUT /library/canvases/:id` with the same metadata fields for its scheme. A private canvas re-seals the whole metadata; its body isn't sent. The response is a summary without the body, so keep the body already held.

**Reading** (`hydrateCanvas`):

- **Shareable:** as sent; an empty body when it's null.
- **Private:**
  - No identity: mark it `undecryptable`.
  - Otherwise open `metadataEncrypted` and `bodyEncrypted` with the canvas keys. Either failing marks it `undecryptable`.
  - The body defaults to empty.

## Archive pages

- `/library/archive/layers`: `ArchivedLayerRow`, with the icon, the name, and a menu with **Unarchive** and Delete layer or Delete group.
  - Templates: `PUT …/default-state { archived }`.
  - Own items: `PUT /library/layers/:id { archived }` or `PUT /library/layers/groups/:id { archived }`. The server stamps `archivedAt`.
- `/library/archive/canvases`: canvas rows with Unarchive (`PUT` / `DELETE /library/canvases/:id/archive`).

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/layers`, `GET /library/layers/groups` | session + `layers:read` | Own layers and groups |
| `GET /library/layers/defaults` | public (optional auth) | Templates (09) |
| `GET /library/layers/default-state` | `layers:read` | Sidecar rows (09) |
| `PUT /library/layers/default-state { templateId, type, hidden?, visible?, order?, enabled?, showInLayerSelector?, groupId?, parentGroupId?, archived? }` | `layers:write` | Add from the store, hide, reorder, archive, switch a template |
| `POST /library/layers/groups`, `PUT /library/layers/groups/:id` | `layers:write` | New group, edit, archive |
| `PUT /library/layers/:id` | `layers:write` | Switch, archive, ungroup |
| `DELETE /library/layers/:id`, `DELETE /library/layers/groups/:id` → 204 | **`layers:delete`** | Remove own items |
| `PUT /library/layers/reorder { items }`, `PUT /library/layers/:id/move`, `PUT /library/layers/groups/:id/move` → 204 | `layers:write` | Drag |
| `GET /library/canvases` → `Canvas[]` with body | `library:read`, owner | Canvases tab |
| `POST /library/canvases { scheme? }` → `Canvas` | `library:write` | Create (mint) |
| `PUT /library/canvases/:id` → `CanvasSummary` (no body) | `library:write`, owner | Fill, rename |
| `PUT` / `DELETE /library/canvases/:id/archive` | `library:write`, owner | Archive |
| `DELETE /library/canvases/:id` → 204 | `library:write`, owner | Delete |

- **Permissions:** without `layers:delete`, the Delete items for own layers and groups are hidden. Templates can still be hidden, since that's a `layers:write` call.
- **No live updates:** there are no realtime events for layers or canvases.

### Stored state

| What | Where |
|---|---|
| Layers, groups and sidecar state | 09's caches |
| Canvases (private metadata stripped) | the device, for first paint |

## Copy

| Key | English |
|---|---|
| `layers.store.title` / `.description` / `.add` / `.inLibrary` / `.added` / `.back` / `.layers` / `.includes` / `.allAdded` / `.empty` | Layer store / Add pre-made layers to your library. / Add / Added / Added {name} to your library / All layers / 1 layer \| {count} layers / Includes 1 layer \| Includes {count} layers / Everything here is already in your library. / No layers available. |
| `layers.empty.title` / `.description` / `.message`, `layers.search.placeholder` / `.noResults` | No layers / Add ready-made layers from the store, or build one of your own. / No layers configured / Search layers… / No matching layers |
| `layers.actions.new` / `.newLayer` / `.newGroup` / `.editLayer` / `.editGroup` / `.ungroupLayer` / `.deleteLayer` / `.deleteGroup`, `layers.badges.custom` | New / New layer / New group / Edit layer / Edit group / Ungroup layer / Delete layer / Delete group / Custom |
| `layers.groups.create` / `.edit` / `.fields.name` / `.fields.namePlaceholder` / `.fields.icon` / `.fields.iconPlaceholder` / `.fields.visible` | Create layer group / Edit layer group / Group name / Enter group name / Group icon / Choose an icon / Visible (**all missing in Spanish**) |
| `layers.delete.title` / `.groupDescription` | Delete "{name}"? / The layers inside move out of the group. (**missing in Spanish**) |
| `canvases.layerCount`, `canvases.showOnMap` | No layers \| 1 layer \| {count} layers / Show on the map |
| `canvases.actions.new` / `.rename`, `canvases.search.placeholder` / `.noResults` | New canvas / Rename / Search canvases… / No matching canvases |
| `canvases.empty.title` / `.description` | No canvases yet / A canvas is your own map — stack imagery, data and saved places, then switch it on over the basemap. |
| `canvases.dialog.newTitle` / `.editTitle` / `.description` / `.namePlaceholder` / `.descriptionPlaceholder` | New canvas / Canvas details / Give it a name and decide who can read it. / Canvas name / What is this canvas for? (optional) |
| `canvases.delete.title` / `.description` | Delete canvas? / "{name}" and its layers will be removed. This can't be undone. |
| `library.archive.title.layers` / `.canvases` | Archived layers / Archived canvases |

## Components

### iOS

- **Layers list:** a `List` with `.onMove` for reordering, in `EditMode` while the user drags from a handle (`.moveDisabled` while searching). Groups are `DisclosureGroup`s. Switches are trailing `Toggle`s. The menu is a `Menu` with `ellipsis`. Moving into a group uses the menu's **Move to group** submenu as well as drag, since dropping into a `DisclosureGroup` is unreliable. HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Layer store:** a `.sheet` with a `NavigationStack`: a `LazyVGrid` of cards, pushing the detail.
- **Group form and canvas dialog:** `Form` sheets with Cancel and Save/Create in the toolbar.
- **Canvases list:** as 13b.

### Android

- **Layers list:** a `LazyColumn` with long-press drag via `Modifier.draggable` plus `animateItem` (or the `sh.calvin.reorderable` library), disabled while searching. Groups expand with `AnimatedVisibility`. Switches are trailing `Switch`es. M3: [Lists](https://m3.material.io/components/lists/overview), [Switch](https://m3.material.io/components/switch/overview).
- **Layer store:** a full-screen dialog with a `LazyVerticalGrid` of `OutlinedCard`s, the detail replacing the grid with a back arrow.
- **Group form and canvas dialog:** full-screen dialogs as 13b.
- **Canvases list:** as 13b.
- **As built:** renaming a canvas online records `history.updated` / `history.changedBack` with Undo and Redo (`CanvasesStore.recordRename`), as the web does; a rename queued offline (21e) records none.

## Dependencies (outside the apps)

1. **Web i18n:** Done: Spanish for `layers.groups.*`, `layers.delete.*` and `layers.meta.fields.icon` / `.iconPlaceholder`; `canvases.untitled` and `canvases.loadFailed`.
   - The missing Spanish `layers.*` keys above.
   - A key for "Untitled canvas" (`canvases.untitled`), and for the canvas load error "Failed to load canvas".
2. **Layers (09):** the merge, the caches and `GET /library/layers/default-state`.

## Acceptance checks

1. **Web data.** Layers added on the web, and their groups, list in the same order with the same switches. Turning a switch off removes the row from the layers sheet on both platforms.
2. **Layer store.** Adding a bundle shows it as Added, adds its layers to the tab, and they appear in the layers sheet. Removing it from the tab (Delete layer on a template) hides it, with Undo.
3. **Reorder.** Dragging a layer above another, and into a group, keeps that order after relaunching and on the web.
4. **New group.** "Hiking" with a mountain icon appears at the end; renaming it updates both apps and the web.
5. **Archive.** Archiving a layer or group moves it to the archive page; Unarchive brings it back.
6. **Canvases.** Canvases made on the web list with their icons, colours and layer counts. A private one shows its name only on a device with the identity.
7. **Create.** A private canvas created in the app opens in the web's editor with its name and an empty stack. The server holds no plain-text name.
8. **Rename and delete** a canvas, each confirmed on the web.
9. **Unit tests** cover the store-bundle building (`layer-templates`), `getGroupTotalLayerCount`, reorder payloads, and canvas hydration (shareable passthrough, private open, undecryptable).

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-library-layers` | Layers tab with a group expanded | `/library/layers` |
| `dark-library-layers` | as above, dark | same |
| `light-layer-store` | Layer store grid | same → Layer store |
| `light-layer-store-detail` | A bundle's detail | same → a card |
| `light-library-canvases` | Canvases tab, one private | `/library/canvases` |
| `light-canvas-create` | New canvas with Private chosen | same → New canvas |
| `light-library-archive-layers` | Archived layers | `/library/archive/layers` |

## Platform differences

- **Moving into a group (iOS):** besides dragging, the row menu gets **Move to group**, since SwiftUI lists don't reliably drop into a disclosure group. Android drags only, as the web.
- **No canvas switch yet (both):** the row's Show on the map switch waits for canvas rendering.
- **Dragging layers (Android):** a long press on a row's icon picks it up and the other rows make way as it passes them. On release, the row above decides where it lands: an open group takes it as its first child, any other row makes it that row's sibling. Searching turns dragging off.
- **Layer rows (Android):** rows with a switch are taller than 48 dp, because M3's `Switch` keeps its 48 dp touch target inside the row's padding.
- **Layer store confirmation (Android):** "Added {name} to your library" goes to the app's snackbar, which sits under the full-screen store; inside the store the card turning to Added is the confirmation.
- **Group icon (Android):** the icon picker opens in its Lucide-only mode, without the colour row or the Maki tab, as the web's Lucide picker.
- **Canvas errors (Android):** create, rename and delete failures show `canvases.createFailed` / `.saveFailed` / `.deleteFailed` (new keys; the web hard-codes "Failed to … canvas"). Deleting a canvas confirms with `history.deleted` and Undo, which makes it again under a new id with its stack, as the web's `recordDelete`.
- **Reordering (iOS):** the toolbar's **Edit** puts the list in edit mode, and rows drag by their handles among their siblings, at any depth; **Move to group** (new key `layers.actions.moveToGroup`) and **Ungroup layer** change a row's group. Searching hides Edit and turns moving off ([HIG: Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables)).
- **Groups (iOS):** a `DisclosureGroup`'s chevron sits at the row's trailing edge, after the switch, as iOS places it. Rows with a switch are taller than 44 pt for the same reason as Android's.
- **Group icon, canvas errors, canvas Undo (iOS):** as Android's entries above. The canvas dialog's icon opens the Lucide picker with the colour row; the group form's without it.
- **Layer store (iOS):** a sheet with its own navigation stack; a card pushes its detail, which keeps the system back button (titled with the store) rather than `layers.store.back`, so the edge swipe still works. "Added {name} to your library" shows in the banner above the sheet.
- **A canvas that won't open (iOS):** the lock icon, "Untitled canvas" and `library.privacy.needsIdentity` as its second line, as private collections do.
- **Layers count (iOS):** the tab counts unarchived layers, virtual ones left out (open question 1).

## Open questions

1. **The Layers tab count isn't filtered for archived items** (`userLayers.length`), unlike every other tab. The apps count unarchived layers; should the web?
2. **Inconsistent tabs.** Layers and Canvases have no sort menu and use substring search, unlike Collections and Routes.
3. **`DELETE /library/layers/:id` returns 204 even when nothing was deleted,** and needs `layers:delete` where everything else needs `layers:write`.
4. **The group menu button has no accessible name** on the web. The apps label it `general.more`.
5. **"Canvas name" as a title.** `PublicCanvas` falls back to the field placeholder as its heading (13h).
