# 13g · Library: sharing with friends

A collection can be shared with friends as a **viewer** or an **editor**. Collections shared with you appear beside your own, marked with the sharer's avatar. Removing someone from a private collection really revokes them: the collection gets a new key, and only the people still on it receive it. This phase also lets the owner switch a collection or canvas between **Shareable** and **Private** after it's made, since that has to re-seal every share.

Needs **Friends** (the friend list with each friend's public keys, and the trust-on-first-use key pins). Builds on [13](13-library.md), [13b](13b-collections.md) and [13f](13f-layers-canvases.md). The public link half of the share sheet is [13h](13h-public-links.md).

This phase clones:

- `web/src/components/sharing/ShareDialog.vue` (people and privacy; General access is 13h)
- `services/library/sharing.service.ts`
- `services/identity/collection-rotation.service.ts` and `collection-scheme-switch.service.ts`
- `services/library/collection-envelope.ts` (`openShareEnvelope`, `collectionKeySource` for recipients, `collectionKey`)
- `stores/library/collection-keys.store.ts`
- `lib/identity/collection-share.ts` (ported in 13) and `key-pinning.ts`
- `stores/friends/friend-key-pins.store.ts` (`trustedKeys`): if Friends has already ported it, use that
- `components/library/privacy/PrivacySection.vue`, `composables/library/useCollectionPrivacy.ts` and `components/library/canvas/CanvasPrivacySection.vue` (the switch only)
- `services/library/canvases.service.ts` (`changeScheme`)
- the Share item of `CollectionContextMenu.vue`, the sharer avatar on `CollectionCard.vue`, and the reshare line of `CollectionLockedNotice.vue`

## Scope

**In this phase:**

1. Collections shared with me:
   - listed in the Collections tab, with the ownership filter (13b)
   - opened with their share envelope
   - private ones decrypted with the shared key
   - viewers kept read-only
2. The share sheet: add a friend, change a role, remove someone, and the owner row.
3. Removing someone from a private collection: rotating its key.
4. Remote friends on other servers: the federation signature.
5. Switching a collection's privacy, and a canvas's.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Public links (General access) | 13h | |
| Live updates (`share:*`, `collection:rotated`, `collection:scheme-changed`) | Realtime | Refetch on foreground and on opening the sheet |
| Accepting or declining incoming shares (`/sharing/incoming/*`) | Not planned | Same-server shares are accepted automatically, and the web has no UI for it |
| Sharing routes, canvases and layers with friends | Not planned | The server accepts them, but no read path exists for recipients (see *Open questions*) |
| Verifying a friend's changed keys (safety numbers) | Friends | Sharing just refuses until the keys are accepted |

## Collections shared with me

- **Load:** `GET /library/collections/shared-with-me` alongside the owned list. Each row carries `role` (`viewer` or `editor`), `shareEnvelope { encryptedData, nonce }` and `senderHandle`.
- **Open the envelope** (`openShareEnvelope`):
  1. Find the sender among the friends by `senderHandle`.
  2. Get their trusted keys from the pin store (`trustedKeys`): a first sighting pins them; a pin that doesn't match returns nothing.
  3. Open the sealed pair with this user's encryption key and the sender's encryption key, under `parchment-share-collection-v1` (13).
  4. Discard it unless its `collectionId` matches the row.
  5. When it holds a `key`, keep `{ key, version: keyVersion }` for the collection in memory. When the version changes, drop the points decrypted under the old one.
- **Key source for a recipient** (`collectionKeySource`): the kept key, only when its version equals the row's `metadataKeyVersion`; otherwise none, so the collection is locked.
- **Locked shared collection:** its page shows the reshare line, `library.entities.collections.lockedNotice.reshare`, with the sharer's name and no button.
- **Row additions** (`CollectionCard`): the sharer's avatar (16 pt, bottom-right of the icon, with a ring), labelled `library.entities.collections.sharedBy` with `{name}`. It falls back to initials, and shows only when the sender is a friend.
- **Rights** (`canWriteCollection`):
  - **Viewer:** read only. Hide Edit, Delete and Remove from collection; the picker (13c) leaves the collection out.
  - **Editor:** can add and remove places, and edit the name and icon. Not privacy.
  - Archive is per user for everyone.
- **Points of a shared private collection** are stored under the owner's user id. Their AAD uses `collection.userId` (the owner), not the recipient.

## The share sheet (`ShareDialog.vue`)

- **Opens from** the collection menu's **Share** (`general.share`), owners and, under `editors-can-share`, editors. Hidden when locked.
- **Title:** `sharing.title` with the name (or `library.entities.collections.untitled`). The description `sharing.description` is for screen readers only.
- **Every time it opens:** list the shares (`GET /sharing/outgoing/collection/:id`), leaving out revoked ones.

Top to bottom:

1. **Add people:**
   - A search field, `sharing.searchPlaceholder`.
   - While it has text, matching friends appear below. The web matches the handle only; the apps also match the display name (see *Open questions*). People already shared with are left out.
   - **Each row:** a 28 pt avatar, the name, the handle, and **Add** (`sharing.addAction`).
   - **None match:** `sharing.noFriendsMatch`.
2. **People with access** (`sharing.peopleWithAccess`), with a spinner while loading:
   - **Owner row:**
     - A 36 pt avatar.
     - The name: first and last name, else the alias.
     - The subtitle: the handle (`alias@server`), or `sharing.owner.identityIncomplete` without an alias.
     - `sharing.role.owner` trailing.
   - **One row per share:**
     - The friend's display name, else the alias part of the handle, with the handle below.
     - A role picker: `sharing.role.viewer` / `.editor`.
     - A remove button labelled `sharing.removeAction` with `{name}`.
3. **Privacy** (`PrivacySection`): see *Switching privacy*. Read-only for non-owners. A switch made here closes the sheet afterwards.
4. *General access:* 13h. Until then, a private collection shows the line `sharing.generalAccess.privateHint`.
5. **Done** (`general.done`).

### Adding someone

1. **Identity:** this user's identity must be ready. Otherwise show `sharing.errors.identityRequired` with an action to Settings → Account (`notifications.manageIdentity`).
2. **Trusted keys:** the friend's keys from the pin store.
   - No keys yet: `sharing.errors.missingFriendKey`.
   - Pin mismatch: `sharing.errors.friendKeysChanged` with `{name}`.
3. **Seal the share envelope** (13): `{ collectionId, scheme }`, plus `key` and `keyVersion` for a private collection, from `collectionKey` (the owner derives it at `metadataKeyVersion`; an editor uses the kept key).
4. **A friend on another server** (`isRemoteHandle`): also sign the v2 federation envelope (13):

   ```
   protocol_version 2, message_type "RESOURCE_SHARE", message_version 1,
   from <my handle>, to <their handle>, nonce <16 random bytes, base64>, timestamp <ISO 8601 with ms, Z>,
   payload { resourceType: "collection", resourceId, encryptedData, nonce, role }
   ```

   Its canonical JSON is signed with the signing key. Send `federationSignature`, `federationNonce` and `federationTimestamp`.
5. **Send** `POST /sharing { recipientHandle, resourceType: "collection", resourceId, role: "viewer", encryptedData, nonce, federation…? }`, then refresh the list.
   - **Errors:** 403 gives `sharing.errors.notFriends`; anything else gives `sharing.errors.createFailed`.
   - New people always start as viewers, as on the web.

### Changing a role

`PATCH /sharing/:shareId { role }`, then refresh. A failure shows `sharing.errors.roleChangeFailed` and refreshes.

### Removing someone

**Shareable collection:** `POST /sharing/:shareId/revoke`. A failure shows `sharing.errors.revokeFailed`.

**Private collection: rotate the key** (`rotateCollectionKey`), since the person still holds the old key:

1. Every remaining recipient needs a trusted encryption key. If one is missing, stop with `sharing.errors.remainingKeysMissing`.
2. `GET /library/collections/:id/encrypted-points`.
3. Open the metadata (with the 13 fallbacks) and every point under version N = `metadataKeyVersion`. **If any won't open, stop:** nothing is sent, and the rotation must not lose a point.
4. Derive the key at N + 1. Re-seal the metadata, and every point under its **same** id.
5. Seal a new share envelope with the N + 1 key for each remaining recipient.
6. `POST /library/collections/:id/rotate-key`:

   ```
   { newMetadataEncrypted, newMetadataKeyVersion: N+1,
     newEncryptedPoints: [{ id, encryptedData, nonce: "" }],
     updatedShareEnvelopes: [{ recipientHandle, encryptedData, nonce }],
     revokeRecipientHandles: [<removed handle>] }
   ```

   - The server applies it in one transaction.
   - **409** means the points or shares changed meanwhile: refetch and run the rotation again once.
   - **400** means the version isn't greater.
7. Clear the cached points, then refetch and decrypt.

A progress indicator covers the sheet while it runs. A recipient who had cached old ciphertext can still read *that*; everything fetched afterwards is under the new key.

## Switching privacy (`useCollectionPrivacy`, `collection-scheme-switch.service.ts`)

**PrivacySection** (owner only):

- A note with the current scheme's icon, title and description (13b's `library.privacy.schemes.*`).
- A link-style action, `library.privacy.switchTo.server-key` or `.user-e2ee`.
- When going private is blocked (identity not ready), the action is replaced by `library.privacy.needsIdentity`.

