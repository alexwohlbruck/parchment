# 22 · Friends: crypto, revocations and People layers

Friends are specified in [20 · Lookout](20-lookout.md). Read that first. This spec covers only what 20 leaves to someone else:

| 20 covers | Phase |
|---|---|
| Lookout screen, tabs, access and identity gates | 20 |
| Friend list, add by handle (local or remote), invitations, remove, sync keys, `friendship:*` / `friend-invitation:*` / `user:profile-updated` | 20b |
| Friend detail, key pins (TOFU), safety number, verify, keys changed | 20c |
| Receiving and decrypting friends' locations, live markers, the Friends layer | 20d |
| Sharing my location: durations, the broadcaster, sharing after the app is closed or the phone restarts | 20e |

What's left, in this file:

| Phase | What ships | Clones | Needs |
|---|---|---|---|
| **22** · Crypto conformance and queued revocations | The exact byte formats behind 20b–20e (signed federation envelopes, the pin store, ECIES v2), the `friend-share-v2` and `relationship-id` vectors switched on, and delivering revocations queued by an identity reset (13i deferred this to Friends) | `lib/identity/friend-encryption.ts` (v2 half), `key-pinning.ts` (formats only), `services/identity/identity.service.ts` (`signFederationEnvelope`), `services/identity/revocations.service.ts`, `stores/identity/identity-realtime.ts`, `identity.store.ts` (`retryPendingRevocations`), `web/src/test/fixtures/identity/vectors.json` | 13; ships with 20b (envelopes, revocations), 20c (pins) and 20d (ECIES) |
| **22b** · People on canvases | The canvas **People** layer drawing friends' positions, and **People** in the canvas Add menu | `composables/friends/useFriendLocationFeatures.ts`, the `people` branch of `composables/canvas/useCanvasRendering.ts`, the People row of `CanvasLayerRow.vue`, the People item of `CanvasEditor.vue`'s `addMenuItems` | 20d; 17b, 17e |

It also lists what [13g](13g-sharing.md) needs from Friends, the account tables 20 names without SQL, how background sharing follows the Always location decision, and the web bugs 20 doesn't list.

**Why a People section is here:** 17 defers the People layer to "Friends", and 20 defers it back to 17 ("17 draws it once 20d ships"). Neither specifies it, so 22b does.

## Scope

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Choosing which friends a People layer shows | Not built on the web | `friendHandles` exists in the canvas body, but nothing writes it; the layer always shows everyone |
| Sharing location with friends on other servers | Not built on the web | The server refuses it; the federation types `LOCATION_UPDATE` and `LOCATION_REQUEST` exist, but no client sends them (*Open questions*) |
| Syncing pins between devices | Not built | Pins are per device on the web too (*Open questions*) |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Friend crypto | `lib/identity/FriendEncryption.swift`: v1 static DH only | `lib/identity/FriendEncryption.kt`: v1 only |
| Signing, canonical JSON, safety number, sealed pair | from 13 (`Signing.swift`, `CanonicalJSON.swift`, `KeyDerivation.swift`, `CryptoEnvelope.swift`) | from 13 |
| Vectors | `IdentityVectorsTests.swift` skips `friend-share-v2` and `relationship-id` | the same two skipped |
| Revocations | none | none |
| Canvas People layer | 17: listed in the stack with its switch, draws nothing; hidden from the Add menu | same |

## Crypto (22)

Everything here lives in `lib/identity/` beside 13's core and uses 13's primitives: HKDF-SHA256 with no salt, AES-256-GCM, the v2 envelope and its AAD encoding, the sealed pair, X25519, Ed25519 and canonical JSON. Pure functions with an injectable random source, driven by `vectors.json`. 20 summarises these formats; this section is the normative byte-level version.

### Signed federation envelopes (used by 20b and the revocation flush)

Every friendship action is signed with the user's own key; the server never signs for them. `signFederationEnvelope(type, from, to, payload = {})`:

```
protocol_version 2, message_type <type>, message_version 1,
from <my handle>, to <their handle>,
nonce <16 random bytes, base64>, timestamp <now, ISO 8601 with ms and Z>,
payload {}
```

