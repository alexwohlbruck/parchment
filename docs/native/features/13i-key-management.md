# 13i · Library: key management

Three rare flows that change the identity itself:

- **Rotate encryption keys.** A new seed: every encrypted record, share and passkey slot moves to it in one commit, and the user saves 24 new words.
- **Set up another device.** Hand the seed to a new phone or browser by QR code, with a 6-digit code both screens must agree on.
- **Reset.** For someone who has lost every way back: erase the encrypted data and start a new identity.

Builds on every earlier phase: rotation re-seals what 13b–13g read and write. This phase clones:

- `web/src/services/identity/key-rotation.service.ts`, `lib/identity/rotation/` (`rebuild-records.ts`, `rotation-errors.ts`) and `components/identity/RotateKeysDialog.vue`
- `stores/identity/identity.store.ts` (`rotateKeys`, `resetIdentity`, `requestRotateKeys`)
- `lib/identity/device-transfer.ts`, `services/identity/device-transfer.service.ts` and `components/identity/TransferIdentityDialog.vue`
- `services/identity/identity-reset.service.ts`, `components/identity/ResetVerifyStep.vue`, the reset path of `RecoveryWordsDialog.vue` ("Lost your words?") and `components/dialogs/type-to-confirm`
- `lib/identity/key-pinning.ts` (`keepPinsAcrossSeedChange`)
- in `PasskeyList.vue`, the offer to refresh keys after deleting a passkey with a slot

## Scope

**In this phase:**

1. **Settings → Account → Encryption keys** gains **Rotate encryption keys** and **Set up another device**.
2. **Rotating:** every step of the web's orchestrator, one passkey tap per slot, new words, an atomic commit.
3. **Device transfer:** this device as the sender (scanning) or the receiver (showing a QR), from Settings and from the Restore sheet's **Pair with your other device**.
4. **Reset**, from the Restore sheet's **Lost your words?**.
5. After deleting a passkey that had a recovery slot, offering to rotate.

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Re-sealing friend location pins and Lookout data during rotation (`friendPins` in the commit) | Friends, Lookout | The web doesn't send them either; see *Open questions* |
| Delivering revocations to friends after a reset (`/users/me/revocations/*`) | Friends | |

## Rotating keys (`rotateMasterKey`)

**Entry:** the **Rotate encryption keys** row (`friends.security.rotateKeys`, with `rotateKeysDescription` and the action `friends.security.rotate`). Not offered while the identity is out of sync: "Your keys changed on another device. Unlock them here first."

### Sheet (`RotateKeysDialog.vue`)

1. **Before:**
   - `friends.rotateKeys.title`, `.description` and `.subDescription`.
   - Under `friends.rotateKeys.beforeYouContinue`, four points: `warning.newWords`, `warning.tapEach`, `warning.keepOpen` and `warning.failsSafe`.
   - Cancel (`friends.cancel`) and **Rotate** (`friends.rotateKeys.action`).
2. **Running** (`runningTitle`, `runningDescription`): a progress line per phase (below). The sheet can't be dismissed, and the screen stays awake.
3. **New words** (`recoveryWordsTitle`, `recoveryWordsDescription`): the setup words view from 13, with its optional check. **Continue** commits. Backing out cancels the rotation, and nothing changes.
4. **Done:**
   - `doneTitle` and `doneDescription`.
   - Any slot that couldn't be re-sealed is listed under `notResecuredTitle`, with `slotWarning` and its reason (or `unknownReason`).
   - Close (`friends.rotateKeys.close`).
5. **Failed:**
   - `failedTitle`, with the error, or `failedFallback`.
   - A conflict says another device changed keys first.

### Phases

