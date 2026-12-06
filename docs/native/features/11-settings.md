# 11 · Settings

Settings already opens as a dialog with the web's page tree (02), Appearance has the theme, accent and map options (09, 09b), and Account has Passkeys and Sign out (01). This feature finishes the settings that are Settings' own: compact rows everywhere, search, the Account page and the Behavior page. It's the first of two phases:

| Phase | Spec | What it adds |
|---|---|---|
| **11** | this file | Compact rows, settings search, the Account page (name, photo, sessions) and the Behavior page |
| 11b | [11b-settings-sync](11b-settings-sync.md) | Syncing settings to the account, and the per-setting "All your devices / Only this device" choice |

This phase clones:

- `web/src/views/settings/Settings.vue`, `views/settings/pages/AccountPage.vue` and `BehaviorPage.vue`
- `components/settings/`: `SettingsNavigation.vue` (the mobile list and search), `SettingsPane.vue`, `SettingsSection.vue` and `SettingsItem.vue`
- `composables/settings/useSettingsIndex.ts` and `useSettingsScrollTarget.ts` (landing on a section)
- `lib/settings/settings-index.ts`
- `components/auth/SessionList.vue`, `components/profile/AvatarPicker.vue`, `AvatarCropDialog.vue` and `lib/profile/avatar-crop.ts`
- `services/auth/user.service.ts` (`updateMyProfile`, `uploadAvatar`, `deleteAvatar`) and `auth.service.ts` (`getSessions`, `deleteSession`, `signOutOtherDevices`)
- `lib/identity/device-id.ts`
- `lib/map/camera/rotation-snap.ts`, `lib/geo/grid-orientation.ts`, `lib/geo/gridded-cities.ts` and `lib/map/camera/map-camera.ts` (`locateMove`)
- in `services/map/map.service.ts`: `snapRotation`, `locateUser`, `setMapProjection`, `toggleNorthUpSnap`, and the `startupLocation` and `moveend` camera handling
- `stores/app.store.ts` (`unitSystem`, `homeSheetStart`), `stores/map/map.store.ts` (`persistedCamera` and the behaviour fields) and `components/shell/nav/MobileNavigation.vue` (`startIndex`)

## Scope

**In this feature:**

1. Compact rows on every settings page, both platforms (the density rule).
2. Settings search on the Settings root.
3. Account: the profile (name and photo), Sessions, the existing Passkeys page, and Sign out.
4. Behavior: Language, Map behavior (projection, snap to north, snap to street grid), Location (startup location, locate speed), Units, and Home screen.

**Who owns each page.** The shell of every page already exists (02). Where a page or section belongs to another feature, its placeholder stays until that feature fills it.

| Page | Section | Owner |
|---|---|---|
| Account | User, Sessions, Passkeys | **here** (Passkeys from 01) |
| | Subscription (`BillingSection`) | Billing. In-app purchase rules differ per store, so it needs its own spec. |
| | Federation identity, Encryption keys (`IdentitySettings`) | Library, with the end-to-end encryption identity |
| | Import (`LibraryImportSection`), Export (`DataExportSection`) | Library; export decrypts the user's library |
| Behavior | Language, Map behavior, Location, Units, Home screen | **here** |
| | Map engine | Not planned: the apps only have MapLibre. The row is left out. |
| | Floor numbering | Indoor floor selector; the apps have no floor selector for it to change |
| | Battery saver | Battery saver feature (it turns off 3D and slows location) |
| | Shake to send feedback | Feedback |
| Navigation | all | Directions and Guidance (and Vehicles) |
| Ask | all | Ask |
| Connections | all | A later settings phase (assistant connectors, access tokens) |
| Appearance | App theme, Map configuration, Style | done (09, 09b); only the row density changes here |
| | Map controls (`ControlSettingsSection`), Imagery stack, Layers list | Map controls, the imagery editor (09) and Library |
| | Style (UI theme), Radius, Interface size | Not planned: platform type and shapes (09b) |
| Integrations, System integrations | all | Integrations |
| Users, Roles, Permissions | all | A later settings phase (admin) |
| Developer | all | Not planned for parity; debug tools stay per platform |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Settings root | `views/settings/SettingsView.swift`: a `Form`, profile row on top, pages from `lib/settings/SettingsIndex.swift` with `sm` ghost tiles | `views/settings/SettingsScreen.kt`: `SettingsSection` of `SegmentedListItem`s with `Sm` ghost tiles |
| Rows | `components/settings/SettingsItem.swift` (`LabeledContent`), system `Form` rows | `components/settings/SettingsSection.kt`: `SegmentedListItem` at M3 defaults (56 dp one line, 72 dp two lines) |
| Account | `AccountPage.swift`: Passkeys link, Sign out | `AccountPage.kt`: read-only profile row, Passkeys link, Sign out |
| Behavior | placeholder | placeholder |
| Units | `lib/units/DistanceFormat.swift`, metric from the device locale | `lib/units/Distance.kt`, the same |
| Projection | `MapSettingsStore.projection` (stored, no UI) | `MapStore` `projection` (stored, no UI) |
| Camera at launch | `MapCamera.default` every launch | `MapCamera.Default` every launch |
| Device id | none | none |
| API client | GET, POST, DELETE; no PUT, PATCH, DELETE with a body, or multipart | `send` with any method; no multipart |