The switch appears in the share sheet and in the collection's Edit sheet. The canvas Edit sheet gets the same for canvases.

**Confirm:**

| Target | Title | Description | Button style |
|---|---|---|---|
| Shareable | `library.privacy.confirm.collection.server-key.title` | `….description` | the web marks it destructive; the apps use the platform's normal style (see *Open questions*) |
| Private | `library.privacy.confirm.collection.user-e2ee.title` | `….description` | normal |

Canvases use `library.privacy.confirm.canvas.*`.

Then a progress message `library.privacy.switching`, followed by `library.privacy.switched` or `library.privacy.switchFailed`.

**To Private** (`upgradeCollectionToE2ee`):

1. `GET /library/collections/:id` for its bookmarks.
2. Choose N + 1 = `metadataKeyVersion` + 1.
3. Seal the metadata, and one point per bookmark **using the bookmark's id as the point id**, with the N + 1 key.
4. Seal a share envelope for every current recipient (`GET /sharing/outgoing/collection/:id`, with trusted keys), carrying the key.
5. `POST /library/collections/:id/change-scheme`:

   ```
   { targetScheme: "user-e2ee", newMetadataEncrypted, newMetadataKeyVersion: N+1,
     expectedUpdatedAt: <the row's updatedAt>, newEncryptedPoints: [{ id, encryptedData, nonce: "" }],
     updatedShareEnvelopes: [...] }
   ```

   **409** means someone changed it meanwhile: refetch and ask the user to try again. Any public link is revoked by the server.