| Progress key | Step |
|---|---|
| `progress.starting` | Generate the new seed and keys. Derive old and new personal keys. |
| `progress.listing` | `GET /users/me/blobs` |
| `progress.reencryptBlob` (`{index}`/`{total}`) | Each blob: `GET /users/me/blobs/:type`, open with the old personal key, re-seal with the new one (same AAD). A 204 or 404 is skipped. |
| `progress.reencryptCollection` | `GET /library/collections`, owned only. For each with `metadataEncrypted` or `scheme: user-e2ee`: re-seal the metadata at the **same** `metadataKeyVersion` with the new seed's key. For private ones, `GET …/encrypted-points` and re-seal each point at the same version and id. |
| (no label) | Routes, canvases and trips (`GET /library/routes`, `/library/canvases`, `/library/trips`): re-seal each `metadataEncrypted` and `bodyEncrypted` with the new seed's per-record keys |
| (no label) | **Outgoing shares** (`GET /sharing/outgoing`): every live (`pending` or `accepted`) share of a private collection is re-sealed with the new encryption key and the new collection key (same version). A recipient on another server aborts the rotation (see *Errors*). A recipient whose key is unknown aborts it too. |
| (no label) | **Incoming shares** (`GET /sharing/incoming`): each live collection share is opened with the old encryption key and re-sealed to its sender with the new key, so this user can still open it. One that won't open, or whose sender's key is unknown, is left out. |
| `progress.resealingSlot` | `GET /users/me/wrapped-keys`. For each slot, assert *that* credential with PRF (`POST auth/passkeys/:credentialId/prf-enroll/options`) and build a new slot for the new seed, signed with the new signing key. A cancel or missing PRF records the slot as not re-sealed and carries on. |
| `progress.confirmingRecoveryWords` | Show the new words (sheet step 3) |
| `progress.committing` | `POST /users/me/km-version/commit` (below) |
| `progress.storingSeed` | Store the new seed (13), keeping the friend pins readable under the new personal key (`keepPinsAcrossSeedChange`) |
| `progress.done` | Refresh the identity. Mark the words saved if the check passed. |

**Every record must open under the old seed.** If any blob, collection, point, route, canvas or trip doesn't, abort before the commit (`RotationAbortedError`, `unreadable`): once the old seed is gone, a skipped record is lost for good.

**Commit body:**

```
{ expectedCurrent: <kmVersion from GET /users/me/km-version>,
  signingKey, encryptionKey,                         // new public keys, base64
  blobs:       [{ blobType, encryptedBlob }],
  collections: [{ id, metadataEncrypted?, points?: [{ id, encryptedData }] }],
  routes | canvases | trips: [{ id, metadataEncrypted?, bodyEncrypted? }],
  shares:         [{ id, encryptedData, nonce }],
  incomingShares: [{ id, encryptedData, nonce }],
  slots: [{ credentialId, wrappedKm, wrapAlgo, slotSignature }],
  recoveryKeyConfirmed: true }
```

The server applies it in one transaction and returns `{ kmVersion }`.

**Errors:**

- **409:** `expectedCurrent` lost a race (another device rotated). Show the conflict message; nothing changed.
- **422:** the commit misses a record or is blocked. Show the server's `message`.
- **Aborts before the commit:**
  - The web's hard-coded messages (see *Dependencies*): "Stop sharing your private collections with {handles} first. They're on another server, so new keys can't reach them."; "Couldn't find {handle}'s keys, so nothing was changed. Open your friends list to refresh them, then try again."; "Couldn't read {what} with your current keys, so nothing was changed. Sign out and back in on this device, then try again."
  - Nothing has been sent.
- **Storing the seed fails after a successful commit:** the server is authoritative. The device reads as *out of sync*, and Sync with passkey (13) recovers it.

**Other devices** see *out of sync* (13) at their next launch, and recover with a passkey (their slots were re-sealed) or the new words.

### After deleting a passkey

When a passkey with a recovery slot is deleted from the Passkeys page:

- Offer `settings.auth.passkeys.refreshKeysTitle` / `refreshKeysDescription`.
- `refreshKeysAction` opens the rotate sheet (`requestRotateKeys`).

This is in case the lost device held that passkey.

## Setting up another device (`TransferIdentityDialog.vue`)

**Entry:**