**New in both apps:** the compact row, settings search, the profile editor and photo cropper, the Sessions page, the device id, the Behavior page and its stores, camera persistence, rotation snapping, and the unit setting read by the distance formatters.

## Rows (density)

Every settings page, including Appearance and Passkeys, uses these rows. The web's rows are compact (`SettingsItem.vue`: 14 px title, 12 px description, a 20 px icon, 40 px controls), so the apps use the platform's minimum touch target rather than list defaults.

**Page rows** (a setting with a control or a link):

| | iOS | Android |
|---|---|---|
| Height | 44 pt minimum (the system `Form` row) | **48 dp minimum.** Rows with a description grow to fit it, with 8 dp above and below. Not `ListItem`'s 56 / 72 dp. |
| Padding | system | 16 dp horizontal |
| Leading icon | `SettingsIcon`: the page's tile (see *Platform differences*) | Material Symbol, plain, 20 dp, `onSurface`, 12 dp before the text |
| Title | `.body` | `bodyLarge` |
| Description | `.footnote`, secondary | `bodyMedium`, `onSurfaceVariant` |
| Trailing | the control (`Toggle`, `Picker`, chevron) | the control (`Switch`, value + menu, chevron) |

Keep the segmented, rounded-group look on Android, but give the row the height above. If `SegmentedListItem` can't go below 56 dp, draw the row as a `Row` inside the segment's shaped `Surface`.

**Root rows** (one per page, `SettingsNavigation.vue` mobile list): an `md` ghost `ItemIcon` (40, the web's `size-10` tile), then the page title (15 px semibold on the web: `.body.weight(.semibold)` / `titleSmall`) over the subtitle of its first three section names (`subtitleFor`, small secondary). Rows are **60** pt/dp tall, as the web's (`py-2.5` around the 40 px tile). This replaces the `sm` tiles 09a chose for these rows.

**Which pages are listed** follows the web's `pageGroups`, the same on both apps: Account, Behavior, Navigation, Ask, Connections and Appearance always; Integrations with `integrations:read:user`; System integrations and Users under Administration with their permissions; Developer under Administration in debug builds only. Release builds have neither the Developer row nor its `/settings/developer` route, as the web's `import.meta.env.DEV` gate.

## Settings search

**Where:** under the Settings title on the root page, as on the web's mobile list. Placeholder `settings.search.placeholder`; clear button `settings.search.clear`.

**Index.** Exported from `settings-index.ts` (see *Dependencies*): for each page, its sections, and for each section its items, each with a title key, optional description key and English keywords. One search entry per section and one per item (`searchEntries`):

- **Haystack:** the entry's title, its description, the page title (items: page and section title), and its keywords, lowercased.
- **Subtitle:** the page title for a section; `page · section` for an item, or just the page when they're the same (`joinDistinct`).
- **Only what the app renders.** An entry is searchable only when its page is allowed by permissions (as the root list) **and** its section is in the app's `shippedSections` set. In this phase: `account.user`, `account.sessions`, `account.passkeys`, `behavior.language`, `behavior.map-behavior`, `behavior.location`, `behavior.units`, `behavior.home-screen`, `appearance.app-theme`, `appearance.configuration` and `appearance.style`. Each later feature adds its sections. Items under a shipped section whose row the app leaves out (Appearance's UI theme, Radius and Interface size; Behavior's map engine) are dropped too.

**Matching.** While the query is non-empty, results replace the page list. Up to 12, ranked:

1. the title starts with the query
2. a word in the title starts with the query
3. the title contains the query
4. the haystack contains every word of the query
5. the query's letters appear in order within one word of the title (so "trrain" finds 3D terrain, but "roles" doesn't find Road labels)

Matching ignores case and diacritics. Ties keep index order. No results: `settings.search.noResults`.

**Result rows:** the title over the subtitle, 56 pt/dp (two lines).

**Choosing a result** clears the search and opens the result's page at its section (`navigateToSection`):

- The page scrolls so the section heading is at the top.
- The section flashes: a primary ring at 18 % opacity that fades out over 0.5 s (`.is-flashing`).
- Account's Sessions and Passkeys sections are pages in the apps, so their results open those pages.

**Routes.** `/settings/<page>#<section>` opens the page scrolled to that section, as on the web, except `/settings/account#passkeys` and `#sessions`, which open their pages. Search navigates through these routes.

## Account

The page, top to bottom: the profile header, then a group with **Sessions** and **Passkeys** (chevron rows), then **Sign out** (01). Signed-in only, as Settings is.

### Profile (`AccountPage.vue` `#user`)

- **Layout:** the avatar, then the name in semibold over the email in secondary text, then an Edit button (pencil, label `general.edit`).
- **Name:** `firstName lastName`, trimmed. If both are empty: `settings.account.user.setName` (**new key**, "Set your name").
- **Editing the name:**
  - Two fields, First name (`onboarding.profile.firstName`) and Last name (`onboarding.profile.lastName`), prefilled.
  - **Save** (`general.save`) is enabled only when a field changed, at least one is non-empty after trimming, and neither is over 64 characters (`nameValid`, `nameDirty`). **Cancel** (`general.cancel`) discards.
  - Saving sends `PATCH /users/me/profile` with `firstName` and `lastName`, each trimmed, or `null` when empty. While it runs, the fields and buttons are disabled and Save shows a spinner.
  - On success, update `me` in `AuthStore`, so the Settings root row and the account menu change at once, and close the editor.
  - On failure, keep the editor open and show `settings.account.user.nameFailed` (**new key**, "Couldn't update your name").
