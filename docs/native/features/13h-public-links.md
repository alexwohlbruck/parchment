# 13h · Library: public links

A shareable collection or route can get a link that anyone can open, signed in or not. The owner creates, copies and turns off links. Opening a link in the app shows the collection's places or the route's line, even with no account. Canvas links are made here too; opening one in the app waits for the canvas renderer.

Builds on [13](13-library.md), [13b](13b-collections.md), [13e](13e-routes-trips.md) and [13f](13f-layers-canvases.md). It doesn't need Friends. This phase clones:

- `web/src/views/library/collections/PublicCollection.vue` and `views/library/routes/PublicRoute.vue`
- `components/sharing/ShareDialog.vue` (General access, `GeneralAccessSection`)
- `components/library/canvas/CanvasPrivacySection.vue` (the link part)
- `services/library/sharing.service.ts` (`createPublicLink`, `revokePublicLink`, `buildPublicLinkUrl`), `routes.service.ts` (`createShareLink`, `revokeShareLink`, `fetchPublicRoute`), `canvases.service.ts` (link create and revoke), `collections.service.ts` (`fetchPublicCollection`)
- `lib/canvas/canvas-share.ts`, `lib/library/collection-points.ts` (`publicPlaceAsBookmark`)
- `composables/useShareLink.ts`
- `router/guards.ts` (public routes skip sign-in) and `redirectUnauthorized`

## Scope

**In this phase:**

1. **Links for collections:** General access in the share sheet.
2. **Links for routes:** Share / Copy link and Turn off link on a route's page, and Copy share link on its row.
3. **Links for canvases:** the link section of the canvas Edit sheet.
4. **Opening links** in the app, signed in or out: `/shared/:token` and `/r/:token`.
5. **Universal links and App Links** for those paths.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Opening `/c/:token` in the app (`PublicCanvas.vue`) | Canvas editor | It draws the whole canvas. Until then the apps don't claim `/c/*`, so canvas links open in the browser. |
| Directions from a public route | Directions | |
| A public route's elevation chart (`ElevationChart`) | Route builder | Shared with the route insights |
| Public links for trips | — | The server has none; trips are shared as planned-trip snapshots (Directions) |

## Making links

Links exist only for **shareable** content: the server returns 400 for a private one.

- **Web origin:** a link is built on the server's *web* origin, the one 10's Share uses (`map.parchment.app` for Production).
- **Shapes:**
  - Collections: `<web origin>/shared/<token>`
  - Routes: `<web origin>/r/<token>`
  - Canvases: `<web origin>/c/<token>`
- **Tokens** are 32 random bytes in base64url, made by the server.
- **Idempotent:** creating a link that already exists returns the same token.

### Collections: General access (share sheet, `GeneralAccessSection`)

Below Privacy in 13g's share sheet. Owners only. Before 13g lands, put the same section in the collection's More menu as **Share link**.

- **Title:** `sharing.generalAccess.title`.
- **Private collection:** only the line `sharing.generalAccess.privateHint`.
- **No link:** a bordered box with a lock, `sharing.generalAccess.restricted.title` and `.description`, and an outlined **Create link** (`.restricted.enableAction`). It sends `POST /library/collections/:id/public-link` → `{ publicToken, publicRole: "viewer" }`. A failure shows `sharing.errors.publicLinkFailed`.
- **With a link:**
  - A globe in the accent, `sharing.generalAccess.anyoneWithLink.title` and `.description`.
  - **The link itself,** shown in one line, selectable (the web only shows it as a tooltip; see *Platform differences*).
  - **Copy link** (`.anyoneWithLink.copyAction`): copies and confirms with `sharing.publicLink.copied`. A failure shows `sharing.errors.copyFailed`.
  - **Revoke link** (`.anyoneWithLink.revokeAction`), quiet: `DELETE /library/collections/:id/public-link`. A failure shows `sharing.errors.publicLinkRevokeFailed`.
- **Read the current token** from the collection row's `publicToken`. Owners see it; it's stripped from realtime payloads.

### Routes (`RouteDetail.vue`, `RouteCard.vue`)

On a shareable route's page:

- **Share** (`general.share`):
  1. `POST /library/routes/:id/public-link` → `{ publicToken }`.
  2. Open the system share sheet with the link and the route's name (`useShareLink`). A cancel is silent.
  3. Once a link exists, the button reads **Copy link** (`library.routeDetail.copyLink`): it copies and confirms with `library.routeDetail.linkCopied`.
- **Turn off link** (`library.routeDetail.turnOffLink`), in the More menu, while a link exists: `DELETE /library/routes/:id/public-link`, then `library.routeDetail.linkOff`.
- **The row menu** (13e) gains **Copy share link** for shareable routes. It creates the link if needed, copies it, and confirms with `library.routeDetail.linkCopied`. The web copies silently; see *Open questions*.
- **Private routes** have neither.
- **Errors** (hard-coded on the web; see *Dependencies*): a private route can't be shared by link, the link couldn't be created, and the link couldn't be turned off.

### Canvases (`CanvasPrivacySection.vue`)

In the canvas Edit sheet (13f), under its privacy, for a shareable canvas:

- **No link:** an outlined **Create a share link** (`canvases.share.create`, a link icon). It creates the link (`POST /library/canvases/:id/public-link`) and copies it.
- **With a link:**
  - The link in a monospaced box.
  - A copy button (`canvases.share.copy`), confirming with `canvases.share.copied`.
  - A link-style **Revoke this link** (`canvases.share.revoke`), which asks first (`canvases.share.revokeConfirm.title` / `.description`), then sends `DELETE /library/canvases/:id/public-link`.

## Opening links

### Routing

- **Paths:** `/shared/:token` (`collectionPublic`) and `/r/:token` (`routePublic`) open **without** a session. They're the only routes that do.
- **Signed out:**
  - The app shows the map and the content sheet with the link's view, instead of the sign-in screen.
  - The sheet's close button and swipe-away go to the sign-in screen.
  - The dashboard, its controls and the account button stay hidden.
- **Signed in:** the view opens in the content sheet like any other route.
- **Which server:**
  - The public endpoint is called on the server whose web origin the link came from: Production for `map.parchment.app`, the selected server for `--url` launches.
  - The session token is sent only when that's the server the user is signed in to.
  - A link to a server that isn't Production or the selected one isn't claimed (see *Dependencies*).
- **A 401** from a public request must not end the session or send the user to sign in (`redirectUnauthorized` skips public pages).
- **Tapping a place** in a public collection opens the place route. Signed out, that route needs sign-in, so it goes to the sign-in screen, which returns to the place afterwards (see *Open questions*).

### Shared collection (`PublicCollection.vue`)

- **Request:** `GET /public/collections/:token` → `{ collection: { id, scheme, name, description, icon, iconPack, iconColor, publicRole, createdAt, updatedAt }, bookmarks: [{ id, externalIds, name, address, lat, lng, icon, iconPack, iconColor, createdAt, updatedAt }] }`.
- **Header:**
  - The collection's `ItemIcon` (`collectionIcon`).
  - The name, or `library.entities.collections.untitled`.
  - The description, or `library.entities.collections.public.subtitle`.
- **Loading:** a spinner.
- **Gone** (404): a link icon, `library.entities.collections.public.gone.title` and `.description`.
- **Rows:** the places as 13b's place rows, without menus, badges or frequent labels (`publicPlaceAsBookmark`). Tapping one opens the place.
- **Map:** the open-collection markers and labels from 13b, the camera fitted once at max zoom 15. Cleared on close.
- **Reload** when the token changes.

### Shared route (`PublicRoute.vue`)

- **Request:** `GET /public/routes/:token` → `{ route: { id, userId, mode, scheme, metadataEncrypted, metadataKeyVersion, body, distance, duration, elevationGain, elevationLoss, publicRole, createdAt, updatedAt } }`.
- **Title:**
  - The mode icon.
  - `body.name`; else, when the viewer is the owner with the identity, the decrypted name; else `library.publicRoute.title.<mode>` ("Cycling route").
  - While loading: `library.publicRoute.shared`.