- The **Set up another device** row (`friends.security.setupAnotherDevice`, `…Description`, the action `setupAction`). It opens on the chooser.
- **Pair with your other device** (`settings.identity.recoveryKey.import.pairWithOtherDevice`) in the Restore sheet. It opens as the receiver.

### Chooser

- `settings.identity.transferDevice.choose.title` and `.description`.
- **This is my current device** (`choose.currentDeviceLabel` / `.currentDeviceHint`, a camera icon), first, and only when this device has the identity.
- **This is my new device** (`choose.newDeviceLabel` / `.newDeviceHint`, a QR icon).
- Cancel.

### Receiver (new device)

1. **Preparing** (`receive.preparing`):
   - Generate an ephemeral X25519 key pair.
   - `POST /device-transfer { receiverEphemeralPub }` → `{ sessionId, expiresAt }`.
2. **Show the QR** (`receive.title`, `receive.description`):
   - The QR encodes the JSON text `{"v":1,"sessionId":"…","receiverPub":"<base64>"}`, at error correction M. Label it `receive.qrAlt`.
   - Below it, `receive.waiting` with a spinner.
   - Keep the screen at full brightness while it shows.
3. **Poll** `GET /device-transfer/:sessionId` every **2 s**:
   - **425:** not uploaded yet; keep polling.
   - **Uploaded** (`senderEphemeralPub`, `sealedSeed` and `senderSignature` all present): stop, and derive the 6-digit code from the two ephemeral public keys and the session id (13).
   - **Another error:** `transferDevice.errors.polling`.
   - **After 60 s without an upload:** stop with `errors.sessionExpired`.
4. **Verify** (`receive.verifyTitle`, `receive.verifyDescription`):
   - The 6-digit code, large, in two groups of three.
   - **Codes match — unlock** (`receive.codesMatchAction`) and Cancel.
5. **Unseal** (`receive.unsealing`):
   1. Fetch the identity (`errors.noServerIdentity` without a `signingKey`).
   2. Verify `senderSignature` over the `device-transfer` signable with the server's signing key.
   3. Open `sealedSeed` (13: transfer key, AAD and base64 seed text). The seed must be 32 bytes.
   4. Its derived signing key must equal the server's (`errors.seedMismatch`).
   5. Store it and initialise the identity.
   - Any other failure gives `errors.openFailed`.
6. **Done** (`receive.doneMessage`): close after 1.5 s.

**Cancel** at any point sends `DELETE /device-transfer/:sessionId` (fire and forget).

### Sender (current device)

1. **Scan** (`send.title`, `send.description`, with `send.viewfinderHint` over the camera view):
   - The camera, scanning for the QR.
   - Camera permission denied or unavailable: `errors.cameraAccess` / `errors.cameraUnavailable`, with a way to open Settings.
2. **Parse the code:**
   - Not JSON, or `v` isn't 1: `errors.invalidQr`.
   - No `sessionId` or `receiverPub`: `errors.missingQrData`.
3. **Seal** (`send.sealing`):
   1. Generate an ephemeral key pair and derive the 6-digit code.
   2. Seal the seed for the receiver's key, and sign the `device-transfer` signable with the identity key (13).
   3. `POST /device-transfer/:sessionId/upload { senderEphemeralPub, sealedSeed, senderSignature }`.
   - The session can fail:
     - **404, 403** or **410:** expired or used.
     - **409:** already uploaded.
   - Each shows `errors.sealUploadFailed` with the server's message.
   - No seed on this device: `errors.noSeed`.
4. **Uploaded** (`send.verifyTitle`, `send.verifyDescription`): the same 6-digit code, for the user to compare. The receiver finishes.

**Biometric gate:** before sealing, the sender confirms with the device owner, through Face ID / Touch ID or the device credential. The web can't (see *Platform differences*).

## Reset ("Lost your words?")

**Entry:** `settings.identity.recoveryKey.import.lostKeyLink` on the Restore sheet's words step.

1. **Type to confirm:**
   - Title `settings.identity.recoveryKey.reset.confirmTitle` and the warning `.confirmDescription`.
   - A field labelled `.typePromptLabel`; the user types `RESET` exactly.
   - The destructive button `.typePromptTitle` is enabled only then.