- **Photo** (`AvatarPicker`, `photoMenu`):
  - **With a picture:** tapping the avatar opens a menu with **Change photo** (`profilePhoto.change`, camera icon) and **Remove photo** (`profilePhoto.remove`, trash icon, destructive). Accessibility label `profilePhoto.edit`.
  - **Without one:** the avatar's place holds an outlined button with a camera icon, accessibility label `profilePhoto.add`. Tapping it opens the picker.
  - **Picking:** the system photo picker, images only, one at a time. An image that can't be decoded shows `profilePhoto.unreadable`.
  - **Cropping** (`AvatarCropDialog.vue`, `lib/profile/avatar-crop.ts`):
    - Title `profilePhoto.cropTitle`; the action is `profilePhoto.save` ("Use photo").
    - A 256-point square viewport with 28 % corner radius and a hairline border, the image covering it (`initialCrop`, `coverScale`).
    - Drag to pan, pinch to zoom around the pinch centre (`zoomAround`), and a zoom slider from 1 to `MAX_ZOOM` (4) between zoom-out and zoom-in glyphs, labelled `profilePhoto.zoom`. The image always covers the viewport (`clampCrop`).
    - **Use photo** crops `sourceRect` to a square of at most 512 px and encodes it as JPEG at 0.92.
  - **Uploading:** `POST /users/me/avatar`, multipart, field `file`, filename `avatar.jpg`. The response's `picture` becomes `me.picture`. While it runs the avatar is dimmed and can't be tapped.
  - **Removing:** `DELETE /users/me/avatar`, then clear `me.picture`; the initials show.
  - **Any failure:** `profilePhoto.saveFailed`.

### Sessions (`SessionList.vue`)

A page of its own, `/settings/account#sessions`, titled `settings.account.sessions.title`, like Passkeys (02).

- **Loading:** `GET /auth/sessions` when the page opens and on pull to refresh. It's ordered newest first by the server; keep that order. A load failure shows "Can't connect" with Retry, as the Passkeys page does (01).
- **Each row:**
  - **Title:** the device label (below), followed by a `settings.auth.sessions.thisDevice` tag on the session whose `current` is true. The tag is the success colour, as on the web.
  - **Second line:** `settings.auth.sessions.columns.signedIn` and the medium date of `createdAt` ("Signed in Nov 17, 2026").
  - **Trailing:** a quiet trash button, labelled `settings.auth.sessions.signOutThisSession`.
- **Device label** (`parseUAString`): `<OS> · <client>` from `userAgent`, or `settings.auth.sessions.unknownDevice` when neither is known. Port it as a pure function. Its expected labels come from running the web's `ua-parser-js` over the fixture user agents, so both apps name sessions exactly as the web does. The apps' own user agents (see *Dependencies*) read as "iOS · Parchment" and "Android · Parchment".
- **Signing out one session:** a confirmation, destructive, with the action `settings.auth.sessions.signOutAction`:
  - **Another session:** title `deleteOtherTitle`, body `deleteOtherDescription`, each with `{browser}` and `{osName}` from the label. Missing parts fall back to `thisBrowser` and `thisDeviceFallback`.
  - **This session:** title `deleteCurrentTitle`, body `deleteCurrentDescription`.
  - Confirming sends `DELETE /auth/sessions/:id` and removes the row. For this session it then clears the local session and returns to sign-in, without a second `DELETE auth/sessions`.
- **Sign out other devices** (`signOutOtherDevices`): a destructive row under the list, shown only while another session exists.
  - It asks first: `signOutOthersTitle`, `signOutOthersDescription`, action `signOutAction`.
  - Confirming sends `DELETE /auth/sessions/others` with `{ deviceId }`, then reloads the list.
  - Success: `signOutOthersSuccess`. Failure: `signOutOthersFailed`.
- **Device id:** a random UUID made on first use and kept on the device under `parchment-device-id`, as the web's `getOrCreateDeviceId`. The server exempts it from the wrap-secret rotation; Library's encryption will use the same id. Keep it across sign-out and server switches.

## Behavior

Sections in the web's order. Each row writes at once; nothing needs a Save. Stored under the web's names so 11b can sync them.

### Language (`#language`)

- **Row:** title `palette.commands.updateLanguage.name`, description `…description`, icon `character.bubble` / `translate`.
- **Values:** English (`en-US`) and Español (`es-ES`), shown by their own names (not translated).
- **iOS:** the row shows the app's current language and opens the app's page in the system Settings (`UIApplication.openSettingsURLString`), where iOS keeps the per-app language.
- **Android:** an exposed dropdown of the two, which sets the per-app locale (`AppCompatDelegate.setApplicationLocales`). The app re-renders in that language without a restart, and the system's per-app language page shows the same choice.
- Not synced in the apps; see *Platform differences* and 11b.