**To Shareable** (`downgradeCollectionToServerKey`):

1. Decrypt the metadata and every point under N (stop if any fails).
2. Re-seal each share envelope without a key.
3. `POST …/change-scheme`:

   ```
   { targetScheme: "server-key", metadata: { name, description, icon, iconPack, iconColor },
     newMetadataKeyVersion: N+1, expectedUpdatedAt,
     newBookmarks: [{ id?, externalIds, name, address, lat, lng, icon, iconPack, iconColor, frequentType }],
     updatedShareEnvelopes }
   ```

**Afterwards:** clear the cached points and keys for it, and refetch.

**Canvases** (`canvasesService.changeScheme`): `POST /library/canvases/:id/change-scheme { targetScheme, …the full record in the target scheme }`.

- **To Private:** `metadataEncrypted`, `bodyEncrypted`, and the plain fields `null`.
- **To Shareable:** `name`, `description`, `icon`, `iconColor`, `body`, and the envelopes `null`.

Canvases have no recipients, so there's nothing to re-seal. A public link is revoked on going private.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /library/collections/shared-with-me` | `library:read` | Collections shared with me |
| `GET /sharing/outgoing/collection/:id` → `{ shares }` | `sharing:read` | Share sheet |
| `POST /sharing { recipientHandle, resourceType, resourceId, encryptedData, nonce, role?, federationSignature?, federationNonce?, federationTimestamp? }` → `Share` | `sharing:write`; owner, or editor under `editors-can-share`; friendship required | Add. 409 duplicate, 403 not friends or not allowed, 400 missing federation fields for a remote friend, 502 remote delivery failed. **Without `encryptedData` and `nonce` the recipient never sees it,** so always send the envelope. |
| `PATCH /sharing/:shareId { role }` | `sharing:write` | Role |
| `POST /sharing/:shareId/revoke` → 204 | `sharing:write` | Remove (shareable) |
| `POST /library/collections/:id/rotate-key` | `library:write`, owner | Remove (private) |
| `POST /library/collections/:id/change-scheme` | `library:write`, owner | Privacy switch |
| `POST /library/canvases/:id/change-scheme` | `library:write`, owner | Canvas privacy switch |
| `GET /friends`, `GET /friends/resolve/:handle`, `POST /friends/sync-keys` | `social:*` | Friends' keys (owned by Friends) |