2. **Prove it's you** (`ResetVerifyStep`, `.verifyTitle`):
   - `POST /users/me/identity/reset/step-up {}` returns either:
     - `{ method: "passkey", options }`: show `.verifyPasskeyDescription` with **Use passkey** (`.usePasskey`), running a passkey assertion with those options. This works on linked servers only (01).
     - `{ method: "email" }`: show `.verifyEmailDescription` and an 8-digit code field.
   - `.emailInstead` re-requests with `{ method: "email" }`.
   - Rate limit: 10 every 15 minutes.
3. **Erase** (`.eraseAction`, destructive):
   - `POST /users/me/identity/reset { confirm: "erase-all-my-data", code? | passkey? }` → 204.
   - **401:** `.verifyFailed`. Other failures: the server's message, else `.failedFallback`.
4. **Afterwards:**
   - Clear the local seed and every decrypted cache (points, keys, recents, the collection list).
   - The identity reads *Needs setup*, and Settings opens the Setup sheet.

**What the server erases:**

- wrapped-key slots, device wrap secrets and personal blobs
- **every** collection, bookmark, canvas, route and trip (shareable ones too)
- encrypted locations and location sharing, tracked devices
- the encryption keys, shares, incoming shares, friendships and invitations

**What it keeps:** the account, its sessions and passkeys, the alias, roles, preferences, and server-key integrations.

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /users/me/km-version` → `{ kmVersion }` | session | Rotation CAS |
| `POST /users/me/km-version/commit` → `{ kmVersion }` | session | Rotation; 409, 422 |
| `GET /users/me/blobs` → `{ blobs: [{ blobType, kmVersion }] }` | `library:read` | Rotation |
| `GET /sharing/outgoing`, `GET /sharing/incoming` | `sharing:read` | Rotation |
| `POST /device-transfer { receiverEphemeralPub }` → `{ sessionId, expiresAt }` | session; 3 an hour (429) | Receiver |
| `GET /device-transfer/:id` | session, same user; one-shot | Receiver polling; 425 until uploaded, 404/403/410 |
| `POST /device-transfer/:id/upload` → 204 | session, same user | Sender; 404/403/410/409 |
| `DELETE /device-transfer/:id` → 204 | session | Cancel |
| `POST /users/me/identity/reset/step-up { method? }` | session; 10 per 15 min | Reset proof |
| `POST /users/me/identity/reset { confirm, code?, passkey? }` → 204 | session + step-up | Reset |

### Stored state

Nothing new. The seed changes in place (13's storage).

## Copy

| Key | English |
|---|---|
| `friends.security.rotateKeys` / `.rotateKeysDescription` / `.rotate` / `.setupAnotherDevice` / `.setupAnotherDeviceDescription` / `.setupAction` | Rotate encryption keys / Generate new encryption keys and re-encrypt your data under them. / Rotate / Set up another device / Share your encryption keys with a new phone or browser… / Set up |
| `friends.rotateKeys.*` | title, description, subDescription, beforeYouContinue, warning.newWords / tapEach / keepOpen / failsSafe, action, runningTitle, runningDescription, progress.starting / listing / preparing / reencryptBlob / reencryptCollection / resealingSlot / confirmingRecoveryWords / committing / storingSeed / done, recoveryWordsTitle, recoveryWordsDescription, doneTitle, doneDescription, notResecuredTitle, slotWarning, unknownReason, failedTitle, failedFallback, close |
| `settings.identity.transferDevice.choose.*` / `.receive.*` / `.send.*` / `.errors.*` | as listed in `en-US.json` (Set up another device, This is my current device, Scan this with your other device, Verify the 6-digit code matches, Codes match — unlock, …) |
| `settings.identity.recoveryKey.import.pairWithOtherDevice` / `.lostKeyLink` | Pair with your other device / Lost your words? |
| `settings.identity.recoveryKey.reset.*` | confirmTitle, confirmDescription, typePromptTitle, typePromptLabel, verifyTitle, verifyPasskeyDescription, verifyEmailDescription, usePasskey, emailInstead, eraseAction, verifyFailed, failedFallback |
| `settings.auth.passkeys.refreshKeysTitle` / `.refreshKeysDescription` / `.refreshKeysAction` | Refresh account keys? / If this device was lost, refresh to keep your data safe. You'll tap your other passkeys. / Refresh |

## Components

### iOS

- **Rotate:** a `.sheet` with `.interactiveDismissDisabled()` while running, a `ProgressView` with the phase text, and `UIApplication.shared.isIdleTimerDisabled = true` for the duration.
- **QR:** generate with Core Image's `CIQRCodeGenerator` (`inputCorrectionLevel = "M"`), scaled with nearest-neighbour. Scan with VisionKit's `DataScannerViewController` (`recognizedDataTypes: [.barcode(symbologies: [.qr])]`). Request camera permission with the `NSCameraUsageDescription` text. HIG: [Camera access](https://developer.apple.com/design/human-interface-guidelines/privacy).
- **Sender gate:** `LAContext.evaluatePolicy(.deviceOwnerAuthentication)`.
- **The code:** `.font(.system(.largeTitle, design: .monospaced))`, grouped `123 456`.
- **Reset:** an `.alert` with a `TextField` for RESET, then a sheet for the proof, with the destructive button `.borderedProminent` tinted red.

### Android

- **Rotate:** a full-screen dialog with `properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)` while running, a `LinearProgressIndicator` with the phase text, and `FLAG_KEEP_SCREEN_ON`.
- **QR:** generate with ZXing core (`QRCodeWriter`, `ErrorCorrectionLevel.M`). Scan with ML Kit barcode scanning through CameraX, or the Google code scanner (`GmsBarcodeScanning`, no camera permission needed).
- **Sender gate:** `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`.
- **Reset:** an `AlertDialog` with an `OutlinedTextField` for RESET, then a dialog for the proof, with an error-coloured confirm button.

## Dependencies (outside the apps)

1. **Web i18n:** keys for the rotation errors hard-coded in `key-rotation.service.ts` and `rebuild-records.ts` (remote recipients, missing friend key, unreadable record), and for "Your keys changed on another device. Unlock them here first." Done: `friends.rotateKeys.errors.remoteRecipients` ({handles}), `.missingFriendKey` ({handle}), `.unreadable` ({what}, filled from `.records.collection` / `savedPlace` / `route` / `canvas` / `trip` / `blob` ({type})), and `.staleKeys`.
2. **Android:** ZXing core or Google code scanner, and CameraX if ML Kit is used directly.

## Acceptance checks

1. **Rotate end to end.** With a private collection shared with a friend, a passkey slot, recents and a private route: rotating in the app succeeds with one passkey tap. Afterwards:
   - the web on another browser shows *out of sync*, and Sync with passkey unlocks it
   - the friend still opens the collection
   - the recents and the route open
   - the new words restore on a fresh install
2. **Abort is safe.** Cancelling at the new words, or killing the app during re-encryption, leaves the account on its old keys, and everything still opens.
3. **Conflict.** Starting rotations on two devices: the second commit gets 409 and changes nothing.
4. **Transfer to the app.** On the web, Set up another device → current device; in a fresh app, Restore → Pair with your other device. Scan, match the codes, unlock: the app reaches *ready*.
5. **Transfer from the app.** The reverse, with the app scanning the web's QR (after Face ID / biometric).
6. **Expiry.** Waiting 60 s on the QR shows the expired message. A swapped ephemeral key (a tampered server) fails signature verification and stores nothing.
7. **Reset.** Lost your words? → RESET → email code → Erase. The library is empty, the identity needs setup, and the account and passkeys remain.
8. **Unit tests** cover:
   - the device-transfer vector (sealing, opening, the matching code both ways)
   - QR payload parsing with its errors
   - the rotation's prepared commit for a fixed old and new seed (every record re-sealed and openable with the new seed, versions unchanged, shares re-sealed to the right keys)
   - abort on an unreadable record

## Screenshots

| Name | State | Web route |
|---|---|---|
| `light-rotate-before` | Rotate sheet, before | `/settings/account` → Rotate |
| `light-rotate-running` | Mid-rotation | same |
| `light-transfer-choose` | Chooser | → Set up another device |
| `light-transfer-qr` | Receiver showing the QR | → This is my new device |
| `light-transfer-verify` | Receiver with the 6-digit code | same, after the scan |
| `light-transfer-scan` | Sender scanning | → This is my current device |
| `light-reset-verify` | Reset, email code | Restore → Lost your words? |

## Platform differences

- **Sender gate (both):** sending the seed requires Face ID / Touch ID or the device passcode (Android: biometric or device credential). The web relies on the session alone, though its own comments list this as a platform responsibility.
- **Scanning (both):** the platform scanners (VisionKit, ML Kit or the Google code scanner) instead of `jsQR` over a video element.
- **Screen stays on (both):** during rotation and while the QR is shown.

## Android as built

- **Rotation:** the pure `lib/identity/rotation/RotationPlan.kt` re-seals blobs, collection metadata and points (same version and ids), routes, canvases and trips, and outgoing and incoming shares, in memory; it throws `RotationAbortedException` (unreadable record, remote recipients, missing friend key) before anything is sent. `stores/identity/KeyManagementStore.rotate` fetches through `services/identity/KeyManagementService`, re-seals each slot with one `prf-enroll` tap, waits for the new words, commits, and stores the seed through `FriendKeyPinsStore.keepAcrossSeedChange`. Share keys come from the pins, as in 13g. `components/identity/RotateKeysDialog.kt` is a full-screen dialog that can't be dismissed while running, with `FLAG_KEEP_SCREEN_ON`, the progress line under a `LinearProgressIndicator`, the words with `FLAG_SECURE` and the optional check, then the outcome.
- **Device transfer:** `components/identity/TransferIdentityDialog.kt` (chooser, receiver, sender). The QR is ZXing core at error correction M (`lib/identity/TransferQr.kt` encodes and parses it), shown at full brightness with the screen on; polling every 2 s for 60 s. The sender confirms with the framework `BiometricPrompt` (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`, so no Fragment dependency) and scans with the Google code scanner, which needs no camera permission.
- **Reset:** `components/identity/ResetIdentityDialog.kt`: an `AlertDialog` with the RESET field, then the proof (passkey through Credential Manager, or the 8-digit code) with an error-coloured Erase. Afterwards the seed, pins, shared keys and decrypted points are cleared and the lists refetched; the Restore sheet closes and Settings shows Set up.
- **Entries:** Rotate encryption keys (Ready only) and Set up another device in Settings → Account → Encryption keys; Pair with your other device and Lost your words? on the Restore sheet. Deleting a passkey with a slot offers Refresh as a snackbar action rather than a dialog, which opens the rotate sheet from the Account page.
- **Tests:** `RotationPlanTest` (fixed seeds: every record opens under the new seed, versions and ids kept, shares to the right keys; aborts on unreadable, remote and unknown keys), `TransferQrTest` (payload and its errors, the code both ways, a wrong signing key refused) and the `device-transfer` vector.
- **Not exercised against a server:** every flow needs a session and the proxy forwards none, so they are covered by the tests above only.
- **Refresh after deleting a passkey** (`PasskeysPage.offerRefresh`) was built with rotation; the 2026-12-08 parity review listed it as missing by mistake.