### Map behavior (`#map-behavior`, `settings.behavior.mapBehavior.title`)

| Row | Values (default first) | Stored | Icon (iOS / Android) |
|---|---|---|---|
| Map projection (`palette.commands.mapProjection.name`, description `…description`) | Globe (`globe`), Mercator (`mercator`): `…arguments.projection.values.<id>` | `projection` | `globe` / `public` |
| Snap to north (`settings.mapSettings.rotation.northUpSnap`, description `…northUpSnapDescription`) | on, off | `northUpSnap` | `location.north.line` / `explore` |
| Snap to street grid (`…rotation.gridSnap`, description `…gridSnapDescription`) | North up only (`north-up`), Off (`off`), All 90° rotations (`all`): `…gridSnapModeNorthUp`, `…Off`, `…All` | `gridSnapMode` | `square.grid.2x2` / `grid_view` |

Menu order for Snap to street grid is the web's: Off, North up only, All 90° rotations.

- **Projection** applies at once, as the existing projection setting does when the style loads (`setMapProjection`). Only the two projections MapLibre draws are offered (`ENGINE_PROJECTIONS[maplibre]`).
- **Rotation snapping** (`snapRotation`, `rotationSnapBearing`):
  - Runs once when a user's rotation gesture ends, and after the compass is dragged. Never after a programmatic camera move.
  - **Targets:** 0° when Snap to north is on. When grid snap isn't Off and the map centre is in a city from `GRIDDED_CITIES` (`findGriddedCity`), add that city's grid orientations (`gridOrientations`): for North up only, the one within 45° of north (both at an exact 45° tie); for All, all four 90° turns.
  - Snap to the closest target within 7° (`GRID_SNAP_THRESHOLD_DEG`), unless already on it, easing the bearing over 300 ms.
  - Turn off the engine's own north snapping, if it has one, so this setting decides.

### Location (`#location`, `settings.mapSettings.location.title`)

| Row | Values (default first) | Stored | Icon |
|---|---|---|---|
| Startup location (`…location.startupLocation`, description `…startupLocationDescription`) | Last visited location (`lastVisited`), My current location (`locateMe`): `…startup.<id>` | `startupLocation` | `location` / `near_me` |
| Locate animation speed (`…location.locateFlySpeed`) | Normal, Instant, Fast, Slow: `…speed.<id>` | `locateFlySpeed` | `gauge.with.dots.needle.50percent` / `speed` |

Menu order is the web's: Instant, Fast, Normal, Slow. The web's third startup option, From URL (`urlParams`), isn't offered (see *Open questions*).

- **The camera is kept.** When the map comes to rest after any move, store `{ center, zoom, bearing, pitch }` under `map-camera` (`persistedCamera`).
- **At launch:**
  - The map opens at the stored camera, or at `MapCamera.default` if there is none.
  - A launch camera (a link or `--camera`) wins over both.
  - With **My current location**, it then locates the user once the style has loaded, exactly as tapping Locate would, asking for permission the same way. If permission is refused, it stays at the stored camera.
- **Locate speed** (`locateMove`): Locate moves to the user at zoom 16. Instant jumps. Fast and Normal fly for 500 and 1500 ms. Slow flies at the engine's own distance-based pace.

### Units (`#units`, `settings.behavior.units.title`)

- **Row:** `settings.behavior.units.system`, icon `ruler` / `straighten`. Values: `…units.metric` (`metric`) and `…units.imperial` (`imperial`).
- **Stored** under `unit-system`. Until the user chooses, the default is the device's measurement system (see *Open questions*).
- **Applies everywhere at once:** every distance formatter reads it (`DistanceFormat.usesMetric` and `Distance.kt`) instead of the locale.

### Home screen (`#home-screen`, `settings.behavior.homeScreen.title`)

- **Row:** `…homeScreen.sheetStart`, icon `rectangle.bottomthird.inset.filled` / `bottom_panel_open`.
- **Values:** `…homeScreen.search` (`search`, the default) and `…homeScreen.library` (`library`).
- **Stored** under `home-sheet-start`.
- **Effect** (`startIndex`): at launch, the dashboard sheet opens at peek for Search bar, or at half for Library. A launch that opens a routed view (a place, directions) keeps the sheet down, whatever the setting.

## Data

### Endpoints

All signed in (`requireAuth`); none needs a permission.

| Call | Use |
|---|---|
| `PATCH /users/me/profile` `{ firstName?, lastName? }` (string or null) | Save the name. 204. |
| `POST /users/me/avatar`, multipart `file` | Upload the photo. JPEG, PNG or WebP up to 2 MB, judged by content; the server centre-crops it to a 256 px WebP. Returns `{ picture }`, an absolute URL that's new per upload. 400 `{ message }` for too large or unreadable. |
| `DELETE /users/me/avatar` | Remove the photo. 204. |
| `GET /auth/sessions` | `[{ id, current, createdAt, expiresAt, ipv4, userAgent }]`, newest first. `id` is a hash, never the token. |
| `DELETE /auth/sessions/:sessionId` | Sign out one session. 204. |
| `DELETE /auth/sessions/others` `{ deviceId }` | Sign out every other session and rotate their wrap secrets. `deviceId` is 8–64 of `[a-zA-Z0-9-]`. 204. |