- Sign the canonical JSON (`buildClientSignableV2`, 13) with the Ed25519 signing key. Send `signature`, `nonce` and `timestamp`; the server rebuilds the same envelope to forward it.
- Types used by Friends: `FRIEND_INVITE`, `FRIEND_ACCEPT`, `FRIEND_REJECT`, `RELATIONSHIP_REVOKE`, always with an empty payload. 13g adds `RESOURCE_SHARE` with its own payload.
- **Local friends too.** `POST /friends/invite` and `…/accept` require `signature` even for a friend on the same server.
- Handles go in exactly as the identity and the friend row spell them. The receiving server checks `from` against the key it resolves for that handle.
- Vector: `signable-v2` (already run by 13). iOS signatures differ from the vector's bytes (CryptoKit randomizes); they must verify.

### Safety number (20c)

As 13 defines it: HKDF over the two Ed25519 public keys, byte-lower first (`compareBytes`, shorter first on a tie), info `parchment-safety-v1`, 8 bytes, read big-endian mod 10¹², zero-padded to 12 digits and grouped `ddd ddd ddd ddd`. Vectors: `safety-number` (`444 897 942 606` for seeds A and B, either order) and `compare-bytes`, already run by 13.

### Pin store (20c)

The legacy **sealed pair** (13): AES-256-GCM with **no** AAD, under the **personal key** (`parchment-personal-v1`).

- **Plaintext:** the UTF-8 JSON object `{ "<handle>": { "handle", "signingKey", "encryptionKey", "firstSeenAt", "verified" }, … }`, fields in that order. Keys are base64; `firstSeenAt` is epoch ms. The map key is the **lowercased** handle (`canonicalHandle`, as the relationship id uses); the `handle` field keeps the spelling it was first seen with. Every lookup lowercases first.
- **Older stores** may hold keys in their original case. On read, re-key by the lowercased `handle` (`normalizePins`): on a clash keep the pin with the earliest `firstSeenAt`, and keep `verified` from the later one only if its keys match.
- **Stored** in the account `documents` row `friends:pins`: `{ "ciphertext": base64(ciphertext ‖ tag), "nonce": base64(12 random bytes), "version": 1 }`, a fresh nonce on every write.
- **Missing** (no `friends:pins` row): no pins, so the first `check` pins on first use.
- **Unreadable** (the envelope won't open or isn't a JSON object): an error (`PinStoreUnreadableError`), never an empty store. Keep the sealed blob untouched; every read and write fails, so nothing is pinned, rotated, verified or dropped. Each friend's status is `unreadable`, `trustedKeys` returns nothing, and nothing is encrypted to or accepted from friends. No seed loaded is a separate, plain failure (`unavailable`).
- **Recovering:** show *We couldn't check your friends' keys* (`friends.pins.unreadableTitle`, `…unreadableDescription`) on the friends list and friend detail, with **Retry** (`general.retry`), which reads the store again, and **Start over** (`friends.pins.reset`), which confirms (`friends.pins.resetTitle`, `…resetDescription`, destructive), deletes the blob (`resetPins`) and checks every friend again, pinning their current keys. Read again on its own when the identity's signing key changes, for example after an unlock.
- **Removing a friend** drops their pin (`dropPin`) once the server confirms, so adding them back starts fresh. Only a removal by this user does; a friend vanishing from the server's list doesn't, or a server could reset trust by hiding and re-adding a row.
- **After a seed change on this device** (13i rotation): read the pins, swap the seed, re-seal them under the new personal key (`keepPinsAcrossSeedChange`). 13i's flow calls it. An unreadable store is left sealed as it was rather than replaced with an empty one.
- Vector: `legacy-v1-blob` covers the primitive. Pins never leave the device, so only the shape must match.

### ECIES v2 friend share (20d, 20e)

Forward secrecy per message: a fresh ephemeral X25519 key for every location, signed with the sender's long-term Ed25519 key.

**Relationship id** (`buildRelationshipId(a, b)`): lowercase both handles, sort them by UTF-16 code unit, join with `::`. Vectors `relationship-id`: `bob@b.example` with `alice@a.example` gives `alice@a.example::bob@b.example`, in either order, whatever the case (`Bob@B.example` too).

