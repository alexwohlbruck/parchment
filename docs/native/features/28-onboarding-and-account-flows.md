# 28 · Onboarding and account flows

The web flows the apps still showed as placeholders or didn't have at all. Phases, built in this order:

- **28a Onboarding:** the first-run setup after a new account signs in.
- **28b OAuth consent:** approving a third-party app that asks to use the account.
- **28c View unavailable:** the routed page the web shows when a view couldn't load.
- **28d Feedback:** reporting a bug or idea to the server's feedback board.
- **28e Data export:** a copy of the user's data as one file.
- **28f Library import:** saved places from Google Takeout or an Apple Maps guide.
- **28g Audit gaps** from the 2026-12-11 parity review: voice picker filters, the offline canvases message, network and timeout error descriptions.

Builds on [01](01-auth.md) (session, passkeys), [09b](09b-accent-colour.md) (accent), [11](11-settings.md) (language, units, appearance), [13](13-library.md) (identity, recovery words, passkey slots) and [13i](13i-key-management.md). OpenStreetMap sign-in follows [26](26-osm-notes-quick-edit.md)'s *Account* section; that spec's own build wasn't merged when this one was, so 28a builds the minimal shared piece (see *OpenStreetMap sign-in*).

## 28a · Onboarding

Clones `web/src/components/onboarding/` (`OnboardingDialog.vue`, `WelcomeStep`, `ProfileSetupStep`, `ThemeStep`, `RecoveryWordsStep`, `PasskeyStep`, `OpenStreetMapStep`, `IntegrationsSetupStep`, `OnboardingHeader`, `ParchmentTile`, `OnboardingCompletion`, `context.ts`), the gate in `stores/auth.store.ts` (`needsOnboarding`) and `App.vue`, and the tests `onboarding.test.ts`, `onboarding-dialog.test.ts`, `openstreetmap-step.test.ts`, `onboarding-completion.test.ts`.

### When it shows

- The session user's `onboardingCompletedAt` (on `GET auth/sessions/current` and the sign-in responses, `sessionUserSchema`) is `null`. Any timestamp means done.
- Only a user the server sent counts. Android's session cache has always written the field (as `null`), so a cached user can't tell an unfinished account from an old cache: both apps decide from the server's answer this launch (`GET auth/sessions/current` or a sign-in response), never from the cache alone. Offline launches don't show it.
- It covers the whole shell, the map loading behind it. It can't be dismissed: no swipe down, no Esc, no back at the first step. Sign-out from elsewhere (a 401) ends it with the session.
- Seeds and the server's own users (`seed.ts`) are already done.

### Steps

In this order; a step in brackets is conditional (`OnboardingDialog.vue` `steps`):