The types are `SessionSummary` (`server/src/types/auth.types.ts`) and `User` (`server/src/types/user.types.ts`); dates arrive as ISO strings.

### Stored on the device

| Key | Value | Default |
|---|---|---|
| `parchment-device-id` | UUID | made on first use |
| `unit-system` | `metric` \| `imperial` | the device's measurement system |
| `home-sheet-start` | `search` \| `library` | `search` |
| `map-camera` | `{ center: [lng, lat], zoom, bearing, pitch }` | none |
| map settings (existing store) | adds `northUpSnap` (on), `gridSnapMode` (`north-up`), `startupLocation` (`lastVisited`), `locateFlySpeed` (`normal`); `projection` gets its UI | |
| Android per-app locale | set through `AppCompatDelegate` | system |

## Copy

Keys as in 09: iOS verbatim, Android with `.` → `_`. English and Spanish from `en-US.json` / `es-ES.json`; all exist in both except the new ones.

| Key | English |
|---|---|
| `settings.search.placeholder` / `.clear` / `.noResults` | Search settings… / Clear search / No matching settings |
| `settings.account.user.title` / `.sessions.title` / `.passkeys.title` | User / Sessions / Passkeys |
| `settings.account.user.setName` | Set your name: **new** |
| `settings.account.user.nameFailed` | Couldn't update your name: **new** |
| `onboarding.profile.firstName` / `.lastName` | First name / Last name |
| `general.edit` / `.save` / `.cancel` | Edit / Save / Cancel |
| `profilePhoto.add` / `.edit` / `.change` / `.remove` | Add a photo / Edit photo / Change photo / Remove photo |
| `profilePhoto.cropTitle` / `.zoom` / `.save` | Adjust your photo / Zoom / Use photo |
| `profilePhoto.unreadable` / `.saveFailed` | Couldn't open that image / Couldn't update your photo |
| `settings.auth.sessions.thisDevice` / `.unknownDevice` | This device / Unknown |
| `…sessions.columns.signedIn` | Signed in |
| `…sessions.signOutThisSession` / `.signOutOtherDevices` / `.signOutAction` | Sign out this session / Sign out other devices / Sign out |
| `…sessions.deleteCurrentTitle` / `.deleteCurrentDescription` | Sign out of this device? / You're signed in here — continuing will sign you out immediately. |
| `…sessions.deleteOtherTitle` / `.deleteOtherDescription` | Sign out of {browser} on {osName}? / You'll sign out {browser} on {osName}. You can sign back in later. |
| `…sessions.thisBrowser` / `.thisDeviceFallback` | this browser / this device |
| `…sessions.signOutOthersTitle` / `.signOutOthersDescription` | Sign out other devices? / You'll stay signed in here. Recommended if a device was lost or stolen. |
| `…sessions.signOutOthersSuccess` / `.signOutOthersFailed` | Signed out of other devices. / Couldn't sign out other devices. |
| `settings.behavior.title` | Behavior |
| `settings.behavior.language.title`, `palette.commands.updateLanguage.name` / `.description` | Language, Change language / Change the app's language |
| `settings.behavior.mapBehavior.title` | Map behavior |
| `palette.commands.mapProjection.name` / `.description` | Map projection / Change the map projection |
| `…mapProjection.arguments.projection.values.globe` / `.mercator` | Globe / Mercator |
| `settings.mapSettings.rotation.northUpSnap` / `…Description` | Snap to north / Snap the map upright when you rotate near north |
| `…rotation.gridSnap` / `…Description` | Snap to street grid / Snap rotation to the street grid in cities like New York |
| `…rotation.gridSnapModeOff` / `…NorthUp` / `…All` | Off / North up only / All 90° rotations |
| `settings.mapSettings.location.title` / `.startupLocation` / `.startupLocationDescription` | Location / Startup location / Choose what location is shown when the map first loads |
| `…location.startup.locateMe` / `.lastVisited` | My current location / Last visited location |
| `…location.locateFlySpeed`, `…speed.instant` / `.fast` / `.normal` / `.slow` | Locate animation speed, Instant / Fast / Normal / Slow |
| `settings.behavior.units.title` / `.system` / `.metric` / `.imperial` | Units / Unit system / Metric (°C, km, m/s) / Imperial (°F, mi, mph) |
| `settings.behavior.homeScreen.title` / `.sheetStart` / `.search` / `.library` | Home screen / Sheet opens to / Search bar / Library |

The Account editor's "Can't connect" and Retry reuse the Passkeys strings from 01.

## Components

### iOS

