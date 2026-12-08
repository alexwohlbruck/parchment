# 18c · History (undo and redo)

The web's `history.store.ts` isn't location history. It is the app-wide **undo history** for changes to the user's library: every save, move, rename, archive or delete goes on a stack, a toast offers **Undo**, and an undone change offers **Redo**. Views that edit something in place (a canvas, a measurement, a route being drawn) claim the undo keys while open.

The apps already have the first half. 13b and 13c built the confirmation with Undo (`BannerStore.undoable` on iOS, `HistoryStore` on Android), each holding only the latest change. This phase adds what's left: Redo, the stack behind it, and the hardware-keyboard shortcuts. It's small and doesn't depend on 18.

Needs [13b](13b-collections.md) and [13c](13c-saving-places.md). It clones:

- `web/src/stores/history.store.ts` (`record`, `undo`, `redo`, `claim`, `undoKey`, `redoKey`, `clear`) and `history.store.test.ts`
- `web/src/composables/useUndoScope.ts`
- the undo hotkeys in `web/src/App.vue`

## Scope

**In this phase:**

1. A stack of the last 50 changes and a redo stack, per account, in memory.
2. Redo on the confirmation after an undo, and the confirmation after a redo.
3. Quiet changes: recorded with no confirmation.
4. The undo and redo keyboard shortcuts with a hardware keyboard (iPad, Android tablets and Chromebooks), and the system's undo gestures on iOS.
5. Scopes: a view can take the shortcuts for its own stack while it's open.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| The canvas editor's, measure tool's and route builder's own stacks (`CanvasEditor.vue`, `MeasureTool.vue`, `RouteBuilder.vue`) | Those features | Each claims a scope; this phase only provides the claim |
| Recording layer changes (`layers.store.ts`: create, update, visibility toggles as quiet changes) | 13f | Layers' writes aren't in the apps yet |
| The keyboard shortcuts list in the command palette | Not planned | Desktop only |

## Behaviour (`history.store.ts`)

A change is `{ label, undoneLabel?, undo, redo }`. `label` says what happened ("Removed Blue Bottle from Coffee"); `undoneLabel` says what undoing it does ("Put Blue Bottle back in Coffee"). Both `undo` and `redo` may call the server.

