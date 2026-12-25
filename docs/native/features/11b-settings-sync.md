# 11b · Settings sync

On the web, most settings follow the account: change the accent on a laptop and the phone picks it up. Each synced row also has a small cloud icon that keeps that one setting on this device instead. This phase gives both apps the same sync, for every setting they already have. It builds on [11](11-settings.md), [09](09-layers.md) and [09b](09b-accent-colour.md).

It clones:

- `web/src/services/preferences.service.ts`
- `stores/preferences/account-sync.ts`, `account-preferences.ts`, `app-preferences.store.ts`, `device-only.store.ts` and `preferences-realtime.ts` (registered through 13a's realtime layer)
- `lib/preferences/sync-scope.ts` and `setting-validators.ts`
- `components/settings/SyncScopeToggle.vue`, and the `syncKey` props on `SettingsItem.vue` and `SettingsSection.vue`
- `stores/layers/layer-appearance.store.ts` (`adopt`)
- in `services/auth/auth.service.ts`: `syncPreferences` and where `setAuthenticatedUser` calls it
- server: `controllers/user/user.controller.ts` (`/me/preferences`), `services/user/preferences-sync.service.ts`, `lib/user/user-preferences.ts` and `types/app-preferences.types.ts`

## Scope

**In this phase:**

1. Loading the account's settings and adopting them on the device.
2. Saving the device's changes back, debounced, per section.
3. The device-only choice per setting, with its control on every synced row the apps have.
4. Live updates: adopting `preferences:updated` from other devices, and refetching on `realtime:reconnected` (13a).
5. Refreshing from the account when the app comes back to the foreground, as a fallback for a socket that can't reopen.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| `navigation` (modes, trip order, routing, speech, guidance) | Directions and Guidance | The apps have none of those settings yet |
| `ask` | Ask | |
| `app.theme.radius`, `app.theme.uiTheme` | Not planned | Carried through untouched (see *Keys the app doesn't own*) |
| `language` | — | Not synced in the apps (11, *Platform differences*) |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Theme | `ThemeStore`: `color-scheme`, `app.theme.accentColor` | `ThemeStore`: the same keys, plus `wallpaper` as an accent |
| Map settings | `MapSettingsStore`, a key per field | `MapStore`, one JSON under `map-settings` |
| Layer appearances | `layer-appearances` (09) | `LayerAppearanceStore` (09) |
| Units, home sheet, behaviour fields | from 11 | from 11 |
| Preferences API | none | none |

**New in both apps:** a preferences service, an account-sync helper with the web's semantics, the device-only store, the scope control on synced rows, and an `adopt` on each synced store.

## What syncs

The account holds `GET /users/me/preferences`:

```
{ language, unitSystem, navigation: {…}, ask: {…},
  app: { theme?, map?, general?, layerAppearances?, security? } }
```

Each `app` section is absent until some client first saves it. The apps sync:

| Sync path | Section key | Fields the apps own | Validator (`pickValid`) |
|---|---|---|---|
| `account.unitSystem` | top-level `unitSystem` | the unit setting (11) | `metric` \| `imperial` |
| `app.theme` | `theme` | `accentColor`, `colorScheme` | `ACCENT_COLORS`; `auto` \| `light` \| `dark` |
| `app.map` | `map` | `basemap`, `mapStyle`, `poiStyle`, `projection`, `poiLabels`, `roadLabels`, `transitLabels`, `placeLabels`, `indoorMaps`, `northUpSnap`, `gridSnapMode`, `locateFlySpeed`, `startupLocation`, `satelliteImagery`, `compass` | `BASEMAPS`, `MAP_STYLE_IDS`, `POI_STYLES`, the MapLibre projections, booleans, the enums in 11, string array, `always` \| `while-rotating` \| `never` |
| `app.general` | `general` | `homeSheetStart`, `floorNumbering` | `search` \| `library`; `zero-based` \| `one-based` |
| `app.layerAppearances` | `layerAppearances` | the whole map of group id → appearance id | an id that exists in `LAYER_APPEARANCES` for that group |
| `app.security` | `security` | `recoveryWordsSavedFor`, `recoveryWordsRemindAfter` (13), held by the identity store in the account database | strings; anything else clears the value. Sent only once set on this device, so loading never writes over another device's. |

**Device-only by nature** (never synced, no scope control): `terrain3d`, `buildings3d`, `objects3d`, `hdRoads`, the layer visibility maps, the map camera, the map time, the per-app language, and the device id. These match the web's `SyncedMapSettings`, which leaves out what depends on what the device can draw.

### Keys the app doesn't own

A section the app saves **replaces** the stored one, so the app must not drop fields only the web has (`theme.radius`, `theme.uiTheme`, and any added later). The value an app sends for a section is:

1. the account's last-known copy of the section,
2. with every field the app owns replaced by the device's value,
3. then with every device-only path put back to the account's value (`overlayPaths`).

The app keeps the account's copy of each section from the last fetch or save, as `account` in `account-sync.ts`.

### Special values

- **Android Wallpaper:** `wallpaper` is not a web accent. While Wallpaper is chosen, the theme section sent carries the account's `accentColor` unchanged, and an adopted accent is stored but not shown until the user leaves Wallpaper. The scope control is hidden on the Color row while Wallpaper is chosen.
- **`compass`:** the web's `controlSettings.compass`, which the web keeps in `map-controls` and sends inside the `map` section. The apps' default is While rotating, as the web's on a phone; a desktop browser that never chose sends Always, so a phone that wants its own keeps it on this device. As on the web (`compassChosen`), it is sent only once the user has picked one on this device or adopted one from the account; until then the account's value is left alone.
- **`satelliteImagery`:** adopted and used to resolve the imagery stack (09), though the apps have no editor for it yet.
- **`projection`:** a value MapLibre can't draw (`ENGINE_PROJECTIONS[maplibre]`) is dropped on adopt (`adoptMap`).
- **`startupLocation: urlParams`:** stored as received, so it isn't overwritten, but behaves as `lastVisited` (11, open question 4).
- **Anything failing its validator** is ignored on adopt; the device keeps its value.

## Loading and adopting

**When:**

- after `GET auth/sessions/current` returns a user, at launch and after sign-in (`setAuthenticatedUser` → `syncPreferences`)
- when the app returns to the foreground, while signed in
- after switching server, once the new session's user loads
- when another device saves: `preferences:updated` is adopted at once, unless its `origin` is this launch's or nobody is signed in
- when the socket reopens (`realtime:reconnected`)

A failed or offline fetch (`fetchPreferences` returns null) changes nothing.

**Adopt** (`adoptAccountPreferences`, `useAccountSync.adopt`), per synced section:

1. Remember the account's copy of the section.
2. Work out the value to apply: the account's section, with this device's values put back at its device-only paths. A section with a save still queued keeps the device's value whole.
3. Apply it to the store (field by field through the validators), without the change counting as a local edit.
4. Mark the section linked: from now on local changes save.
5. Queue a save for every section the account doesn't have yet, or that had a save pending, so a new account is seeded from this device.

`unitSystem` follows the same steps unless `account.unitSystem` is device-only. Adopting re-renders at once: the theme, the map style, labels and layer appearances (`applyAll`) change without a relaunch.

## Saving

- **Trigger:** any change to a synced field from the UI, the layers sheet included, once its section is linked.
- **Queue** (`queue`): build the section's value (see *Keys the app doesn't own*). If it equals the account's copy (`sameValue`, ignoring key order and absent fields), drop it from the queue; otherwise queue it.
- **Debounce:** 800 ms after the last change (`SAVE_DEBOUNCE_MS`), send every queued section in one `PUT /users/me/preferences`, `app` sections under `app`, `unitSystem` at the top level, with `origin`: a random id made once per app launch (`PREFERENCES_ORIGIN`).
- **Success:** the sent sections become the account's copy.
- **Failure:** re-queue them under any newer changes. Send again on the next change or the next foreground refresh, whichever comes first.
- **Sign-out** (`authStore.me` → null): unlink every section, drop the queue and the account's copy, and bump a session counter so a save in flight can't land in the next account.
- **Changing a device-only choice** re-queues that section, so the account gets the device's value back when a setting starts syncing again.

## Device-only choice (`SyncScopeToggle.vue`, `device-only.store.ts`)

- **Stored** on the device under `device-only-settings`: a JSON array of dot paths from the preferences root (`app.map.mapStyle`, `account.unitSystem`). Never synced.
- **Control:** a small icon right after the row's title, in secondary text colour.
  - Cloud while the setting syncs; phone while it's device-only.
  - Accessibility label and tooltip: `settings.sync.synced` or `settings.sync.deviceOnly`.
  - Tapping opens a menu titled `settings.sync.title`, with two choices, each with its icon: `settings.sync.synced` and `settings.sync.deviceOnly`. The current one is checked.
- **Where it shows**, as the web's `sync-key` props, on the rows the apps have:

  | Page | Row | Path |
  |---|---|---|
  | Appearance | Color | `app.theme.accentColor` |
  | | Theme (on the section title, since the apps draw it as its own section) | `app.theme.colorScheme` |
  | | Indoor maps, POI labels, Road labels, Transit labels, Place labels | `app.map.indoorMaps`, `.poiLabels`, `.roadLabels`, `.transitLabels`, `.placeLabels` |
  | | Map style, Place icons | `app.map.mapStyle`, `.poiStyle` |
  | Behavior | Map projection, Snap to north, Snap to street grid | `app.map.projection`, `.northUpSnap`, `.gridSnapMode` |
  | | Startup location, Locate animation speed | `app.map.startupLocation`, `.locateFlySpeed` |
  | | Unit system | `account.unitSystem` |
  | | Ground floor number | `app.general.floorNumbering` |
  | | Sheet opens to | `app.general.homeSheetStart` |

  `basemap`, `satelliteImagery` and `layerAppearances` sync with no control, as on the web (their UI is the layers sheet). Each later feature adds the controls for its own synced rows.

## Endpoints

Both signed in (`requireAuth`), no permission.

| Call | Notes |
|---|---|
| `GET /users/me/preferences` | `{ language, unitSystem, navigation, ask, app }`. `language` and `unitSystem` are always present (defaults `en-US`, `metric`); `navigation` and `app` sections are absent until first saved. |
| `PUT /users/me/preferences` | Body: any of `language`, `unitSystem` (`metric` \| `imperial`), `navigation`, `ask`, `app`, plus `origin` (≤ 64 chars). Each `app` or `navigation` section sent replaces the stored one; sections left out are kept; `ask` is merged. Each section allows at most 64 keys. Returns the full preferences. The server pushes the result to the user's other clients as `preferences:updated` with the `origin`. |

Types: `server/src/types/app-preferences.types.ts` (`AppPreferences`, `APP_PREFERENCE_SECTIONS`) and `lib/user/user-preferences.ts` (`UserPreferencesResponse`).

## Copy

| Key | English |
|---|---|
| `settings.sync.title` | Where this setting lives |
| `settings.sync.synced` | All your devices |
| `settings.sync.deviceOnly` | Only this device |

All three exist in `en-US.json` and `es-ES.json`.

## Components

### iOS

- **Scope control:** a borderless `Menu` holding an inline `Picker` of the two choices, labelled with `icloud` or `iphone` at `.caption` size, inside the row's label after the title. Give it a 44-point hit area without growing the row (`contentShape` with negative padding), and `.buttonStyle(.borderless)` so it doesn't take over the row's own tap. HIG: [Menus](https://developer.apple.com/design/human-interface-guidelines/menus), [Pull-down buttons](https://developer.apple.com/design/human-interface-guidelines/pull-down-buttons).
- **Live updates:** `stores/preferences/PreferencesRealtime.swift`, registered in `RealtimeBootstrap.registerAll()`.
- **Foreground refresh:** `AuthBootstrap.onForeground` (`scenePhase` becoming `.active` after `.background`).
- **Off the main actor:** the fetch and save run in a task; applying runs on the main actor so `@Observable` stores update the UI.

### Android

- **Scope control:** a 16 dp `cloud` or `smartphone` icon in a minimum-touch-target `IconButton` beside the row's headline, opening a `DropdownMenu` with a header line (`settings.sync.title`, `labelMedium`, `onSurfaceVariant`) and two `DropdownMenuItem`s with leading icons and a trailing check on the current one. The row keeps its 48 dp height. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Live updates:** `stores/preferences/PreferencesRealtime.kt`, registered with the other owners in `AppContainer` before the first connect; it skips `PreferencesService.origin`.
- **Foreground refresh:** `AuthBootstrap.onForeground` (`ON_START` after `ON_STOP`).
- **State:** the account copy and queue live in a sync helper in `AppContainer`, the stores expose `adopt`, and saves run on the app scope so leaving Settings doesn't cancel them.

## Acceptance checks

1. **Web → app:** change the accent, map style, Snap to street grid and unit system on the web. The open app shows each as it's saved, without a relaunch; with its socket suspended, it shows all four on returning to the foreground.
2. **App → web:** change the same four in the app; reload the web. It shows them.
3. **Nothing lost:** with a radius and the Parchment UI theme set on the web, change the accent in the app. `GET /users/me/preferences` still has the radius and UI theme.
4. **Device-only:** set Map style to "Only this device" in the app and pick Chart; pick Cupertino on the web and foreground the app. The app keeps Chart and the web keeps Cupertino. Switching the app back to "All your devices" sends Chart to the account.
5. **Seeding:** for an account whose `app` has no `map` section, signing in on the app saves the app's map section.
6. **Offline:** change a setting with no connection. It saves the next time the app comes to the foreground online.
7. **Sign-out:** a change made just before signing out never reaches the next account signed in.
8. **Android Wallpaper:** choosing Wallpaper leaves the account's `accentColor` as it was.
9. **Layer appearances:** choosing Comfort for Cycling in the app makes the web show Comfort after a reload, and the reverse.
10. **Unit tests** cover:
    - `overlayPaths`, `pathsUnder` and `sameValue`, ported with `sync-scope.test.ts`
    - the validators and `pickValid`, ported with `setting-validators.test.ts`
    - adopt and save, with the cases in `app-preferences.store.test.ts` and `navigation-preferences.store.test.ts` that apply to the synced sections: device-only paths kept, pending sections kept, missing sections seeded, unknown keys carried, unchanged sections not sent, the sign-out session guard

## Screenshots

| Name | State | Web reference |
|---|---|---|
| `light-sync-scope-menu` | Behavior, the scope menu open on Map projection | `/settings/behavior`, cloud icon tapped |
| `light-appearance-device-only` | Appearance with Map style device-only (phone icon) | `/settings/appearance`, same state |
| `dark-behavior-synced` | Behavior, every scope icon showing | `/settings/behavior` |

Pair each with its web reference. The shots go in the PR or the agent's report.

## Platform differences

- **Foreground refresh (both):** on top of the web's live push and reconnect fetch, the apps also refetch when they return to the foreground, since their socket is suspended in the background (13a).
- **The scope control is a menu on both**, as on the web: a two-choice inline picker in a `Menu` on iOS, a `DropdownMenu` on Android.
- **Android's scope icon sits inline after the title's last word** (`InlineTextContent`), so a title that wraps keeps the icon beside its text instead of at the column's edge. Its button is 24 dp in layout, with Compose's touch expansion making the target 48 dp, so the row keeps its height.
- **Android's adopted accent while on Wallpaper is kept only in the account copy.** The device's choice stays Wallpaper and the account's accent is sent back unchanged; picking an accent again is an explicit choice from the menu, so nothing extra is stored on the device.

## Open questions

1. **Failed saves wait for the next change on the web.** `account-sync.ts` re-queues a failed save but only flushes on the next edit, so a change made offline never reaches the account if the user changes nothing else. The apps also retry on foreground; the web could retry on `online` or `realtime:reconnected`.
2. **`hdRoads` isn't synced.** 09 lists it as synced on the web, but `SyncedMapSettings` leaves it out and its Settings row has no `sync-key`. The apps follow the code. 09's table should say device only.
3. **Units and language are always present** on the account (open question 3 in 11), so adopting can't tell "chose metric" from "never chose".
4. **Wallpaper on the account.** Should Android's Wallpaper be a synced choice that other platforms read as Parchment, rather than device-only?
5. **No conflict handling.** Two devices editing the same section offline: the last save wins for the whole section, including fields the other device changed. The web behaves the same.