- **Rows:** system `Form` rows. HIG: [Settings](https://developer.apple.com/design/human-interface-guidelines/settings), [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables).
- **Search:** `.searchable(text:placement: .navigationBarDrawer(displayMode: .always))` on the Settings root, as iOS Settings does. Results replace the sections while the query is non-empty; the empty state is `ContentUnavailableView.search`. HIG: [Searching](https://developer.apple.com/design/human-interface-guidelines/searching).
- **Landing on a section:** `ScrollViewReader` / `scrollPosition(id:)` on the page's `Form`, with each section's id from the index.
- **Choices:** `Picker` in `.menu` style for every Behavior value, as Appearance's Map style. HIG: [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers), [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles).
- **Profile:** a header section with the avatar (64 pt) and name. Edit opens a sheet with a `Form` of two `TextField`s (`.givenName` / `.familyName` content types), Cancel and Save in the toolbar, Save `.confirmationAction`. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Text fields](https://developer.apple.com/design/human-interface-guidelines/text-fields).
- **Photo:** a `Menu` on the avatar; [`PhotosPicker`](https://developer.apple.com/documentation/photosui/photospicker) with `.images`; the cropper is a sheet with a `Slider`. Icons `camera`, `trash`.
- **Sessions:** a `List` with a trailing trash `Button` and swipe to sign out (`swipeActions`, destructive); confirmations are `confirmationDialog`s. Sign out other devices is a destructive `Button` row in its own section. Pull to refresh with `.refreshable`. HIG: [Action sheets](https://developer.apple.com/design/human-interface-guidelines/action-sheets).
- **Errors:** alerts, as 01 (iOS has no toasts). Success of Sign out other devices shows nothing beyond the list reloading.

### Android

- **Rows:** the compact segmented rows above. M3: [Lists](https://m3.material.io/components/lists/overview), [Switch](https://m3.material.io/components/switch/overview).
- **Search:** an M3 Expressive `SearchBar` under the large top app bar of the root page, with results drawn inline in place of the page list (not a full-screen `SearchView`), as on the web. M3: [Search](https://m3.material.io/components/search/overview).
- **Landing on a section:** `LazyListState.animateScrollToItem` to the section's item.
- **Choices:** the exposed dropdown `menuRow` that Appearance uses, with a check on the current value. M3: [Menus](https://m3.material.io/components/menus/overview).
- **Language:** [per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages), with `generateLocaleConfig` so the system page lists English and Español.
- **Profile:** a header item with the avatar (64 dp). Edit opens an M3 dialog with two `OutlinedTextField`s (`KeyboardOptions(capitalization = Words)`, autofill hints `personGivenName` / `personFamilyName`), Cancel and Save text buttons. M3: [Dialogs](https://m3.material.io/components/dialogs/overview), [Text fields](https://m3.material.io/components/text-fields/overview).
- **Photo:** a `DropdownMenu` on the avatar; the [photo picker](https://developer.android.com/training/data-storage/shared/photo-picker) (`PickVisualMedia(ImageOnly)`); the cropper is a full-screen dialog with a `Slider`. Icons `photo_camera`, `delete`.
- **Sessions:** rows with a trailing `IconButton` (`delete`); confirmations are `AlertDialog`s with the error-coloured confirm button; pull to refresh; errors and Sign out other devices' result in a `Snackbar`.

## Dependencies (outside the apps)

1. **Exports** (`scripts/export-native-assets.ts`):
   - `settings-index.json`: `settingsIndex` without icons, with each page's `pageId`, `permissions`, `admin` and sections (`id`, `titleKey`, `descriptionKey`, `keywords`, `items`). The DEV-only Developer page is left out.
   - `gridded-cities.json`: `GRIDDED_CITIES`.
   - *Done:* in the style export (`web/scripts/export-map-styles.ts`), not `export-native-assets.ts`, so both are hashed and listed in `manifest.json` `files` as `settings-index.json` and `gridded-cities.json`. `settings-index.json` is an array of pages in the web's order, optional fields omitted when unset: `[{ "pageId": "account", "sections": [{ "id": "user", "titleKey": "settings.account.user.title", "keywords": ["name", …] }, { "id": "identity", "titleKey": "friends.identity.title", "descriptionKey": "…", "keywords": […], "items": [{ "titleKey": "…", "descriptionKey": "…", "keywords": […] }] }, …] }, …, { "pageId": "users", "admin": true, "permissions": { "any": ["users:read", "roles:read", "permissions:read"] }, "sections": […] }]`. `permissions` is a `PermissionRule`: a permission id string or `{ "all"?: id | id[], "any"?: id[] }`. Icons, colours, routes and section `to` are left out, and the export fails if the Developer page is present. `gridded-cities.json` is `[{ "name": "New York (Manhattan), NY", "center": { "lng": -73.9712, "lat": 40.7831 }, "bearing": 29, "radiusKm": 10 }, …]` (44 cities).
2. **Web i18n:** add `settings.account.user.setName` and `settings.account.user.nameFailed` to `en-US.json` and `es-ES.json`, and use them, plus `general.edit`, `general.cancel`, `palette.commands.signOut.name` and the name field labels, in `AccountPage.vue` in place of its English literals.
   - *Done:* `settings.account.user.setName` ("Set your name" / "Añade tu nombre") and `settings.account.user.nameFailed` ("Couldn't update your name" / "No se pudo actualizar tu nombre"). `AccountPage.vue` also uses `general.edit` (pencil label), `onboarding.profile.firstName` / `.lastName` (placeholders), `general.cancel`, `palette.commands.signOut.name`, and `general.saved` for the success toast.
3. **User agents.** The apps send `Parchment/<version> (iOS <os version>; <model>)` and `Parchment/<version> (Android <release>; <model>)` on every API request. The web's `SessionList.vue` labels a `Parchment/` user agent as `<OS> · Parchment` before falling back to `ua-parser-js`, so app sessions read the same on all three.
   - *Done:* `web/src/lib/auth/session-device.ts`: `sessionDevice(userAgent)` returns `{ os: "iOS" | "Android", browser: "Parchment" }` for `^Parchment/<version> (iOS|Android…`, else `ua-parser-js`'s OS and browser names, and `sessionDeviceLabel` joins them with ` · `. `SessionList.vue` uses both, falling back to `settings.auth.sessions.unknownDevice`. Fixtures in `session-device.test.ts`: `Parchment/1.4.0 (iOS 26.1; iPhone17,1)` → `iOS · Parchment`, `Parchment/1.4.0 (Android 16; Pixel 9 Pro)` → `Android · Parchment`, desktop Chrome on macOS → `Mac OS · Chrome`, iPhone Safari → `iOS · Mobile Safari`, none → empty.

## Acceptance checks

1. **Density:** a page row with a switch is 44 pt on iOS and 48 dp on Android; a root row is 60. Appearance's rows on Android are no longer 56 / 72 dp.
2. **Search:**
   - "terrain" lists 3D terrain (Appearance · Map configuration) first; choosing it opens Appearance scrolled to Map configuration, which flashes.
   - "passkey" opens the Passkeys page. "metric" finds Units.
   - "voice" (Navigation, not shipped) and "radius" (not rendered) find nothing and show "No matching settings".
   - Without an admin role, "roles" finds nothing.
3. **Name:**
   - Save stays disabled until a field changes, with both fields empty, or with 65 characters in one.
   - Saving updates the Settings root row and the account menu without a reload.
   - Clearing both names isn't possible; clearing one sends `null` for it.
4. **Photo:** adding, changing and removing the photo each update the avatar in Account, the Settings root and the account menu. A 4000 × 3000 photo crops and uploads under 2 MB. A non-image file shows "Couldn't open that image".
5. **Sessions:**
   - The list matches the web's Sessions for the same account, in the same order and with the same labels.
   - Signing out another session removes it here and signs that device out.
   - Signing out this session returns to sign-in.
   - Sign out other devices leaves only this session, and the web, signed in elsewhere, is signed out.
6. **Behavior:**
   - Units: Imperial changes distances in the place panel at once.
   - Projection: Mercator flattens the globe at zoom 2.
   - Snap to north: rotating to 5° and letting go eases to 0°. Off: it stays at 5°.
   - Grid snap: over Midtown Manhattan, rotating to within 7° of the grid's bearing and letting go eases onto it; Off leaves it.
   - Startup: Last visited reopens at the same camera after a force quit; My current location flies to the user after launch.
   - Locate speed: Instant jumps; Slow takes noticeably longer than Normal.
   - Home screen: Library opens the dashboard at half on the next launch.
   - Language: Android switches to Spanish without a restart; iOS opens the app's system Settings page.
7. **Unit tests** cover:
   - the session label, against fixtures labelled by the web's parser
   - `rotationSnapBearing`, `findGriddedCity` and `gridOrientations` (ported from `rotation-snap.test.ts` and `grid-orientation.test.ts`)
   - `locateMove`
   - the avatar crop functions (ported from `avatar-crop.test.ts`)
   - name validation
   - search ranking and the shipped-section filter
   - route parsing of `/settings/<page>#<section>`

## Screenshots

Phone portrait. Web references at 390 × 844, signed in as the same admin (`bun run dev:sign-in`). Apps open each with `--url`; `--settings-search <query>` types into search.

| Name | State | Web reference |
|---|---|---|
| `light-settings-root` / `dark-settings-root` | Settings root | `/settings` |
| `light-settings-search` | "terrain" typed | `/settings`, "terrain" typed |
| `light-account` / `dark-account` | Account | `/settings/account` |
| `light-account-edit-name` | the name editor open | `/settings/account`, pencil tapped |
| `light-account-photo-menu` | the photo menu open | `/settings/account`, avatar tapped |
| `light-avatar-crop` | the cropper with a photo | as above, Change photo |
| `light-sessions` / `dark-sessions` | Sessions, two or more sessions | `/settings/account#sessions` |
| `light-sessions-confirm` | signing out another session | as above, trash tapped |
| `light-behavior` / `dark-behavior` | Behavior | `/settings/behavior` |
| `light-behavior-grid-menu` | the Snap to street grid menu open | `/settings/behavior` |
| `light-appearance-compact` | Appearance with compact rows | `/settings/appearance` |

Save each with its web reference under `/tmp/parchment-native/web/`.

## Platform differences

- **Sessions is a page of its own** in both apps, as Passkeys is (02). The web lists both inline on Account.
- **Language (iOS):** iOS keeps an app's language in the system Settings and offers no supported in-app switch, so the row opens that page instead of a menu ([`openSettingsURLString`](https://developer.apple.com/documentation/uikit/uiapplication/opensettingsurlstring)). Android has an in-app per-app locale API, so it keeps the web's menu.
- **Language isn't synced in the apps**, because iOS can't apply an account's language in-app; Android follows iOS so both behave the same.
- **No success toast** for the name: the change is visible at once. The web's "Name updated" toast is dropped on both.
- **Name editing** is a sheet (iOS) or dialog (Android) rather than inline fields, since two fields don't fit beside the avatar on a phone.
- **Sessions on iOS** can also be swiped to sign out, as in iOS lists.
- **Imagery isn't searchable** in this phase: its row (`settings.mapSettings.style.imagery`) isn't drawn until the imagery editor lands, so it joins the left-out items under *Only what the app renders*.
- **The section flash on iOS tints the section's rows** with the primary colour at 18 % rather than drawing a ring: a `Form` section is a set of separate rows, with no view around the group to ring. It shows for 1.2 s, then fades over 0.5 s, as the web's `FLASH_DURATION_MS` and transition.
- **Clearing search on iOS** uses the search field's own clear button, whose label the system provides, so `settings.search.clear` isn't used there.
- **Rotation snapping on iOS** runs only after a rotation gesture: the iOS compass is a button that faces north, not a dial that can be dragged.
- **iOS draws Settings as iOS Settings does** (parity step 4). Every icon in Settings (root rows, page rows and search results) is `SettingsIcon`: a 29 pt tile with a 7 pt continuous corner, filled with a system colour, and a white filled SF Symbol at 17 pt medium, both scaling with Dynamic Type. Each page has one colour, kept in its web hue family and different from its neighbours: Behavior gray, Navigation green, Ask purple, Connections blue, Appearance pink, Integrations and System integrations orange, Users blue, Developer indigo, Account blue. A page's rows use its colour. This replaces the web's `md` ghost tiles and plain row symbols; root rows and results are standard rows at the system height, the title in body weight over the secondary line. `ItemIcon` stays the web's tile for user content.
- **Account on the Settings root** is a header card with the photo, name and email above the page groups on iOS, as iOS Settings shows the Apple Account. Android lists it as the first Personal row, as Android Settings lists the Google account.
- **Account on iOS** centres the photo, name and email as iOS shows an account. The photo's action is a text button under it ("Edit photo" opening the menu, or "Add a photo" opening the picker) instead of the web's outlined camera button, and Edit is in the navigation bar, as on a Contacts card.
- **Sessions on iOS** show "This device" in the row's second line ("This device · Signed in Dec 4, 2026") instead of a coloured tag, and sign out by swipe or context menu instead of a trailing trash button, as iOS lists an account's devices.
- **Language on Android uses the platform `LocaleManager`, not `AppCompatDelegate`.** On Android 13+ `AppCompatDelegate.setApplicationLocales` finds the locale service through a registered `AppCompatActivity`, and `MainActivity` is a `ComponentActivity`, so the call silently does nothing. The app sets `LocaleManager.applicationLocales` directly and handles `locale|layoutDirection` itself, so it re-renders in place. Android 12 has no per-app language API, so the Language section is hidden there.
- **Android presents tags and tiles as Android Settings does** (parity step 4). Root rows keep the 40 dp ghost icon in a circle, as Pixel Settings draws its page icons, instead of the web's rounded square. The web's chips become supporting text: Sessions reads "This device · Signed in Dec 1, 2026" in place of the green "This device" badge, and Appearance's 3D terrain and Lanes rows say "Experimental" on their second line.

## Known gaps

- **Search ranking** follows the rules above, not `fuzzysort`'s scores, so a typo the web forgives may find nothing in the apps.
- **Keywords are English** (see *Open questions*), so Spanish users match only on titles and descriptions.

## Open questions

1. **Hard-coded English on the web's Account page.** "Set your name", "Edit name", the First name / Last name placeholders, Cancel, Sign out, "Name updated" and "Could not update your name" aren't translated. Dependency 2 adds keys; the web should use them.
2. **Language sync on the web lives in `BehaviorPage.vue`.** Its `watch` only runs while that page is open, so changing the language or units from the command palette never reaches the account. It belongs in a store.
3. **Units default.** The account's `unitSystem` defaults to `metric` on the server and is always present, so the first sign-in on a new device replaces the device's choice with metric, even for someone in the US who never chose. Should the server leave it absent until saved, like the `app` sections?
4. **From URL** (`urlParams`) has no meaning in the apps, which open links anyway. The apps treat a synced `urlParams` (11b) as Last visited and never write it. Should the web drop the option, since a link's camera wins there too?
5. **Labels that restate the action.** "Change language" / "Change the app's language" and "Map projection" / "Change the map projection" come from the command palette. A settings row would read better as "Language" and "Map projection" with no description.
6. **Name length isn't checked by the server.** `PATCH /users/me/profile` accepts any length; only the client caps at 64.
7. **Subpage titles on the mobile web.** `SettingsPane.vue` titles a subpage with `settings.<route name>.title`, which doesn't exist for Ask (`ask-settings`) or permission detail, so the raw key shows.
8. **Double sign-out.** Signing out the current session from Sessions calls `DELETE /auth/sessions/:id` and then `signOut()`, which sends `DELETE /auth/sessions` for a session that's already gone.
9. **Search keywords** in `settings-index.ts` are English literals, so they aren't translated.
10. **Behavior's width.** `BehaviorPage.vue` uses `w-fit items-start`, so its cards are narrower than every other page's on desktop.