## iOS as built

- **Rotation:** the pure re-sealing is `lib/identity/KeyRotation.swift` (blobs, owned collections at their same versions and point ids, routes, canvases and trips through `LibraryCrypto.resealRecord`, outgoing and incoming shares); I/O is `services/identity/KeyRotationService.swift`; `stores/identity/KeyRotationStore.swift` runs the phases with the web's progress keys, waits on the words step, commits, then keeps the seed through `FriendKeyPinsStore.keepAcrossSeedChange { IdentityStore.adoptSeed }`. A failed store after a successful commit calls `IdentityStore.checkAgainstServer`, so the device reads out of sync. Records and shares re-seal their exact plaintext rather than a re-serialized copy.
- **Friend keys** for re-sealing shares come from the pin store (`trustedKeys`), as in 13g; the web reads them unpinned from the friend list.
- **Conflict copy:** a 409 shows `friends.rotateKeys.errors.staleKeys`; the web's conflict message is hard-coded English.
- **Sheet:** `components/identity/RotateKeysSheet.swift` reuses 13's `StepLayout`, `StepTitle`, `PrimaryButton` and the words grid and check (now internal in `RecoveryWordsSheet.swift`). It can't be dismissed and keeps the screen awake while running. The web's "Keep this tab open" copy is shown as is (web strings only).
- **Device transfer:** `TransferQR` (encode and parse, beside `DeviceTransfer`), `DeviceTransferService`, and `components/identity/TransferIdentitySheet.swift`: chooser, receiver (Core Image QR at level M, full brightness, 2 s polling, 60 s expiry, the code in two groups, signature and seed-identity checks before `adoptSeed`, closes 1.5 s after), sender (camera permission, VisionKit `DataScannerViewController`, `LAContext` `.deviceOwnerAuthentication` before sealing). Cancel deletes the session. Camera denied offers `guidance.background.openSettings`. New string: `systemPermissions.camera`, mapped to `NSCameraUsageDescription`.
- **Reset:** "Lost your words?" on the words step opens an `.alert` with a text field; its destructive button enables only for `RESET`. `ResetVerifyStep` (inside the restore sheet) asks `step-up`, then a passkey assertion with the server's options (`AuthService.assertion`) or an 8-digit code. `IdentityResetStore.erase` clears the seed, the pins, shared keys, decrypted points and recents, then refetches the library. The sheet then shows the setup words step.
- **Settings:** Rotate encryption keys and Set up another device rows in Encryption keys (only while ready). Pair with your other device on the restore sheet's first step opens the receiver; the sheet closes once the identity is ready.
- **After deleting a passkey with a slot:** a banner with Refresh (the web's toast), which opens Account and the rotate sheet.
- **Tests** (`ParchmentTests/KeyManagementTests.swift`): every record re-sealed and openable with the new seed at unchanged versions, shares re-sealed to the right keys, aborts on unreadable records, remote recipients and unknown keys, the QR text and its errors, and a transfer round trip with a tampered identity key failing.
- **Seen:** the rotate sheet's first step and the transfer chooser, signed in against a server that isn't running (debug routes `identity-rotate` and `identity-transfer`); the design pass aligned the rotate sheet's points on one icon column and moved the chooser's title into a large navigation title. Every server step (rotation, transfer, reset) needs a session the throwaway proxy doesn't forward, so they are covered by tests only. The scanner can't run in the simulator.

## Open questions

1. **Reset erases shareable data too.** `identity-reset.service.ts` deletes *every* collection, bookmark, canvas, route and trip, including shareable ones the server could have kept. The confirmation lists "saved places, collections", so users are told. But should shareable content survive a reset?
2. **Rotation doesn't re-seal friend pins or location data.** The commit accepts `friendPins`, but the web never sends them. Pins live in `localStorage` under the old personal key and are re-sealed locally (`keepPinsAcrossSeedChange`), so other devices lose their pins. Is that intended?
3. **Collection key versions don't advance on rotation.** Private collections are re-sealed at the same `metadataKeyVersion` with the new seed's key, so a recipient's cached key for that version no longer opens anything until their envelope is re-read. It works because outgoing envelopes are re-sealed in the same commit, but a recipient offline during rotation briefly sees a locked collection.
4. **Remote recipients block rotation entirely.** The user must unshare first. Could the server forward re-sealed envelopes to remote servers?
5. **The receiver's verify step shows the code only after the upload,** and the sender doesn't confirm. A user who doesn't compare codes accepts whatever arrives. The signature check makes a server swap fail anyway; is the code still needed?