- **Gone:** a link icon, `library.publicRoute.gone.title` and `.description`.
- **Body:**
  - The stats card from 13e.
  - **GPX** (`library.routeDetail.gpx`), the export from 13e.
  - *Directions* (`library.publicRoute.directions`) waits for Directions.
- **Map:** the route line and endpoints from 13e, fitted.

## Universal links and App Links

- **iOS:** add `applinks:map.parchment.app` to the entitlements. Handle `NSUserActivityTypeBrowsingWeb` by parsing the URL with the existing `RouteParser`.
- **Android:** an `intent-filter` with `android:autoVerify="true"` for `https://map.parchment.app` with the path prefixes `/shared/` and `/r/`, handled by the existing `RoutePath` parser.
- **Cold start, signed out:** open the link's view, not the sign-in screen.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `POST /library/collections/:id/public-link` → `{ publicToken, publicRole }` | `library:write`, owner | Create (400 when private) |
| `DELETE /library/collections/:id/public-link` → 204 | `library:write`, owner | Revoke |
| `POST` / `DELETE /library/routes/:id/public-link` | `library:write`, owner | Route link |
| `POST` / `DELETE /library/canvases/:id/public-link` | `library:write`, owner | Canvas link |
| `GET /public/collections/:token` | **none**; 120 a minute per IP | Shared collection |
| `GET /public/routes/:token` | **none**; same limit | Shared route |
| `GET /public/canvases/:token` | **none**; same limit | Not used until the Canvas editor |

All three resolvers return 404 for an unknown or revoked token, or once the content went private.

### Stored state

Nothing new. The public views hold their data in memory.

## Copy

| Key | English |
|---|---|
| `sharing.generalAccess.title`, `.restricted.title` / `.description` / `.enableAction`, `.anyoneWithLink.title` / `.description` / `.copyAction` / `.revokeAction`, `.privateHint` | General access / Restricted / Only invited people can open this collection. / Create link / Anyone with the link / Anyone on the internet with the link can view. / Copy link / Revoke link / Public links need a shareable collection. |
| `sharing.publicLink.copied`, `sharing.errors.publicLinkFailed` / `.publicLinkRevokeFailed` / `.copyFailed` | Link copied to clipboard / Failed to create public link / Failed to revoke public link / Copy failed — select and copy the link manually |
| `library.routeDetail.copyLink` / `.linkCopied` / `.turnOffLink` / `.linkOff` | Copy link / Link copied / Turn off link / Link turned off |
| `library.publicRoute.shared` / `.directions` / `.title.walking` / `.title.cycling` / `.title.driving` / `.gone.title` / `.gone.description` | Shared route / Directions / Walking route / Cycling route / Driving route / This link no longer works / It may have been turned off, or the route deleted. |
| `library.entities.collections.public.subtitle` / `.gone.title` / `.gone.description` | Shared with you / This link no longer works / It may have been revoked, or the collection made private. |
| `canvases.share.create` / `.copy` / `.copied` / `.revoke` / `.revokeConfirm.title` / `.revokeConfirm.description` | (as in `en-US.json`) |

## Components

### iOS

