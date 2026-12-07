# 13 · Library: encryption identity

The Library is the user's own data: saved places and collections, recents, routes, trips, canvases and layers. Most of it is end-to-end encrypted with keys that only the user's devices hold. Before the apps can show any of it, they need the same keys as the web, derived and used **byte for byte** the same way, so data the web wrote opens in the apps and the other way round.

This first phase builds that foundation: the crypto core, the encryption identity (set up, restore, unlock with a passkey, view the recovery words), and the Settings → Account section that manages it. Every later phase builds on it.

| Phase | Spec | What it adds | Why it's separate |
|---|---|---|---|
| **13** | this file | Crypto core and test vectors, the seed on the device, Settings → Account → Identity and Encryption keys, setting up and restoring the identity, passkey recovery slots and unlock, the out-of-sync state | Every other phase needs the keys. Nothing user-visible in the Library works without it, but it can ship alone: users can set up or restore their identity. |
| 13b | [13b-collections](13b-collections.md) | The Library shell, the Collections tab, a collection's page, creating, editing, archiving and deleting collections, private collections, the Archive page, saved places on the map and the layers sheet's Collections tab | Read and manage what is already saved. The largest single surface. |
| 13c | [13c-saving-places](13c-saving-places.md) | The place's Save button and collection picker, "Saved in", frequent places (Home, Work, School, custom), editing and removing a bookmark, bookmark search results | Writes from the place view, which 10 left out |
| 13d | [13d-recents](13d-recents.md) | Recent places and searches: recording, the dashboard's Recents, the Recents group in search, the recent places map layer | Personal blobs, with no dependency on collections |
| 13e | [13e-routes-trips](13e-routes-trips.md) | The Routes and Trips tabs, a route's read-only page, GPX export | Sealed records keyed per id. Drawing and editing come with Route builder and Directions. |
| 13f | [13f-layers-canvases](13f-layers-canvases.md) | The Layers tab (user layers, groups, the layer store), the Canvases tab and the layers sheet's Canvases tab | Plain-text layers plus the canvas list. The canvas editor is its own feature. |
| 13g | [13g-sharing](13g-sharing.md) | Sharing collections with friends, collections shared with me, roles, removing access (with key rotation), switching a collection or canvas between Shareable and Private | Needs Friends (friend list and pinned keys) |
| 13h | [13h-public-links](13h-public-links.md) | Public links for collections, routes and canvases, and the signed-out link views (`/shared/:token`, `/r/:token`, `/c/:token`) with universal links | The only part that runs signed out |
| 13i | [13i-key-management](13i-key-management.md) | Rotating the account keys, setting up another device (QR code and matching numbers), resetting the identity | Rare, risky flows that rewrite every encrypted record |

Ship them in order, except that 13d needs only this phase, and 13h needs only 13b and 13e (13f for canvas links).

This phase clones:

- `web/src/lib/identity/`: `base64.ts`, `crypto-envelope.ts`, `key-derivation.ts`, `library-crypto.ts`, `metadata-crypto.ts`, `collection-share.ts`, `friend-encryption.ts` (`deriveSharedSecret`, `deriveAesKeyFromSharedSecret`, `encrypt`, `decrypt`, `encryptForFriend`, `decryptFromFriend`), `signing.ts`, `ed25519.ts`, `recovery-words.ts`, `passkey-prf.ts`, `passkey-prf-support.ts`, `key-storage.ts`, `device-id.ts`, `device-transfer.ts` (`deriveSAS` only, for its vector), `key-pinning.ts` (`deriveSafetyNumber` only, for its vector) and `rotation/rebuild-records.ts` (`personalBlobAad`)
- `server/src/lib/federation/canonical-json.ts` (`canonicalize`, `canonicalJson`, `buildClientSignableV2`)
- `web/src/services/identity/identity.service.ts`, `passkey-slot.service.ts` and `personal-blob.service.ts`
- `web/src/stores/identity/identity.store.ts` (everything except `rotateKeys` and `resetIdentity`, which are 13i)
- `web/src/services/auth/auth.service.ts`: `registerPasskey`, `assertPasskeyForPrf`, `assertExistingPasskeyForPrf`, `signInWithPasskey` and `autoUnlockAfterSignIn`
- `web/src/components/identity/`: `IdentitySettings.vue` (minus the Rotate and Set up another device rows, which are 13i), `RecoveryWordsDialog.vue` (setup, import and view modes, minus "Pair with your other device" and "Lost your words?", which are 13i), `RecoveryWordsSetupContent.vue`, `RecoveryWordsReview.vue`, `RecoveryWordCheck.vue`, `RecoveryWordGrid.vue`, `RecoveryWordsDisplay.vue`, `RecoveryWordsHint.vue`, `PasskeyOfferContent.vue`, `AliasInput.vue`
- `web/src/composables/identity/useAliasAvailability.ts`, `web/src/lib/identity/handle.ts` and `server/src/lib/federation/handle.ts` (`isValidAlias`)
- `web/src/components/auth/PasskeyList.vue` (the Recovery column and its actions)
- the test fixture `web/src/test/fixtures/identity/vectors.json` and its runner `web/src/lib/identity/vectors.test.ts`

## Scope

**In this phase:**

1. The crypto core on both platforms, passing the web's known-answer vectors.
2. The seed on the device: stored, loaded at launch, cleared at sign-out.
3. Settings → Account → **Identity** (username and server) and **Encryption keys** (recovery words).
4. Setting up an identity: 24 recovery words, the optional word check, and the offer to add a passkey for recovery.
5. Restoring on this device: with a passkey (PRF unlock), or with the 24 words.
6. Unlocking automatically after a passkey sign-in, in the same tap when the passkey returns a PRF output.
7. Passkey recovery slots on the Passkeys page (01): the Recovery column, "Turn on recovery", and a slot for every new passkey.
8. The out-of-sync state, when another device rotated the keys.
9. Personal blobs: the load and save path every later phase uses (13d first).
10. The recovery-words reminder.

**Deferred.** Library-wide, so later phases and other features can point here.