**AAD** (13's encoding), with `sender` and `recipient` the **lowercased** handles:

| Field | Value |
|---|---|
| `userId` | `recipient` |
| `recordType` | `friend-share-v2` |
| `recordId` | the relationship id, lowercased |
| `keyContext` | `parchment-ecies-v1\|from=<sender>\|to=<recipient>\|ts=<timestamp>` |

The timestamp is used exactly as sent (not lowercased; `T` and `Z` stay upper case). For the vector: `userId` `bob@b.example`, `recordId` `alice@a.example::bob@b.example`, `keyContext` `parchment-ecies-v1|from=alice@a.example|to=bob@b.example|ts=2026-01-02T03:04:05.000Z`.

**Encrypt** (`encryptForFriendV2`):

1. Draw 32 random bytes as the ephemeral X25519 private key, and derive its public key.
2. `shared` = X25519(ephemeral private key, the recipient's **trusted** encryption public key).
3. `key` = HKDF-SHA256(`shared`, no salt, info `parchment-ecies-v1`, 32 bytes).
4. `envelope` = 13's v2 envelope of the UTF-8 plaintext under `key` with the AAD. This draws the 12-byte nonce.
5. `signature` = Ed25519(the sender's signing key, `ephemeralPub ‖ envelope`).
6. Blob = `ephemeralPub (32) ‖ envelope ‖ signature (64)`, sent as base64. Zero the ephemeral private key.

Random draw order: the 32-byte ephemeral key first, then the 12-byte nonce.

**Decrypt** (`decryptForFriendV2`). Stop at the first failure:

1. Base64-decode. Reject anything shorter than 32 + 30 + 64 = 126 bytes. The web checks 96 here, then the envelope's own 30-byte minimum, which comes to the same.
2. Split: the first 32 bytes, the last 64, and the envelope between.
3. **Verify the signature before anything else,** with the sender's **trusted** signing key, over `ephemeralPub ‖ envelope`.
4. `shared` = X25519(my encryption private key, `ephemeralPub`); then the same HKDF.
5. Open the envelope with the AAD. 13's version and algorithm checks apply.

**On the wire** (`POST /location/e2ee/update`, `GET /location/e2ee/friends`, `location:updated`):

- `encryptedLocation` is the blob, at most 16,384 characters.
- `nonce` is the binding's `timestamp`: the sender's `sentAt`, ISO 8601 with ms and `Z`, at most 64 characters.
- The receiver takes the binding's timestamp from the row's `nonce`, never from its own clock. The server refuses a `nonce` that isn't strictly later than the stored one (`replayed`), so a captured blob can't roll a marker back.
- The plaintext is `LocationData` JSON (20d), with fields in the web's order: `lat`, `lng`, `accuracy`, `altitude`, `altitudeAccuracy`, `heading`, `speed`, `timestamp`, `battery`, `batteryCharging`. Unknown values are left out, not written as `null`.

**Vector** `friend-share-v2`, already in `vectors.json`: sender seed A, recipient seed B, the binding above, plaintext `{"lat":40.7128,"lng":-74.006,"accuracy":12,"timestamp":1767323045000}`, random `606162…7f` then `232425…2e`. Remove both apps' skips for it and for `relationship-id`.

| Platform | Must match |
|---|---|
| Android (Tink Ed25519, deterministic) | the expected blob byte for byte, and it opens to `opened` |
| iOS (CryptoKit Ed25519, randomized) | the expected blob opens to `opened`. The app's own blob, with the injected randomness, has the same first 32 bytes and envelope as the expected one; its signature verifies, and it opens. |

Also test that each of these fails: one flipped byte anywhere; a changed `from`, `to` or `ts` in the binding; and a blob signed by another key, which must fail before any decryption.

**Platform calls.** iOS: `Curve25519.KeyAgreement.PrivateKey(rawRepresentation:)` for the ephemeral key from the injected bytes, then `sharedSecretFromKeyAgreement(with:)`'s raw bytes into 13's HKDF. Android: Tink `X25519.publicFromPrivate` and `computeSharedSecret`, with `Ed25519Sign` and `Ed25519Verify`.

The v1 static-DH functions (`encryptForFriend`, the `static-dh` vector) stay only for 13g's collection share envelopes. Nothing in Friends uses them.

## Queued revocations (22)

13i deferred this to Friends, and 20 doesn't cover it. After an identity reset (13i), the server snapshots every peer that must be told the old relationship is gone. Only the user can sign that message, so the client delivers it.

**When** (`retryPendingRevocations`): whenever the identity becomes ready and isn't out of sync (on launch, after setup, after restore), and on `realtime:reconnected` (owner `identity`, 13a's catalogue). Only one flush runs at a time; a second call joins it.

1. `GET /users/me/revocations/pending` → `{ revocations: [{ id, peerHandle, createdAt }] }`. In the normal case it's empty, and nothing more happens.
2. For each peer, sign `RELATIONSHIP_REVOKE` (me → peer, payload `{}`) with the **current** signing key.
3. `POST /users/me/revocations/flush { items: [{ peerHandle, signature, nonce, timestamp, messageVersion: 1 }] }` → `{ results: [{ peerHandle, delivered, error? }] }`.
4. The server drops the rows it delivered. Failures stay queued for the next try. All of this is silent.

`removeFriend` (20b) also queues a revocation when a remote friend's server can't be reached or no signature was sent. The same flush delivers those.

`DELETE /users/me/revocations/pending/:peerHandle` (drop without sending) exists, but nothing on the web calls it. The apps don't call it either.

## People on canvases (22b)

17 lists People layers made on the web and draws nothing. This phase draws them.

- **Body:** `{ id, kind: "people", visible, friendHandles?, name? }` (`CanvasPeopleLayer`). No list, or an empty one, means everyone sharing with you. A canvas never stores anyone's position.
- **Positions:** 20d's decrypted locations. Nothing extra is fetched. Redraw whenever that store changes; dots jump to each sample, with none of 20d's gliding.
- **Hydrate:** when a canvas with a People layer is drawn and 20d's store hasn't been hydrated, run 20d's hydrate (sync keys, then fetch). The web doesn't do this (*Open questions* 6), so on the web the layer stays empty while the Friends layer is off.
- **Colour per person** (`colorForHandle`): start with `h = 0`. For each UTF-16 code unit `c` of the handle, `h = (h × 31 + c) mod 2³²`. The colour is `[cobalt, coral, forest, violet, amber, teal, magenta, iris][h mod 8]` through `themeColorToHex`. Same person, same colour, on every canvas and device.
- **Layers,** scoped by 17's `scopedId` and drawn in this order, all from one GeoJSON source of points with `{ handle, name, color }` (`name` is `friendName`, else the handle's alias):
  1. `-halo`: circle, `circle-color` `["get", "color"]`, radius 11, opacity 0.25.
  2. `-dot`: circle, radius 6, `["get", "color"]`, white stroke 2 px.
  3. `-label`: symbol, `text-field` `["get", "name"]`, size 12, anchor top, offset `[0, 1]`, `text-optional`. Text `#111827` with a white halo 1.2 px wide, in both themes (*Open questions* 7).
  - With no positions, it draws nothing (`EMPTY_PLAN`). The layer's switch hides all three.
- **Stack row** (`CanvasLayerRow`): the name `canvases.layers.kinds.people`, the users glyph (`person.2` / `group`), coral.
- **Add menu:** **People** (`canvases.add.options.people.title`, the users glyph) under *From your library* (`canvases.add.groups.yours`). It adds `{ id: newCanvasId("cl"), kind: "people", visible: true }` at once, with no picker, and fits the view once drawn as 17 does for new layers.
- **Access:** without `location:sharing` there are no positions, so the layer draws nothing. The Add menu item still shows, as on the web.
- **Tap:** nothing. `INSPECTABLE_KINDS` (`lib/canvas/feature-inspection.ts`) leaves `people` out, so 17's picking ignores the dots. The apps match.

### Copy

| Key | English |
|---|---|
| `canvases.layers.kinds.people` | People |
| `canvases.add.options.people.title` / `.description` | People / Friends sharing their location with you, live. |

## What 13g needs from Friends

13g's *Dependencies* item 1, mapped to where it's delivered:

| 13g uses | Delivered by |
|---|---|
| The friend list with `friendSigningKey` and `friendEncryptionKey` | 20b (`GET /friends`), refreshed by Sync keys |
| `trustedKeys(friend)` for sealing share envelopes, opening them, and (the apps' choice in 13g) re-sealing during rotation | 20c, including the offline fallback to pinned keys |
| The pin store's format and storage key | 22 (*Pin store*), so 13g never ports `key-pinning.ts` on its own |
| Finding the sender of a shared collection by `senderHandle` | 20b's store, matched by handle |
| The sharer's avatar and name | `Avatar` with `friendPicture`; `friendDisplayName` (20b) |
| `isRemoteHandle` for the federation signature | 13's `Handle`, against this identity's domain |
| The `RESOURCE_SHARE` envelope | 22 (*Signed federation envelopes*), with 13g's payload |
| A way out of `sharing.errors.friendKeysChanged` | 20c's *Keys changed* notice. 13g's error offers to open `/lookout/friend/:handle`. |
| Fresh keys when a friend has rotated | `POST /friends/sync-keys` (20b), before reporting a missing key |

If 13g ships before 20c, it ports `key-pinning.ts` and the pin store to this spec's formats, and 20c reuses them (20c says the same).

## Account tables

20 names the account tables `friends` and `friend-invitations-incoming` / `-outgoing` but gives no SQL, which 13a's migration rules require. The next account schema version adds:

```sql
CREATE TABLE friends (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, handle TEXT NOT NULL, row TEXT NOT NULL);
CREATE INDEX friends_handle ON friends(handle);
CREATE TABLE friend_invitations (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL,
  direction TEXT NOT NULL CHECK (direction IN ('incoming','outgoing')), row TEXT NOT NULL);
```

- `row` is the server's object (13a's row rules). Before writing a friend, set `friendSigningKey` and `friendEncryptionKey` to `null` (`cacheableFriend`, with its test), so offline keys come only from the pin store.
- One invitations table with a `direction` column replaces the web's two storage keys: the SQL names stay valid identifiers, and both lists come from one fetch path.
- The pins are in `documents` `friends:pins` (*Pin store*). Sign-out deletes all three.

## Background sharing and Always location

**What the web does.** The broadcaster keeps its geolocation watch while the tab is hidden (`keepInBackground`), so sharing continues as long as the browser keeps the page alive and delivers fixes. Most mobile browsers stop doing so within minutes. Closing the tab stops it. The share stays on at the server, so friends see the marker go stale after 10 min, and it disappears 24 h after the last send.

**Decided.** The user approved asking for **Always** location for two uses: recording location history ([18d](18d-location-recording.md)) and sharing that survives the app closing. Sharing now:

- **keeps going after the app is closed, swiped away or terminated, and after the phone restarts**, while any share is on:
  - iOS: background location updates, plus visit and significant-change monitoring that relaunch the app.
  - Android: 18d's `location` foreground service, sticky and restarted by a `RECEIVE_BOOT_COMPLETED` receiver, under `ACCESS_BACKGROUND_LOCATION`.
- **asks once:** 18d's shared `BackgroundLocationPermission` flow. iOS shows its system prompt directly; Android shows only Play's required disclosure (title, one line, Continue). Turning on sharing after recording, or the reverse, asks nothing new.
- **falls back** to while-the-app-runs (20e as first written) when the user keeps When In Use. The sharing row says so ("Stops when Parchment is closed").
- **is visible and stoppable:**
  - Android: the ongoing notification, with Stop sharing.
  - iOS: the status-bar location arrow.
  - Both: Lookout's Stop sharing, and the Background location row in Settings → Behavior → Location history.
- **costs** about 3 % an hour moving and 0.5 % an hour still, in the background. Battery saver drops it to Wi-Fi and cell fixes.

20e's *Device location and background* specifies all of it. The items this section left open are settled there:

| Was open | Decided |
|---|---|
| Whether guidance's background session (14e) may feed the broadcaster | Yes. Guidance, recording and sharing each hold their own request, and the broadcaster takes fixes from any of them. Guidance itself stays on When In Use. |
| Battery and Battery saver (11) | 20e's *Battery* tiers |
| The in-app disclosure and store review copy | 18d's `backgroundLocation.*` strings and *Store review* |
| A significant-change, visit or geofence trigger | iOS visit and significant-change monitoring while a share is on; on Android, the boot receiver and the sticky service. No geofence for sharing. |

## Dependencies (outside the apps)

1. **Vectors: nothing to add.** `friend-share-v2` and `relationship-id` are already in `web/src/test/fixtures/identity/vectors.json`, and `vectors.test.ts` runs them against `friend-encryption.ts`. 20's *Dependencies* 2 asks for a cross-platform ECIES vector; it exists. The apps copy the file and remove their skips.
2. **Web, People layer hydrate:** hydrate friend locations when a canvas with a People layer draws, so the web matches (*Open questions* 6).
3. **Server i18n:** the invitation and friendship errors in `friend-invitations.service.ts` and `friendships.service.ts` are English literals passed straight to the client ("You are already friends with this user", "Invitation already sent", …). Move them under `errors.friends.*` and translate them in the controller, as `invalidHandle` already is. 20's *Dependencies* 1 covers only the client-side fallbacks.

## iOS build notes

- **Files:** `lib/identity/FriendShare` (relationship id, ECIES v2), `FederationEnvelope`, `Revocations`; `KeyPinning` writes pin fields in the web's order; `stores/friends/FriendKeyPinsStore` (the `friends:pins` document, accept, verify, forget, retry, start over); `services/identity/RevocationsService` and `stores/identity/RevocationsStore` (realtime owner `identity`); `lib/friends/PeopleColor` and the `people` branch of `lib/canvas/CanvasRenderPlan`.
- **Vectors:** no identity vector is skipped. `friend-share-v2` opens the web's blob, and the app's own blob with the injected randomness matches it in everything but the randomized signature.
- **People layer:** the plan reads `FriendLocationsStore.people()`, which hydrates on first use, so a canvas draws people with the Friends layer off. **People** is in the Add menu under *From your library* (`CanvasAddMenu`), adding the layer at once through `CanvasEditorStore.addPeople`.
- **Not run live:** interop with the web, replay refusal and a real reset's queued revocations need signed-in accounts. The vectors and `FriendCryptoTests` (tamper, binding, wrong signer before decryption, envelope, pin store shape, revocation payload) cover them.

## Android build notes

- **Files:** `lib/identity/FriendShare` (relationship id, ECIES v2, with an injectable key-agreement seam the tamper test spies on), `Revocations`, `FederationMessage` in `Federation`; `stores/friends/FriendKeyPinsStore` (the `friends:pins` document with `PinStatus` records, accept, verify, forget, retry, start over; an old `parchment-friend-pins` document is read and removed on the next write); `services/identity/RevocationsService` and `stores/identity/RevocationsStore` (realtime owner `identity`); `lib/friends/PeopleColor`, the `people` branch of `lib/canvas/render/CanvasPlan` and `peopleLayer()` in `CanvasImport`.
- **Vectors:** no identity vector is skipped. Tink's Ed25519 is deterministic, so `friend-share-v2` matches the web's blob byte for byte and opens. `FriendCryptoTest` flips every byte, swaps `from`, `to` and `ts`, and checks a foreign signature fails before any key agreement.
- **People layer:** the canvas renderer reads `FriendLocationsStore.positions` and calls `hydrateOnce()`, so a canvas draws people with the Friends layer off. **People** is in the Add menu under *From your library*, and frames the people drawn.
- **Not run live:** web interop, replay refusal and a reset's queued revocations need signed-in accounts; the vectors and unit tests cover the bytes.

## Acceptance checks

**22**

1. **Vectors.** `friend-share-v2` and `relationship-id` pass on both apps by the rules in *ECIES v2*. No identity vector is skipped any more.
2. **Interop both ways.** A location the web encrypted opens in each app, and one each app encrypted opens on the web (20d and 20e's checks, at byte level).
3. **Tamper.** A flipped byte, a swapped `from` / `to` / `ts`, or another key's signature each fail. A wrong signature fails without running X25519 (checked with a spy on the decrypt path).
4. **Replay.** Re-sending an older `nonce` is refused with `replayed`, and the friend's marker doesn't move back.
5. **Pins.** The stored `friends:pins` value has the shape in *Pin store*, opens under the personal key, and survives a relaunch. After a 13i rotation on this device, the pins still open.
6. **Revocations.** After a reset in the app (13i) with a remote friend, `GET /users/me/revocations/pending` lists them. The next ready launch or reconnect delivers it, and the list empties. With the peer down, it stays queued and is retried on the next reconnect.
7. **Unit tests:** the envelope builder (injected nonce and time, empty payload) against `signable-v2`, the pin-store plaintext and stored shape, and the revocation flush payload.

**22b**

8. **Web canvas.** A canvas made on the web with a People layer draws a dot and a name for each friend sharing with you, in the web's colour for each handle.
9. **Add.** Adding **People** in the app adds the layer at the end of the stack, and the web shows it the same way after saving.
10. **Friends layer off.** With the Friends layer off, opening that canvas still draws the people.
11. **Switch.** The layer's switch hides and shows all three sublayers.
12. **Unit test:** `colorForHandle` gives the web's colour for a set of handles, including non-ASCII and mixed case.

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-canvas-people` | A canvas with a People layer and two friends sharing | `/canvases/<id>` |
| `dark-canvas-people` | as above, dark | same |
| `light-canvas-add-people` | The Add menu with People | same → Add a layer |

## Platform differences

- **People layer hydrate (both):** a canvas with a People layer fetches friends' locations even when the Friends layer is off. The web doesn't (*Open questions* 6).
- **Revocations:** none; the apps match the web.

## Open questions

Web bugs and decisions not already in 20's open questions:

1. ~~**Unreadable pins are silently re-pinned.**~~ Fixed on the web: an unreadable store is an error that blocks pinning and sharing until the user retries or starts over (*Pin store*). The apps must mirror it, including the test that a failed open overwrites nothing and pins nothing. Still open: 13's question 4 (pins have no AAD) and 13i's question 2 (pins aren't re-sealed for other devices).
2. **Pins are per device.** A friend verified on the web is unverified in the app. A key swap that a new device sees first is pinned silently there. Should pins sync through an encrypted personal blob (13)?
3. ~~**Pins are keyed by the exact handle.**~~ Fixed on the web: pins are keyed by the lowercased handle and older stores are normalised on read (*Pin store*). The apps must do the same.
4. ~~**Pins outlive the friendship.**~~ Fixed on the web: removing a friend drops their pin (*Pin store*). The apps must call it from their remove flow.
5. **"User not found" for every lookup failure.** `resolveHandle` in `friends.service.ts` returns `null` on any error, so network failures and rate limits show `friends.addDialog.userNotFound`, and `lookupFailed` never appears. 20b specifies the right split for the apps; the web should match.
6. **People layers depend on the Friends layer.** Locations are fetched only when the Friends layer is on, a friends screen is open or the socket reconnects. On the web, a canvas People layer with the Friends layer off draws nothing until one of those happens.
7. **People labels have no night style.** The `-label` layer uses fixed dark text on a white halo in dark mode too.
8. **Wrong copy.** `friends.detail.syncFailed` ("Couldn't sync keys") is shown when changing sharing fails. It needs `friends.sharing.failed`. Trusting new keys now uses `friends.detail.trustFailed`.
9. **No event when sharing changes on another device.** The broadcaster polls the share list every 5 min. A server `location-config:changed` event to the user's own sessions would make a stop on one device take effect on the others at once.
10. **Dead keys.** Unused on the web: `friends.title`, `friends.countOne` / `countMany`, `friends.invitations.title`, `friends.locationSettings.*`, `friends.map.lastSeen` / `.updated`, `friends.detail.justNow` / `minutesAgo` / `hoursAgo` / `daysAgo` / `lastKnownLocation` / `showOnMap` / `noLocationData` / `noLocationDescription` / `locationSharing` / `loadFailed`. `friends.removeFriend` and `friends.detail.removeFriend` are the same string. Delete or merge them.
11. **Restated server types.** `services/friends/friends.service.ts` restates `Friendship`, `FriendInvitation` and `RemoteUserInfo` instead of re-exporting them from `@server/...`, against the frontend rule. Its `Friendship` already lacks `revokedAt`.
12. **Unused federation messages.** `LOCATION_UPDATE` and `LOCATION_REQUEST` are defined and `handleIncomingLocationRequest` exists, but nothing sends them. Is remote location sharing planned, or should they go?
13. **Handle input isn't trimmed.** `AddFriendDialog`'s `isValidHandle` counts surrounding spaces, so a pasted handle with a trailing space fails. The apps trim.
14. **Approximate location.** With Precise Location off on iOS, or coarse-only on Android, the broadcaster sends the approximate fix with its large accuracy. Should sharing ask for temporary full accuracy, since Find My requires precise location?
15. **Discarding a queued revocation.** `DELETE /users/me/revocations/pending/:peerHandle` has no caller. A peer that's gone for good is retried forever. Expose it, or expire rows on the server?