- **General access:** a `Section` in the share sheet's `Form`. The link is a `Text` with `.textSelection(.enabled)` and `.monospaced()`. Copy is a `Button` with `doc.on.doc`; Revoke is a borderless destructive-tinted button. The confirmation is the transient banner (10).
- **Route Share:** a `ShareLink` once the URL exists. Prepare the link when the page opens if one already exists; otherwise create it on tap and then present `UIActivityViewController`. HIG: [Activity views](https://developer.apple.com/design/human-interface-guidelines/activity-views).
- **Signed-out shell:** `ContentView` checks the launch route. A public route shows `MapView` with only the content sheet, and dismissing it presents sign-in.
- **Universal links:** `.onContinueUserActivity(NSUserActivityTypeBrowsingWeb)` and `.onOpenURL`.

### Android

- **General access:** an `OutlinedCard` with the link in a `SelectionContainer`, an `OutlinedButton` with `content_copy`, and a `TextButton` for revoke. Copying uses `ClipboardManager`, with the system preview on 13+.
- **Route Share:** `Intent.ACTION_SEND` through `Intent.createChooser`.
- **Signed-out shell:** the nav graph starts at the public route when the launch intent is a public link, with no dashboard. Back from it goes to sign-in.
- **App Links:** the manifest `intent-filter` above. Check verification with `adb shell pm get-app-links app.parchment`.

## Dependencies (outside the apps)

1. **Domain files** on `map.parchment.app`, deployed with the web: Done: `applinks` with `/shared/*` and `/r/*` components for `QPNGAD5BD2.app.parchment`; `assetlinks.json` already listed `handle_all_urls`. `netlify.toml` still serves the Apple file as `application/json`, and `_redirects` doesn't shadow either file.
   - `/.well-known/apple-app-site-association` gains `applinks` for `QPNGAD5BD2.app.parchment`, with components for `/shared/*` and `/r/*`. Add `/c/*` once the Canvas editor ships.
   - `/.well-known/assetlinks.json` gains `delegate_permission/common.handle_all_urls` beside 01's `get_login_creds`.
2. **Web i18n:** keys for the route link errors hard-coded in `routes.service.ts`, and for the canvas ones in `CanvasDialog.vue` ("Private canvases can't be shared by link", "Could not create a share link", "Could not revoke the share link"). Done: routes `library.routeDetail.linkPrivate` / `.linkCreateFailed` / `.linkRevokeFailed`; canvases `canvases.share.private` / `.createFailed` / `.revokeFailed`.
3. **Self-hosted servers:** links on other domains aren't claimed by the apps; they open in the browser.

## Acceptance checks

1. **Collection link.** Create link on a shareable collection, open the copied URL on a phone signed out: the app shows the collection's places and markers without asking to sign in.
2. **Revoke.** After Revoke link, the same URL shows "This link no longer works".
3. **Private.** A private collection shows only "Public links need a shareable collection." Switching a linked collection to Private (13g) makes its link go dead.
4. **Route link.** Share on a cycling route opens the share sheet with a `/r/` URL. Opening it signed out shows "Cycling route" (or its name), the stats and the line, and GPX exports.
5. **Turn off link** makes the route's URL show the gone state.
6. **Canvas link.** Create a share link copies a `/c/` URL that opens in the browser; Revoke this link asks first.
7. **Signed out, closing** the public view goes to sign-in. Signing in then lands on the dashboard.
8. **No session leak.** Opening a Production link while signed in to Development sends no session token to Production.
9. **Unit tests** cover the link builders, public-route parsing for every path shape, and that a 401 on a public route doesn't end the session.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-public-collection` | Signed out, a shared collection | `/shared/<token>` |
| `dark-public-collection` | as above, dark | same |
| `light-public-collection-gone` | Revoked link | `/shared/<bad token>` |
| `light-public-route` | Signed out, a shared route | `/r/<token>` |
| `light-share-general-access` | Share sheet with a link | a collection → Share |
| `light-route-share` | Route page with Copy link | `/routes/<id>` |

## Platform differences

- **The link is shown (both):** General access shows the URL as selectable text. The web shows it only in the Copy button's tooltip, which touch screens never see.
- **Signed-out shell (both):** only the content sheet with the link's view over the map. The web renders its usual layout around the view.
- **Canvas links (both)** open in the browser until the Canvas editor ships.

## iOS as built

- **Making links:** collections in the share sheet's `GeneralAccessSection` (13g), owners only; routes on `RouteDetailView` (Share opens `UIActivityViewController` through `components/ui/ActivityView.swift` with the route's name as subject and link preview, then reads Copy link; Turn off link in More) and Copy share link in the row menu (`RouteActions`); canvases in the Edit sheet's privacy section (`CanvasLinkRows`, revoke behind a confirmation). Links are built by `PublicLinks.url` on `ServerPreset.webOrigin(for:)`.
- **Opening links:** `PublicCollectionView` and `PublicRouteView` fetch through `PublicLinksService` with `ApiClient.getAnonymous`, which sends no session or cookies and never reports a 401, so a public read can neither leak nor end a session. Collection markers go through `PublicLinkStore.collectionMarkers` into `SavedPlacesStore.openMarkers`; the route line through `RoutesStore.openRoute`. The owner opening their own route link sees its sealed name.
- **Signed-out shell:** `components/shell/PublicLinkShell.swift`, chosen in `AppView` when the route `isPublicLink`: `MapView` without controls and one sheet (125 pt, medium, large) with the shared Close. Closing goes home, which shows sign-in. Tapping a place pushes its route, which shows sign-in and returns to it.
- **Universal links:** `applinks:map.parchment.app` in `project.yml`'s entitlements (the `.entitlements` file is generated); `ParchmentApp` handles `onOpenURL` and `NSUserActivityTypeBrowsingWeb` through `PublicLinks.claimedPath` (`/shared/<token>` and `/r/<token>` on a known web origin only) and keeps the host so the view asks that origin's server.
- **Tests** (`ParchmentTests/PublicLinksTests.swift`): the link shapes, claimed paths, the server per origin, public path parsing, gone and found answers, and that a 401 on a public read sends no token and ends no session.
- **Seen** against production through a throwaway no-auth GET-only proxy: `light-public-collection-gone` and the route's gone state, signed out over the map. No public token was available, so the filled collection and route views, and every owner flow (they need a session), are covered by tests only.