| What | Waits for | Why |
|---|---|---|
| Rotating keys, setting up another device, "Lost your words?" (reset) | 13i | Each rewrites or erases every encrypted record |
| Onboarding's recovery-words and passkey steps (`components/onboarding/RecoveryWordsStep.vue`, `PasskeyStep.vue`) | Onboarding | The apps have no onboarding flow yet. Until then a new account sets up its identity from Settings, or from the prompts later phases show where a private feature needs it. |
| Live updates over the WebSocket (`collection:*`, `bookmark:*`, `encrypted-point:*`, `share:*`) | Realtime | The apps have no WebSocket client (11b). Until then every Library list refetches when the app comes to the foreground and when its view appears. |
| Writing while offline (`stores/sync.store`, `services/library/mutation-handlers.ts`) | Offline maps | The web queues library writes offline and replays them. The apps show the save error instead. |
| Library import from Google Maps and Apple Maps (`LibraryImportSection`) | Library import | Its own flow: file pickers, resolving places, a review step (`/library/import/*`) |
| Data export (`DataExportSection`) | Data export | Decrypts the whole library into files |
| Friend location sharing, ECIES v2 (`encryptForFriendV2`), friend key pins | Friends and Lookout | Not used by the Library until 13g, which needs the pin store |
| The `app.security` preference (words saved for, reminder snoozed until) | Settings sync (11b) | 11b leaves it to Library. This phase stores both values per device and sends them once account sync can carry them. |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Crypto | none | none |
| Passkeys | `lib/identity/WebAuthn.swift` (`ASAuthorizationPlatformPublicKeyCredentialProvider`; PRF input decoded but outputs dropped) | `lib/identity/PasskeyResponse.kt` (Credential Manager; strips `prf.results` before verify) |
| Device id | `parchment-device-id` (11) | `parchment-device-id` (11) |
| Library routes | `AppRoute.library(tab:)`, `.collection(id:)`, `.routeDetail(id:)`, `.collectionPublic(token:)` and the rest, all placeholders under `views/library/` | `Route.Library(...)` and the rest, placeholders under `views/library/` |
| Settings → Account | User, Sessions, Passkeys (01, 11); Identity and Encryption keys are placeholders | same |

## The crypto core

Everything here lives in `lib/identity/` on both platforms, as pure functions with no network or storage, so the vectors can drive them. The web uses `@noble/*` and `@scure/bip39`; the apps use the platform APIs in *Platform crypto APIs*.

### Encodings

- **Base64** is RFC 4648 standard base64 (`+` and `/`), padded, with no line breaks. Every key, envelope, nonce and signature on the wire uses it.
- **Base64url** (`-` and `_`, unpadded) appears only in WebAuthn: the PRF input in the server's options and the PRF output in responses. Decode either alphabet, padded or not, as `base64urlToBytes` does.
- **Text** is UTF-8. A JSON plaintext is the UTF-8 bytes of the JSON text.
- **Reading JSON plaintexts:** parse leniently, ignore unknown fields, and keep them when rewriting a record (route and canvas bodies grow fields over time).
- **Writing JSON plaintexts:** any valid JSON opens on the web. Write fields in the web's order with ECMAScript number formatting where you can, so the vectors match byte for byte (see *Test vectors*).

### Key derivation

Every key is HKDF-SHA256 (RFC 5869). There is no salt anywhere, so HKDF uses 32 zero bytes, which is the same as an empty HMAC key. `info` is the UTF-8 string shown.

| Key | Input keying material | `info` | Length |
|---|---|---|---|
| **Seed** `K_m` | 32 random bytes | — | 32 |
| Signing key (Ed25519 private seed, RFC 8032) | seed | `parchment-signing-v1` | 32 |
| Encryption key (X25519 private scalar, RFC 7748, clamped at use) | seed | `parchment-encryption-v1` | 32 |
| Personal key | seed | `parchment-personal-v1` | 32 |
| Metadata key | seed | `parchment-metadata-v1` | 32 |
| Collection key, version 1 | seed | `parchment-collection-<collectionId>` | 32 |
| Collection key, version N ≥ 2 | seed | `parchment-collection-<collectionId>-v<N>` | 32 |
| Route metadata key | seed | `parchment-collection-route:<routeId>` | 32 |
| Route body key | seed | `parchment-collection-route-body:<routeId>` | 32 |
| Canvas metadata key | seed | `parchment-collection-canvas:<canvasId>` | 32 |
| Canvas body key | seed | `parchment-collection-canvas-body:<canvasId>` | 32 |
| Trip metadata key | seed | `parchment-collection-trip:<tripId>` | 32 |
| Trip body key | seed | `parchment-collection-trip-body:<tripId>` | 32 |
| PRF salt (one constant for the app) | UTF-8 `parchment` | `parchment-prf-salt-v2` | 32 |
| PRF wrap key | the passkey's PRF output (at least 16 bytes) | `parchment-prf-wrap-v1` | 32 |
| Seed-wrap key (this device) | the server's device wrap secret | `parchment-seed-wrap-v1` | 32 |
| Collection share key | X25519(owner encryption key, recipient public key) | `parchment-share-collection-v1` | 32 |
| Device transfer key (13i) | X25519(this side's ephemeral key, the other's public key) | `parchment-device-transfer-v1` | 32 |
| Matching number for device transfer (13i) | the two ephemeral public keys, lower one first (byte order, shorter first on a tie), then UTF-8 session id | `parchment-device-sas-v1` | 4 |
| Safety number (Friends) | the two signing public keys, lower one first | `parchment-safety-v1` | 8 |

- **Route, canvas and trip keys** go through the collection key function with the id `route:<id>` (and so on) at version 1. That is why their `info` starts `parchment-collection-`. Port it exactly.
- **The public keys** are Ed25519 (from the signing key) and X25519 (from the encryption key), each 32 bytes and sent as base64.
- **Matching number:** read the 4 bytes as a big-endian unsigned 32-bit integer, take it modulo 1,000,000, and zero-pad to 6 digits.
- **Safety number:** read the 8 bytes as a big-endian unsigned 64-bit integer, take it modulo 10¹², zero-pad to 12 digits and group them `ddd ddd ddd ddd`.

### AAD

AES-GCM authenticates four fields alongside every v2 envelope (`encodeAAD`). In this order: `userId`, `recordType`, `recordId` and `keyContext`. Each one is written as its UTF-8 length in two bytes, big-endian, followed by its UTF-8 bytes. An empty field is just `00 00`. A field over 65,535 bytes is an error.

### v2 envelope

```
[0x02 version][0x01 algorithm][12-byte nonce][ciphertext][16-byte tag]
```

- AES-256-GCM, a fresh random 12-byte nonce for every write, a 128-bit tag, and the AAD above. Sent as base64 of the whole thing.
- **Reading:** reject anything shorter than 30 bytes, any version other than `0x02`, and any algorithm other than `0x01`, before decrypting. A failed tag check is an error, never empty plaintext.
- The separate `nonce` fields the endpoints still accept for points and blobs are legacy. Send `""`.

### Sealed pair (no AAD)