### Stored state

| What | Where |
|---|---|
| Opened collection keys `{ key, version }` | memory |
| Friend key pins | the pin store from Friends: v1 sealed pair under the personal key, kept on the device (`parchment-friend-pins`) |

## Copy

| Key | English |
|---|---|
| `sharing.title` / `.description` / `.searchPlaceholder` / `.addAction` / `.noFriendsMatch` / `.peopleWithAccess` / `.removeAction` | Share "{name}" / Manage who can access this collection / Add people by handle / Add / No friends match your search / People with access / Remove {name} |
| `sharing.role.owner` / `.viewer` / `.editor`, `sharing.owner.identityIncomplete` | Owner / Viewer / Editor / Finish identity setup in Settings |
| `sharing.generalAccess.privateHint` | Public links need a shareable collection. |
| `sharing.errors.identityRequired` / `.missingFriendKey` / `.friendKeysChanged` / `.notFriends` / `.createFailed` / `.roleChangeFailed` / `.revokeFailed` / `.loadFailed` / `.remainingKeysMissing` | (as in `en-US.json`) |
| `library.entities.collections.sharedBy` / `.lockedNotice.reshare` | Shared by {name} / {name} shared this collection, but not in a way this device can open. Ask them to share it with you again. |
| `library.privacy.switchTo.*`, `library.privacy.confirm.collection.*`, `library.privacy.confirm.canvas.*`, `library.privacy.switching` / `.switched` / `.switchFailed` | |
| `notifications.manageIdentity` | Manage identity |

## Components

### iOS