## Android as built

- **Making links:** collections in the share sheet's `GeneralAccessSection` (owners only; the link in a `SelectionContainer`, Copy as an `OutlinedButton`, Revoke as a `TextButton`); routes on `RouteDetail` (Share opens the `ACTION_SEND` chooser with the route's name, then reads Copy link) and Copy share link and Turn off link in `RouteMenu`; canvases in the Edit sheet's privacy card (`CanvasLink`, revoke behind a confirmation). URLs come from `lib/library/PublicLinks.kt` on `ServerPreset.webOriginFor`. Copies confirm through the system clipboard preview on 13+, a toast before.
- **Opening links:** `PublicCollection` and `PublicRoute` read through `services/library/PublicLinksService` with `ApiClient.getPublic`, which never sends a session, so a link to another server can't leak one and a 401 ends nothing. The collection's markers reuse 13b's open-collection layer; the route line reuses 13e's. An owner opening their own route link sees its sealed name.
- **Signed-out shell:** `App` keeps a public route (from the launch or an App Link) and shows the map with only the content sheet (`MapScreen(publicOnly = true)`): no dashboard, controls or account. Closing or swiping it away shows sign-in, which then lands on the dashboard; opening a place from the list shows sign-in and opens that place after.
- **App Links:** the manifest's `autoVerify` filter for `https://map.parchment.app` with `/shared/` and `/r/`; `MainActivity` parses `ACTION_VIEW` through `lib/router/PublicLink.kt` (`publicLinkTarget`, which claims only Production's origin or the selected server's own) and keeps the server in `AppContainer.publicLinkServer`. Verification only applies to the release package `app.parchment`; debug builds (`app.parchment.debug`) open links through the chooser.
- **Tests:** `PublicLinkTest` (link shapes, claimed origins, every path shape), `ApiClientTest` (a public read sends no token and its 401 signs nobody out) and `RoutePathTest`.
- **Seen** against production through the throwaway no-auth proxy on the emulator: the collection's and route's gone states signed out over the map, and Close going to sign-in. No public token was available, so the filled views and every owner flow are covered by tests only.

## Open questions

1. **Public routes have no name.** Route metadata is always encrypted (13e), so the viewer sees `body.name` only for routes Ask built, otherwise "Cycling route". Should a shareable route's name be stored in plain text, as collections and canvases do?
2. **The route and canvas resolvers return the owner's `userId`** and aren't schema-validated; the collection resolver omits it and is validated. Drop `userId` from both?
3. **Places in a shared collection need an account.** Place routes require sign-in, so a signed-out viewer tapping a place lands on sign-in. Should place routes open signed out when reached from a public link? The `/places` endpoints don't need auth.
4. **RouteCard's "Copy share link" copies without a confirmation.** The apps confirm.
5. **`isPublic` and the token are separate.** Route and canvas PUT accept `isPublic` directly while link create and revoke also set it. The apps never send `isPublic`.
