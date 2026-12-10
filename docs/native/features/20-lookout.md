# 20 · Lookout

Lookout is where the user keeps an eye on the people and things they care about: friends who share their live location, the invitations between them, and the user's own vehicles ("trackers") with where they were left. The web's Lookout view has three tabs (Friends, Trackers and Invitations). Two map layers belong to it as well: **Friends** and **Trackers**, which 09 left out of the layers sheet until this feature.

Needs [13](13-library.md) (identity, seed, personal key, federation envelope signing), [18d](18d-location-recording.md) (the shared background location permission flow and, on Android, `BackgroundLocationService`, for 20e), [13a](13a-data-layer.md) (account database, realtime, the catalogue's owners `friends`, `friend-locations` and `location-broadcast`), [09](09-layers.md) (layer templates and visibility), [11](11-settings.md) (Settings → Navigation, units) and [14](14-directions.md) (directions to a coordinate). The phases, each shippable on its own and in this order:

| Phase | What it adds | Why separate |
|---|---|---|
| **20** | The Lookout screen: route, tabs, access and identity gates, the Add friend entry | The shell every other phase fills |
| **20b** | Friends list and invitations: add, accept, decline, cancel, remove, sync keys, realtime | Plain API and signed envelopes; no location crypto |
| **20c** | Friend detail and key trust: pins (TOFU), safety number, verify, "keys changed" | Ports `key-pinning.ts` and the pin store, which 13g also needs |
| **20d** | Friends' locations: receive and decrypt, friend markers with dead reckoning, the Friends layer, location lines in the list and detail | Ports ECIES v2 decrypt and the motion model |
| **20e** | Sharing my location: per-friend durations, the broadcaster, sharing after the app is closed or the phone restarts | Ports ECIES v2 encrypt; the only part that reads the device's location in the background, with Always location from [18d](18d-location-recording.md)'s shared permission flow |
| **20f** | Vehicles: the store, Settings → Navigation → Vehicles, setting a location on the map | 14d waits on this for `availableVehicles` |
| **20g** | Trackers: the Trackers tab, tracker detail, tracker markers and the Trackers layer | Needs 20f |

It clones:

- `web/src/views/lookout/Lookout.vue`, `views/friends/FriendDetail.vue`, `views/vehicles/VehicleDetail.vue`
- `components/friends/`: `FriendList.vue`, `FriendCard.vue`, `FriendHandleRow.vue`, `FriendInvitations.vue`, `AddFriendDialog.vue`, `LocationShareToggle.vue`, `ShareDurationMenu.vue`
- `components/vehicles/`: `VehicleList.vue`, `VehicleListRow.vue`, `VehicleLocationPickerBanner.vue`, `VehicleSettingsSection.vue`
- `components/map/markers/`: `FriendLocationMarker.vue`, `TrackerMarker.vue`, and the live states of `MapMarker.vue` (`pulse`, `muted`, `fill`, the square shape)
- `components/subscription/UpgradeBanner.vue` (as used here)
- `stores/friends/`: `friends.store.ts`, `friends-realtime.ts`, `friend-key-pins.store.ts`; `stores/vehicles.store.ts`
- `services/friends/`: `friends.service.ts`, `location-share.service.ts`, `friend-locations-realtime.ts`, `location-broadcast-realtime.ts`; `services/vehicles/vehicles.service.ts`
- `services/layers/markers/`: `friend-locations-layer.ts`, `tracker-locations-layer.ts`
- `composables/friends/`: `useFriendLocations`, `useFriendLocationsLayer`, `useE2eeLocationBroadcast`, `useLocationShare`, `useLocationClock`, `useRemoveFriend`, `useSyncFriendKeys`; `composables/vehicles/`: `useVehicleLocationPicker`, `useTrackerLocationsLayer`
- `lib/friends/`: `share-duration.ts`, `friend-location.ts`, `location-data.ts`, `friend-cache.ts`
- `lib/identity/`: `friend-encryption.ts` (the v2 half: `buildRelationshipId`, `encryptForFriendV2`, `decryptForFriendV2` and the location wrappers), `key-pinning.ts`, `handle.ts`, `display-name.ts`
- `lib/map/motion/`: `movement-interpolation.ts`, `marker-pace.ts`, `animation-scheduler.ts`
- `lib/transit/vehicle-mode-mapping.ts`
- the vehicle item in `components/map/ContextMenu.vue` (behaviour only; see *Deferred*)
- `server/src/lib/location/location-share.ts` (`isShareActive`)

## Scope

**In this feature:** everything in the phase table above.

**Deferred or elsewhere:**

| What | Owner | Why |
|---|---|---|
| Identity setup and recovery-word import (`RecoveryWordsDialog`) | 13 | Lookout opens 13's flows; it doesn't own them |
| Wildfires layer row | Environment | 09 grouped it with Lookout's rows, but it's an environment overlay (`environment-data.service.ts`, the FIRMS fetch), not Lookout data |
| OSM notes row | Notes | |
| "Set vehicle location here" in the map's long-press menu | Map context menu | The menu is its own feature. Its vehicle item calls 20f's `updateVehicleLocation(…, 'manual')`; the behaviour is specified under 20f so that feature only adds the entry |
| The People layer on canvases (`useFriendLocationFeatures`, `colorForHandle`) | 17 | It reads 20d's decrypted store; 17 draws it once 20d ships |
| Sharing collections with friends | 13g | Uses 20b's friend list and 20c's pins |
| Re-sealing friend pins during key rotation | 13i | See 13i's open questions |
| The guidance position marker, its vehicle picker and the 3D models | 14f part 10 | A guidance setting per travel mode, unrelated to the user's vehicles here (see *Engine dependency*) |
| Location sharing with friends on other servers | Server | Refused with 400 (`errors.friends.remoteLocationUnsupported`); the UI says so |
| `premium:location_sharing` | Not used | Defined and granted to Premium, but nothing checks it on either side |
| Data export of vehicles (`dataExport.modules.vehicles`) | Settings data export | |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Routes | `AppRoute.lookout`, `.friendDetail(handle:)`, `.trackerDetail(id:)`, with the `/friends` and `/trackers` redirects (`RouteParser.swift`) | `Route.Lookout`, `FriendDetail`, `TrackerDetail` (`RoutePath.kt`) |
| Views | `views/lookout/LookoutView.swift`, `views/friends/FriendDetailView.swift`, `views/vehicles/VehicleDetailView.swift`: placeholders | `views/lookout/Lookout.kt`, `views/friends/FriendDetail.kt`, `views/vehicles/VehicleDetail.kt`: `SheetPlaceholder`s |
| Dashboard tile | `binoculars`, violet, title `palette.commands.goto.pages.lookout` | `ic_radar`, violet, `R.string.lookout_title` (hand-written; replaced by the generated `lookout.title`) |
| Friend crypto | `lib/identity/FriendEncryption.swift`: v1 static DH only | `lib/identity/FriendEncryption.kt`: v1 only |
| Federation envelopes, seed, personal key, safety number derivation | from 13 | from 13 |
| Device location | `services/location/LocationService.swift`: When In Use, foreground only (Directions) | `services/system/DeviceLocation.kt`, `ACCESS_FINE_LOCATION` only |
| Background location | none (no `UIBackgroundModes` `location`) | none (no foreground service) |
| Friends, invitations, vehicles, pins | none | none |
| Live markers | none; 12's badge renderer draws static plates | same |

**New in both apps:** everything in the phase table; ECIES v2; the pin store; the motion model; the live marker renderer (pulse, muted, square avatar plate); background sharing that survives the app closing and a restart.

## Access

| Who | Lookout | Friends and Invitations tabs | Trackers tab | Friends layer | Trackers layer |
|---|---|---|---|---|---|
| Signed out | Behind sign-in (`meta.auth`); the native shell is always signed in (01) | | | | |
| Free (`user`) | Opens | The upgrade banner, when billing is on; otherwise empty (see *Open questions* 1) | Full | Row shown, draws nothing | Full |
| Basic and up (`social:read`, `social:write`, `location:sharing`) | Opens | Full | Full | Full | Full |

- `social:read` gates the Friends tab content, the Invitations tab content, the Add friend button and every friends fetch and realtime refetch (`canReadSocial`).
- `location:sharing` gates every `/location/e2ee/*` call. The tiers grant it with `social:*`, so the apps check `social:read` for UI, as the web does, and treat a 403 from `/location` as "not sharing".
- Vehicles need only a session (`requireAuth`), for every role.

---

# Phase 20 · Lookout screen

## Opening

- **Routes:** `/lookout` (`lookout`), `/lookout/friend/:handle` (`friend-detail`, 20c), `/lookout/tracker/:id` (`tracker-detail`, 20g). Old paths `/friends`, `/friends/:handle` and `/trackers…` redirect, as already parsed.
- **Entry:** the dashboard tile (02), the command palette's go-to entry, a friend or tracker marker tap (20d, 20g), and links.
- **Container:** the content sheet (02), at its default detent. Lookout is a sheet view, so the map stays live behind it.

## Layout (`Lookout.vue`)

1. **Title:** `lookout.title` ("Lookout", new key; see *Dependencies*).
2. **Tabs**, in order, opening on **Friends** every time (the web's `activeTab` is local, never stored):

   | Tab | Key | Count |
   |---|---|---|
   | Friends | `lookout.tabs.friends` (new) | — |
   | Trackers | `lookout.tabs.trackers` (new) | — |
   | Invitations | `lookout.tabs.invitations` (new) | `pendingIncomingCount`, only when non-zero |

3. **Add friend** (`friends.addFriend`, Lucide `UserPlus`): shown only on the Friends tab with `social:read`. Tapping it opens the identity flow when the identity isn't set up, else Add friend (20b).

## Identity on open

On open, `identityStore.initialize()` runs, then:

- `needsImport` → present 13's recovery-word import.
- `needsSetup` → present 13's identity setup.
- `isSetupComplete` → `friendsStore.loadAll()` (20b).

Completing either flow calls `loadAll()`. Dismissing it leaves the tabs in their "set up" states (20b). These checks run only with `social:read`; a free user's Lookout never asks for an identity (see *Open questions* 2).

## Upgrade banner (`UpgradeBanner.vue`)

Without `social:read`, the Friends and Invitations tabs each show, centred:

- a lock icon in a muted circle
- `subscription.upgradeBanner.title` with `{tier}` = `settings.billing.plan.basic`
- `subscription.upgradeBanner.description` with the same `{tier}`
- a button `settings.billing.upgradeToBasic` that starts checkout for Basic

Shown only while billing is enabled on the server (`billingEnabled`). Checkout is the billing feature's; until the apps have it, the button opens Settings → Billing (see *Open questions* 1).

## Native design

### iOS

- The sheet's navigation title is `lookout.title`, inline display mode.
- **Tabs:** a segmented `Picker` pinned under the title. The Invitations segment appends the count after the label when non-zero ("Invitations 2", the number locale-formatted). HIG: [Segmented controls](https://developer.apple.com/design/human-interface-guidelines/segmented-controls).
- **Add friend:** a toolbar button `person.badge.plus`, trailing, with the accessibility label `friends.addFriend`; hidden on the other tabs.
- **Upgrade banner:** `ContentUnavailableView` with `lock`, the title, description, and a `.borderedProminent` button as its action.
- Each tab's content is an inset-grouped `List` that scrolls under the pinned picker, with `.refreshable` (see *Platform differences*).

### Android

- **Title:** `titleLarge` at the top of the sheet, with the Add friend `IconButton` (`person_add`) at the end of the same row on the Friends tab.
- **Tabs:** `PrimaryTabRow`, three fixed tabs; the Invitations count is a `Badge`. M3: [Tabs](https://m3.material.io/components/tabs/overview), [Badges](https://m3.material.io/components/badges/overview).
- **Upgrade banner:** a centred column: `lock` icon in a `surfaceContainerHighest` circle, `titleSmall`, `bodySmall` in `onSurfaceVariant`, a `Button`.
- Each tab is a `LazyColumn` in a `PullToRefreshBox`.

## Acceptance checks (20)

1. The dashboard tile opens Lookout on Friends; switching tabs never navigates.
2. A free account sees the upgrade banner on Friends and Invitations (billing on) and a working Trackers tab; no `/friends` request is made.
3. An account with no identity on this device gets 13's import flow on open; one with none at all gets setup.
4. Add friend shows only on Friends, only with `social:read`.

---

# Phase 20b · Friends and invitations

## Friends tab (`FriendList.vue`)

States, in order:

1. **Identity not set up:** centred `Users` icon, then `friends.identity.restoreIdentityDescription` (when `needsImport`) or `friends.empty.setupRequired`, and a button `friends.identity.restoreIdentity` or `friends.identity.setupButton` that opens 13's matching flow.
2. **Loading** with an empty list: a spinner. With a cached list, the list shows and refreshes in place.
3. **Empty:** `Users` icon, `friends.empty.title`, button `friends.addFirstFriend` (opens Add friend).
4. **The list:** one row per friend, in server order.

### Friend row (`FriendCard.vue`)

- **Avatar** (40): `friendPicture`, else initials of the display name (`nameInitials`).
- **Title:** `friendDisplayName`: `friendName`, else the handle's alias.
- **Subtitle:** `alias@domain` (`handleAlias`, `handleDomain`).
- **Location line** (20d): when the friend shares with the user, a dot (forest when fresh, muted when stale; *Staleness*) and the time ago (`formatTimeAgo`, `general.timeAgo.*`), refreshed by the 30 s location clock.
- **Tap:** opens friend detail (20c).
- **More** (`general.more`): **Sync keys** (`friends.detail.syncKeys`) and **Remove friend** (`friends.removeFriend`, destructive).
- **Sharing strip** (20e): the `friends.locationSharing` label and the share control.

### E2EE notice

Under the list while any share is active (`isShareActive` for any friend): a success-tinted note with a shield, `friends.e2ee.title` over `friends.e2ee.description`. Fades in and out.

## Add friend (`AddFriendDialog.vue`)

- **Title** `friends.addDialog.title`, description `friends.addDialog.description`.
- **Field** labelled `friends.addDialog.handleLabel`, placeholder `username@<own domain>` (`server.com` when unknown), hint `friends.addDialog.formatHint`. Email keyboard, no autocapitalisation or autocorrection.
- **Search** (`general.search`), also on Return: enabled when the text is `alias@domain` with both parts at least 3 characters (`isValidHandle`). Calls `resolve(handle)`, which caches per handle for the session:
  - found → a preview row (`FriendHandleRow`: avatar of the alias initials, alias, `@domain`, an external-link mark when the handle is on another server) with **Send invite** (`friends.sendInvite`)
  - 404 or unusable → `friends.addDialog.userNotFound`
  - any other failure → `friends.addDialog.lookupFailed`
- **Send invite:** signs a v2 `FRIEND_INVITE` envelope from the user's handle to theirs (13), `POST /friends/invite { handle, signature, nonce, timestamp }`.
  - Success: append to outgoing invitations; show `friends.addDialog.invitationSent`; the field and search disable; the dismiss button reads `friends.done`; the sheet closes itself after 1.5 s and resets.
  - Failure: the server's `message`, else `friends.addDialog.sendFailed`, as an inline error.
- **Dismiss:** `friends.cancel` (or `friends.done` after success) closes and resets.

## Invitations tab (`FriendInvitations.vue`)

States: loading (spinner), identity not set up (`friends.identity.setupInvitations`), none (`Inbox` icon, `friends.invitations.noPending`), else the two lists.

| List | Header | Row | Actions | Empty line |
|---|---|---|---|---|
| Incoming | `friends.invitations.incoming` with its count | `fromHandle` as `FriendHandleRow` | **Decline** (icon `X`, label `friends.decline`), **Accept** (`friends.accept`, primary) | `friends.invitations.noIncoming` |
| Outgoing | `friends.invitations.outgoing` with its count | `toHandle` | **Cancel** (`friends.cancel`) | `friends.invitations.noOutgoing` |

- **Accept:** v2 `FRIEND_ACCEPT` envelope → `POST /friends/invitations/:id/accept` (204). Remove it from incoming, then reload friends.
- **Decline:** v2 `FRIEND_REJECT` envelope when the user's handle is known → `POST /friends/invitations/:id/reject` (204). Remove it from incoming.
- **Cancel:** `DELETE /friends/invitations/:id` (204). Remove it from outgoing.
- **Failures:** the web shows nothing. The apps show the server's `message` in the error toast and keep the row (see *Open questions* 5).
- Opening the tab with a set-up identity calls `loadInvitations()`.

## Removing a friend (`useRemoveFriend.ts`)

Confirm first: title `friends.detail.removeTitle` with `{name}`, message `friends.detail.removeConfirmation`, **Remove** (`general.remove`, destructive) and `general.cancel`. Then sign a `RELATIONSHIP_REVOKE` envelope (a signing failure sends none) and `DELETE /friends/:handle?revoke_signature&revoke_nonce&revoke_timestamp` (204). On success, drop the row. From the detail page, return to `/lookout`.

## Sync keys (`useSyncFriendKeys.ts`)

`POST /friends/sync-keys` → `{ results: [{ handle, updated, error? }] }`; when any `updated`, reload friends. Then refetch friends' locations (20d). Wrapped in the loading toast: `friends.detail.syncingKeys` → `friends.detail.keysSynced` or `friends.detail.syncFailed`. One sync at a time.

## Store and caching (`friends.store.ts`)

| State | Stored | Notes |
|---|---|---|
| `friends` | Account table `friends`, replaced each fetch | **Without** `friendSigningKey` and `friendEncryptionKey` (`cacheableFriend`): offline, keys come only from the pin store (20c) |
| `incomingInvitations`, `outgoingInvitations` | Account tables `friend-invitations-incoming`, `-outgoing` | |
| resolved handles | memory | |
| `isLoading` | memory | |

- Writes only assign on success, so a failed refresh keeps the cache.
- **Bootstrap:** with `social:read`, after identity initialises, `loadAll()` (`useFriendLocationsLayer.initialize`, kept at the bootstrap step 13a lists).
- **Sign-out / account switch:** cleared with the account (13a account scope `friends`).

## Realtime (`friends-realtime.ts`, 13a catalogue 22–27)

Owner `friends`; each handler does nothing without `social:read`.

| Event | Action |
|---|---|
| `friendship:created` | `loadAll()` |
| `friendship:removed` | `loadFriends()` |
| `friend-invitation:created` / `:rejected` / `:cancelled` | `loadInvitations()` |
| `user:profile-updated` | `loadFriends()` (names and pictures) |
| `realtime:reconnected` | `loadAll()` |

## Native design (20b)

### iOS (after Messages and Find My's People list)

- **Friends:** one inset-grouped section per friend: the friend row (`NavigationLink`, 44 pt minimum, avatar 40) and, from 20e, the sharing row under it. The More actions are a `.contextMenu` on the row and a trailing `.swipeActions` for Remove (destructive). Find My-style; no "⋯" button in the row.
- **E2EE notice:** a section footer with `lock.shield` and the two strings.
- **Add friend:** a `.sheet` with a `Form`: one `TextField` row with a trailing search button, the format hint as the section footer, the preview as a row with a `.borderedProminent` **Send invite**; errors as a red footer. Cancel/Done in the toolbar (`Button(role: .cancel)` / `.confirm`). HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Text fields](https://developer.apple.com/design/human-interface-guidelines/text-fields).
- **Invitations:** two sections (Incoming, Outgoing), header with the count. Incoming rows: trailing **Decline** as a `.bordered` icon button (`xmark`) and **Accept** `.borderedProminent`. Outgoing: **Cancel** `.bordered`.
- **Remove:** `.confirmationDialog` with the destructive button. HIG: [Action sheets](https://developer.apple.com/design/human-interface-guidelines/action-sheets).
- **Empty and set-up states:** `ContentUnavailableView` (`person.2`, `tray`).

### Android (after Google Contacts and Maps' location sharing list)

- **Friends:** `ListItem`s (leading avatar 40, headline, supporting text, trailing `more_vert` `IconButton` with a `DropdownMenu`), each friend in a rounded `surfaceContainerLow` group with its sharing row (20e). M3: [Lists](https://m3.material.io/components/lists/overview), [Menus](https://m3.material.io/components/menus/overview).
- **E2EE notice:** a `secondaryContainer` card with `shield`.
- **Add friend:** a `ModalBottomSheet`: `OutlinedTextField` with a trailing search `IconButton` and the hint as supporting text; the preview as a `ListItem` with a `Button`; errors as the field's error text. M3: [Text fields](https://m3.material.io/components/text-fields/overview), [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).
- **Invitations:** two groups with `titleSmall` headers and counts; Decline an `OutlinedIconButton` (`close`), Accept a `Button`, Cancel an `OutlinedButton`.
- **Remove:** an `AlertDialog` with an error-coloured confirm `TextButton`. M3: [Dialogs](https://m3.material.io/components/dialogs/overview).

## Acceptance checks (20b)

1. Inviting a friend on the same server from the app makes it appear in their web Invitations within a second (realtime), and in the app's Outgoing list.
2. Accepting on the web moves it into the app's Friends list without a refresh.
3. Inviting a handle on another Parchment server succeeds (signed envelope accepted).
4. Decline and Cancel remove the rows on both sides.
5. Removing a friend asks first, then drops them on both sides.
6. An offline cold start shows the cached friends and invitations.
7. Sync keys shows the loading toast and then "Keys synced".
8. Unit tests: `handle.ts`, `display-name.ts`, `friend-cache.ts`, the handle validity rule, with the web's cases.

---

# Phase 20c · Friend detail and key trust

## Pins (`key-pinning.ts`, `friend-key-pins.store.ts`)

Trust on first use. Every encrypt-to and decrypt-from a friend goes through `trustedKeys(friend)`, so a key the server swaps in is never used until the user accepts it.

- **Storage:** one blob `{ ciphertext, nonce, version: 1 }`, the JSON map `handle → { handle, signingKey, encryptionKey, firstSeenAt, verified }` sealed with v1 `encrypt` under the personal key (13). Account `documents` `friends:pins`, as 13a lists (web: `parchment-friend-pins`). Writes are serialised.
- **`check(friend)`** (`checkAndPinFriend`): no pin → pin and return `pinned`; same keys → `match`; different → `mismatch`. No keys on the row → `unavailable`. Cached per keys fingerprint.
- **`trustedKeys`**: the friend's keys when `pinned` or `match`; `null` on `mismatch` or `unavailable`. A friend from the offline cache (no keys) gets the pinned keys.
- **`acceptKeys`**: `rotatePin` then `markPinVerified`; status `match`, verified.
- **`markVerified`**: sets `verified` on an existing pin.
- **Safety number** (`deriveSafetyNumber`): as 13 defines it (`parchment-safety-v1`, 12 digits in groups of 3), from the user's signing public key and the friend's.
- Port `key-pinning.ts` with `key-pinning.test.ts` and `key-pinning.storage.test.ts`. If 13g ships first, it ports these and this phase reuses them.

## Friend detail (`FriendDetail.vue`)

**Load:** identity initialise, `loadAll()` (a failure keeps the cache), load this friend's share config (20e), fetch locations (20d), then fly the map to the friend's location at z15 when there is one. Until then, `general.loading`. If no friend with this handle exists after loading, go to `/lookout`.

Top to bottom:

1. **Hero:** avatar (80), display name, the full handle with a copy button.
2. **Status pill** (20d), when the friend shares: `friends.detail.recentlySeen` (fresh, forest) or `friends.detail.lastSeen` (stale, amber), `·`, time ago from the sample's own `timestamp`.
3. **Actions:** **Directions** (`friends.detail.directions`, primary; disabled without a location) → 14's directions to the friend's coordinate, named with the display name (`placeType` `friend`). **More** (`general.more`): Sync keys (spins while syncing) and Remove friend (`friends.detail.removeFriend`, destructive; 20b).
4. **Keys changed** (pin status `mismatch`): amber notice with `friends.detail.keyChangedTitle` (`{name}`), `friends.detail.keyChangedDescription`, the safety number in monospaced digits, and **Numbers match** (`friends.detail.trustNewKeys`) → `acceptKeys`, toast `friends.detail.keysTrusted`, re-send my location (20e) and refetch locations (20d). Failure: toast `friends.detail.syncFailed`.
5. **Location** (20d).
6. **Share my location** (20e).
7. **End-to-end encrypted** row: shield, `friends.e2ee.title` over `friends.e2ee.description`. Opens **Security** (`friends.detail.security`):
   - when keys haven't changed: `friends.detail.safetyNumber`, the number, `friends.detail.safetyNumberDescription` (`{name}`), then `friends.detail.verified` with a check or a **Mark as verified** button (`friends.detail.markVerified`)
   - `friends.detail.encryptionKey` and `friends.detail.signingKey`: each key in monospace, wrapping, with copy; `N/A` when missing

The pin is checked on open and whenever the friend's keys change.

## Native design (20c)

### iOS (after Find My's person card and Messages' contact info)

- Hero centred: 80 pt avatar, `.title2.bold()` name, the handle in `.subheadline` secondary with a `doc.on.doc` copy button (`UIPasteboard`, success haptic).
- Status as a small capsule with a coloured dot, under the handle.
- Actions: an `HStack` of **Directions** (`.glassProminent`, `arrow.triangle.turn.up.right.diamond`) and a `Menu` button (`ellipsis`, `.glass`).
- Keys changed: an inset section with `exclamationmark.shield` in orange, the number in `.title3.monospacedDigit()`, and a full-width `.borderedProminent` button.
- Security: the E2EE row is a `NavigationLink` pushing a `Form` page titled `friends.detail.security`; keys in `Text(…).font(.caption.monospaced()).textSelection(.enabled)` with a copy button. A pushed page, not a popover (see *Platform differences*).
- HIG: [Lists and tables](https://developer.apple.com/design/human-interface-guidelines/lists-and-tables), [Menus](https://developer.apple.com/design/human-interface-guidelines/menus).

### Android

- Hero centred: avatar 80 dp, `headlineSmall` name, the handle in `bodyMedium` `onSurfaceVariant` with a copy `IconButton` (`content_copy`; the system shows its own clipboard confirmation on Android 13+).
- Status as an `AssistChip`-sized pill with a dot (not clickable).
- Actions: a filled `Button` (Directions, `directions`) filling the row and an `OutlinedIconButton` (`more_vert`) with a `DropdownMenu`.
- Keys changed: an `OutlinedCard` with `tertiary`-toned `gpp_maybe`, the number in `titleMedium` monospace, a `Button`.
- Security: pushed as its own destination (predictive back), `ListItem`s with `SelectionContainer` for the keys.

## Acceptance checks (20c)

1. A friend's detail shows the hero, the handle copies, and More → Remove asks before removing.
2. The safety number matches the web's for the same pair, and the friend's own device shows the same digits.
3. After the friend resets their identity on the web, the app shows "{name}'s keys changed" and stops decrypting and sending to them; Numbers match restores both.
4. Mark as verified persists across launches.
5. Unit tests: ported `key-pinning` tests and the 13 safety-number vectors.

---

# Phase 20d · Friends' locations

## Receiving (`useFriendLocations.ts`)

One shared map of decrypted positions, keyed by **lowercased** handle. Memory only (13a: "friend locations"), cleared on sign-out.

- **Fetch** (`GET /location/e2ee/friends` → `{ locations: [{ id, fromUserId, senderHandle, encryptedLocation, nonce, updatedAt }] }`): decrypt each row, then remove every local entry the response didn't include **unless** it arrived after the fetch started. One fetch at a time; concurrent callers share it.
- **Apply one row** (fetch, or the `location:updated` push):
  1. Skip without a set-up identity, an encryption private key, a sender handle, a matching friend, or the friend's keys.
  2. Skip unless newer than or equal to what's shown (`isNewerSample` on `updatedAt`).
  3. `trustedKeys` (20c); `null` → skip.
  4. Decrypt v2 with binding `{ senderId: friend handle, recipientId: my handle, relationshipId: buildRelationshipId(…), timestamp: row.nonce }`.
  5. Drop out-of-range payloads (`isValidLocationData`: finite lat −90…90, lng −180…180, finite `timestamp`).
  6. Re-check newer (the pin check awaited), then store `{ friendHandle, friendAlias, friendName, friendPicture, location, updatedAt, lngLat }`.
  - A decrypt failure triggers a key sync (`syncKeys`) at most once every 5 min.
- **Remove** on `location:cleared { senderHandle }`.

### `LocationData` (`location-data.ts`)

`{ lat, lng, accuracy?, altitude?, altitudeAccuracy?, speed? (m/s), heading? (°, 0 = N), battery? (0–1), batteryCharging?, timestamp (ms) }`, JSON inside the ciphertext.

### ECIES v2 (`friend-encryption.ts`)

Port exactly; wire-compatible with the web:

- Blob = `ephemeralPub (32) ‖ envelope_v2 ‖ Ed25519 signature (64)`, base64. The signature covers `ephemeralPub ‖ envelope`.
- AES key = HKDF-SHA256(X25519(ephemeral, recipient encryption key), no salt, info `parchment-ecies-v1`, 32 bytes).
- Envelope v2 (13's `crypto-envelope`) with AAD `{ userId: recipient, recordType: 'friend-share-v2', recordId: relationshipId, keyContext: 'parchment-ecies-v1|from=<sender>|to=<recipient>|ts=<timestamp>' }`, every handle lowercased.
- `buildRelationshipId(a, b)` = the two lowercased handles sorted, joined by `::`.
- Port `friend-encryption-ecies.test.ts`, plus a cross-platform vector: a blob the web encrypted decrypts in both apps, and the reverse.

### When it runs (`useFriendLocationsLayer.ts`, `friend-locations-realtime.ts`)

- **Realtime** (owner `friend-locations`, catalogue 28–29): `location:updated` → apply (payload shape-checked first, malformed ignored); `location:cleared` → remove; `realtime:reconnected` → fetch. Always, whether or not the layer is on.
- **Hydrate** (`syncKeys` then fetch): when the Friends layer turns on with a set-up identity, at bootstrap if it's on, when the identity completes, and on opening the Friends tab or a friend's detail.
- **Foreground:** 13a's reconnect already refetches.

## Staleness (`friend-location.ts`)

A friend's location is **stale** after `LOCATION_STALE_AFTER_MS` = 10 min (twice the 5 min stationary refresh). One 30 s clock (`useLocationClock`) drives every stale check and time-ago label.

## In the list and detail

- **Row** (20b): the location line.
- **Detail** (20c), when there's a location: the status pill, then a block:
  - coordinates to 5 decimals
  - `friends.detail.accuracy`: `±N` m (when present)
  - `friends.detail.altitude`: in the user's units (when present and non-zero)
  - `friends.detail.speed`: in the user's units above 0.5 m/s, else `friends.detail.stationary` (when present)
  - `friends.detail.heading`: `N°` (when present)
  - `friends.detail.battery`: `N%` with a charging or battery glyph (when present)

## On the map (`friend-locations-layer.ts`, `FriendLocationMarker.vue`)

Drawn while the **Friends** layer (`default:friends-locations`, configuration id `friends-locations`) is visible. 09's `drawableTemplates` gains it in this phase, so its row appears in the layers sheet.

**Marker** (the live plate from `lib/map-marker`):

- **Plate:** square shape, `MARKER_LIVE_PLATE_SIZE` (28 pt), filled by the avatar; without a picture, the initials (11 pt semibold) in the paint's ink on its plate colour.
- **Paint:** the accent marker paint (`markerPaint(primary, shape, dark)`, 09b) while fresh; the `default` category paint when stale.
- **Fresh:** a pulse behind the plate (a disc 1.6 × the plate in the ink colour, scaling 0.9 → 1.8 while fading 0.35 → 0 over the first 70 % of a 2.5 s loop) and a forest online dot (10 pt) on the plate's bottom-right edge with a 1.5 pt ring in the paint's ring colour.
- **Stale:** 80 % opacity, no pulse, no dot.
- **Order:** above the basemap and the place outline, below the selected-place pin (web `zIndex` 2).
- **Tap:** opens the friend's detail. The web's hover tooltip (name, "Updated/Last seen" + time ago, accuracy over 30 m as `friends.map.accuracy`, battery with a low-battery colour at ≤ 20 % not charging) becomes the marker's accessibility label and value on touch: name, `general.updated` or `general.lastSeen` with the time ago, then accuracy and battery when present.
- **Reduce Motion:** no pulse; positions jump to each sample instead of gliding.

**Motion** (`movement-interpolation.ts`, `marker-pace.ts`, `animation-scheduler.ts`). Port all three with their tests:

- A new sample (`updatedAt` advanced) builds a track from the currently drawn position to the sample: a tween of 200–1000 ms scaled to the jump (0 for a friend's first sample), Hermite-smoothed when both the previous and the new velocity are known and at least 0.5 m/s, else ease-out.
- After the tween, dead-reckon from the sample along its `speed` and `heading` for up to 30 s past arrival (`STALENESS_CAP_SEC`), then hold. Samples older than 30 s carry no velocity.
- Redraw a marker only once it has moved 0.5 screen px (`markerStep`), so the frame loop sleeps when nothing moves.
- A marker is rebuilt (new image) only when its name, picture, charging state, battery tenth, accuracy decile or `updatedAt` minute changes; position alone never rebuilds it.
- A friend dropped from the store loses its marker and track.

## Native design (20d)

- **Drawing (both):** one GeoJSON source `friend-locations-source-internal` and symbol layers, as 15d does for transit vehicles: `friend-locations-pulse-internal` (circle layer, radius and opacity driven by a timer only while a fresh marker is on screen and Reduce Motion is off) and `friend-locations-internal` (symbol, `icon-allow-overlap`, `icon-ignore-placement`), with one runtime image per friend (`friend-<handle>-<snapshot>`) rendered by 12's badge renderer extended to the square shape, an avatar fill and the online dot. Each frame step updates the feature's coordinates in the source. Re-added after every style reload.
- **Avatars:** fetched through each app's image cache (iOS 10's cache, Android Coil), rendered into the plate once loaded; the initials plate shows until then.
- **iOS detail block:** a `Grid` of two columns of `LabeledContent` in `.footnote`, values `.monospacedDigit()`; coordinates in a row with `mappin`.
- **Android detail block:** two-column `FlowRow` of label/value pairs in `bodySmall`.

## Acceptance checks (20d)

1. With the web sharing to the app's account, the friend's marker appears at the web's position within 2 s of a broadcast and glides between updates.
2. Stopping sharing on the web removes the marker at once (`location:cleared`); after 10 min without updates it turns grey and stops pulsing.
3. Turning the Friends layer off hides markers; turning it on hydrates.
4. A tampered blob (wrong signature or AAD) draws nothing.
5. Tapping a marker opens the friend's detail with the location block.
6. Reduce Motion: no pulse, no gliding.
7. Unit tests: ECIES v2 (web tests plus the cross-platform vectors), `isValidLocationData`, `isNewerSample`, `isLocationStale`, the fetch sweep with a newer push, `movement-interpolation`, `marker-pace` and `animation-scheduler` with the web's cases.

---

# Phase 20e · Sharing my location

## Share control (`LocationShareToggle.vue`, `ShareDurationMenu.vue`)

On each friend row (20b's sharing strip) and on the detail page's **Share my location** row (`friends.detail.shareMyLocation`):

- **Off:** the switch is off. Turning it on opens the duration choice (it doesn't turn on by itself).
- **Duration choice:** title `friends.sharing.title`, then, in order:

  | Choice | Key | Ends at (`shareExpiry`, the sharer's local time) |
  |---|---|---|
  | `1h` | `friends.sharing.duration.1h` | now + 1 h |
  | `4h` | `friends.sharing.duration.4h` | now + 4 h |
  | `tomorrow` | `friends.sharing.duration.tomorrow` | 09:00 tomorrow; before 04:00, 09:00 today |
  | `indefinite` | `friends.sharing.duration.indefinite` | never (`null`) |

- **On:** the switch is on; turning it off stops sharing at once (no confirmation).
- **Time left** (timed shares): beside the switch on the row, `friends.sharing.minutesLeft` / `hoursLeft` (`shareTimeLeft`: minutes rounded up below an hour, else hours rounded). Tapping it opens the duration choice to change it (`friends.sharing.change` as its accessibility label).
- **Detail status line:** `formatShareStatus`: `friends.sharing.untilTurnedOff`, or `friends.sharing.until` / `untilTomorrow` with the time in the user's clock format, `·` time left. Off: `friends.detail.sharingDisabled`. When on, the line opens the duration choice.
- **Friend on another server** and not sharing: the switch is disabled and `friends.remoteLocationUnavailable` shows instead of the time.
- **Saving:** a spinner beside the control; controls disable until the save ends.

**Saving** (`useLocationShare.ts`):

- Share: `POST /location/e2ee/config { friendHandle, enabled: true, expiresAt }` → `{ config }` (`expiresAt` ISO or null).
- Stop: `DELETE /location/e2ee/config/:friendHandle` → `{ deleted }`. The server also deletes the held location and sends the friend `location:cleared`.
- Then re-read the configs and broadcast at once (`refreshAndBroadcast`), and tell every open list and detail (`location-config:changed`).
- Errors: 400 (`errors.friends.invalidHandle`, `remoteLocationUnsupported`, `shareExpiryInPast`), 404 (`errors.notFound.user`). The detail shows `friends.detail.syncFailed` in a toast; the list logs only (see *Open questions* 5).
- A share past its `expiresAt` reads as off everywhere (`isShareActive`), and the server sweeps it within a minute.

## The broadcaster (`useE2eeLocationBroadcast.ts`)

One per app, independent of whether the Friends layer is drawn.

- **Activated** after sign-in once the identity is set up (`activate()`), deactivated on sign-out (stop, forget configs).
- **Configs:** `GET /location/e2ee/config` → `{ configs: [{ friendHandle, enabled, expiresAt }] }`, unexpired only. Re-read every 5 min (sharing can change on another device, which sends no event here), on `friendship:created` / `:removed` and on `realtime:reconnected` (owner `location-broadcast`, catalogue 22–23).
- **Runs** while activated, the identity is set up and at least one share is enabled. Starts the device location session; stops it when the last share ends or expires.
- **Recipients:** friends with an active share and both keys, whose `trustedKeys` aren't null.
- **Payload:** the latest fix as `LocationData`, with `battery` and `batteryCharging` from the device when available, encrypted per recipient (v2, binding timestamp = `sentAt` ISO, sent as `nonce`). `POST /location/e2ee/update { locations: [{ forFriendHandle, encryptedLocation, nonce }] }` (≤ 200 items, 60/min) → per-item `{ friendHandle, stored, reason? }`; a refused item is ignored until the next broadcast.
- **When** (`friend-location.ts`):
  - the first fix always
  - then not within 2 s of the last broadcast (`MIN_BROADCAST_INTERVAL_MS`)
  - when moved 3 m (`MIN_BROADCAST_DISTANCE_M`, haversine) or 5 min have passed (`STATIONARY_REFRESH_MS`)
  - a heartbeat every 60 s re-checks with the last fix, unless the fix is over 30 min old (`MAX_RESEND_FIX_AGE_MS`)
  - one broadcast in flight at a time
- **Failures:** back off `min(5 min, 2 s × 2^failures)` (`broadcastBackoffMs`); a success resets.
- **Encrypt failure for one friend** skips that friend only.

## Device location and background

The web keeps its watch running while the tab is hidden (`keepInBackground`), until the tab closes. The apps go further: with **Always** location, sharing keeps going after the app is closed, swiped away or terminated by the system, and after the phone restarts, for as long as a share is on. Without Always, it works while the app runs, as before.

### Permission

- **When In Use** first, asked in context the first time the user turns sharing on (14e's prompt and reason string). Denied: the switch turns back off and the platform's location-denied alert offers Settings (*Dependencies*).
- **Always**, through [18d](18d-location-recording.md)'s shared flow (`BackgroundLocationPermission.request(reason: .sharing)`), right after the first duration choice commits, when Always isn't held. The share is already saved by then, so the request never holds up sharing itself.
  - iOS shows its system prompt directly, with no sheet first. Android shows only Play's required disclosure first (`backgroundLocation.explainer.titleSharing`, `.leadSharing` and Continue). A user who turned on recording first isn't asked again, and the reverse.
  - Swiping the disclosure away (Android), or declining the system prompt, leaves the share on, running while the app runs. The sharing row and the detail's status line add `backgroundLocation.sharing.stopsWhenClosed`. Tapping it opens 18d's Settings sheet.
  - With Always held, the detail's status line adds `backgroundLocation.sharing.continuesWhenClosed`.
- **Losing Always later** (iOS's background reminder answered "Change to While Using", or a downgrade in Settings) drops back to while-the-app-runs at once, and the lines above change. Nothing re-asks by itself.

### What runs, by state

| | App on screen | App in the background or closed, Always held | App in the background, When In Use only |
|---|---|---|---|
| iOS | `CLLocationManager`, best accuracy, `distanceFilter` 3 m | the same manager, `allowsBackgroundLocationUpdates = true`, `pausesLocationUpdatesAutomatically = false`; moving: `kCLLocationAccuracyNearestTenMeters`, `distanceFilter` 10 m; still for 3 min (`CMMotionActivity` stationary, or no 10 m move): `kCLLocationAccuracyHundredMeters` (no GPS), back to ten metres on the next move or significant change. Plus visit and significant-change monitoring, for relaunch. `showsBackgroundLocationIndicator = false`. | as today: the session started on screen continues with `showsBackgroundLocationIndicator = true` until the app is terminated |
| Android | `BackgroundLocationService` (18d's shared `location` foreground service), fused `PRIORITY_HIGH_ACCURACY`, 3 m | the same service; moving: `PRIORITY_HIGH_ACCURACY`, interval 10 s, 10 m; `STILL` (activity transitions, when granted) or no 10 m move for 3 min: `PRIORITY_BALANCED_POWER_ACCURACY`, interval 60 s | the same service, started while visible; ends if the process dies |

The broadcaster's rules don't change (*The broadcaster*): a 3 m move or the 5 min stationary refresh, checked by the 60 s heartbeat. The background tiers only limit how precise and how often the fixes are. While still, a friend still sees a fresh marker every 5 min.

### Surviving close and restart

The broadcaster needs its share configs without UI. Keep the last `GET /location/e2ee/config` answer in the account `documents` row `location-broadcast:configs` (handles and `expiresAt` only, which the server holds in the clear anyway), and drop expired ones on read. With the cached friends (20b), the pins (20c) and the seed from the secure store, a background start can encrypt and send. All of that is readable once the phone has been unlocked once since boot.

- **iOS:**
  - Visit and significant-change monitoring run while any share is on and Always is held. Both relaunch a terminated app.
  - In `application(_:didFinishLaunchingWithOptions:)`, before returning, on every launch including a background one: read the cached configs. If a share is active and Always is held, recreate the `CLServiceSession(authorization: .always)`, the sharing `CLLocationManager` and the monitoring, and start the broadcaster.
  - The configs are re-read from the server on the next broadcast, as on any start.
  - After a force quit, the next significant change or visit is expected to relaunch the app (18d's device checklist covers it).
- **Android:**
  - The service is `START_STICKY` while any share is on and background location is held.
  - The 18d boot receiver (`RECEIVE_BOOT_COMPLETED`, `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`) starts it when the cached configs have an active share. Two exemptions make this allowed:
    - `BOOT_COMPLETED` is an exemption from Android 12's background-start ban.
    - `ACCESS_BACKGROUND_LOCATION` exempts a `location` service from Android 14's while-in-use check.
    - `location` isn't one of the types Android 15 bars from `BOOT_COMPLETED`.
  - `android:stopWithTask="false"`, so swiping the app out of Recents keeps sharing.
  - Without background location, the service is `START_NOT_STICKY` and isn't started on boot, as before.
- **Ending:** the last share ends or expires; the user stops it; sign-out; or Always is lost and the app isn't running. Then stop location, unregister the monitoring (iOS) or stop the service (Android), and clear `location-broadcast:configs` when no share is left.
- **Expiry while closed:** a timed share expires on the server whether or not the phone is awake. Each background broadcast drops expired configs first, and the server refuses updates for a share that's gone. Nothing needs to wake the phone at the expiry time.

### Seeing and stopping it

- **Android:** the notification (18d's channel `background-location`) is up for as long as the service runs: `backgroundLocation.notification.sharing` with `{n}` friends, or `.both` while recording too. It has a **Stop sharing** action (`friends.sharing.stopAll`, new) that stops sharing with everyone (`DELETE /location/e2ee/config/:friendHandle` for each). Tapping it opens Lookout.
- **iOS:** the status-bar location arrow, as Find My. In the app:
  - The Friends tab shows, while any share is on, a footer row `friends.sharing.activeCount` ("Sharing with {n} friends") with **Stop sharing** (`friends.sharing.stopAll`, destructive, no confirmation, as turning one switch off has none).
  - The same action is in the Lookout toolbar menu.
- **Both:** Settings → Behavior → Location history's *Background location* row (18d) lists "Sharing with {n} friends" under what uses it.

### Battery

| State | Target (attributed to the app) |
|---|---|
| Sharing, moving, in the background | ≤ 3 % per hour |
| Sharing, still, in the background | ≤ 0.5 % per hour (no GPS) |
| On screen | as guidance's foreground rules: rendering dominates |

11's Battery saver, iOS Low Power Mode and Android Battery Saver keep sharing on, but cap the background tier at the still row's settings while moving too (Wi-Fi and cell fixes, about 100 m). The friend sees the larger accuracy.

### Sharing with guidance and recording

- **One location pipeline:** 14e's guidance session, 18d's recorder and this broadcaster each hold their own request on the shared platform location service. The broadcaster takes every fix delivered to any of them, so guidance or a recorded route feeds sharing at no extra cost. This decides 22's open item.
- **One service on Android:** `BackgroundLocationService` carries both reasons, sharing and recording, with one notification. Guidance keeps its own `GuidanceService` and navigation notification (14e). While both run, the sharing notification is hidden and guidance's notification is the one shown.
- **Battery** in the table above is for sharing alone; with guidance running, guidance's accuracy rules win.

## Native design (20e)

### iOS (after Find My's "Share My Location")

- The sharing row: `mappin` (tint when on), `friends.locationSharing`, then the time-left as a plain `Button` in `.footnote` secondary and a trailing `Toggle`. Without Always, `backgroundLocation.sharing.stopsWhenClosed` as a `.footnote` secondary line under the title.
- **Stop sharing:** a footer `Section` with `friends.sharing.activeCount` and a destructive `Button`, plus the same item in the toolbar `Menu`.
- The duration choice is a `.confirmationDialog` titled `friends.sharing.title` with the four choices, as Find My offers "Share for One Hour / Until End of Day / Indefinitely". The Toggle is bound so that turning it on presents the dialog and only a choice commits. HIG: [Action sheets](https://developer.apple.com/design/human-interface-guidelines/action-sheets), [Toggles](https://developer.apple.com/design/human-interface-guidelines/toggles).
- Detail: the status line under the row title is a `Menu` with the four choices and a `chevron.down`.

### Android (after Google Maps' location sharing)

- The sharing row: a `ListItem` with leading `location_on` (primary when on), headline `friends.locationSharing`, trailing the time-left `TextButton` and a `Switch`.
- The duration choice is a `DropdownMenu` anchored to the switch, header `friends.sharing.title` as a disabled label item, each choice with a leading icon (`schedule`, `schedule`, `wb_twilight`, `all_inclusive`), as the web does. M3: [Menus](https://m3.material.io/components/menus/overview), [Switch](https://m3.material.io/components/switch/overview).
- Notification: 18d's `background-location` channel (low importance, `location_on` small icon) with the Stop sharing action.
- **Stop sharing** for everyone (iOS footer and menu): a destructive `TextButton` at the end of the Friends list on Android too, so both apps have it in Lookout.

## Acceptance checks (20e)

1. Turning sharing on for a web friend offers four choices; "For 1 hour" shows "60 min left" and the web shows the app user's marker.
2. Walking 3 m sends an update; standing still sends one every 5 min; the web's marker follows.
3. With the app in the background (screen locked), the web keeps getting updates. Android shows the notification. iOS shows the location arrow (Always) or the blue indicator (When In Use only). Ending the last share removes them.
4. Turning sharing off removes the marker on the web at once.
5. A timed share ends by itself: the switch turns off within a minute of expiry and the web's marker disappears.
6. Sharing with a friend on another server is disabled with "Not available with friends on other servers yet".
7. Airplane mode: broadcasts back off and resume after reconnecting.
8. Unit tests: `share-duration` (`shareExpiry` across 04:00, `shareTimeLeft` rounding, `formatShareStatus`), `broadcastBackoffMs`, the broadcast gate (interval, distance, stationary, heartbeat age) with the web's `useE2eeLocationBroadcast.test.ts` cases, `isShareActive`.
9. **Always flow.** The first share on a device that already has When In Use shows iOS's "Change to Always Allow" prompt directly, or on Android 18d's sharing disclosure and then the location page. On a device where recording already got Always, nothing is asked. Declining (or swiping the Android disclosure away) keeps the share on and shows "Stops when Parchment is closed".
10. **Closed (iOS simulator).** With Always and a share on, `xcrun simctl terminate` the app and play a GPX route: the app relaunches in the background and the web's marker follows. With When In Use only, the marker goes stale after 10 min.
11. **Swiped away (Android).** With background location and a share on, swipe the app out of Recents: the notification stays and the web's marker follows.
12. **Restart (Android emulator).** `adb reboot` with a share on: after unlock, the service starts from the boot receiver and the web's marker updates without opening the app. With an expired share, nothing starts.
13. **Stop sharing.** The notification's Stop sharing (Android) or Lookout's Stop sharing (both) ends every share; the web's markers disappear at once and the background location stops.
14. **Battery tiers.** Standing still in the background switches to the no-GPS tier (`dumpsys location` shows balanced priority; iOS hundred-metre accuracy), and the web still gets an update every 5 min.
15. **Device checklist:** an afternoon sharing with the app closed on an iPhone and a Pixel stays within *Battery*; a phone restarted mid-share resumes after unlock; iOS after a force quit resumes on the next significant move.

---

# Phase 20f · Vehicles

## Data (`vehicles.store.ts`, `vehicles.service.ts`)

`UserVehicle` (mirror `server/src/types/vehicle.types.ts`, narrowed as `types/trip.types.ts` does):

`{ id, type: car | truck | moped | bike | e-bike | scooter | e-scooter, energyType: gas | diesel | electric | hybrid | null, name: string | null, isActive, lastKnownLocation: { lat, lng } | null, locationSource: manual | inferred | tracker, locationUpdatedAt, createdAt, updatedAt }` (dates ISO strings).

| Call | Auth | Notes |
|---|---|---|
| `GET /vehicles/` → `{ vehicles }` | session | At bootstrap (13a's order), on foreground (13a's catch-up for entities without events), on pull-to-refresh |
| `POST /vehicles/ { type, energyType?, name? }` → `{ vehicle }` | session | The first vehicle of its routing mode is made active by the server; the store deactivates other same-mode vehicles locally |
| `PATCH /vehicles/:id { type?, energyType?, name? }` (null clears) → `{ vehicle }` | session | 404 `errors.vehicle.notFound` |
| `DELETE /vehicles/:id` → 204 | session | Then refetch: deleting the active one promotes another |
| `POST /vehicles/:id/activate` → `{ vehicle }` | session | Deactivates the others of its mode; then refetch |
| `PUT /vehicles/:id/location { lat, lng, source? }` → `{ vehicle }` | session | The apps send `manual` only, as the web does |

- **Routing mode** (`VEHICLE_ROUTING_MODE`): car, truck, moped → driving; bike, e-bike, scooter, e-scooter → biking. One active vehicle per mode.
- **Stored:** account `documents` `vehicles` (13a), replaced each fetch, so a cold or offline start has them. A fetch failure that is a quiet network error keeps the cache silently; any other sets `error`.
- **Staleness** (`getLocationStaleness`, from `locationUpdatedAt`): `unknown` without it; `fresh` < 2 h; `aging` < 24 h; `stale` < 7 days; else `very-stale`. "Fresh" in lists means fresh or aging.
- **Display name** (`vehicleDisplayName`): `name`, else the type label `settings.vehicles.types.<type>`.
- **14d** reads `activeVehicles` with a location for `availableVehicles`.

## Settings → Navigation → Vehicles (`VehicleSettingsSection.vue`)

A section in 11's Navigation page, anchor `#vehicles`:

- **Header:** `settings.vehicles.title`, description `settings.vehicles.description`, action **Add vehicle** (`settings.vehicles.add`).
- **Empty:** `settings.vehicles.empty`.
- **Rows,** driving vehicles first, then biking (stable within each):
  - icon for the type (`getVehicleIcon`, *Copy and icons*)
  - title: `name`, else the type label
  - description: with a name, `type label · location`; without, the location alone. Location: `settings.vehicles.location.notSet`, `.set` (no time) or `.updated` with `{time}` from `settings.vehicles.time.justNow` / `minutesAgo` / `hoursAgo` / `daysAgo`
  - badge `settings.vehicles.active` on the active ones
  - **More** (`settings.vehicles.actions.more`): **Set as active** (`.setActive`, when inactive), **Set location on map** (`.setLocation`), **Edit** (`.edit`), **Delete** (`.delete`, destructive, no confirmation on the web; see *Open questions* 8)
- **Add / Edit:** title `settings.vehicles.dialog.addTitle` / `editTitle`, description `addDescription` / `editDescription`:
  - **Name** (`settings.vehicles.form.name`, placeholder `.namePlaceholder`), optional
  - **Type** (`.type`): the seven types in the order above, default `car`
  - **Fuel type** (`.fuelType`, placeholder `.fuelTypePlaceholder`): gas, diesel, electric, hybrid (`settings.vehicles.energyTypes.*`); shown only for car, truck and moped, and cleared for the others
  - `general.cancel` and `general.add` / `general.save` (disabled while saving)
- 11's settings search index gains the section's title and description.

## Setting a location on the map (`useVehicleLocationPicker.ts`, `VehicleLocationPickerBanner.vue`)

Started from Settings, the Trackers tab (20g) or tracker detail (20g):

1. Cancel any pick in progress. Remember where to return.
2. **From a sheet view** (Lookout, tracker detail): drop the content sheet to its lowest detent, keeping the route. **From Settings:** close Settings to the map.
3. Show the banner at the top of the map: a pin icon, "Tap to set location for **{name}**" (new key, *Dependencies*), and a cancel button (`general.cancel`).
4. The next map tap is captured (it doesn't open a POI): `PUT …/location` with the tapped point and `manual`. On success, restore: the sheet returns to its previous detent, or Settings reopens at `#vehicles`.
5. **Cancel** restores the same way without saving.
6. **Failure:** the apps keep the pick open and show the server's `message` in the error toast (the web leaves the pick open silently; *Open questions* 9).

## The map's long-press menu (behaviour for the Map context menu feature)

When the user has vehicles: one vehicle → "Set {name} location here"; several → "Set vehicle location here" with a submenu of display names. Choosing sets the pressed point (`manual`). Both strings need keys (*Dependencies*).

## Native design (20f)

### iOS

- Section: a `Form` section with a header `Button` "Add vehicle" (`plus`). Rows: `Label` with the type symbol, title and `.footnote` secondary description, an "Active" capsule badge, actions in a trailing `Menu` (`ellipsis.circle`) and `.swipeActions` (Delete, destructive). HIG: [Settings](https://developer.apple.com/design/human-interface-guidelines/settings).
- Add/Edit: a `.sheet` with a `Form`: `TextField`, `Picker` (`.menu`) for Type and Fuel type; Cancel / Add or Save in the toolbar.
- Banner: a glass capsule (`.glassEffect()`) under the status bar with `mappin`, the text and a close button; slides down on start (`.move(edge: .top)` with the default spring), up on end.

### Android

- Section: 11's `SettingsSection` with an `OutlinedButton` "Add vehicle" (`add`); rows are `ListItem`s with leading type icon, a `secondaryContainer` "Active" badge, trailing `more_vert` menu.
- Add/Edit: an `AlertDialog` with an `OutlinedTextField` and two exposed dropdown menus.
- Banner: an elevated `Surface` (`surfaceContainerHigh`, `extraLarge` shape) at the top with `location_on`, text and a close `IconButton`, sliding in with the standard motion (00c).

## Acceptance checks (20f)

1. Adding a first car makes it active; adding a second car leaves the first active; "Set as active" swaps.
2. Fuel type shows only for car, truck and moped.
3. Deleting the active car promotes the other.
4. Set location on map from Settings closes Settings, shows the banner, a tap saves and Settings reopens at Vehicles with "Updated just now".
5. Cancel restores without saving.
6. An offline cold start lists the cached vehicles; 14d sends located active vehicles.
7. Unit tests: `getRoutingMode`, `vehicleDisplayName`, `getLocationStaleness` boundaries, the local same-mode deactivation, the picker's restore rules (the web's `useVehicleLocationPicker.test.ts` and `vehicles.store.test.ts` cases).

---

# Phase 20g · Trackers

## Trackers tab (`VehicleList.vue`, `VehicleListRow.vue`)

- **Empty** (not loading, no vehicles): a pin icon, "No trackers yet. Add vehicles in settings to track their locations on the map." and **Add vehicles** (gear icon) → Settings → Navigation `#vehicles`. Both new keys.
- **Located** vehicles first (`lastKnownLocation` set), then, under a "No location" header (new key; shown only when both groups exist), the rest. Server order within each.
- **Row:**
  - a 40 pt disc with the type icon: filled with the foreground colour (icon in the background colour) when located, muted when not
  - title: display name (muted when not located)
  - located: second line `type label` (· fuel type label when set), third line a dot (forest when fresh or aging, else muted) and the location label: `settings.vehicles.location.set` without a time, else `.updated` with the `settings.vehicles.time.*` value
  - not located: a crossed-out pin and "No location set" (new key)
  - **Tap:** tracker detail
  - **More** (`general.more`): **Show on map** (located only, new key) flies to z15; **Set location** (new key) starts the picker from this sheet; **Set as active** (`settings.vehicles.actions.setActive`, inactive only); then **Manage vehicles** (new key) → Settings `#vehicles`

## Tracker detail (`VehicleDetail.vue`)

- **Load:** from the store; fly to the vehicle at z15 when located. If the id isn't in the store (after the store has loaded), go to `/lookout` (see *Open questions* 10).
- **Hero:** an 80 pt disc with the type icon, filled when fresh or aging, muted otherwise; display name; the type label under it when the vehicle has a name.
- **Status pill:** located: "Updated" (`general.updated`, fresh or aging, forest) or `general.lastSeen` (amber), `·` time ago (`formatTimeAgo`, never absolute). Not located: a crossed-out pin and "No location set".
- **Actions:** **Directions** (`directions.title`, primary; disabled without a location) → 14's directions to the vehicle's point, named with the display name (`placeType` `vehicle`). **Set location** (new key) → the picker from this sheet.
- **Details:** Type (`general.type`) → type label; Fuel (new key) → fuel label, when set; Status (new key) → "Active" (`settings.vehicles.active`) or "Inactive" (new key); Source (new key) → its label (new keys), only when not `manual`.
- **Manage vehicles** (new key) → Settings `#vehicles`.

## On the map (`tracker-locations-layer.ts`, `TrackerMarker.vue`)

Drawn while the **Trackers** layer (`default:trackers-locations`, configuration id `trackers-locations`) is visible; 09's `drawableTemplates` gains it here.

- **Which:** active vehicles with a location (`activeVehicles`), as the web does (see *Open questions* 11).
- **Marker:** a disc live plate (28 pt) with the type icon. Fresh or aging: accent paint; `fresh` (< 2 h) also pulses. Stale or very stale: the `default` category paint at 80 % opacity, no pulse. Unknown age: accent, no pulse.
- **Tap:** tracker detail. Accessibility: name, then `general.updated` or `general.lastSeen` and the time ago.
- **Drawing:** like 20d: a source `tracker-locations-source-internal`, a pulse circle layer and a symbol layer with one image per vehicle (type, paint, staleness). Updated when the store changes; re-added after style reloads. No motion.

## Native design (20g)

### iOS

- Rows as 20b's: inset grouped, the disc as a 40 pt `Circle` with the SF Symbol in it; actions in `.contextMenu` and a trailing `Menu`. The "No location" header is a plain section header.
- Detail: Find My's item card layout as in 20c, the details as `LabeledContent` rows in an inset section, Manage vehicles as a plain row with `gearshape`.

### Android

- Rows: `ListItem`s with a 40 dp `Surface` disc (`inverseSurface` / `inverseOnSurface` when located, `surfaceVariant` when not) and a `more_vert` menu.
- Detail: as 20c's, details as `ListItem`s with trailing values.

## Acceptance checks (20g)

1. With one located and one unlocated vehicle, the tab shows two groups and the "No location" header; with only one kind, no header.
2. Show on map flies to the vehicle; the marker pulses when updated in the last 2 h and is grey after 7 days.
3. Set location from the tab drops the sheet, a tap saves, the sheet comes back and the row reads "Updated just now".
4. Detail → Directions plans to the vehicle; with no location the button is disabled.
5. Turning the Trackers layer off hides the markers; inactive vehicles never show.

---

## iOS build notes

- **Files:** `views/lookout/LookoutView`, `views/friends/FriendDetailView`, `views/vehicles/VehicleDetailView`; `components/friends/` (`FriendRow`, `ShareLocationRow`, `AddFriendSheet`, `FriendTrust` with the unreadable-pins section and the remove confirmation, `FriendSecurityView`); `components/vehicles/` (`VehicleSettingsSection` with the editor and shared actions, `TrackerList`); `components/map/FriendMarkers` and `TrackerMarkers`; `stores/friends/` (`FriendsStore`, `FriendKeyPinsStore`, `FriendLocationsStore`, `LocationSharingStore`, `FriendsLayer`), `stores/vehicles/VehiclesStore`; `services/friends/` (`FriendsService`, `LocationShareService`, `LocationBroadcaster`), `services/vehicles/VehiclesService`; `lib/friends/` (`LocationData`, `FriendLocation`, `ShareDuration`, `HandleInput`, `LocationFacts`), `lib/vehicles/Vehicles`, `lib/map/motion/MovementInterpolation` (with `MarkerPace`).
- **Markers are annotation views, not a shape source.** Friend and tracker plates are `MLNAnnotationView`s the engine moves with the camera. A friend's coordinate changes only when `markerStep` says it drifted half a pixel along its glide or dead reckoning, and the loop sleeps for the time `markerStep` returns, so nothing runs per frame while markers are still. The pulse is a Core Animation loop on the view's layer. This replaces *Native design (20d)*'s source, pulse layer and runtime images; `animation-scheduler.ts` isn't ported. Plates draw above every style layer, including the selected-place pin.
- **MapCanvas:** one coordinator property (`FriendMarkers`), its `view(for:)` in the annotation delegate, `attach` after street view's, and `tap` at the top of the tap handler. Trackers ride on the same object.
- **Schema:** account migration `v3` adds `friends` and `friend_invitations` (22's SQL). Pins moved from 13g's `parchment-friend-pins` setting to the `friends:pins` document; an existing setting is read and removed on the next write.
- **No dialogs:** Lookout doesn't present setup or restore on open (*Open questions* 2); the set-up states carry the buttons. A refused location permission leaves the switch off with an inline line and Open Settings. Always is asked once, after the first share saves, with no sheet. "Stops when Parchment is closed" shows once, under Stop sharing, rather than on every row; on the detail page it sits under the status line, in orange, and opens Settings.
- **Picking a vehicle's location:** a view can't set the content sheet's detent, so the pick shows as a row at the top of the tracker page (or the Trackers tab) with Cancel, and the sheet stays where it was. From Settings, Settings closes to the tracker page and reopens at Vehicles afterwards.
- **Upgrade banner:** without `social:read`, a `ContentUnavailableView` with no button, since the apps have no billing yet.
- **Background launch:** `LocationSharingStore.open` restarts the broadcaster from `location-broadcast:configs` whenever the account opens, background launches included. As in 18d, a relaunch from a location event depends on the account opening without a scene (device checklist).
- **Not built:** guidance and recording feeding the broadcaster (it runs its own manager), the vehicle item in the long-press menu (10d's feature), and the web's use of the new `lookout.*` tracker strings.
- **Not run live:** signed-in flows can't be exercised through a no-auth proxy. Screens were shot with `--friends-fixture` (friends, invitations, locations, shares, pins and vehicles from `FriendsFixture` and `VehiclesFixture`) and `--session-token` against an unreachable server. Crypto, pins, durations, the broadcast gate, motion, vehicles and the People layer are covered by `FriendCryptoTests`, `FriendsTests`, `VehiclesTests` and the identity vectors. Acceptance checks that need a second account, the web, a GPX route or a device are open.

## Android build notes

- **Files:** `views/lookout/Lookout`, `views/friends/FriendDetail` (Security as a `PanelSwitch` panel with predictive back), `views/vehicles/VehicleDetail`; `components/friends/` (`FriendRows`, `ShareLocationRow` with `ShareActions`, `AddFriendSheet`, `FriendInvitationList`, `FriendNotices` with the unreadable-pins, keys-changed, location-denied and E2EE cards, the remove confirmation and the sharing footer, `FriendSecurity`); `components/vehicles/` (`TrackerList`, `VehicleSettingsSection` with its editor, `VehiclePickBanner`); `components/map/markers/` (`FriendMarkers`, `TrackerMarkers`, `LivePulse`); `stores/friends/` (`FriendsStore`, `FriendKeyPinsStore`, `FriendLocationsStore`, `LocationSharingStore`), `stores/vehicles/VehiclesStore`; `services/friends/` (`FriendsService`, `LocationShareService`, `LocationBroadcaster`), `services/vehicles/VehiclesService`; `lib/friends/` (`LocationData`, `FriendLocation`, `ShareDuration`, `HandleInput`, `LocationFacts`), `lib/vehicles/Vehicles`, `lib/map/motion/MovementInterpolation` (with `MarkerPace`).
- **Markers are Compose views over the map, not a style source.** Each plate is placed by `screenLocation` in a layout-phase `offset`, so the camera moves it without recomposition. Its coordinate changes only when a sample arrives: the glide and up to 30 s of dead reckoning step only when `MarkerPace` says it drifted half a pixel, then the loop sleeps. Plates draw above every style layer. The pulse is a draw-phase animation, off with Reduce Motion.
- **One service:** `BackgroundLocationService` carries recording and sharing, with one notification (`.recording`, `.sharing` or `.both`), Pause and **Stop sharing** actions, and tiers from the broadcaster (on screen: high accuracy 3 m; moving: high 10 s / 10 m; still for 3 min or Battery Saver: balanced 60 s). It's `START_STICKY` with background location; a sticky restart or boot (`RecordingReceiver`) calls `LocationSharingStore.resumeInBackground()`, which shares from the cached `location-broadcast:configs`. Guidance doesn't feed the broadcaster yet.
- **Permission order:** with location already allowed, a duration choice saves the share at once, then 18d's flow asks for background location (Play's disclosure first) if it was never asked. Without location, the flow runs first and the share saves once it ends; a refusal leaves the switch off with an inline card and Open Settings. No setup or restore dialog opens on its own; the set-up states carry the buttons.
- **"Stops when Parchment is closed"** shows once, under Stop sharing, and on the friend page under the share row; it opens the app's Settings page.
- **Picking a vehicle's location:** the sheet lowers to half, a banner at the top of the map has Cancel, and the next map tap saves. From Settings, the pick opens the tracker page and returns to Settings → Navigation → Vehicles afterwards.
- **Upgrade banner:** without `social:read`, an empty state with no button, as the apps have no billing yet.
- **Not run live:** signed-in flows can't be exercised through a no-auth proxy. Screens were checked on emulator-5554 with `--ez friends-fixture true` (friends, invitations, positions, shares, pins and vehicles from `views/debug/FriendsFixture`) against an unreachable server. Crypto, durations, the broadcast gate, motion, vehicles and the People layer are covered by `FriendCryptoTest`, `FriendsTest`, `VehiclesTest`, `CanvasRenderTest` and the identity vectors. Checks needing a second account, the web, a reboot with a live share or a device remain open.

## Copy and icons

All keys exist in `en-US.json` and `es-ES.json` unless marked **new** (add them first, *Dependencies*) or **es missing**.

| Key | English |
|---|---|
| `lookout.title` **new** | Lookout (`palette.commands.goto.pages.lookout` stays for the palette) |
| `lookout.tabs.friends` / `.trackers` / `.invitations` **new** | Friends / Trackers / Invitations |
| `friends.addFriend`, `.addFirstFriend`, `.removeFriend`, `.sendInvite`, `.accept`, `.decline`, `.cancel`, `.done`, `.locationSharing`, `.remoteLocationUnavailable` | Add friend / Add your first friend / Remove friend / Send invite / Accept / Decline / Cancel / Done / Location sharing / Not available with friends on other servers yet |
| `friends.empty.title` / `.setupRequired` | No friends yet / Set up a handle so friends can find you |
| `friends.identity.setupButton` / `.restoreIdentity` / `.restoreIdentityDescription` / `.setupInvitations` | Set up identity / Restore identity / Restore your handle on this device to see your friends / Set up your identity to see invitations. |
| `friends.invitations.incoming` / `.outgoing` / `.noIncoming` / `.noOutgoing` / `.noPending` | Incoming / Outgoing / No incoming invitations / No outgoing invitations / No pending invitations |
| `friends.addDialog.*` | title, description, handleLabel, formatHint, userNotFound, lookupFailed, sendFailed, invitationSent |
| `friends.e2ee.title` / `.description` | End-to-end encrypted / Your location is encrypted on your device. Only the friends you choose can decrypt it. |
| `friends.map.accuracy` | ±{meters}m |
| `friends.detail.*` | recentlySeen, lastSeen, directions (**es missing**), removeTitle (**es missing**), removeFriend, removeConfirmation, syncKeys, syncingKeys, keysSynced, syncFailed, shareMyLocation, sharingDisabled, accuracy, altitude, speed, stationary, heading, battery, security, safetyNumber, safetyNumberDescription, verified, markVerified, encryptionKey, signingKey, keyChangedTitle, keyChangedDescription, trustNewKeys, keysTrusted |
| `friends.sharing.*` | title, duration.1h / 4h / tomorrow / indefinite, minutesLeft, hoursLeft, until, untilTomorrow, untilTurnedOff, change |
| `general.updated`, `general.lastSeen`, `general.timeAgo.*`, `general.more`, `general.remove`, `general.cancel`, `general.add`, `general.save`, `general.search`, `general.loading`, `general.type` | |
| `subscription.upgradeBanner.title` / `.description`, `settings.billing.plan.basic`, `settings.billing.upgradeToBasic` | Upgrade to {tier} / This feature requires a {tier} subscription. / Basic / Upgrade to Basic |
| `settings.vehicles.*` | title, description, empty, add, active, actions.*, location.*, time.*, dialog.*, form.*, types.*, energyTypes.* |
| `directions.title` | Directions |
| **new** for 20f/20g (now hard-coded English) | "Tap to set location for {name}", "No trackers yet. Add vehicles in settings to track their locations on the map.", "Add vehicles", "No location", "No location set", "Show on map" (or reuse `friends.detail.showOnMap`), "Set location", "Manage vehicles", "Fuel", "Status", "Inactive", "Source", source labels (manual, inferred, tracker), "Set {name} location here", "Set vehicle location here" |
| **new** for 20e | `friends.sharing.stopAll` ("Stop sharing"), `friends.sharing.activeCount` ("Sharing with {n} friend \| Sharing with {n} friends"), and the location-denied message. The notification, Android disclosure and "Stops when Parchment is closed" strings are 18d's `backgroundLocation.*`. |

**Icons:**

| Use | Web (Lucide) | iOS | Android |
|---|---|---|---|
| Dashboard tile | `Telescope` | `binoculars` | `radar` |
| Add friend | `UserPlus` | `person.badge.plus` | `person_add` |
| Friends empty / set up | `Users` | `person.2` | `group` |
| Invitations empty | `Inbox` | `tray` | `inbox` |
| E2EE | `Shield` | `lock.shield` | `shield` |
| Keys changed | `ShieldAlert` | `exclamationmark.shield` | `gpp_maybe` |
| Verified | `ShieldCheck` | `checkmark.shield` | `verified_user` |
| Sync keys | `RefreshCw` | `arrow.triangle.2.circlepath` | `sync` |
| Remove | `UserMinus` / `Trash` | `person.badge.minus` | `person_remove` |
| Location sharing | `MapPin` | `mappin` | `location_on` |
| Battery / charging | `Battery` / `BatteryCharging` | `battery.100` / `battery.100.bolt` | `battery_full` / `battery_charging_full` |
| Directions | `ArrowRight` | `arrow.triangle.turn.up.right.diamond` | `directions` |
| Set location | `Crosshair` | `scope` | `my_location` |
| Show on map | `Navigation` | `location` | `near_me` |
| Set as active | `Check` | `checkmark` | `check` |
| Manage vehicles | `Settings` | `gearshape` | `settings` |
| No location | `MapPinOff` | `mappin.slash` | `location_off` |
| Vehicle types (`getVehicleIcon`) | car, truck, moped, bike, e-bike, scooter, e-scooter as `travel-mode-icons.ts` | the same Lucide glyphs through 09a's `LucideIcon`, so map plates and rows match the web | same |

## Data summary

### Endpoints

| Call | Auth | Phase |
|---|---|---|
| `GET /friends` | `social:read` | 20b |
| `GET /friends/invitations?direction=incoming\|outgoing` | `social:read` | 20b |
| `POST /friends/invite` | `social:write`, 20 per hour | 20b |
| `POST /friends/invitations/:id/accept` / `reject` | `social:write` | 20b |
| `DELETE /friends/invitations/:id` | `social:write` | 20b |
| `DELETE /friends/:handle` (+ `revoke_*`) | `social:write` | 20b |
| `GET /friends/resolve/:handle` | `social:read`, 30 per window | 20b |
| `POST /friends/sync-keys` | `social:write` | 20b–20d |
| `GET` / `POST /location/e2ee/config`, `DELETE /location/e2ee/config/:friendHandle` | `location:sharing` | 20e |
| `POST /location/e2ee/update` | `location:sharing`, 60 per min, ≤ 200 items | 20e |
| `GET /location/e2ee/friends` | `location:sharing` | 20d |
| `/vehicles/*` (six routes, 20f) | session | 20f–20g |
| `GET /library/layers/defaults` (Friends and Trackers templates) | 09 | 20d, 20g |
| Realtime 22–29 (`friendship:*`, `friend-invitation:*`, `user:profile-updated`, `location:updated`, `location:cleared`) | socket (13a) | 20b, 20d, 20e |

Errors are `{ message }`, localised by `Accept-Language`. The server keeps a shared location for 24 h after its last update, then clears it and sends `location:cleared`.

### Stored state

| What | Where | Lifetime |
|---|---|---|
| Friends (no keys), invitations | account tables | replaced each fetch; sign-out |
| Friend key pins | account `documents` `friends:pins`, sealed under the personal key | until sign-out |
| Vehicles | account `documents` `vehicles` | replaced each fetch; sign-out |
| Active share configs (handles, `expiresAt`), for starting the broadcaster in the background | account `documents` `location-broadcast:configs` | replaced each config read; cleared when no share is left; sign-out |
| Friends' decrypted locations, resolved handles, the broadcaster's state | memory | session |
| Layer visibility for Friends and Trackers | 09's device-local visibility maps | device |

## Engine dependency

**None is required.** Friend and tracker markers are flat plates drawn with GeoJSON sources, symbol and circle layers and runtime images, which both forks already support (12, 15d).

Related, not needed here:

- **14f part 10's 3D vehicle puck** is the B9 work in [04](04-basemap-engine.md): app-side 3D layers as shared C++ custom layers, designed to be reusable. Lookout doesn't use it. A tracker could one day be drawn as its type's model when zoomed in (car, truck, bike from `vehicle-models.ts`), but the web doesn't, so that's an open question (12), not scope.
- The pulse animates a circle layer's paint on a timer. If that proves costly in either fork, a fork-side "pulse" paint transition would belong in the fork and its `FORK.md`, not the app.

## Dependencies (outside the apps)

1. **Web i18n** (both locales, used by the web in the same change):
   - New `lookout.title`, `lookout.tabs.friends`, `.trackers`, `.invitations`; use them in `Lookout.vue` and `DashboardHome.vue`.
   - New keys for every hard-coded string in `VehicleList.vue`, `VehicleListRow.vue`, `VehicleDetail.vue`, `VehicleLocationPickerBanner.vue` and the vehicle items in `ContextMenu.vue` (the **new** rows in *Copy*). The banner's web copy says "Click"; use one key whose English fits touch and pointer ("Tap or click…", or a pointer-specific pair; settle in review).
   - Replace `VEHICLE_TYPE_LABELS` (English constants) with `settings.vehicles.types.*` everywhere, and show `energyType` through `settings.vehicles.energyTypes.*` instead of capitalising the raw value.
   - Spanish for `friends.detail.directions` and `friends.detail.removeTitle`.
   - New keys for 20e's Android notification and the location-denied message.
   - The fallback English errors in `friends.service.ts` and `friends.store.ts` ("Failed to send invitation", "You must set up your identity first"…) get keys.
2. **Cross-platform ECIES vectors:** already exist: `friend-share-v2` in `web/src/test/fixtures/identity/vectors.json`, which the web's suite runs. The apps remove their skip for it (see [22](22-friends.md)), and the account tables' SQL is in 22.
3. **iOS project:** `UIBackgroundModes` `location`; the When In Use reason already used by Directions covers foreground sharing; `NSLocationAlwaysAndWhenInUseUsageDescription` from 18d's `systemPermissions.locationAlways`, which names sharing.
4. **Android manifest:** `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS` (Android 13+), `ACCESS_BACKGROUND_LOCATION` and `RECEIVE_BOOT_COMPLETED` (18d), and 18d's `BackgroundLocationService` with `foregroundServiceType="location"`, `stopWithTask="false"`, and the boot receiver.
5. **09:** add `default:friends-locations` (20d) and `default:trackers-locations` (20g) to `drawableTemplates`.
6. **12's badge renderer:** extend to the square shape, an image fill (avatar), the online-dot badge and the muted state.
7. **Docs:** `parchment-docs` gets a native Lookout page when 20 ships.
8. **Store review:** 18d's App Store notes and Play background-location declaration name sharing as one of the two uses, with a share shown in the review video.

## Screenshots

Phone portrait. Web references at 390 × 844 with the same account (Basic or admin via `bun run dev:sign-in`), with a second web account as the friend. Apps open with `--url <path>`; `--lookout-tab <friends|trackers|invitations>` picks the tab; `--camera lat,lng,zoom` moves the map.

| Name | State | Web reference |
|---|---|---|
| `light-lookout-friends` | Friends tab, two friends, one sharing with the user, one shared to | `/lookout` |
| `dark-lookout-friends` | as above, dark | `/lookout` |
| `light-lookout-friends-empty` | no friends | `/lookout` |
| `light-lookout-identity` | identity not set up on this device | `/lookout` (fresh browser profile) |
| `light-lookout-upgrade` | free account, Friends tab | `/lookout` (as a `user`-role account) |
| `light-lookout-invitations` | one incoming, one outgoing | `/lookout`, Invitations tab |
| `light-friends-add` | Add friend with a resolved preview | `/lookout`, Add friend |
| `light-friends-share-durations` | the duration choice open on a row | `/lookout`, switch tapped |
| `light-friend-detail` | detail with location block, sharing for 1 hour | `/lookout/friend/<handle>` |
| `dark-friend-detail` | as above, dark | same |
| `light-friend-keys-changed` | keys changed notice | same, after the friend resets identity |
| `light-friend-security` | the Security page / popover | same, E2EE row opened |
| `light-map-friend-markers` | two friend markers, one fresh with pulse frozen, one stale | `/`, Friends layer on, camera on the friends |
| `light-lookout-trackers` | one located, one unlocated vehicle | `/lookout`, Trackers tab |
| `light-lookout-trackers-empty` | no vehicles | same |
| `light-tracker-detail` | located, active car | `/lookout/tracker/<id>` |
| `light-vehicle-pick` | picking: sheet lowered, banner showing | `/lookout/tracker/<id>`, Set location |
| `light-settings-vehicles` | Settings → Navigation scrolled to Vehicles, two vehicles | `/settings/navigation#vehicles` |
| `light-settings-vehicle-edit` | Edit dialog for a car with fuel type | same, Edit |
| `light-map-tracker-markers` | a fresh and a stale tracker | `/`, Trackers layer on |

Pair each with its web reference. The shots go in the PR or the agent's report. Pulses are frozen at their first frame for shots (`--freeze-motion`).

## Platform differences

- **Invitations count (iOS):** a segmented control can't hold a badge, so the count follows the label in the segment. Android shows a `Badge`, as the web does.
- **Invitations layout (both):** the web nests Incoming/Outgoing tabs inside the Invitations tab. Both apps show two sections in one list instead: nested tab controls aren't an idiom on either platform, and both lists are short.
- **Friend row actions (iOS):** context menu and swipe instead of a "⋯" button, as Find My and Messages do. Android keeps the `more_vert` menu.
- **Duration choice (iOS):** an action sheet (`confirmationDialog`), as Find My's own Share My Location. Android uses a menu anchored to the switch, as the web.
- **Security (both):** a pushed page instead of the web's popover; key text doesn't fit a phone popover.
- **Tooltips (both):** the web's hover tooltips on markers become accessibility labels; a tap opens the detail.
- **Pull to refresh (both):** added to the three tabs, the platform's way to retry a list. The web has no equivalent and relies on realtime.
- **Pick banner wording:** "Tap" on touch, from the shared key (*Dependencies* 1).
- **Background sharing:** the apps keep sharing after they're closed and after a restart, with Always location (18d's flow). iOS shows the status-bar location arrow, and the blue indicator only without Always. Android shows an ongoing notification with Stop sharing. The web shares only while its tab is alive, and shows neither.
- **Stop sharing with everyone (both):** a Lookout action and, on Android, a notification action. The web has neither and needs each switch turned off.
- **Error toasts** on failed accept, decline, cancel, share and vehicle location saves, where the web stays silent (*Open questions* 5, 9).
- **Friend and tracker markers (iOS):** annotation views over the map rather than a style source, so they draw above the selected-place pin (*iOS build notes*).
- **Identity on open (iOS):** no setup or restore sheet when Lookout opens; the Friends tab's set-up state offers it.

## Open questions

Web bugs and decisions found while reading the code:

1. **Blank tabs for free users without billing.** `UpgradeBanner` renders nothing when billing is off, so a self-hosted free user sees empty Friends and Invitations tabs. Its `feature` prop is passed but never used. Should it fall back to a "not available" state? Until the apps have billing, where does Upgrade go?
2. **Identity prompt on open.** `Lookout.vue` presents the setup or import dialog the moment Lookout opens, for every user with `social:read`, even if they came for Trackers. Should it wait for a Friends action?
3. **Always permission.** Decided: sharing continues after the app is closed or the phone restarts, using Always / `ACCESS_BACKGROUND_LOCATION` from 18d's shared flow, so the user is asked once for both sharing and recording. See *Device location and background*.
4. **Stale label mismatch.** The friend row's time ago uses the server's `updatedAt` (with absolute dates after 7 days); the detail's pill uses the sender's fix `timestamp` (never absolute). The two can disagree. The apps clone each as written; pick one?
5. **Silent failures.** Accept, decline, cancel and share/stop on the list (`FriendList.handleShare`) only log errors. The apps toast the server message. Should the web too?
6. **`location:updated` handler.** `friend-locations-realtime.ts` checks `if (!result)` on the un-awaited promise from `applyEncryptedLocation`, so its warning never fires and a rejected promise is unhandled. Await it.
7. **Friends layer for free users.** The Friends row shows in the layers sheet for every signed-in user, but draws nothing without `social:read`. Hide it?
8. **Vehicle delete has no confirmation** in Settings. Add one on both?
9. **Pick failure.** If `PUT …/location` fails, the pick stays open with no message and an unhandled rejection.
10. **Tracker detail with an unknown id** shows "Loading..." forever: the redirect `watch` isn't `immediate`, so it never fires when the vehicle is missing from the start. The apps redirect once the store has loaded.
11. **Inactive vehicles hidden on the map.** The Trackers layer draws only `activeVehicles`, while the Trackers tab lists every vehicle with a location. A parked second car never shows on the map. Intended?
12. **Trackers are manual.** No code writes `inferred` or `tracker` sources; "Trackers" are vehicles placed by hand. Is a GPS tracker integration planned (the layer description says "Positions reported by your GPS trackers"), and should a tracker use 14f's 3D model at high zoom once B9 lands?
13. **Lookout title hard-coded.** "Lookout" and the three tab names are English literals on the web (*Dependencies* 1).
14. **`premium:location_sharing`** is granted but unused. Remove it or define what it unlocks?

## Next

[20h · Devices, primary device and on-demand location](20h-devices-on-demand-location.md): every native device reports to its owner, one primary device shares with friends, friends can ask for a fresh fix, and sharers can choose to be told when friends check.