| id | Step | Shown when |
|---|---|---|
| `welcome` | Welcome | always |
| `profile` | Your profile | always |
| `theme` | Make it yours | always |
| `recovery-key` | Save your recovery words | the server has no keys for the account (`GET users/me/identity` has no `signingKey`; the identity store's *needs setup*) |
| `passkey` | Sign in with a passkey | with `recovery-key`, and only on a server the app can make passkeys for (01's linked domains) |
| `openstreetmap` | Make the map better, together | always |
| `integrations` | Connect your apps | a subscriber (`auth/sessions/current/permissions` → `subscription.hasSubscription`) on a server with `GET subscriptions/config` → `billingEnabled` |

- **Resuming.** The current step's id is saved (`onboarding-step`, per server and user on the apps) each time it changes and cleared on finish. Launching again resumes at that step if it's still in the list, else at Welcome. When the list changes under the user (keys found missing after the identity loads), the current step keeps its place by id.
- **Navigation.** Back on every step but the first. The primary action is **Get started** (`onboarding.welcome.start`) on Welcome, **Finish** (`onboarding.finish`) on the last step, else **Continue** (`general.continue`). On the passkey step it reads **Skip for now** (`settings.identity.recoveryKey.passkeyOffer.skipForNow`) and is quiet; on the OpenStreetMap step it reads **Skip for now** (`onboarding.openstreetmap.skip`) and is quiet until the account connects, then **Finish**.
- A step may hold Continue back (recovery words until shown, or until the optional check passes) and may validate before moving on (profile). A step that completes itself (a passkey added, OSM connected) advances on its own.

### Step contents

Each step has a header: an icon, the title and a one-line description.

1. **Welcome** (`onboarding.welcome.*`): the Parchment logo, `title`, `description`, then three highlights, each an icon with a heading and a line: Privacy (lock), Sustainability (leaf), Community (people), with `privacyDetail`, `sustainabilityDetail` and `communityDetail`.
2. **Your profile** (`onboarding.profile.*`, `onboarding.alias.*`):
   - The photo: the avatar picker from 11 (choose, crop, upload). Without a photo the web saves a generated avatar (`placeholderAvatar`: DiceBear open-peeps seeded by the username, or the Columbus avatar when the username is empty).
   - First name (required: `onboarding.profile.firstName` as the error) and Last name, with the placeholders `firstNamePlaceholder` and `lastNamePlaceholder`, prefilled from the account.
   - Username (`alias.label`, placeholder `alias.placeholder`): prefilled from the account; while the user hasn't typed in it, it follows the names (`autoAlias`: first + last, whitespace removed, lowercased). Checked as typed (`users/alias/check`); `alias.hint` below, or the error: `alias.validationError` (not 3–30 letters, numbers and underscores), `alias.aliasTaken`, `alias.saveFailed`.
   - **Continue** validates, then saves: `PATCH users/me/profile {firstName, lastName (null when empty), picture}` (the generated avatar's URL when there's no photo), the photo upload if one was picked, and `PATCH users/me/alias` when the username changed. A failure stays on the step with the error.
3. **Make it yours** (`onboarding.theme.*`):
   - Language (`languageLabel`) and Units (`unitsLabel`: `metric` Kilometers, `imperial` Miles). Both are synced settings (11b, `account.unitSystem`); the language follows 11's own handling on each platform.
   - Accent color (`colorLabel`): the 09b swatches, each labelled `settings.appearance.appTheme.color.values.<accent>`.
   - Display mode (`modeLabel`): System, Light, Dark (`modes.auto|light|dark`).
   - Each choice applies at once and syncs as it does in Settings. The step never blocks.
4. **Save your recovery words** (`onboarding.recoveryKey.title`, `.description`): 13's setup words content (the 24 words, copy, the optional check) with its header replaced. Starting the step generates the pending words (`startSetup`); Continue is held until the words exist, and while the check is open until it passes. **Continue** runs `completeSetup` (registers the keys, `PUT users/me/keys`); a failure shows 13's error and stays.
5. **Sign in with a passkey** (`onboarding.passkey.title`, `.description`): 13's passkey offer (`PasskeyOfferContent`, intro and skip hidden): **Use this passkey** for an existing passkey without a slot, else **Add passkey**, each turning on passkey recovery. Done advances. The footer's quiet **Skip for now** moves on without one.
6. **Make the map better, together** (`onboarding.openstreetmap.*`): two benefits with icons, `notesTitle` (map pin) and `editsTitle` (pencil), then either **Sign in with OpenStreetMap** (`connect`) or, once connected, `connected` with the OSM display name. Connecting advances to the next step (or finishes).
7. **Connect your apps** (`onboarding.integrations.title`, `.description`): 11c's integration list for the user's scope, the free ones (Nominatim, Overpass, Wikidata, Wikipedia, Wikimedia) set up first with every capability on and listed at the top, each row opening its editor. Setting up is non-critical: a failure leaves the integration for the user. iOS shows the catalog itself under the onboarding header; Android shows its rows in the onboarding page.

### Finishing

- `POST users/me/onboarding/complete` → `{onboardingCompletedAt}`. If it fails, the app still finishes with the current time (the web does the same: the next launch's session asks again only if the server never saved it).
- The user's `onboardingCompletedAt` is set, the saved step cleared, and onboarding gives way to the map.
- The web unfolds a paper map from the dialog (`OnboardingCompletion.vue`, `PaperMapRenderer`). The apps don't; see *Platform differences*.

### OpenStreetMap sign-in

As 26's *Account* section, built here as one small shared service so 26 can use it:

1. `GET integrations/osm/authorize` → `{url, manualCallback}`. `manualCallback: true` means the server's redirect isn't its own: say `settings.integrations.osm.authError`.
2. Open `url` in the system's authentication browser, returning on `<web origin>/oauth/osm.html?status=connected|error&message=…`.
3. `connected`: refresh `GET integrations/configured` into the integrations store; connected means it holds an `openstreetmap-account` record, and its `config.osmDisplayName` is the name shown. `error`: `message`, else `settings.integrations.osm.authError`. Cancelled: nothing.
4. Offered only on the hosted server (as 19e and 26); elsewhere the step shows the benefits and the skip only.

### Deferred

| Web piece | Why | Apps instead |
|---|---|---|
| Paper-map unfold (`OnboardingCompletion.vue`) | A WebGL fold of a DOM snapshot | The cover dismisses to the live map |

### Acceptance

1. A user whose session says `onboardingCompletedAt: null` sees Welcome over the map after sign-in; one with a timestamp never does, even on a launch whose cached user predates the field.
2. Steps appear in order; recovery words and passkey only when the server has no keys; passkey only on a linked server.
3. Quitting on Theme and relaunching resumes on Theme.
4. Profile: an empty first name blocks with its error; the username follows the names until edited; a taken one blocks with `aliasTaken`; Continue saves name, picture and username.
5. Theme choices apply at once and appear in Settings afterwards.
6. Recovery words: Continue stays disabled until words show; it registers the keys; the passkey offer follows.
7. OSM: Skip finishes; connecting shows the name and finishes.
8. Finish posts completion, clears the saved step and shows the map; a failed post still finishes.
9. Unit tests port the web's: the gate (`needsOnboarding` for null, set and absent), the step list for each condition, resume by id and its fallback, the button label per step, `autoAlias`, the alias rule, the placeholder avatar URL (Columbus when empty, seed encoded).

### Screenshots

`light-onboarding-welcome`, `dark-onboarding-welcome`, `light-onboarding-profile`, `dark-onboarding-profile`, `light-onboarding-theme`, `dark-onboarding-theme`, `light-onboarding-words`, `light-onboarding-passkey`, `light-onboarding-osm`, `dark-onboarding-osm`, `light-onboarding-welcome-tablet`, `light-onboarding-profile-tablet`.

Debug launch argument: `--onboarding <step id>` opens onboarding on that step with the session's user (fixtures: `--session-token preview`), whatever the server says.

## 28b · OAuth consent

Clones `views/auth/OAuthConsent.vue`, `components/auth/ScopePicker.vue`, `services/auth/oauth.service.ts`.

- **Route:** `/oauth/authorize?…` (the query is the OAuth request: `client_id`, `redirect_uri`, `scope`, `state`, `code_challenge`, …). Reached by a universal link / App Link while signed in; signed out, sign-in comes first and then the route.
- **Load:** `GET oauth/authorize/request?<query>` (`describeAuthorization`) → `{client: {id, name, redirectHost, verifiedHost?}, scopes, denyUrl}`. Spinner while loading. Failure: `oauthConsent.invalidTitle` and `.invalidDescription`.
- **Page:** the logo; `oauthConsent.title` with the client's name; `verifiedHost` with a check badge when present; `signedInAs` with the user's email; `canDo` and the requested scopes, each a checkbox row that starts on (ScopePicker: `settings.auth.scopes.<scope>.title` and `.description`); Cancel and **Allow**, Allow disabled with no scope on; `returnsTo` with `redirectHost`.
- **Allow:** `POST oauth/authorize {…query, scope: <chosen scopes, space-separated>}` → `{redirectTo}`, opened outside the app (it belongs to the third-party app). Failure: `oauthConsent.failed`.
- **Cancel:** opens `denyUrl`.

## 28c · View unavailable

Clones `views/ViewUnavailable.vue`.

- **Route:** `/offline?from=<path>`. The web reaches it when a view's code chunk failed to load; the apps have no chunks, so only links reach it.
- **Page:** 21's empty state, `offline.viewUnavailable.title` and `.description`, with Retry (and the offline treatment while offline).
- **Retry** and **coming back online** open `from` (only a path starting with `/`, else the map).

## 28d · Feedback

Clones `components/feedback/FeedbackDialog.vue`, `FeedbackScreenshots.vue`, `composables/feedback/useFeedback.ts`, `services/feedback.service.ts` and its test.

- **Entry:** **Feedback** (`feedback.title`) in the account menu, only while a configured integration has an active `feedback` capability (`isFeedbackActive`).
- **Load** on each open: `GET feedback/boards` → `{boards: [{id, name, description?}], portalLoginEnabled}`. Spinner while loading; failure: `feedback.loadFailed`. Keep the last chosen board when it still exists, else the first.
- **Form:** board choice (one required), the board's description, **Summary** (`titleLabel`, `titlePlaceholder`, max 200), **Details** (`contentLabel`, `contentPlaceholder`, max 9000), screenshots (up to 4; PNG, JPEG or WebP; under 10 MB each; errors `screenshotType`, `screenshotTooLarge`, `screenshotLimit`; `addScreenshot`, `removeScreenshot`), **Open feedback board** when `portalLoginEnabled`, Cancel and **Submit** (needs a board and a summary).
- **Submit:** multipart `POST feedback` with `boardId`, `title`, `content` (trimmed) and each `screenshots` file → `{url?}`. Success closes and says `submitted` with `submittedDescription` and, with a URL, **View** (`viewPost`), through the portal when it's enabled. Failure shows the server's message or `submitFailed` in the form.
- **Portal:** `POST feedback/portal-login {postUrl?}` → `{url}`, opened in the browser; failure `portalFailed`.

## 28e · Data export

Clones `components/data-export/DataExportSection.vue`, `composables/data-export/useDataExport.ts` and `lib/data-export/` (`export-format`, `export-documents`, `export-archive`, `export-geo`, with their tests).

- **Entry:** Settings → Account, section `dataExport.title` with `description`.
- **Modules** (`EXPORT_MODULES`), all selected to start: Library, Saved routes, Vehicles, Preferences, Search history, Friends, Connected services, Map edits, Profile, each with `dataExport.modules.<id>.title` and `.description`, and `dataExport.private` with a lock where private records exist. Select all / Select none.
- **Download** (`dataExport.download`): each module collected as the web does, decrypting on the device; private records that can't be opened are reported, not fatal. The file is `export-archive.ts`'s package (the same name and layout), handed to the system's share sheet / document saver.
- Private records and a locked identity: the restore sheet first (`privateLocked`).
- Toasts: `partial` with the failed modules' names, `unreadable` with the count, `failed`.

## 28f · Library import

Clones `components/library/import/LibraryImportSection.vue`, `ImportNotesPicker.vue`, `composables/library/useLibraryImport.ts`, `lib/library/import/` (`google-takeout`, `takeout-files`, `import-review`, `google-maps-url`, with tests) and `services/library/import.service.ts`.

- **Entry:** Settings → Account, section `libraryImport.title` with `description`, above Data export.
- **Google Maps:** `google.steps` with a link to Takeout; **Choose file** picks the Takeout zip. **Apple Maps:** `apple.steps`, a link field (`apple.placeholder`) and **Import**.
- **Reading** then **review** (lists with counts, private or not, frequents, guessed), **saving** and **done**, with the progress, review, done and notes copy under `libraryImport.*`, through `POST library/import/resolve`, `library/import/apple-guide` and `library/import/notes`.

## 28g · Audit gaps

- **Voice picker filters** (`components/speech/VoicePicker.vue`): a region menu (`guidance.settings.voice.allRegions` and each region the voices cover, named in the user's language) and a gender menu (`.anyGender`, female, male), filtering the list; `.noMatches` when nothing's left.
- **Offline canvases list:** empty and offline, the Canvases list says `offline.emptyState.title` with `descriptionCreatable` (canvases can be made offline and sync later).
- **Network and timeout errors:** where an error shows a title for a lost connection or a timeout, add `messages.error.network.description` or `messages.error.timeout.description` under it.

## As built

| Phase | iOS | Android |
|---|---|---|
| 28a Onboarding | Built: `OnboardingView` in place of the shell (a centred card on regular width), steps pushed on a navigation stack, `OnboardingStore` with per-account resume, 13's setup words and passkey offer with onboarding headers, the shared `OsmConnectService`. Shot on the iPhone 17 Pro simulator, light and dark, every step, with `--onboarding` and a preview session | Built: `OnboardingScreen` in place of the shell, shared-axis steps, progress bar, `OnboardingStore`, 13's words and passkey steps with onboarding headers, `OsmConnectService` with the `/oauth/osm.html` App Link. Compiled and unit-tested; not run on an emulator (free disk was at the 6 GB floor) |
| 28b OAuth consent | Built: form with scope toggles, Allow in a bottom bar, Cancel in the toolbar | Built: scope checkboxes, Cancel and Allow side by side |
| 28c View unavailable | Built | Built; `/offline` now carries `from` |
| 28d Feedback | Built: sheet from the account menu, segmented boards, screenshots from Photos, confirmation banner with View | Built: full-screen dialog from the account menu, board chips, photo picker, confirmation snackbar with View |
| 28e Data export | Built: Account → Export your data page, a toggle per module with the private count, Select all/none in the toolbar, Download pinned at the bottom; collected and decrypted on device, packed by `ExportArchive` (same file names, layout and JSON as the web's) and handed to the share sheet, the temporary file deleted when it closes. Shot on the iPhone 17 Pro and iPad Pro 11 simulators, light and dark | Built: Export your data as a full-screen dialog from Account, a checkbox per module with the private count, Download in a bottom bar; the same archive saved where the user picks through the Storage Access Framework (`CreateDocument`). Shot on a phone and a tablet emulator, light and dark |
| 28f Library import | Built: Account → Import from other maps page: Google (Takeout link, Files picker for zip, CSV or JSON) and Apple (guide link); reading progress, review with a toggle per list, the frequents and guessed notes and the privacy picker, Import pinned at the bottom with Cancel replacing Back; done summary, the notes picker (OSM sign-in in place when not connected) and Import more. Saves through the Library stores: collections, bookmarks (a place saved elsewhere is filed, not duplicated), sealed points for private collections, frequents | Built: Import from other maps as a full-screen dialog from Account, sources as cards, the document picker for files; the same steps, checkboxes per list and per note, Cancel and Import in the bottom bar. Collections are made quietly (`createQuietly`), not as an undoable notice per list |
| 28g Audit gaps | Built: voice region and gender menus with No matches, offline canvases copy with New canvas, network and timeout descriptions | Built: the same, with filter chips; offline canvases in the layers sheet's Canvases tab |

**Not run live:** every server call (no local API; production can't be used for accounts, passkeys or OSM sign-in). Profile save, alias checks, key registration, the passkey offer, OSM sign-in, completion, consent, and feedback submission are covered by unit tests of their logic only. 28e's collectors and 28f's saving never ran against a server: export is tested from the web's own fixture (`export-fixtures.ts`, written out as `export.json`) and against an archive the web made (`parchment-export-2026-11-27-web.zip`), which both apps read document for document; import is tested with a Takeout zip and recorded `resolve` and `apple-guide` answers (`Fixtures/library-import/` on iOS, `test/resources/library-import/` on Android), its saving with a stand-in writer on Android only. The share sheet and document picker were opened, not completed. The screens were shot from debug previews of each step (`--settings-sheet` on iOS, `--es preview` on Android: `export-private`, `import-reading`, `import-review`, `import-done`) with a preview session pointed at a closed port.

**Archive:** a single module with no open format and nothing to report is handed over as its own JSON file; otherwise a zip with `manifest.json`, `<module>.json` per module (`osm-edits.json`), `library-places.geojson` and `.kml` when there are places, and `routes.gpx` when there are routes. JSON is written as `JSON.stringify(…, null, 2)` writes it: the envelope fields first, numbers as JavaScript prints them.

**For 26 (OSM editing):** `OsmConnectService` exists on both apps (iOS `services/integrations/OsmConnectService.swift`, Android `services/integrations/OsmConnectService.kt` with `OsmCallback` in `lib/onboarding/`), with `IntegrationsStore.osmDisplayName`. 26 should use these instead of building its own.

## Platform differences

- **Onboarding presentation.** iOS: a full-screen cover with a navigation stack, each step pushed (back button and swipe back), the primary action pinned in a bottom bar as Apple's setup screens do (large prominent button, quiet secondary under it). Android: a full-screen surface over the shell with a top app bar (back arrow), a slim linear progress indicator under it in place of the web's dots, and the actions in a bottom bar (filled primary trailing, text button for the quiet action), as Google's setup flows do. iOS shows no progress dots: Apple's setup screens don't.
- **Regular width.** iOS presents the cover as a centred page-sized sheet (`.presentationSizing(.page)`) on iPad, unswipeable; Android caps the content at 560 dp, centred, on medium and expanded windows.
- **Welcome art.** The web's animated route with tilted tiles is web-only; the apps show the app icon tile large above the title and the three highlights as a list, the way Apple's "What's new" screens list features.
- **Profile photo.** Picked, cropped and uploaded at once by 11's avatar picker, not on Continue as the web defers it. With no photo, the generated avatar is saved on Continue, as on the web.
- **Language.** iOS opens the system's per-app language page (as 11 does); Android uses the per-app language picker (`AppCompatDelegate.setApplicationLocales`), as 11 does.
- **Passkey step** only on servers the app can make passkeys for (01); the web always shows it.
- **Finishing.** No paper unfold: onboarding gives way to the map (iOS swaps the root view; Android through the shell's sign-in transition).
- **Recovery words and passkey steps** keep 13's own buttons inside the step on Android (inline, as in 13's dialog), not in onboarding's bottom bar. iOS uses 13's bottom bar, which matches onboarding's.
- **Feedback.** iOS: a sheet with Cancel and Submit in the toolbar, boards as a segmented control. Android: Material's full-screen dialog for forms, with close and Submit in the top bar, boards as filter chips. The confirmation is one line on iOS (`submitted`); Android adds `submittedDescription` under it in the snackbar.
- **OAuth consent.** iOS: an inset form with a toggle per scope, Allow pinned at the bottom and Cancel in the toolbar. Android: checkboxes, then Cancel and Allow side by side as on the web.
- **Voice filters.** iOS: two menu pickers in a row above the list. Android: filter chips that open menus, as Google Maps' filters do. Device voices carry no gender on either platform, so a gender filter shows only the voices that have one.
- **Integrations step** not shown (deferred above).
- **Import and export.** The web shows both as sections of Account. iOS pushes each as its own page from a row in Account; Android opens each as Material's full-screen dialog for a task. `/settings/account#import` and `#export` open them directly. iOS saves the export through the share sheet (Save to Files is in it); Android through the system's document picker. Several notices at once (modules that failed, items that couldn't be opened) show one at a time on Android; iOS shows the first.
- **Category colours** for imported places use the light palette on Android, as Android's own saves do; iOS follows the appearance, as the web does.
