# 01 · Auth

Clones sign-in from these web files:

- `web/src/views/auth/Signin.vue`
- `web/src/components/auth/forms/SigninForm.vue` and `OtpForm.vue`
- `web/src/services/auth/auth.service.ts`
- `web/src/stores/auth.store.ts`
- `web/src/router/guards.ts`
- `web/src/lib/api.ts` (session header and 401 handling)
- `web/src/components/shell/nav/AccountDropdown.vue`
- `web/src/components/auth/PasskeyList.vue`

Server endpoints are in `server/src/controllers/auth/auth.controller.ts`.

## Behaviour

**Sign-in is required.** Every map route needs a session (`meta.auth` on web), so with no valid session the app shows the sign-in screen instead of the shell. Launching with a stored session goes straight to the shell. The sign-in screen only appears once `GET auth/sessions/current` has failed or returned no user.

**Sign-in screen** (single column, centred card):

- **Header:** the Parchment logo (`web/src/assets/parchment.svg`, converted to a vector asset), "Parchment Maps", and the tagline "The next generation of digital maps".
- **Server row:**
  - Shows the selected server and opens a picker.
  - The picker lists the saved servers (`parchment-servers`, which starts with the build default) with a reachability dot from `GET /`.
  - It has "Add custom server..." with validation: "Enter a valid URL" and "Start with http:// or https://".
  - Saved servers other than the build default can be removed. The default can't: "The main server can't be removed".
  - Selecting a server sets `parchment-selected-server`.
  - The Server page from the shell spec moves here, as on the web. Remove it from Settings.
- **Email step:**
  - Email field with placeholder `magellan@parchment.app`.
  - "Send verification code" button, disabled until the email is valid. An invalid email shows "Enter a valid email address".
  - Sends `POST auth/verify {email}`.
  - An "Or" divider, then "Sign in with passkey". Show the passkey button only when the selected server's passkey domain is one the app is linked to (`map.parchment.app`, the web app's domain, through the production server). It is hidden for localhost/dev.
- **Code step:**
  - "Verification code" with "Code sent to {email}".
  - An 8-digit numeric code. Pasting fills every box, and the platform's one-time-code autofill works.
  - "Submit" sends `POST auth/sessions {method: 'otp', email, token}`. "Cancel" goes back.
  - "Resend email": shows "Sending…" while it runs, then "Email resent. Check your inbox." or "Couldn't resend the email. Please try again."
- **Footer:** "By continuing, you agree to Parchment's Terms of Service and Privacy Policy".

**Passkey sign-in:**

- Request options with `POST auth/passkeys/authenticate/options`.
- Run the platform passkey assertion:
  - iOS: `ASAuthorizationPlatformPublicKeyCredentialProvider`, with relying party `map.parchment.app`.
  - Android: Credential Manager `GetPublicKeyCredentialOption` with the options JSON.
- Send the result to `POST auth/passkeys/authenticate/verify`.
- If the user cancels, do nothing. On failure, show "Couldn't sign in with your passkey".
- When possible, also offer passkeys in the email field's autofill: on iOS 26 `performAutoFillAssistedRequests`, on Android a Credential Manager request with autofill.
- The PRF extension in the options can be passed through. Unlocking E2EE identity is **out of scope**; it belongs to Library.

**Session:**

- The response's `token` is the session id. Send it as `Authorization: Bearer <token>`.
- Store it in the Keychain on iOS and Keystore-encrypted storage on Android.
- Keep a separate session for each server URL, so switching server never sends one server's token to another.
- Any 401 from our API clears the session and returns to sign-in (`setUnauthorizedHandler`).
- Load the user with `GET auth/sessions/current` and keep it in `AuthStore` as `me`.

**Account menu.** The dashboard's account button becomes a native menu, as on the web:

- Header with the user's name and email, and their picture or initials. With an OpenStreetMap account connected, its contribution count (`profileMenu.osmContributions`, `osmChangesetCount`, refreshed through `GET integrations/osm/profile` on open) links to the OSM profile.
- **Shortcuts** (`profileMenu.shortcuts`) only while a hardware keyboard is attached: iPad and Mac open a searchable list of 24c's shortcuts (`HotkeysSheet`); Android calls `requestShowKeyboardShortcuts()`, the system's helper.
- **Docs** and **API docs** (`profileMenu.docs`, `.apiDocs`) open `docs.parchment.app` and `/api` in the in-app browser.
- "Settings".
- **What's new** (`profileMenu.whatsNew`): the latest GitHub release's title, else `profileMenu.fullChangelog`, opening the release in the in-app browser (`GitHubReleasesService`, as `github-releases.service.ts`).
- "Sign out" asks for confirmation, then sends `DELETE auth/sessions` and returns to sign-in.

Signed out, the account button is never shown, because the sign-in screen covers the app.

**Settings → Account.** A new section above Appearance:

- **Profile row:** name and email, read-only for now.
- **Passkeys page:**
  - Lists `GET auth/passkeys`.
  - "Add passkey": `POST auth/passkeys/register/options`, then platform registration, then `POST auth/passkeys/register/verify` with a name.
  - Deleting a passkey asks for confirmation first (`DELETE auth/passkeys/:id`).
  - Copy comes from `PasskeyList.vue`.
