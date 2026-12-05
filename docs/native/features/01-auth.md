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
  - An "Or" divider, then "Sign in with passkey". Show the passkey button only when the selected server's passkey domain is one the app is linked to (`parchment.app`, through the production server). It is hidden for localhost/dev.
- **Code step:**
  - "Verification code" with "Code sent to {email}".
  - An 8-digit numeric code. Pasting fills every box, and the platform's one-time-code autofill works.
  - "Submit" sends `POST auth/sessions {method: 'otp', email, token}`. "Cancel" goes back.
  - "Resend email": shows "Sending…" while it runs, then "Email resent. Check your inbox." or "Couldn't resend the email. Please try again."
- **Footer:** "By continuing, you agree to Parchment's Terms of Service and Privacy Policy".

**Passkey sign-in:**

- Request options with `POST auth/passkeys/authenticate/options`.
- Run the platform passkey assertion:
  - iOS: `ASAuthorizationPlatformPublicKeyCredentialProvider`, with relying party `parchment.app`.
  - Android: Credential Manager `GetPublicKeyCredentialOption` with the options JSON.
- Send the result to `POST auth/passkeys/authenticate/verify`.
- If the user cancels, do nothing. On failure, show "Couldn't sign in with your passkey".
- When possible, also offer passkeys in the email field's autofill: on iOS 26 `performAutoFillAssistedRequests`, on Android a Credential Manager request with autofill.
- The PRF extension in the options can be passed through. Unlocking E2EE identity is **out of scope**; it belongs to Library.

**Session:**

- The response's `token` is the session id. Send it as `Authorization: Bearer <token>`, as Tauri does.
- Store it in the Keychain on iOS and Keystore-encrypted storage on Android.
- Keep a separate session for each server URL, so switching server never sends one server's token to another.
- Any 401 from our API clears the session and returns to sign-in (`setUnauthorizedHandler`).
- Load the user with `GET auth/sessions/current` and keep it in `AuthStore` as `me`.

**Account menu.** The dashboard's account button becomes a native menu, as on the web:

- Header with the user's name and email, and their picture or initials.
- "Settings".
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

- **Domain files.** `parchment.app` serves:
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