Collection share envelopes (and the web's legacy v1 blobs) are a different shape:

- `encryptedData` is base64 of ciphertext plus the 16-byte tag; `nonce` is base64 of a random 12-byte nonce.
- AES-256-GCM with **no** AAD.

### Record formats

Every encrypted thing the apps read or write, with its key and AAD. `owner` is the user id of the record's owner (`collection.userId`, or the signed-in user for their own records).

| Record | Key | `userId` | `recordType` | `recordId` | `keyContext` | Plaintext |
|---|---|---|---|---|---|---|
| Personal blob (recents) | personal | the signed-in user | `personal-blob` | the blob type, such as `recent-places` | `parchment-personal-v1` | JSON |
| Collection metadata | collection key at the collection's `metadataKeyVersion` | owner | `collection-metadata` | collection id | `parchment-collection-metadata-v1` | JSON `{name?, description?, icon?, iconPack?, iconColor?, isPublic?}` |
| Collection point (a place in a private collection) | collection key at the current `metadataKeyVersion` | owner | `encrypted-point` | point id | `parchment-collection-<collectionId>` | JSON, below |
| Route metadata | route metadata | owner | `route-metadata` | route id | `parchment-route-metadata-v1` | JSON `{name?, description?, icon?, iconPack?, iconColor?}` |
| Route body (private routes) | route body | owner | `route-body` | route id | `parchment-route-body-v1` | `RouteBody` JSON |
| Canvas metadata (private canvases) | canvas metadata | owner | `canvas-metadata` | canvas id | `parchment-canvas-metadata-v1` | JSON `{name?, description?, icon?, iconPack?, iconColor?, style?}` |
| Canvas body (private canvases) | canvas body | owner | `canvas-body` | canvas id | `parchment-canvas-body-v1` | `CanvasBody` JSON |
| Trip metadata | trip metadata | owner | `trip-metadata` | trip id | `parchment-trip-metadata-v1` | JSON `{name?}` |
| Trip body | trip body | owner | `trip-body` | trip id | `parchment-trip-body-v1` | JSON `{request, trip}` |
| Passkey slot (`wrappedKm`) | PRF wrap key | the signed-in user | `wrapped-master-key` | the credential id (base64url, as the server gives it) | `parchment-prf-wrap-v1` | the **base64 text** of the seed (44 characters), not the raw bytes |
| Seed on this device | seed-wrap key | the device id | `seed-wrap` | `local` | `parchment-seed-wrap-v1` | the **raw** 32 seed bytes |
| Device transfer `sealedSeed` (13i) | device transfer key | the session id | `device-transfer` | `<receiver public key base64>\|<sender public key base64>` | `parchment-device-transfer-v1` | the base64 text of the seed |
| User metadata field (not used by the Library; ported for its vector) | metadata | the signed-in user | `user-metadata` | the field name | `parchment-metadata-v1` | the string |

**Collection points** carry `{externalIds, name, address, lat, lng, icon, iconPack, iconColor, frequentType}`, with `address` and `frequentType` written as `null` when absent. When reading, fill in what's missing: `externalIds` `{}`, `name` `""`, `address` `null`, `icon` `map-pin`, `iconPack` `lucide`, `iconColor` `#F43F5E` and `frequentType` `null`. The point id is minted by the client before the request (a random UUID, 8–64 characters), because the AAD binds it.

**Collection metadata fallbacks.** Older envelopes were sealed differently, so try these in order and use the first that opens (`decryptCollectionMetadata`):

1. The key at `metadataKeyVersion` with the standard AAD.
2. The same key with `keyContext` set to `parchment-collection-<collectionId>`.
3. Owner only: the version 1 key with the standard AAD.

**Collection share envelope** (`collection-share.ts`). A sealed pair under the collection share key, holding JSON `{collectionId, scheme, key?, keyVersion?}`. `key` is the base64 of the 32-byte collection key at `keyVersion`, and is present only for private (`user-e2ee`) collections. The recipient opens it with their own encryption key and the sender's public encryption key, and throws away an envelope whose `collectionId` doesn't match the row it came with. 13g writes them; 13b reads them.

### Signatures

Ed25519 over UTF-8 bytes; signatures are 64 bytes, sent as base64.

**v1 signable message** (`buildSignableMessage(type, payload)`): the text `{"type":"<type>"` followed by the payload's members, sorted by UTF-16 code unit, then `}`. The payload must not have its own `type`.

| Type | Payload |
|---|---|
| `wrapped-km-slot` | `{userId, credentialId, wrappedKm, wrapAlgo}` |
| `device-transfer` (13i) | `{sessionId, receiverEphemeralPub, senderEphemeralPub}` |

For example, `{"type":"wrapped-km-slot","credentialId":"…","userId":"…","wrapAlgo":"aes-256-gcm-prf-v1","wrappedKm":"…"}`.

**Canonical JSON** (`canonicalJson`, RFC 8785 as the web implements it) is used by the v2 federation signature (13g, remote shares).

- Object keys are sorted by UTF-16 code unit. An integer-like key (`0`, `12`) or a lone surrogate anywhere is an error.
- Numbers use ECMAScript `Number.prototype.toString`: `1e+21`, `1.5e-7`, `123456789012345680000`.
- **Strings escape exactly as `JSON.stringify` does:** `"` and `\`; U+0008, U+0009, U+000A, U+000C and U+000D as `\b \t \n \f \r`; every other control character below U+0020 as `\u00xx` in lowercase hex. Nothing else is escaped: `/`, non-ASCII and emoji stay literal.

**Build signable strings by hand.** Neither `JSONEncoder` (which escapes `/` unless told otherwise, and doesn't promise UTF-16 key order) nor `kotlinx.serialization` (whose key order follows declaration) guarantees these bytes. A slot whose base64 contains `/` would otherwise fail to verify on the web.

### Recovery words

The seed is 32 bytes of BIP-39 entropy, so it maps to 24 words from the English list (`seedToRecoveryWords`). The checksum is the first 8 bits of SHA-256 of the seed; the 264 bits are split into 11-bit word indices.

**Parsing (`parseRecoveryWords`):**

1. If the input, with whitespace removed, matches `^[A-Za-z0-9+/]{43}=$`, it's the old base64 key: fail with `old-key`.
2. Lowercase it, then split on any run of characters that aren't `a`–`z`. Numbering, commas and line breaks all fall away.
3. The first word not on the list fails with `unknown-word` and names that word.
4. Fewer or more than 24 words fails with `word-count`.
5. A bad checksum fails with `checksum`.

Neither platform has BIP-39. Implement it in about 40 lines, with the 2,048-word list exported from `@scure/bip39/wordlists/english` by the asset export script (see *Dependencies*).

### Platform crypto APIs

| Primitive | iOS (iOS 26) | Android (minSdk 31) |
|---|---|---|
| Random bytes | `SecRandomCopyBytes`, or `SymmetricKey(size:)` | `SecureRandom` |
| SHA-256, HMAC | CryptoKit `SHA256`, `HMAC<SHA256>` | `MessageDigest`, `javax.crypto.Mac("HmacSHA256")` |
| HKDF-SHA256 | CryptoKit `HKDF<SHA256>.deriveKey(inputKeyMaterial:salt:info:outputByteCount:)` with an empty salt | **Not in the platform.** Use Tink's `com.google.crypto.tink.subtle.Hkdf.computeHkdf("HMACSHA256", ikm, null, info, size)`, which uses a zero salt for null. A 15-line RFC 5869 over `Mac` also works. |
| AES-256-GCM with AAD | CryptoKit `AES.GCM.seal(_:using:nonce:authenticating:)`; the sealed box's `nonce`, `ciphertext` and `tag` give the envelope's parts | JCA `Cipher.getInstance("AES/GCM/NoPadding")` with `GCMParameterSpec(128, nonce)` and `updateAAD` |
| X25519 with raw 32-byte keys | CryptoKit `Curve25519.KeyAgreement.PrivateKey(rawRepresentation:)`, `sharedSecretFromKeyAgreement(with:)`, then the raw shared-secret bytes into HKDF | **Not usable natively:** JCA `XDH` wants encoded keys and varies by release. Use Tink `com.google.crypto.tink.subtle.X25519` (`publicFromPrivate`, `computeSharedSecret`). |
| Ed25519 from a 32-byte seed | CryptoKit `Curve25519.Signing.PrivateKey(rawRepresentation:)`. **Signatures are randomized,** so they verify everywhere but don't match the vectors' bytes. | **Not native below API 33.** Use Tink `com.google.crypto.tink.subtle.Ed25519Sign` (seed constructor) and `Ed25519Verify`, which are deterministic. |
| BIP-39 | **None on either platform.** Port it, with the word list as an asset. | |
| Base64 | `Data(base64Encoded:)`, `base64EncodedString()` | `java.util.Base64` (`getEncoder()`, `getUrlDecoder()`) |
| Canonical JSON | Hand-written | Hand-written |
| Passkey PRF | `ASAuthorizationPlatformPublicKeyCredentialAssertionRequest.prf` / `…RegistrationRequest.prf`, with `.inputValues` of the salt; the output's `first` is a `SymmetricKey` | Credential Manager: the PRF input rides in `requestJson` (`extensions.prf.eval.first`, base64url), and the output comes back in the response JSON's `clientExtensionResults.prf.results.first`. Whether it's there depends on the credential provider (Google Password Manager returns it). |
| Seed at rest | Keychain, `kSecClassGenericPassword`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, not synchronizable | A non-exportable Keystore AES-GCM key wrapping a file in app storage |

Android adds one dependency, `com.google.crypto.tink:tink-android`, used only through `subtle` for HKDF, X25519 and Ed25519. AES-GCM stays on JCA.

### Test vectors

Copy `web/src/test/fixtures/identity/vectors.json` into each app's unit-test resources, unchanged, and drive one test per vector from it. Don't hand-copy values. Re-copy it whenever the web regenerates it.

- **Random values.** `random` lists the bytes the random source must return, in order: nonces, then ephemeral keys. Every function that draws randomness takes an injectable source.
- **What has to match.** Every `expected` field must match exactly, except for these:

| Kind | Rule |
|---|---|
| `ed25519`, `signable-v1`, `signable-v2`, `passkey-slot` (`slotSignature`), `device-transfer` (`senderSignature`) | Android: byte-for-byte. iOS: the expected signature must verify, and the app's own signature must verify (CryptoKit randomizes). |
| `personal-blob`, `collection-metadata`, `collection-metadata-legacy-context`, `collection-point`, `sealed-record`, `collection-share` | Decrypting the expected envelope must give `opened` (compared as JSON values), and the app's own envelope with the injected nonce must open to the same value. Byte-identical envelopes are expected when the app writes the JSON in the web's field order and number format; a mismatch there is a warning, not a failure. |
| `friend-share-v2`, `relationship-id` | Skipped until Friends ports ECIES v2 |

**Which phase needs which.** This phase runs all of them except the skipped ones. 13i adds nothing new: `device-transfer` and `canonical-json` already run here.

## The identity on the device

### Seed storage (`key-storage.ts`)

The web keeps the seed in `localStorage` wrapped under a key the server hands out per device, so "Sign out other devices" makes every other browser's copy unreadable. The apps keep that property and also work offline:

1. **Stored:** the seed as a v2 envelope under the seed-wrap key (AAD above, with the device id from 11). It goes in the Keychain or Keystore-backed storage, keyed by server URL and user id, so another account or server never reads it.
2. **Wrap secret:** `GET /users/me/devices/<deviceId>/wrap-secret` returns `{ secret }` (base64), made on first request. Keep a copy beside the envelope, so the app opens the seed offline.
3. **At launch, when online:** fetch the secret again. If it differs from the stored copy, the envelope was revoked by a sign-out of other devices: delete the envelope and the copy. The identity then reads as *Needs restore*.
4. **At sign-out:** delete both, as the web's `identityStore.clear()` does.

### Identity states (`identity.store.ts`)

`GET /users/me/identity` gives `{ handle, signingKey, encryptionKey, kmVersion, domain }`. Combined with the local seed:

| State | When | Settings shows |
|---|---|---|
| Loading | while the identity request runs | a spinner in the Identity section |
| Unavailable | the request failed and nothing is cached | `friends.identity.unavailableDescription` |
| **Needs setup** | no local seed, and the server has no `signingKey` | Set up |
| **Needs restore** | no local seed, but the server has keys | Enter recovery words |
| **Out of sync** | the local seed's public keys differ from the server's (another device rotated) | the warning, with Sync with passkey |
| **Ready** | the local keys match | Identity and Encryption keys |

**Reconciling at launch** (`verifyAndSyncKeys`), when a seed is stored:

- If the derived public keys equal the server's: ready.
- If the server has no keys: `PUT /users/me/keys { signingKey, encryptionKey }`, then refresh.
- Otherwise: out of sync. Never overwrite the server's keys.

Every phase reads the seed through one accessor. It returns the seed when the state is *ready* or *out of sync*, so whatever still opens stays readable, as on the web. Writes that seal with the seed are refused while out of sync (personal blobs fail with the out-of-sync error). Records that won't open stay in lists as locked or unreadable rows; they never disappear.

### Setting up (`startSetup`, `completeSetup`)

1. Generate a seed and derive its keys. Show the 24 words.
2. On confirm: `PUT /users/me/keys`. A 409 means the account already has keys: show "Your account already has keys. Restore them with your recovery words or a passkey instead." and stop.
3. Store the seed, then refresh the identity.
4. Mark the words saved if the user passed the word check (see *Reminder*).
5. Offer a passkey for recovery (`PasskeyOfferContent`), then finish.

Cancelling before step 2 throws the seed away.

### Restoring with recovery words (`importIdentityFromRecoveryWords`)

1. Parse the words. Each parse error maps to its own message (see *Copy*).
2. Derive the keys. If the server has a `signingKey` that differs from the derived one, fail with `mismatch`, "Those words don't match this account".
3. Store the seed. If the server had no keys, register them.
4. Mark the words saved.

### Passkey recovery slots (`passkey-prf.ts`, `passkey-slot.service.ts`)

A **slot** is the seed wrapped under one passkey's PRF output, so tapping that passkey on any device unlocks the identity.

**Building a slot** (`buildWrappedKmSlot`):

1. `wrapKey` = HKDF(prfOutput, `parchment-prf-wrap-v1`).
2. `wrappedKm` = the v2 envelope of the seed's base64 text.
3. `wrapAlgo` = `aes-256-gcm-prf-v1`.
4. `slotSignature` = Ed25519 with the identity's signing key over the v1 signable `wrapped-km-slot` message.
5. `POST /users/me/wrapped-keys { credentialId, wrappedKm, wrapAlgo, slotSignature }`.

**Where the PRF output comes from:**

| Flow | Request | Fallback |
|---|---|---|
| Adding a passkey (`enrollPasskeySlot`) | `POST auth/passkeys/register/options` already asks for PRF. Read `prf.results.first` from the registration. | If missing, assert that one credential: `POST auth/passkeys/:credentialId/prf-enroll/options`, then read the assertion's output. Still missing: the passkey is for sign-in only. |
| Turning on recovery for an existing passkey (`enrollExistingPasskeyAsSlot`) | `POST auth/passkeys/:credentialId/prf-enroll/options`, then the assertion | `prf-unavailable` |
| Unlocking (`unlockSeedWithPasskey`) | `POST auth/passkeys/prf-assert/options`, then the assertion; or the output already returned by a passkey sign-in | — |

**The PRF output never reaches the server.** Before posting any WebAuthn response (register verify, authenticate verify), remove `clientExtensionResults.prf.results` and keep `prf.enabled` (`withoutPrfOutput`). Both apps already strip it (01); keep the output in memory for the slot or unlock instead of discarding it.

**PRF input.** The server sends `extensions.prf.eval.first` as base64url. It's always the constant salt (`31e086b6…a076`, from the `prf-salt` vector), and the apps pass the server's value through rather than their own.

**Unlocking** (`unlockSeedWithPasskey`):

1. Fetch the identity. It must have a `signingKey`.
2. `GET /users/me/wrapped-keys`. With no slots, fail.
3. Use the prefetched PRF output if its credential has a slot; otherwise run the PRF assertion.
4. No PRF output: "This passkey doesn't support PRF, or your browser didn't return a PRF output. Try a different passkey or use your recovery words." The tapped credential has no slot: "The passkey you tapped has no recovery slot. Use a different passkey or use your recovery words."
5. **Verify** the slot's signature with the server's `signingKey` and the user id from `GET auth/sessions/current`. If it fails, refuse: the server may have swapped the slot.
6. `wrapAlgo` must be `aes-256-gcm-prf-v1`. Unwrap. The seed must be 32 bytes.
7. Derive its signing key. It must equal the server's `signingKey`; otherwise refuse to store it.
8. Store the seed. Fire and forget `POST /users/me/wrapped-keys/:credentialId/used`.

**After a passkey sign-in** (`autoUnlockAfterSignIn`): when there's no local seed and the account has slots, unlock straight away. If the sign-in assertion carried a PRF output, use it, so one tap does both. Otherwise wait 250 ms, then run a second assertion with the progress copy `auth.passkey.restoringTitle` / `restoringDescription` and the success copy `auth.passkey.restoredSuccess`. A cancel is silent. A failure shows `auth.passkey.restoreFailed` with an action to Settings → Account (`notifications.manageIdentity`).

**Passkeys page additions** (`PasskeyList.vue`, page from 01):

- A **Recovery** state on each row: `settings.auth.passkeys.recoveryOn` when the credential has a slot (`GET /users/me/wrapped-keys`), otherwise a **Turn on** action (`turnOnRecovery`). While the identity isn't ready, it reads `setupIdentityFirst` and isn't actionable.
- **Add passkey** also builds a slot. When the authenticator needed a second tap, show `secondTapToast` before it. When no PRF came back, show `addNoRecoveryFallback`.
- **Turn on:** success `recoveryOnSuccess`; `prf-unavailable` gives `cannotUseForRecovery`; anything else gives `recoveryFailedFallback`. A cancel is silent.
- **Deleting** a passkey that had a slot deletes the slot with it (server foreign key). The web then offers `refreshKeysTitle` / `refreshKeysDescription` / `refreshKeysAction`, which opens Rotate keys. That offer waits for 13i; until then, delete without it.

### Personal blobs (`personal-blob.service.ts`)

The generic encrypted per-user document. 13d is its first user.

- **Load:** `GET /users/me/blobs/:type`. A **204 with no body** means none; treat 404 the same. Open `encryptedBlob` with the personal key and the personal-blob AAD. A failure is *unreadable*, kept distinct from a network error.
- **Save:** seal the JSON, then `PUT /users/me/blobs/:type { encryptedBlob, nonce: "", kmVersion }`.
  - `kmVersion` comes from `GET /users/me/identity`, fetched once per launch, and only after checking the server's `signingKey` is this seed's. If it isn't, the save fails as out of sync.
  - A 409 means the keys moved on: clear the cached version and report out of sync.
- **Delete:** `DELETE /users/me/blobs/:type`. A 404 is fine.

### Reminder (`RecoveryWordsHint.vue`)

A small prompt in the dashboard's top bar, beside the account button, titled `settings.identity.recoveryKey.hint.title`.

- **Shown** when all of these hold: the identity is ready, not out of sync, the words aren't saved for the current signing key, and the snooze has passed (or was never set).
- **Tap** opens the words in view mode.
- **`hint.later`** snoozes for 120 days.
- **"Saved for"** is the base64 signing public key the words were last confirmed for, so new keys read as unsaved again.

Both values follow the account through 11b's `app.security`.

**iOS:** instead of a separate key button, the reminder badges the account button with a small red dot on the edge of its circle. It also leads the account menu with `hint.title`, which opens the words, and `hint.later`. This keeps the header to a search field and one circle, follows the iOS badge convention, and leaves the field its full width.

## Settings → Account

Two sections below Passkeys, as on the web (`IdentitySettings.vue`). Out of sync puts a warning above both.

**Out of sync** (warning):

- `friends.identity.staleTitle` and `staleDescription`.
- A **Sync with passkey** button (`syncWithPasskey`, a fingerprint icon) runs the unlock. A cancel is silent. A failure shows its message under the button.

**Identity** (`friends.identity.title`), by state:

- **Loading:** the title with a spinner.
- **Unavailable:** the title with `unavailableDescription`.
- **Needs restore:** `importDescription`, with **Enter recovery words** (`importButton`), which opens Restore.
- **Needs setup:** `setupDescription`, with **Set up identity** (`setupButton`), which opens Setup.
- **Ready** (`configuredDescription`):
  - **Username** (`username`, `usernameDescription`):
    - Shows the handle (`alias@server`) with **Edit** (`edit`), or **Set** (`set`) when there's no alias, and the hint `shareHandleHint` under it.
    - **Editing:** an inline field with the placeholder `onboarding.alias.placeholder`.
    - **Valid input** is 3–30 characters of letters, numbers and underscores (`isValidAlias`); while invalid, show `onboarding.alias.hint`.
    - **Availability** is checked 400 ms after typing stops (`GET /users/alias/check?alias=`), with a checking, available or taken mark (`AliasInput`). Taken shows `onboarding.alias.aliasTaken`. The user's own alias always counts as available.
    - **Save** (enabled when valid, changed and not taken) sends `PATCH /users/me/alias { alias }` and shows the new handle. A failure shows the server's message, else `friends.identity.updateFailed`. **Cancel** restores the field.
  - **Server** (`server`, `serverDescription`): the handle's domain.

**Encryption keys** (`friends.security.title`, `description`), ready only:

- **Recovery words:**
  - `recoveryKey` with `recoveryKeyDescription` and **View words** (`viewKey`).
  - When the words aren't saved for the current keys, the description becomes `recoveryKeyUnsavedDescription` and the action **Save words** (`saveWords`).
- *Rotate encryption keys* and *Set up another device* come with 13i.

### Setup sheet (`RecoveryWordsDialog` mode `setup`)

1. **Words.** Title `settings.identity.recoveryKey.setup.title`, then `setup.description`.
   - The 24 words in a numbered grid, in a dashed card. Tapping the card copies them space-separated, with `setup.keyCopiedToast`; its label flips between `view.copyToClipboard` and `view.copied`.
   - Below: a shield icon and `setup.importantDescription`.
   - **Check my copy** (`check.start`, optional) hides the words and asks for one random word: `check.prompt`, labelled `check.wordLabel` with its number. The answer is trimmed and compared in lowercase. **Show my words again** (`check.showAgain`) goes back.
   - **Continue** (`general.continue`) is enabled once the words exist and, during a check, only once it's passed. It runs *Setting up*. A failure shows its message, else `setup.failedFallback`.
2. **Passkey offer.** Title `passkeyOffer.title`, then `passkeyOffer.description`, and an info note `passkeyOffer.alertDescription`.
   - When the account already has a passkey without a slot: a row `passkeyOffer.existingLabel` / `existingHint` with **Use this passkey** (`useExisting`) as the primary action, and **Create a new passkey** (`addNewInstead`) as the secondary one.
   - Otherwise **Add passkey** (`addPasskey`), which registers one named after the device.
   - Errors: `cannotUseError`, `enableFailedError`.
   - **Skip for now** (`skipForNow`) finishes.
3. **Done.** The sheet closes. The Identity section now shows the handle.

### Restore sheet (mode `import`)

1. **Choose**, shown only when the account has passkey slots:
   - `import.chooseTitle`, `import.chooseDescription`.
   - **Unlock with passkey** (`unlockWithPasskey`), primary. A failure shows its message, else `import.unlockFailed`.
   - **Use recovery words instead** (`useRecoveryKeyInstead`).
   - *Pair with your other device* comes with 13i.
2. **Words:**
   - `import.typeKeyTitle`, `import.typeKeyDescription`.
   - A multi-line field labelled `import.recoveryKeyLabel`, placeholder `import.recoveryKeyPlaceholder`, with autocorrect, autocapitalisation and suggestions off.
   - **Restore** (`importAction`).
   - With slots, **Use a passkey** (`usePasskeyInstead`) goes back.
   - *Lost your words?* comes with 13i.
3. **Done:** the sheet closes.

### Words sheet (mode `view`)

- `view.title` and `view.description` (or `view.descriptionUnsaved` when unsaved).
- A warning `view.keepSecretTitle` / `keepSecretDescription`.
- The handle labelled `view.federationIdLabel`.
- The grid, labelled `view.keyLabel`, with copy.
- The same optional **Check my copy**. Passing it marks the words saved and shows `check.savedToast`.

## Data

### Endpoints

All need a session (`requireAuth`) unless noted.

| Call | Auth | Used for |
|---|---|---|
| `GET /users/me/identity` | session | Handle, public keys, `kmVersion`, domain |
| `PUT /users/me/keys { signingKey, encryptionKey }` | session | Register keys; 409 when different keys are already registered |
| `PATCH /users/me/alias { alias }` → `{ alias, handle }` | session | Username |
| `GET /users/alias/check?alias=` → `{ available }` | session | Availability |
| `GET /users/me/km-version` | session | Not used until 13i |
| `GET /users/me/devices/:deviceId/wrap-secret` → `{ secret }` | session, 60 per user | Seed wrap. `deviceId` matches `^[a-zA-Z0-9-]{8,64}$`. |
| `GET /users/me/wrapped-keys` → `{ slots: [{ credentialId, wrappedKm, wrapAlgo, slotSignature, createdAt, lastUsedAt }] }` | session | Slots |
| `POST /users/me/wrapped-keys` → 201 | session | Add or replace a slot |
| `POST /users/me/wrapped-keys/:credentialId/used` → 204 | session | Usage stamp |
| `POST auth/passkeys/prf-assert/options` | session, 30 per window | Unlock assertion |
| `POST auth/passkeys/:credentialId/prf-enroll/options` | session, 30 per window | One credential's assertion |
| `POST auth/passkeys/register/options`, `register/verify`, `authenticate/options`, `authenticate/verify` | as 01 | Now carry PRF |
| `GET /users/me/blobs/:type` → `{ encryptedBlob, nonce, kmVersion, updatedAt }` or 204 | `library:read` | Personal blobs |
| `PUT /users/me/blobs/:type { encryptedBlob, nonce, kmVersion }` → 204, 409 `{ message, kmVersion }` | `library:write` | |
| `DELETE /users/me/blobs/:type` → 204 | `library:write` | |
| `GET auth/sessions/current` | session | The user id the slot signature binds |

- **Errors** are `{ message, code? }`, localised by `Accept-Language`.
- **Permissions:** `library:read` and `library:write` come with the user's role. A user without `library:read` sees the web's upgrade banner (`UpgradeBanner feature="library"`) in place of the Library. The apps show the same message (13b).

### Stored state

| What | Where | Lifetime |
|---|---|---|
| Wrapped seed and wrap secret | Keychain / Keystore-backed storage, keyed by server and user | Until sign-out, revocation or reset |
| Derived keys | memory | The session |
| `recoveryWordsSavedFor`, `recoveryWordsRemindAfter` | per device, keyed by user | Until 11b syncs them |
| `kmVersion` | memory | One launch; cleared on 409 and on identity changes |

## Copy

Both apps reuse the web's keys (Android: `.` → `_`). Every key exists in both locales unless noted.

| Key | English |
|---|---|
| `friends.identity.title` / `.description` / `.configuredDescription` | Identity / How friends find you / How other people find and verify you |
| `friends.identity.username` / `.usernameDescription` / `.server` / `.serverDescription` | Username / Your unique name on this server / Server / The server hosting your identity |
| `friends.identity.edit` / `.set` / `.shareHandleHint` / `.updateFailed` | Edit / Set / Share this with friends so they can add you. / Failed to update alias |
| `friends.identity.setupButton` / `.setupDescription` | Set up identity / Set up a handle so friends can find you |
| `friends.identity.importButton` / `.importDescription` | Enter recovery words / Your identity exists on this server, but you need to enter your recovery words to use it on this device. |
| `friends.identity.unavailableDescription` | Couldn't load your identity. Check your connection and try again. |
| `friends.identity.staleTitle` / `.staleDescription` / `.syncWithPasskey` | This device is out of sync / Your keys were rotated on another device… / Sync with passkey |
| `friends.security.title` / `.description` | Encryption keys / Your private keys encrypt your data end-to-end |
| `friends.security.recoveryKey` / `.recoveryKeyDescription` / `.recoveryKeyUnsavedDescription` / `.viewKey` / `.saveWords` | Recovery words / A backup of your encryption keys… / Your recovery key is now 24 words… / View words / Save words |
| `onboarding.alias.placeholder` / `.hint` / `.aliasTaken` | username / 3-30 characters, letters, numbers, and underscores only. / This username is already taken. |
| `settings.identity.recoveryKey.setup.*` | title, description, importantDescription, generating, keyCopiedToast, failedFallback |
| `settings.identity.recoveryKey.check.*` | prompt, wordLabel, start, showAgain, savedToast |
| `settings.identity.recoveryKey.passkeyOffer.*` | title, description, alertDescription, existingLabel, existingHint, useExisting, addNewInstead, addPasskey, skipForNow, cannotUseError, enableFailedError |
| `settings.identity.recoveryKey.import.*` | chooseTitle, chooseDescription, unlockWithPasskey, useRecoveryKeyInstead, unlockFailed, typeKeyTitle, typeKeyDescription, recoveryKeyLabel, recoveryKeyPlaceholder, importAction, usePasskeyInstead |
| `settings.identity.recoveryKey.import.unknownWord` / `.wordCount` / `.wrongOrder` / `.oldKey` / `.invalidKey` / `.failed` | “{word}” isn't a recovery word. Check the spelling / Enter all 24 words / Those words don't fit together. Check their order / Old recovery keys no longer work… / Those words don't match this account / Couldn't restore. Check your connection and try again |
| `settings.identity.recoveryKey.view.*` | title, description, descriptionUnsaved, keepSecretTitle, keepSecretDescription, federationIdLabel, keyLabel, copyToClipboard, copied |
| `settings.identity.recoveryKey.hint.title` / `.later` | Save recovery words / Remind me later |
| `settings.auth.passkeys.columns.recovery`; `settings.auth.passkeys.recoveryOn` / `.turnOnRecovery` / `.turnOn` / `.setupIdentityFirst` / `.secondTapToast` / `.addNoRecoveryFallback` / `.recoveryOnSuccess` / `.cannotUseForRecovery` / `.recoveryFailedFallback` | Recovery / Recovery on / Turn on recovery / Turn on / Set up identity first / One more tap to finish setup. / Passkey added for sign-in only… / Recovery on. Use this passkey on any device. / This passkey can't be used for recovery. / Couldn't turn on recovery. |
| `auth.passkey.restoringTitle` / `.restoringDescription` / `.restoredSuccess` / `.restoreFailed` | Restoring your data… / Tap your passkey one more time to unlock your encrypted data. / Your data is ready. / Couldn't restore your data — try again from Settings → Encryption keys. |
| `notifications.manageIdentity` | (the action label that opens Settings → Account) |

**Hard-coded on the web, so new keys are needed** (see *Dependencies*): "Your account already has keys…", the two passkey unlock failures in *Unlocking*, and "Couldn't sync. Try again."

## Components

Files mirror the web's: `lib/identity/`, `services/identity/`, `stores/identity/`, `components/identity/`.

### iOS

- **Crypto:** CryptoKit only, in `lib/identity/` (`CryptoEnvelope.swift`, `KeyDerivation.swift`, `LibraryCrypto.swift`, `CollectionShare.swift`, `Signing.swift`, `CanonicalJSON.swift`, `RecoveryWords.swift`, `PasskeyPRF.swift`). Zero key and seed buffers after use where `Data` allows it.
- **PRF:** extend `WebAuthn.swift` to set `prf = .inputValues(.init(saltInput1: salt))` on assertion and registration requests, and return `credential.prf?.first` beside the response it already builds.
- **Settings:** `Section`s in the Account `Form`, rows as `LabeledContent`. The handle is selectable monospaced text. The out-of-sync warning is a section header with `exclamationmark.triangle.fill` in the warning colour. HIG: [Settings](https://developer.apple.com/design/human-interface-guidelines/settings).
- **Sheets:** each flow is a `NavigationStack` in a `.sheet` with `.presentationDetents([.large])`, steps pushed in place. The primary action is `.borderedProminent` at the bottom; secondary actions are `.borderless`. The words grid is a two-column `Grid` of numbered, monospaced, selectable words. The word field uses `.textInputAutocapitalization(.never)`, `.autocorrectionDisabled()` and `.privacySensitive()`. The words view sets `.privacySensitive()` too, so the app switcher snapshot redacts it. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Privacy](https://developer.apple.com/design/human-interface-guidelines/privacy).
- **Copy confirmation:** `sensoryFeedback(.success)` plus the transient banner from 10.
- **Reminder:** a small capsule button with `key.fill` beside the account button; a long press offers "Remind me later" in a `Menu`.

### Android

- **Crypto:** JCA AES-GCM plus Tink `subtle`, in `lib/identity/`. Seed storage through a Keystore key (`KeyGenParameterSpec`, `PURPOSE_ENCRYPT or PURPOSE_DECRYPT`, GCM, no user authentication), with the envelope in a private file.
- **PRF:** extend the Credential Manager calls to keep `clientExtensionResults.prf.results.first` (base64url) from the response JSON before `PasskeyResponse` strips it.
- **Settings:** `ListItem` rows in the Account screen, the handle in a monospaced `Text` with `SelectionContainer`. The warning is a tonal `Card` in the app's amber warning colours with a `FilledTonalButton`. M3: [Lists](https://m3.material.io/components/lists/overview), [Cards](https://m3.material.io/components/cards/overview).
- **Flows:** full-screen dialogs (`Dialog` with `usePlatformDefaultWidth = false`) holding a step `AnimatedContent`, the primary action a filled `Button`. The words grid is a `LazyVerticalGrid` of two columns. The word field is an `OutlinedTextField` with `KeyboardOptions(autoCorrectEnabled = false, capitalization = None, keyboardType = Password visible)`. The words screen sets `FLAG_SECURE` while shown. M3: [Dialogs](https://m3.material.io/components/dialogs/overview).
- **Copy confirmation:** a `Snackbar` on Android 12; on 13+ the system clipboard preview, with the clip marked sensitive (`ClipDescription.EXTRA_IS_SENSITIVE`).
- **Reminder:** a small `AssistChip` with a key icon beside the account button; a long press opens a `DropdownMenu` with "Remind me later".

## Dependencies (outside the apps)

1. **Word list.** `scripts/export-native-assets.ts` exports the BIP-39 English list to `ios/Parchment/Resources/bip39-english.txt` and `android/app/src/main/assets/bip39-english.txt`, one word per line. Done: `writeRecoveryWordList` writes the 2048 words of the web's `@scure/bip39` English list (the one `recovery-words.ts` uses), `\n`-separated with a trailing newline, to both paths. iOS picks the file up on the next `xcodegen`.
2. **Web i18n.** New keys for the hard-coded strings in *Copy*: `settings.identity.recoveryKey.setup.alreadyHasKeys`, `settings.identity.recoveryKey.import.noPrfOutput`, `settings.identity.recoveryKey.import.noSlotForPasskey`, `friends.identity.syncFailed`. Use them on the web too. Done: all four, used by `identity.service.ts`, `passkey-slot.service.ts` and `IdentitySettings.vue`.
3. **Vectors.** No change. The apps copy the file. Done: nothing exported; `web/src/test/fixtures/identity/vectors.json` is the file to copy.
4. **Domain files.** Passkeys stay limited to the linked domain (01), so PRF unlock works against Production only. Dev builds test it there.

## Acceptance checks

1. **Vectors.** Every vector in `vectors.json` passes on both apps, by the rules in *Test vectors*.
2. **Web to app.** An account set up on the web, restored in the app with the 24 words, reaches *ready*, and `GET /users/me/blobs/search-history` (written by the web) opens.
3. **App to web.** An identity set up in the app restores on the web with its words. A personal blob the app wrote opens on the web.
4. **Passkey unlock.** On Production, a passkey sign-in on a fresh install with a recovery slot unlocks in the same tap when the provider returns PRF (iCloud Keychain does). Otherwise a second prompt with the restoring copy appears.
5. **Slots both ways.** A slot the app made unlocks the web, and a slot the web made unlocks the app.
6. **Tampered slot.** Changing a byte of `slotSignature` on the server makes unlock refuse, and nothing is stored.
7. **Out of sync.** After rotating keys on the web, the app shows the warning. Sync with passkey clears it.
8. **Revocation.** "Sign out other devices" from the web, then reopening the app online, leaves it in *Needs restore*. Opening it offline first still shows the data, until the next online launch.
9. **Sign-out** removes the seed: signing back in needs a restore.
10. **Word errors.** An unknown word, 23 words, swapped words and the old base64 key each show their own message. Words with numbers and line breaks pasted from a password manager restore.
11. **Username.** A taken alias shows taken within half a second of stopping typing; a valid free one saves and the handle updates.
12. **Reminder.** Shown after setup without the check; hidden after passing it; "Remind me later" hides it.
13. **Unit tests** cover the vectors, the identity states and reconciliation, the seed-wrap revocation path, parse errors, and that the PRF output is stripped from every request body.

## Screenshots

`--session-token` from 01; the identity state is whatever the account has, so use one test account per state.

| Name | State | Web route |
|---|---|---|
| `light-settings-identity-setup` | Needs setup | `/settings/account` |
| `light-settings-identity-ready` | Ready | `/settings/account` |
| `dark-settings-identity-ready` | Ready, dark | `/settings/account` |
| `light-settings-identity-stale` | Out of sync | `/settings/account` |
| `light-identity-setup-words` | Setup sheet, words | `/settings/account` → Set up identity |
| `light-identity-setup-check` | Word check | same, Check my copy |
| `light-identity-passkey-offer` | Passkey offer | same, Continue |
| `light-identity-restore-choose` | Restore, choose | Enter recovery words |
| `light-identity-restore-words` | Restore, words with an error | same, Use recovery words instead |
| `light-identity-words-view` | View words | View words |
| `light-passkeys-recovery` | Passkeys with Recovery on and Turn on rows | `/settings/account/passkeys` |
| `light-recovery-hint` | The reminder in the top bar | `/` |

Debug launch arguments: `--route identity-setup|identity-restore|identity-words`.

## Platform differences

- **Seed storage (both):** the web keeps only the wrapped envelope and fetches the wrap secret on every load, so it can't open encrypted data offline. The apps keep the secret beside the envelope in the Keychain or Keystore and check it at each online launch. Revocation still lands, at the next online launch rather than the next page load.
- **Ed25519 on iOS:** CryptoKit signs with randomness, so the apps' slot signatures differ from the web's for the same input. Both verify; nothing compares signature bytes.
- **Words view (both):** hidden from screenshots and the app switcher (`privacySensitive` / `FLAG_SECURE`), and copies are marked sensitive. The web can't do either.
- **Passkey names:** the web names a new passkey after the browser; the apps use the device model.
- **Reminder (both):** a chip beside the account button instead of the web's sidebar footer row.
- **Android storage keys.** The seed envelope and wrap secret are the secure store's `seed:<accountId>` and `wrap-secret:<accountId>`, so 13a's sign-out wipe removes them.
  - The last identity response is cached in the account `documents` table as `identity`, so Settings paints offline instead of reading *Unavailable*.
  - "Words saved for" and "remind after" (epoch ms) are account `settings` rows under `app.security.recoveryWordsSavedFor` and `app.security.recoveryWordsRemindAfter`, ready for 11b.
- **Android verifies a slot with the open account's user id,** which `GET auth/sessions/current` returned when the account opened. It doesn't fetch the session again at unlock.
- **Android debug flag:** `--ez allow-screenshots true` drops `FLAG_SECURE` from the words screens so their screenshots can be taken.
- **Android reminder is icon-only:** a key with a primary badge dot (the web's collapsed `RecoveryWordsHint`) in a 48 dp target, labelled with `hint.title`, so the dashboard search field keeps its placeholder on one line. Long press offers `hint.later`. M3: [Badges](https://m3.material.io/components/badges/overview), [Icon buttons](https://m3.material.io/components/icon-buttons/overview).
- **Copying the words (iOS):** iOS has no "sensitive" clip flag, so the copy is marked `localOnly`: it stays off Universal Clipboard and other devices.
- **Restore without slots (iOS):** when the account has no passkey slots, the Restore sheet opens straight on the words step rather than showing an empty choice.
- **iOS storage keys match Android's.** The last identity response is the account `documents` row `identity`; "words saved for" and "remind after" (epoch ms) are the `settings` rows `app.security.recoveryWordsSavedFor` and `app.security.recoveryWordsRemindAfter`. 11b syncs both through `app.security`, sending "remind after" as an ISO string as the web does.
- **iOS also verifies a slot with the open account's user id,** not a second `GET auth/sessions/current`.

## Known gaps

- **Offline writes:** a save without a connection fails with the error rather than queueing (see *Deferred*).
- **No live updates** until Realtime: changes from other devices land at the next foreground.

## Open questions

1. **Setup title says "Federation Identity".** `settings.identity.recoveryKey.setup.title` is jargon, and Title Case where the rest is sentence case. The apps use the key as it is. Suggest "Save your recovery words".
2. **No encryption-format document.** `parchment-docs` has no `development/encryption-format` or `usage/encryption` page; this spec and `vectors.json` are the only record of the format. Publish this *Crypto core* section there.
3. **Plaintext recents on the web.** `recents-blob.service.ts` mirrors the *decrypted* recents into `localStorage` (`recents-<blobType>`), outside the wrapped seed. The apps keep their mirror in app-private storage with file protection (13d). Should the web encrypt it under the personal key?
4. **Friend pins without AAD.** `key-pinning.ts` seals pins with the legacy sealed pair under the personal key, with no AAD. New writes elsewhere use v2 envelopes. 13g matches the web; should pins move to a v2 envelope?
5. **Ed25519 private key reuse.** The HKDF signing output is used directly as the Ed25519 seed, and the X25519 output as the scalar. That's sound, but the docs call the signing output a "private key"; implementers must not hash it again.
6. **"Sign out other devices" and offline apps.** The apps keep the wrap secret to work offline, which delays revocation until the next online launch. Acceptable, or should a revoked device also wipe on any 401 from the wrap-secret endpoint?
7. **`StaleKeysError` copy** is English in code ("Your keys changed on another device…"). It needs a key.