- **"Sign out"** row.

**Copy and i18n.** All strings come from `web/src/lib/i18n/en-US.json` and `es-ES.json` (`auth.*`, `taglines.short`, plus the keys `AccountDropdown.vue` and `PasskeyList.vue` use). Set up localisation properly now: a String Catalog on iOS, `strings.xml` plus `values-es` on Android. Also move the shell's hard-coded strings into it.

## Server and domain work (done outside the apps)

- **Domain files.** `map.parchment.app` (the web app, which is the passkey relying party: the server's WebAuthn `rpID` is its `CLIENT_ORIGIN` hostname) serves:
  - `/.well-known/apple-app-site-association`, with `webcredentials` for `QPNGAD5BD2.app.parchment`
  - `/.well-known/assetlinks.json`, with `get_login_creds` for package `app.parchment` and the signing-certificate fingerprints
- **Server.** Passkey verification also accepts the Android origin `android:apk-key-hash:<base64url sha256 of cert>`.
- **Deploy.** Prod passkeys only work once both are deployed.

## Acceptance checks

1. A fresh install opens the sign-in screen. After signing in with an email code against the selected server, the shell appears.
2. Relaunching keeps you signed in.
3. Switching server on the sign-in screen sends the code request to that server.
4. Sign out from the account menu, or from Settings → Account, returns to sign-in and the next launch stays signed out.
5. A 401 from any call returns to sign-in.
6. The passkey button shows for Production only.
7. Passkey registration and sign-in work against Production once the domain files are deployed.
8. Unit tests cover email validation, server URL validation, per-server session storage and 401 handling.

## Screenshots

`light-signin`, `dark-signin`, `light-signin-code`, `light-signin-servers`, `light-account-menu`, `light-settings-account`, `dark-passkeys`

Debug launch arguments:

- `--route signin|signin-code|signin-servers|account-menu|settings|passkeys`
- `--session-token <token>`: debug builds only. It injects a session so screenshots of signed-in screens don't need a real sign-in.

## Platform differences

- **Account menu:** iOS uses a `Menu` attached to the avatar; Android uses a Material 3 dropdown menu.
- **Code entry:** iOS uses a single field with `.oneTimeCode` content type, drawn as 8 boxes; Android uses an 8-box field with SMS/autofill hints.
- **Code step:** iOS draws the code as one hidden `.oneTimeCode` field shown as 8 boxes, grouped 4 and 4 like the web.
- **Server picker:** iOS uses a sheet with a list; Android uses a Material 3 exposed dropdown field. Both show a status dot on each row and a check mark on the selected one.
- **Account menu:** iOS keeps a fixed menu order. Android uses the Material 3 Expressive segmented menu.
- **Passkey autofill:** Android has none in the email field, because Credential Manager's autofill only works with View-based fields, not Compose.
- **Code step buttons (iOS):** Cancel is a grey tonal button and Submit is the bordered prominent one, following the HIG's [Buttons](https://developer.apple.com/design/human-interface-guidelines/buttons) guidance on one prominent action.
- **Server removal (iOS):** custom servers are removed by swiping the row, as in iOS lists; adding one opens a small form with an Add button in the toolbar.
- **Errors (iOS):** sign-in and code errors show as red text inside the card, and "Couldn't add passkey" as an alert, since iOS has no toasts.
- **Passkeys load failure (iOS):** "Can't connect" and Retry sit inline in the list.
- **Passkey sign-in with nothing saved (iOS):** the system sheet always offers another device, so dismissing it counts as a cancel and stays silent; any other failure shows "Couldn't sign in with your passkey".
- **Account menu screenshot (iOS):** SwiftUI can't open a menu from code, so `light-account-menu` comes from the `ParchmentUITests` UI test rather than `--route account-menu`.

## Parity decisions (from the first review)

Both apps must follow these. Where an app differs, the spec wins.

1. **Saved servers:**
   - The build's presets are always listed and can't be removed: Production in every build, plus Development in debug builds.
   - Custom servers can be removed.
   - "The main server can't be removed" never needs to show.
2. **Code step buttons:** Cancel then Submit, with Submit trailing as the one primary (filled) action. Cancel is quieter: plain or tonal on iOS, outlined on Android. "Resend email" is a quiet text button.
3. **Sign out:**
   - Always clears the session on the device, even if `DELETE auth/sessions` fails.
   - In Settings → Account, the row is red/error-coloured text with no icon.
   - The confirmation button uses the platform's normal style.
4. **Account menu without a profile:** leave out the header. Don't show a skeleton.
5. **Passkeys page:**
   - Always show the list.
   - "Add passkey" appears only on servers the app is linked to.
   - Empty list: an icon plus "No passkeys yet".
   - If loading fails: "Can't connect" with a Retry action, inline on iOS and as a snackbar with an action on Android.
6. **Passkey sign-in with no passkey available:** show "Couldn't sign in with your passkey". Only a user cancel is silent.
7. **Placeholder text:** uses the platform's placeholder colour, never the accent colour.
8. **Spanish:** strings missing from `es-ES.json` use the same wording on both apps. Agree it by reading the other app's catalog.