- **Record:** push the change, keep the newest **50**, and empty the redo stack. Show the confirmation: `label` with **Undo** (`general.undo`), plus the change's own second action (e.g. **View**) when it has one. A **quiet** change (a toggle the user can see flip) is pushed with no confirmation.
- **While undoing or redoing,** nothing records. The services that undo go through the same code that records, and must not push the change again.
- **Undo:** pop the newest change, run its `undo`. On success, push it onto the redo stack and confirm with `undoneLabel` (else `history.undone`) and **Redo** (`general.redo`). On failure, drop it and show `history.undoFailed` as an error.
- **Redo:** pop the newest undone change, run its `redo`. On success, push it back onto the undo stack and confirm with `label` and **Undo**. On failure, drop it and show `history.redoFailed`.
- **One at a time:** an undo or redo while another is running does nothing.
- **One confirmation:** each new confirmation replaces the last (the web's single toast id `history`).
- **Cleared** at sign-out and on switching account (`historyAccountScope`, 13a's `close()`).

### Scopes (`claim`, `useUndoScope.ts`)

- A view calls `claim({ undo, redo, allowInInput? })` while it's active and releases it when it goes. Scopes stack; the newest one wins.
- **The shortcuts** go to the newest scope, else to the library stack (`undoKey`, `redoKey`).
- **In a text field** the field keeps its own undo, unless the scope says otherwise (`allowInInput`, a boolean or a test on the focused element).

### Shortcuts (`App.vue`)

| Keys | Does |
|---|---|
| ⌘Z / Ctrl+Z | Undo |
| ⌘⇧Z / Ctrl+Shift+Z | Redo |
| Ctrl+Y | Redo |

## Copy

| Key | English |
|---|---|
| `general.undo` / `general.redo` | Undo / Redo |
| `history.undone` | Undone |
| `history.undoFailed` / `history.redoFailed` | Couldn't undo that / Couldn't redo that |
| `history.saved` / `.savedTo` / `.addedTo` / `.removedFrom` / `.removed` / `.putBack` / `.putBackIn` / `.created` / `.updated` / `.deleted` / `.restored` / `.changedBack` | as 13b and 13c, plus `history.restored`: Restored {name} |

No new keys. The shortcut names ("Undo", "Take back the last change", "Put back the last undone change") are hard-coded in `App.vue`; the apps use `general.undo` / `general.redo` for the menu titles and don't show the descriptions.

## Components

### iOS

- **Stack:** one `HistoryStore` (account scoped) behind `BannerStore`. `BannerStore.undoable` becomes a call to `record`; the banner gains **Redo** after an undo.
- **System undo:** the store registers each change with the scene's `UndoManager` (`registerUndo(withTarget:)`, action name = `label`), so the system's undo entry points work without extra UI: ⌘Z and ⇧⌘Z with a hardware keyboard, and the Edit menu on iPad. Three-finger swipe and shake to undo stay off, as 13b decided. HIG: [Undo and redo](https://developer.apple.com/design/human-interface-guidelines/undo-and-redo).
- **Scopes:** a view that claims a scope supplies its own `UndoManager` through `.environment(\.undoManager, …)` while it's on screen.
- **Text fields** keep the system's own text undo; a scope that wants the keys in a field registers on the field's undo manager instead.

### Android

- **Stack:** `HistoryStore` gains the two stacks and `redo`. The snackbar shows **Redo** after an undo (one action slot, so a change's View is dropped from the Redo snackbar, as on the web where Redo replaces Undo). M3: [Snackbar](https://m3.material.io/components/snackbar/overview).
- **Keys:** handled at the activity's root with `Modifier.onPreviewKeyEvent` (Ctrl+Z, Ctrl+Shift+Z, Ctrl+Y). Show them in the system keyboard shortcuts helper (Meta+/) with `onProvideKeyboardShortcuts`.
- **Text fields** consume their own Ctrl+Z first, unless a scope asks for it.

## iOS build notes

- `stores/HistoryStore` ports the web store: `record`, `undo`, `redo`, `claim`, `undoKey` and `redoKey`, plus `clear` on account close. `BannerStore.undoable` records into it. Every library change now has a redo, except the canvas delete, which waits for the canvas editor's own work (17).
- **Keys:** the scene's `.commands` replaces the Edit menu's Undo and Redo (`components/shell/UndoCommands`), with ⌘Z and ⇧⌘Z. A focused text field keeps its own undo: the command forwards to that field's `undoManager` unless the newest scope asked for the keys.
- **Not run live:** undoing and redoing against the server is covered by `HistoryStoreTests` and the existing library tests. The hardware-keyboard path still needs a check on a device.

## Android build notes

- `stores/HistoryStore` ports the web store: `record` (with `redo` and `quiet`), `undo`, `redo`, `claim`, `undoKey`, `redoKey`, the newest 50, and `clear` on account close (it's registered as account scoped). A `Notice` carries one step, Undo or Redo, beside a change's own action; the Redo snackbar drops View.
- Every library change records a Redo: bookmarks, private points, collections (create, update, archive), canvases and trips (delete, re-made under a new id that redo then deletes), routes, layers and groups.
- **Keys:** `MainActivity.dispatchKeyEvent` sends Ctrl+Z, Ctrl+Shift+Z and Ctrl+Y to `undoKey` / `redoKey` after the screen's own `KeyShortcuts` (the canvas editor's stack wins while it's open). While a text field takes input the field keeps the keys unless the newest scope allows them. `onProvideKeyboardShortcuts` lists Undo and Redo in the Meta+/ helper.
- **Not run live:** undo and redo against the server are covered by `HistoryStoreTest` and the library stores' existing tests; the hardware-keyboard path still needs a check on a device with a keyboard.

## Acceptance checks

1. **Undo then redo.** Remove a place from a collection, tap Undo: it's back, and the confirmation offers Redo. Tap Redo: it's removed again, and the web shows the same after a refresh.
2. **Stack.** Make three changes, then press ⌘Z three times with a hardware keyboard: all three are undone, newest first.
3. **New change drops redo.** Undo a change, make a new one: ⌘⇧Z does nothing.
4. **Failure.** With no connection, an undo that has to reach the server shows "Couldn't undo that" and the change is gone from the stack.
5. **Text field.** Typing in the search field and pressing ⌘Z undoes the typing, not the last library change.
6. **Sign-out.** After signing out and in, ⌘Z does nothing.
7. **Unit tests** port `history.store.test.ts` with the web's cases: undo and redo walk back and forth, a new change drops what was undone, changes made while undoing aren't recorded, a failed undo reports it and drops the change, and the keys go to the newest scope, then the library.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-history-undo` | Confirmation with Undo after removing a place from a collection | `/library/collections/<id>` |
| `light-history-redo` | Confirmation with Redo after undoing it | same |

## Platform differences

- **Menu commands instead of `UndoManager` registration (iOS):** the store's stack stays the source of truth, and the Edit menu's Undo and Redo send to it. Registering each change with the scene's `UndoManager` would put typing and library changes on one stack, and the banner's Undo couldn't tell them apart. Ctrl+Y isn't bound on iOS, where ⇧⌘Z is the system's redo.
- **A change can lack Redo (iOS):** an entry without a `redo` side offers no Redo after it's undone, rather than a button that can't work.

- **System undo manager (iOS):** changes go through `UndoManager`, so the system's own undo commands and menus reach them. HIG: [Undo and redo](https://developer.apple.com/design/human-interface-guidelines/undo-and-redo).
- **No shake or three-finger gestures (iOS):** kept off, as in 13b; a stray undo of a library change is worse than a missing gesture.
- **Keyboard only on Android:** Android has no system undo gesture; the snackbar and the hardware keys are the only ways in.

## Open questions

1. **Hard-coded shortcut copy.** "Undo", "Redo", "Take back the last change" and "Put back the last undone change" in `App.vue` aren't translated.
2. **Quiet changes are invisible.** A quiet change (a layer visibility toggle) can be undone with ⌘Z but never offers Undo on screen, so touch users can't take one back. Intended?
3. **No undo after a reload.** The stack is memory only. That's reasonable, but the web clears it on every reload while the apps keep it across backgrounding. Same rule both ways?