- **Share sheet:** a `.sheet` with a `NavigationStack` and a `Form`. The add field is a `TextField` with suggestions listed below it. The role is a `Picker` with `.menu` style. Remove is a trailing swipe action and a borderless `minus.circle` button. Done is the confirmation toolbar item. The rotation progress is a `ProgressView` overlay that disables the form. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Pickers](https://developer.apple.com/design/human-interface-guidelines/pickers).
- **Privacy:** a `Section` footer note with a `Button` link; the confirmation is an `.alert` with the two buttons.
- **Sharer avatar:** the app's `Avatar` view at 16 pt with a 1.5 pt `background`-coloured ring.

### Android

- **Share sheet:** a full-screen dialog with a top app bar (close, title, Done). The add field is an `OutlinedTextField` with a results list beneath. The role is an `ExposedDropdownMenuBox`. Remove is a trailing `IconButton` (`person_remove`). Rotation progress is a `LinearProgressIndicator` under the app bar, with the content disabled. M3: [Dialogs](https://m3.material.io/components/dialogs/overview), [Menus](https://m3.material.io/components/menus/overview).
- **Privacy:** a tonal `Card` with a `TextButton`; the confirmation is an `AlertDialog`.
- **Sharer avatar:** `Avatar` at 16 dp with a border.

## Dependencies

1. **Friends:** the friend list (`GET /friends`, with `friendSigningKey` and `friendEncryptionKey`), key sync, and the pin store with `trustedKeys`. If Friends ships after this phase, port `key-pinning.ts` and `friend-key-pins.store.ts` here and hand them over.
2. **Web i18n:** none beyond 13b's. Done: nothing to add.

## Acceptance checks

1. **Shareable share.** Sharing a shareable collection with a friend as Viewer lets them see it in their app and on the web, with the sharer's avatar, and without Edit or Remove.
2. **Private share.** Sharing a private collection lets the friend's app open its name and places. The server holds only envelopes.
3. **Editor.** Making them Editor lets them add a place from the picker; the owner sees it.
4. **Revoke private.** Removing a recipient from a private collection advances `metadataKeyVersion` by one. The remaining recipient still opens it. The removed one sees it disappear, and, if they kept the old key, a refetch doesn't open.
5. **Revoke without keys.** With a remaining recipient's keys unavailable, removing someone shows "Can't remove access…" and changes nothing.
6. **Remote friend.** Sharing with a friend on another server succeeds; the remote server accepts the signature.
7. **Pin mismatch.** A friend whose keys changed can't be added: "{name}'s keys changed…".
8. **Switch to Private** on a shareable collection with places and a recipient: the places become points (same ids), the recipient still opens it, and the public link is gone. **Back to Shareable** restores plain bookmarks.
9. **Conflict.** Two devices switching privacy at once: one succeeds, the other gets the 409 path and nothing is lost.
10. **Canvas privacy.** A canvas switched to Private opens on the web's editor, and back.
11. **Unit tests** cover the share envelope both ways (the `collection-share` vectors), the rotation and scheme-switch payload builders with fixed inputs (every point re-sealed under its id, the version + 1, envelopes for every remaining recipient), and their abort-on-unreadable behaviour.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-share-sheet` | Owner, two people (viewer and editor) | a collection → Share |
| `dark-share-sheet` | as above, dark | same |
| `light-share-add` | Typing a friend's name with matches | same, typing |
| `light-collections-shared` | Collections tab with a shared collection's avatar badge, filter on Shared with me | `/library/collections` |
| `light-privacy-confirm` | The Make it private confirmation | Edit → Make it private |

## Platform differences

- **Friend search (both):** matches display names as well as handles.
- **Shareable confirmation (both):** uses the normal button style, since nothing is destroyed; the web styles it destructive.
- **Rotation progress (both):** blocks the sheet with progress while the rotation runs. The web only disables the buttons.

## iOS as built

- **Friends, ported here:** `FriendsStore` (`GET /friends`, memory only) and `FriendKeyPinsStore`, with the pure `lib/identity/KeyPinning.swift`. The pins keep the web's sealed `{ciphertext, nonce, version: 1}` (personal key, no AAD) in the account database's settings under `parchment-friend-pins`, so Friends (22) picks them up as they are. Reads and writes of the pin blob run one at a time.
- **Keys:** `CollectionKeysStore` holds shared keys in memory. `CollectionsStore.keySource` is `collectionKeySource`; the list fetch opens every share envelope first (`openShareEnvelopes`), and again when the identity's keys arrive. Points, editor saves and adds go through the key source, sealed under the owner's id.
- **Pure builders** (`lib/library/CollectionRekey.swift`, `ShareRequest.swift`, `ShareLinks.swift`), tested in `ParchmentTests/SharingTests.swift`: the rotation and both scheme-switch bodies with fixed seeds (every point under its own id, version + 1, an envelope per recipient that opens to the new key), refusal on any unreadable point or metadata, the federation signature verified against the canonical v2 signable, the pin store against a web-shaped blob, and the friend search.
- **Orchestration:** `CollectionSharingStore` (add, role, remove with rotation and one retry on 409, privacy switch, public link). Rotation and adding both use pinned keys, unlike the web's rotation (*Open questions* 2). Going private sends `expectedUpdatedAt`; the web doesn't.
- **UI:** `components/sharing/ShareSheet.swift` (`Form`: add field with matches, People with access with a `.menu` role picker, a `minus.circle` button and a swipe to remove, Privacy, General access, Done), `components/library/privacy/PrivacySection.swift` with `privacySwitchConfirmation` (an `.alert`, both buttons normal style, then banners). The switch is also in the collection and canvas Edit sheets. Share sits in the collection menu for owners and, under `editors-can-share`, editors.
- **Remote check:** a friend is remote when their handle's domain differs from this user's own handle's domain (the server host only without a handle). The web compares with the API host.
- **Not exercised against a server:** every flow here needs a session, and the throwaway proxy forwards none, so they are covered by the tests above only. No screenshots of the share sheet were taken.

## Android as built

- **Friends, ported here:** `stores/friends/FriendsStore` (`GET /friends`, memory only, loaded by a `social:read` bootstrap step before collections) and `FriendKeyPinsStore`, with the pure `lib/identity/KeyPinning.kt` (comparison, the canonical-handle normalising, the sealed `{ciphertext, nonce, version: 1}` under the personal key with no AAD, and the safety number, moved there from `DeviceTransfer.kt`). The pins are one document, `parchment-friend-pins`, in the account database; reads and writes run under a mutex. Friends (22) takes both over.
- **Keys:** `stores/library/CollectionKeysStore` implements `SharedCollectionKeys` and opens each shared row's envelope during hydration, from the friend list as loaded (it never fetches). `CollectionsService.keySource` is `collectionKeySource`; editor saves and new points seal with the shared key under the owner's id.
- **Pure builders:** `lib/library/CollectionRekey.kt` (rotation and both scheme-switch bodies), `lib/identity/Federation.kt` (the v2 signature), `CollectionShare.sealForRecipients` and `lib/friends/FriendSearch.kt`, tested in `CollectionRekeyTest`, `FederationTest`, `KeyPinningTest` and `FriendSearchTest`; the `collection-share` vectors stay in `VectorsTest`.
- **Orchestration:** `stores/library/SharingStore` (add, role, remove with rotation and one retry on 409, privacy switch, public link), with `services/library/SharingService`. Adding, rotation and the switch all use pinned keys. Going private and shareable send `expectedUpdatedAt` when the row has one.
- **UI:** `components/sharing/ShareSheet.kt`, a full-screen dialog (close, title, Done; a `LinearProgressIndicator` under the bar while anything runs, with the content disabled), the add field with matches, People with access (an `ExposedDropdownMenuBox` role and a `person_remove` button), Privacy and General access; its errors are snackbars inside the sheet, and the identity one carries Manage identity. `components/library/privacy/PrivacySection.kt` (a tonal card with a link-style `TextButton`) and `PrivacyConfirm` (normal button style both ways) are also in the collection and canvas Edit sheets. Share is in the collection menu under `canShareCollection`. The sharer's 16 dp avatar sits bottom-right of the collection icon with a 1.5 dp `surface` ring; the locked notice names the sharer instead of offering Unlock.
- **Not exercised against a server:** every flow needs a session, and the throwaway proxy forwards none, so they are covered by the tests above only. No share sheet screenshots were taken.

## Open questions

1. **Sharing routes, canvases and layers is half-built.** `POST /sharing` accepts `route`, `map` (canvases) and `layer`. But every read of those is owner-only and there's no shared-with-me endpoint for them, so a recipient can never open one. Also, canvases are called `map` in sharing and `canvases` everywhere else.
2. **Rotation skips the pin check.** Adding someone uses `trustedKeys`, but `ShareDialog.onRemove` re-seals for the remaining recipients with `friendEncryptionKey` straight from the friends list, unpinned. The apps use trusted keys for both. Should the web?
3. **New people always start as Viewer**, and the role is changed afterwards. Should Add offer the role?
4. **Friend search matches the handle only** on the web.
5. **"Make it shareable" is styled destructive,** although it's reversible.
6. **No handling of `incoming-share:*` events** on the web, and the accept and decline endpoints are unused.
7. **A share without an envelope is invisible to the recipient** (`sharing.service.ts` writes the incoming row only with `encryptedData` and `nonce`). The envelope is effectively required even for shareable collections. Should the server reject shares without one?
8. **Editors can edit a collection's name.** For a private collection the editor re-seals metadata with the shared key at the current version, which works. But an editor's `isPublic` is silently dropped by the server.
