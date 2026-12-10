# 13a · Library: data layer

Every Library phase reads and writes the user's own data. On the web that data is stored in `localStorage`, updated over a WebSocket, and replayed from an offline queue. The apps have none of this yet: settings sit in `UserDefaults` and DataStore, two caches sit in files, and sign-out clears whatever each screen remembers to clear.

This phase builds the foundation the Library phases sit on:

- one store, service and repository pattern for every entity
- a database per account
- a secure store for secrets, plus a local vault for anything decrypted that has to reach the disk
- one account lifecycle that says what opens, closes and gets wiped, and when
- the connectivity signal
- the mutation queue engine
- the realtime socket, with its handler registry and the full event catalogue

It has no UI of its own. It ships before 13b. From 13 it needs only the v2 envelope and AAD (`crypto-envelope.ts`), for the vault; whichever of 13 and 13a lands first ports those two functions, with their vectors.

This phase clones:

- `web/src/services/realtime/realtime.service.ts`, `realtime-events.ts` and `web/src/realtime-bootstrap.ts`
- the realtime handlers, which register here or in the phase that brings their store (see *Event catalogue*):
  - `stores/library/collections-realtime.ts` and `bookmarks-realtime.ts`
  - `stores/friends/friends-realtime.ts`
  - `stores/identity/identity-realtime.ts`
  - `stores/preferences/preferences-realtime.ts`
  - `services/friends/friend-locations-realtime.ts` and `location-broadcast-realtime.ts`
  - `services/subscription/subscription-realtime.ts`
  - `services/integrations/integrations-realtime.ts`
  - the registrations in `stores/transit/transit-vehicles.store.ts` and `components/admin/UserTable.vue`
- `web/src/stores/sync.store.ts` and `lib/sync/`: `sync.types.ts`, `mutation-registry.ts`, `offline-id.ts` and `offline-rows.ts`
- `web/src/lib/connectivity.ts`, `lib/network-errors.ts`, and `lib/api.ts` (the interceptors, the probe and the server URL)
- `web/src/lib/storage/app-data-cache.ts`, `lib/identity/key-storage.ts` (the storage half; the crypto is 13's) and `lib/identity/device-id.ts`
- `web/src/services/auth/user-cache.service.ts` (`clearAllUserCaches`), and `services/auth/auth.service.ts` (`signOut` and the session check in `getAuthenticatedUser`)
- in `web/src/App.vue`: `bootstrapAuthenticatedUser` and the `authStore.me?.id` watcher
- `web/src/services/library/archive.service.ts` (`setArchived`, the optimistic-write pattern)
- on the server:
  - `controllers/realtime/realtime.controller.ts`
  - in `services/realtime/`: `ticket.service.ts`, `registry.service.ts`, `event-bus.service.ts`, `emit.ts`, `local-socket.subscriber.ts`, `recipients.service.ts` and `session-watchdog.service.ts`
  - every `publish` and `emit.*` call site listed in *Event catalogue*

## Scope

**In this phase:**

1. **Architecture.** The module layout and the store, service and repository pattern, applied to every module that persists something.
2. **Persistence.**
   - The account database, the device database, device preferences, the secure store and the local vault.
   - Moving 09's caches, the category palette cache and the session storage onto them.
3. **Account lifecycle.** Launch, sign-in, sign-out, a 401, a server switch and an account switch: what opens, what closes and what is wiped.
4. **Connectivity and the API client.** A port of `lib/connectivity.ts` and `network-errors.ts`, plus the HTTP verbs the Library needs.
5. **Sync.** The read-through cache, the write conventions (server first, optimistic, queued), the mutation queue engine, and catch-up.
6. **Realtime.**
   - The socket: ticket, URL, lifecycle, background rules, reconnect and heartbeats.
   - The handler registry and the event catalogue.
   - The handlers for stores that already exist: `integration:updated`, and `preferences:updated` if 11b has shipped.
7. **The fixture server** for testing realtime locally (see *Dependencies*).

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| Each entity's offline handlers (`bookmark:*`, `route:*`, `canvas:*`), the Pending changes sheet (`SyncQueueDialog.vue`) and the offline badge | Offline maps | 13 and 13c defer offline writing to Offline maps. The engine lands here, so Offline maps adds only handlers and UI. |
| Handlers for `collection:*`, `bookmark:*`, `encrypted-point:*` | 13b | Their store arrives there. The catalogue below fixes their behaviour now. |
| Handlers for `share:*`, `collection:rotated`, `collection:scheme-changed` | 13g | |
| Handler for `collection:public-link-changed` | 13h | |
| `friendship:*`, `friend-invitation:*`, `user:profile-updated`, `location:*`, and identity's `retryPendingRevocations` | Friends and Lookout | |
| `subscription:updated` | Billing | |
| `integration:degraded` / `integration:recovered` | Integrations settings | The apps don't show integration health yet |
| `transit:vehicles` and the `transit:*` messages the app sends | Transit layer | |
| Push while the app is in the background (APNs or FCM) | Not planned | The web has no push either. Changes land when the app returns to the foreground. |
| Offline region storage | Offline maps | It gets a table in the device database then |

## What the apps have today

| | iOS | Android |
|---|---|---|
| API client | `lib/api/ApiClient.swift`: GET, POST, DELETE without a body; a token per server; `onUnauthorized` | `lib/api/ApiClient.kt`: a generic `send`; a token per server; `onUnauthorized` |
| Servers | `stores/ServerStore.swift`, in `UserDefaults` under the web's keys | `stores/ServerStore.kt`, in DataStore under the web's keys |
| Session token | `services/auth/SessionStorage.swift`: Keychain, `AfterFirstUnlockThisDeviceOnly`, one per server | `lib/platform/DeviceStore.kt` and `KeystoreCipher.kt`: Keystore AES-GCM in the `sessions` SharedPreferences |
| Cached user and permissions | `UserDefaults` `parchment-user:<server>`, `parchment-permissions:<server>` | none (loads them every launch) |
| Settings | `UserDefaults`: `MapSettingsStore`, `ThemeStore`, `LayerAppearanceStore`, `LayersStore` (visibility) | `stores/PreferenceStorage.kt` (DataStore `preferences`), used by every store |
| Layer caches (09) | `services/layers/LayersService.swift` writes `Application Support/layers/sources.json` | `LayersStore.kt` keeps four JSON keys in DataStore |
| Category palette | `services/place/CategoryPaletteService.swift` in `UserDefaults` | `stores/place/CategoryPaletteStore.kt` in DataStore |
| Place cache | `services/place/PlaceCache.swift`, in memory | `services/place/PlaceCache.kt`, in memory |
| Sign-out clearing | `AppView.swift` `onChange` handlers clear the place cache and the layers | `LayersStore` and `PlaceStore` each watch the session |
| Database, connectivity, realtime, queue | none | none |
| Backup rules | none | `allowBackup` defaults to on, and nothing is excluded |

## Architecture

### Layers

The same layers as the web, in the same one-way order (CLAUDE.md): `views → components → stores → services → lib`.

| Layer | Holds | In this phase |
|---|---|---|
| `lib/<module>/` | Pure functions, no I/O | `lib/realtime/` (backoff, URL, frame parsing), `lib/sync/` (offline ids, offline rows), `lib/storage/` (account id), `lib/api/NetworkErrorKind` |
| `services/<module>/` | Network, database, Keychain and Keystore I/O; one API call or one table each | `services/storage/` (databases, secure store, vault, account scope), `services/sync/` (queue engine), `services/realtime/` (socket, registry), `services/connectivity/`, and a repository per entity in that entity's module |
| `stores/<module>/` | Observable singleton state, idempotent `apply*` methods, and the realtime handler file | `stores/SyncStore`, and each entity's `<Entity>Realtime` file |

- A **repository** is a service. It owns one table and knows nothing about HTTP. The service for the same entity owns the API calls and the crypto calls, and it writes through the repository.
- **Stores** call services and repositories. They never call the API client directly, and services never import a store. A realtime handler lives beside its store, as on the web, and calls that store's `apply*` methods or that service's fetch.
- **Names** mirror the web's files: `CollectionsStore` ↔ `collections.store.ts`, `CollectionsService` ↔ `collections.service.ts`, `CollectionsRealtime` ↔ `collections-realtime.ts`. The repository is `CollectionRepository`, which has no web twin.

### One entity, end to end

Collections, the first user (13b), show how it fits together:

```
CollectionsStore      stores/library      collections: [Collection], apply(upsert:), apply(remove:), setArchivedAt
CollectionsRealtime   stores/library      registers "collections" handlers → store.apply / service.fetch
CollectionsService    services/library    GET/PUT/DELETE /library/collections…, hydrate (13's crypto), writes via the repository
CollectionRepository  services/library    the collections table: load, replaceAll, upsert, delete
RowTable              services/storage    the generic table helper every repository uses
```

**One generic table helper** (`RowTable`). Every entity table has the same shape (see *Account database*). One helper gives each repository:

- `load()`, in `position` order
- `replaceAll(rows)`, in one transaction, keeping rows whose id is an offline id (`keepOfflineRows`)
- `upsert(row)`
- `remove(id)`
- `replaceOffline(oldId, row)` (`replaceOfflineRow`)

Repositories never hand-write these again, so there is no third copy (CLAUDE.md, *Duplication*).

### Observable state

| | iOS | Android |
|---|---|---|
| Store | `@Observable final class`, MainActor-isolated (the project default). State is `private(set) var`. | A class holding a private `MutableStateFlow` per field, exposed as `StateFlow`. Writes go through `update {}` on `Dispatchers.Main.immediate`. |
| Views read | properties, tracked by Observation | `collectAsStateWithLifecycle()` |
| Database work | GRDB `DatabasePool` (Sendable). Repositories are `nonisolated` and `async`. | Room DAOs with `suspend` functions on Room's executors |
| Large lists | plain arrays. Observation tracks the property, not its elements. | immutable `List`s, replaced whole |

Guidance: [Observation](https://developer.apple.com/documentation/observation), [StateFlow](https://developer.android.com/kotlin/flow/stateflow-and-sharedflow), and [Android's data layer guide](https://developer.android.com/topic/architecture/data-layer), which is the same repository idea.

**Write path:**

1. The store updates memory first, so the UI changes in the same frame.
2. Then it writes through the repository in the background.
3. A failed cache write is logged and dropped: the next fetch rewrites it.

The one exception is the mutation queue. An enqueue waits for its insert to commit before it reports success.

### Account scope

An **account** is a server plus a user id. Everything the web forgets at sign-out belongs to one.

- **Account id:** the first 32 hex characters of SHA-256 over UTF-8 `<server>|<userId>`, where the server is trimmed, has its trailing `/` removed, and is lowercased.
  - Vector: `HTTPS://API.parchment.app/` with `65f0c0ffee0123456789abcd` gives `89c44f17fc36e49e120efc2949c0fc96`.
  - Vector: `http://localhost:5000` with the same user gives `d135be2d3953a3a1839a5ad06bda3d28`.
- **`AccountSession`**, created when an account opens. It holds the account (server, user id, account id), its database, its vault and a `generation` number.
- **`AccountScoped`**, which every store holding account data adopts. The lifecycle calls it in registration order. Registration happens once at app start in `AccountScope`'s bootstrap list, so a new store can't be forgotten at sign-out. The web does the same with `ACCOUNT_SCOPES` in `user-cache.service.ts`: each store exports an `AccountScope` (its storage keys and `clear`), and a test fails when a persisted key is neither account nor device state.

```swift
@MainActor protocol AccountScoped: AnyObject {
    func open(_ account: AccountSession) async  // paint from this account's database
    func close()                                // drop everything in memory
}
```

```kotlin
interface AccountScoped {
    suspend fun open(account: AccountSession)
    fun close()
}
```

- **Generations.** `AccountScope.current` (Observation / `StateFlow<AccountSession?>`) changes only through the lifecycle below. Every closing bumps a global generation.
  - A service captures the session's server and generation when a request starts. Before it applies the answer, it checks the generation is still current, and drops the answer if not.
  - So a fetch started under one account can never land in another. This is the web's `generation` guard in `realtime.service.ts` and 11b's session counter, made general.
- **Account-scoped requests name their server.** A call made for an account passes `server:` explicitly; it doesn't use `ApiClient.baseURL`. Then a server switch mid-request can't send one account's request with another account's token.

### Lifecycle

| Event | What happens, in order |
|---|---|
| **Launch, cached user** | Read the selected server and its cached user (prefs). Open that account: its database, vault and each store's `open` (paint from disk). Then run the *bootstrap* and `realtime.connect()`. Then check the session in the background (`GET auth/sessions/current`). Only a server verdict ends it (`getAuthenticatedUser`); being offline or unable to reach the server never does. |
| **Launch, token but no cached user** | Wait for `auth/sessions/current`, then open as above. A failure that isn't a server verdict shows the signed-in shell with nothing loaded, and retries when connectivity returns. |
| **Sign-in** | Store the token. When the user arrives, open the account, then run the bootstrap and connect. If the same account's database already exists (it signed in on this server before and never signed out), it's reused. |
| **Bootstrap** (`bootstrapAuthenticatedUser`) | In the web's order, for each feature that exists: available integrations; layers (09); then, with `library:read`, bookmarks and collections; vehicles; categories and palette; recents (13d, with `library:read`); friend locations (with `social:read`); then `realtime.connect()`. None of these can stop the ones after it. |
| **Sign-out** | See *Sign-out*. |
| **401 from the account's server** | The same as sign-out, without `DELETE auth/sessions` (the session is already gone). A 401 from any other server changes nothing (01). |
| **Server switch** | Disconnect realtime, close every store (`close`), and close the database. **Nothing is wiped:** the other server's session stays signed in (01). Then select the new server and open its account if it has a session; otherwise show sign-in. Switching back reopens the first account from disk, offline too. |
| **Account switch** (a different user on the same server) | Only possible after a sign-out, which has already wiped the previous account. Opening the new account starts from an empty database. |
| **Revocation** (13: the wrap secret changed) | 13 deletes the seed. The account stays open, because the session is still valid. Encrypted rows show as locked until a restore. |
| **Background / foreground** | See *Realtime → Background*. Foregrounding also fires the lifecycle's `foreground` signal (see *Catch-up*). |

### Sign-out

`signOut` (01) becomes one pipeline, `UserCacheService.signOut`, which also runs on a 401:

1. `realtime.disconnect()`, so no event for the old session arrives after this.
2. Bump the generation.
3. `DELETE auth/sessions`, best effort. 01 already ends the session locally when the server can't be reached.
4. Clear the server's session token (secure store).
5. `close()` every `AccountScoped` store. This covers the memory-only caches too: the place cache, private points, opened collection keys, saved trips and the undo history.
6. Delete what belongs to the account:
   - the vault key
   - the seed envelope and the wrap secret (13)
   - the account database and its `-wal` and `-shm` files
   - the account's directory
7. Remove the server's session cache from prefs: `parchment-user`, `parchment-permissions`, `parchment-subscription`, `parchment-roles` for that server.
8. Load the signed-out layer defaults (09).

**Kept:**

- device prefs: settings, layer visibility and appearances, the device id, the server list
- the device database (public, per-server caches)
- the basemap cache

Queued writes that haven't synced are lost. When the queue has work, the sign-out confirmation says so first (`palette.commands.signOut.confirmUnsynced`), as on the web.

## Persistence

### Where things live

| Kind | iOS | Android | Why |
|---|---|---|---|
| **Account database:** library rows, friends, the queue, sealed mirrors, account settings | SQLite through [GRDB](https://github.com/groue/GRDB.swift) 7 (`DatabasePool`, WAL), at `Application Support/accounts/<accountId>/account.sqlite` | [Room](https://developer.android.com/training/data-storage/room), at `databases/account-<accountId>.db` | One SQL schema serves both apps, so tables, migrations and tests are specified once, below. Deleting one file wipes an account. |
| **Device database:** public caches per server | GRDB, at `Application Support/device.sqlite` | Room, at `databases/device.db` | Refetchable, but needed for an offline launch, so it lives outside the OS-purgeable caches directory |
| **Device preferences:** settings, server list, device id, per-server session cache | `UserDefaults.standard` (today's) | DataStore `preferences` (today's `PreferenceStorage`) | Small, non-sensitive, read at launch. Keys stay the web's, so 11b can sync them. [UserDefaults](https://developer.apple.com/documentation/foundation/userdefaults) isn't for secrets, and nothing secret goes here. |
| **Secrets:** session tokens, seed envelope and wrap secret, vault keys, the Mangrove session | Keychain, `kSecClassGenericPassword`, `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, not synchronizable. Service `app.parchment.<kind>`, account `<server>` or `<accountId>`. | The [Keystore](https://developer.android.com/privacy-and-security/keystore): a non-exportable AES-256-GCM key per kind (`parchment-session` today, plus `parchment-secrets`) wrapping values in private SharedPreferences (`sessions`, `secrets`) | Hardware-backed where the device has it. "ThisDeviceOnly" and the Keystore both keep secrets out of backups and off other devices. [Keychain accessibility](https://developer.apple.com/documentation/security/restricting-keychain-item-accessibility). |
| **Basemap and day/night files** | today's `BasemapCache` | today's `StyleCache`, `DayNightImages` | Unchanged |
| **Memory only** | the place cache (50 entries, stale after 10 min), decrypted points, opened collection keys, saved trips, undo history, friend locations, transit vehicles | same | As the web |

**Why GRDB and not SwiftData:**

- **One schema.** The schema below has to match Room's table for table. SwiftData derives its schema from model classes and migrates through `VersionedSchema` stages, so the two apps would stop sharing one SQL definition and one set of migration fixtures.
- **Document rows.** Rows are the server's raw JSON plus a few indexed columns, so unknown fields survive. That's natural in SQL and awkward as `@Model` properties.
- **Concurrency.** The app is MainActor by default. GRDB's pool is Sendable, with concurrent WAL reads and explicit transactions. SwiftData's `ModelContext` objects aren't Sendable.

GRDB is the app's first Swift package.

**Why Room:** it's Jetpack's [recommended](https://developer.android.com/training/data-storage/room) SQLite layer, with compile-time-checked SQL, `Flow` queries and [`MigrationTestHelper`](https://developer.android.com/training/data-storage/room/migrating-db-versions#test).

**Why not SQLCipher or EncryptedSharedPreferences:**

- What the databases hold is either what the server already stores (envelopes, shareable rows) or sealed by the vault, and the OS layer below covers a stolen device. SQLCipher would add a native library and its own key management, and protect against nothing more.
- `androidx.security:security-crypto` (EncryptedSharedPreferences) is deprecated. The apps keep the Keystore wrapping they already have.

### Encryption at rest

| Layer | iOS | Android |
|---|---|---|
| **Files** | [Data Protection](https://developer.apple.com/documentation/uikit/encrypting-your-app-s-files): the `accounts/` directory and `device.sqlite` get `FileProtectionType.completeUntilFirstUserAuthentication`, which new files inherit (`-wal` and `-shm` too). Not `.complete`: the socket, the queue and guidance write while the phone is locked. | [File-based encryption](https://source.android.com/docs/security/features/encryption/file-based): app-private `databases/` and `shared_prefs/` are credential-encrypted on every device the app supports (minSdk 31) |
| **Backups** | `isExcludedFromBackup` on `accounts/` and `device.sqlite`; Keychain items are ThisDeviceOnly | `dataExtractionRules` (cloud and device transfer) and `fullBackupContent` exclude `database/`, `sharedpref/sessions.xml` and `sharedpref/secrets.xml`. A restored database would arrive without its keys or session. |
| **Secrets** | Keychain (above) | Keystore-wrapped (above) |
| **Plaintext of end-to-end encrypted data** | Never on disk unsealed. The only exceptions go through the vault. | Same |

**The local vault** (`services/storage/LocalVault`). Decrypted end-to-end encrypted data reaches the disk only through it. That covers the recents mirror (13d), queued mutation payloads and labels, and any later feature that has to cache something decrypted.

- **Key:** 32 random bytes per account, made when the account opens for the first time. It's kept in the secure store under `vault:<accountId>` and deleted at sign-out, so every sealed row in the account becomes unreadable at once (crypto-shredding).
- **Format:** 13's v2 envelope (`[0x02][0x01][nonce][ciphertext][tag]`, AES-256-GCM, a fresh 12-byte nonce), stored as a BLOB. Its AAD:

  | Field | Value |
  |---|---|
  | `userId` | the account id |
  | `recordType` | `local-vault` |
  | `recordId` | `<table>:<key>`, such as `sealed:blob:recent-places` or `mutations:<id>` |
  | `keyContext` | `parchment-local-vault-v1` |

  A row copied to another key or table fails to open.
- **Failure:** a sealed value that won't open is deleted and treated as missing. For a mirror, the next fetch rebuilds it. A queue entry that won't open is dropped and logged.
- It never leaves the device. It isn't the personal key.
- **The web's vault** (`services/storage/local-vault.service.ts`): the same envelope and AAD, with `recordId` `localStorage:<key>`. The key is a non-extractable WebCrypto AES-GCM key in IndexedDB (`parchment-vault`), one per account; sealed values sit in `localStorage` as `sealed:v1:<base64>`. Plaintext from older builds is sealed in place on first read. Sign-out deletes every vault key.

**What this means for 13d:** "the local copy in app-private storage with file protection" is the `sealed` row `blob:<type>`, sealed by the vault, in the account database.

### Account database (schema version 1)

Both apps create exactly these tables. Names, types and constraints are normative.

```sql
CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
-- 'account_id', 'server', 'user_id', 'created_at'

CREATE TABLE settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
-- account-scoped small values, keyed by the web's localStorage key (see Inventory)

CREATE TABLE collections (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
  role TEXT, archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL);
CREATE TABLE bookmarks (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, updated_at TEXT NOT NULL, row TEXT NOT NULL);
CREATE TABLE routes (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL);
CREATE TABLE canvases (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, scheme TEXT NOT NULL,
  archived_at TEXT, updated_at TEXT NOT NULL, row TEXT NOT NULL);
CREATE TABLE user_layers (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL);
CREATE TABLE user_layer_groups (id TEXT PRIMARY KEY NOT NULL, position INTEGER NOT NULL, row TEXT NOT NULL);

CREATE TABLE documents (key TEXT PRIMARY KEY NOT NULL, row TEXT NOT NULL, fetched_at INTEGER NOT NULL);
-- single-document caches: 'layers:default-state', 'integrations:configurations', 'integrations:available'

CREATE TABLE sealed (key TEXT PRIMARY KEY NOT NULL, envelope BLOB NOT NULL, updated_at INTEGER NOT NULL);
-- vault-sealed values: 'blob:search-history', 'blob:recent-places'

CREATE TABLE list_state (list TEXT PRIMARY KEY NOT NULL, fetched_at INTEGER NOT NULL);
-- last successful fetch per list: 'collections', 'bookmarks', …

CREATE TABLE mutations (seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE, type TEXT NOT NULL,
  key TEXT, envelope BLOB NOT NULL, created_at INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL CHECK (status IN ('pending','syncing','failed')), error TEXT);
CREATE INDEX mutations_key ON mutations(key) WHERE key IS NOT NULL;
-- envelope = vault-sealed JSON { "payload": …, "label": "…" }

CREATE TABLE offline_ids (temp_id TEXT PRIMARY KEY NOT NULL, server_id TEXT NOT NULL);
```

**Row rules:**

- **`row` is the server's JSON object as received,** re-encoded without dropping unknown fields. Decode it leniently. A field the server adds needs no migration.
- **Strip decrypted fields before writing.**
  - User-e2ee collections lose `name`, `description`, `icon`, `iconPack` and `iconColor` (`persistableCollection`).
  - Routes and canvases keep only their envelopes, never decrypted metadata or bodies (13e, 13f).
  - Trips and decrypted points aren't stored at all.
  - The stripping lives once, in each entity's `lib/library/*-persistence` function, with a test.
- **Times.** Indexed columns are copies of fields inside `row`, kept for sorting and filtering. Times are ISO 8601 strings as the server sends them. `*_at INTEGER` columns are epoch milliseconds from the device clock.
- **`position`** is the row's index in the last server list, so a list paints in the server's order. Offline rows get negative positions, so they sort first (`keepOfflineRows`).

### Device database (schema version 1)

```sql
CREATE TABLE meta (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL);
CREATE TABLE server_documents (server TEXT NOT NULL, key TEXT NOT NULL, row TEXT NOT NULL,
  fetched_at INTEGER NOT NULL, schema_version INTEGER NOT NULL, app_version TEXT NOT NULL,
  PRIMARY KEY (server, key));
```

`server_documents` ports `useAppDataCache`. An entry is stale when:

- its `schema_version` differs from the caller's,
- its `app_version` differs from the running build's, or
- it's older than the caller's maximum age, 24 h by default.

A stale entry still paints. It just refetches. The server is normalised as the account id normalises it.

| Key | From | Max age |
|---|---|---|
| `layers:defaults` | `GET /library/layers/defaults` | none: refetched at every launch, as 09 |
| `integrations:configured` | `GET /integrations/configured` | none, as 09 |
| `parchment-category-palette` | the palette | 24 h |
| `parchment-categories-<lang>` | categories (12) | 24 h |
| `parchment-place-types-<locale>` | place type labels | 24 h |

### Migrations

1. **Versions.** Each database has an integer schema version, the same number on both platforms for the same schema: Room's `version`, and GRDB migrations named `v1`, `v2`, …
2. **Never edit a migration that has shipped.** Add the next one. Each runs in one transaction.
3. **Write migrations by hand, in the same SQL on both platforms.** Room's `Migration(n, n + 1)` runs the statements this spec lists. Don't use Room `AutoMigration`, since it can't be mirrored in GRDB. Room's `exportSchema = true` writes `android/app/schemas/`; commit it.
4. **The account database never falls back to destructive.** Its `mutations`, `offline_ids` and `sealed` tables hold data the server doesn't have yet.
   - Cache tables (the entity tables, `documents`, `list_state`) may be dropped and recreated inside a migration; the next fetch refills them.
   - The device database may use destructive fallback (Room `fallbackToDestructiveMigration(dropAllTables = true)`, or GRDB erase-and-recreate), since it's all caches.
5. **Downgrades.** A database newer than the build knows (a reinstalled older build) is closed and deleted, and the account opens empty. Log it.
6. **Each migration states its SQL in the spec that adds it.** Each spec that adds a table lists the next version and its SQL.
7. **Legacy caches (this phase's one-time cleanup).** At first launch of this version, delete them; they're refetched, and importing them isn't worth the code:
   - iOS: `Application Support/layers/`, and the palette's `UserDefaults` key
   - Android: the DataStore keys `parchment-default-templates`, `parchment-default-state`, `configured-integrations`, `parchment-layers-server` and `parchment-category-palette`
   - Visibility, appearances and settings keys are kept.
8. **Tests.**
   - Each shipped version has a fixture database built from its SQL with sample rows. The test migrates it to the latest version and checks the rows survive.
   - A schema test compares `sqlite_master` and `PRAGMA table_info` with the tables above.

### Inventory

Every piece of user data the web keeps locally, and where it goes in the apps. "Account" means the account database (`settings` table unless another table is named). "Device" means device prefs. "Secure" means the secure store.

**Session and identity**

| Data | Web | Apps | At rest | Retention | Cleared by |
|---|---|---|---|---|---|
| Selected server, saved servers, last build default | `parchment-selected-server`, `parchment-servers`, `parchment-default-server` | Device (today's) | OS | forever | never; removing a server |
| Session token | cookie (Tauri: device store) | Secure, per server (today's) | Keychain / Keystore | until sign-out | sign-out, 401 |
| Cached user, permissions, subscription, roles | `parchment-user`, `-permissions`, `-subscription`, `-roles` | Device, keyed `<key>:<server>`. Android gains the cache, so the shell paints offline. | OS | until sign-out | sign-out, 401 |
| Device id | `parchment-device-id` | Device (11) | OS | forever | never |
| Seed envelope and wrap secret | `parchment-identity-seed` | Secure, keyed by account (13) | v2 envelope, then Keychain / Keystore | until sign-out or revocation | sign-out, 401, revocation |
| Vault key | — | Secure, `vault:<accountId>` | Keychain / Keystore | until sign-out | sign-out, 401 |
| Recovery words saved for, remind after | identity store (memory, synced via `app.security`) | Account `settings` (13) | OS | until 11b syncs them | sign-out |
| Friend key pins | `parchment-friend-pins` (sealed under the personal key) | Account `documents` `friends:pins` (13g / Friends), as the web's sealed pair | personal key | until sign-out | sign-out |
| Key-restore prompt dismissed | `parchment:key-restore-dismissed` (sessionStorage) | memory | — | one launch | relaunch |

**Library**

| Data | Web | Apps | At rest | Retention | Cleared by |
|---|---|---|---|---|---|
| Collections | `collections` (private metadata stripped) | Account `collections` | stripped, OS | replaced each fetch | sign-out |
| Bookmarks | `bookmarks` | Account `bookmarks` | OS | replaced each fetch | sign-out |
| Last-saved collection | `last-saved-collection-id` | Account `settings` | OS | until changed | sign-out |
| Decrypted points, opened collection keys | memory | memory | — | session | close |
| Routes | `routes` (decrypted, sealed by the web's vault) | Account `routes`, envelopes only | stripped, OS | replaced each fetch | sign-out |
| Canvases | `canvases` (decrypted, sealed by the web's vault) | Account `canvases`, envelopes only | stripped, OS | replaced each fetch | sign-out |
| Canvases on the map | `canvases-active` | Account `settings` | OS | until changed | sign-out |
| Canvas legend folded | `parchment-canvas-legend-collapsed` | Device | OS | forever | never |
| Saved trips | memory | memory | — | session | close |
| Recents (searches, places) | `recents-search-history`, `recents-recent-places` (sealed by the web's vault) | Account `sealed` `blob:<type>` | vault | 100 each (13d) | sign-out |
| User layers and groups | `parchment-user-layers`, `parchment-layer-groups` | Account `user_layers`, `user_layer_groups` (13f) | OS | replaced each fetch | sign-out |
| Default layer state | `parchment-default-state` | Account `documents` `layers:default-state` | OS | replaced each fetch | sign-out |
| Default templates, configured integrations | `parchment-default-templates`, `integration-configurations` | Device DB `server_documents` | OS | per launch | never; per server |
| Layer and group visibility, appearances | `parchment-layer-visibility`, `parchment-group-visibility`, `layer-appearances` | Device (today's) | OS | forever | never (as the web) |
| Offline queue and temp-id map | `parchment-sync-queue` (sealed by the web's vault), `parchment-sync-id-map` | Account `mutations`, `offline_ids` | vault for payload and label | until flushed or dismissed; the id map empties with the queue | sign-out |
| Undo history | memory, 50 entries | memory | — | session | close |

**Settings and preferences** (11, 11b, 14): all device prefs under the web's keys, as those specs set them.

- **Map:** `map`, `map-parked-settings`, `map-controls`, `map-camera`, `map-hd-roads-default`, `map-indoor-default`
- **Theme:** `config` (the apps split it into `color-scheme` and `app.theme.accentColor`, per 09b)
- **App:** `unit-system`, `floor-numbering`, `shake-for-feedback`, `home-sheet-start`, `locale`, `power-saver`, `power-saver-auto`, `device-only-settings`
- **Ask:** `ask-preferences`
- **Navigation:** `excluded-modes`, `trip-sort-preference`, `routingPreferences`, `speech-preferences`, `guidance-preferences`, `free-roam-mode`
- **Directions:** `selectedMode`, `modeMix`, `tripView`, `groupTrips`, `routingPreferencesTab`

They're never cleared. 11b's account copy and pending sections stay in memory, as 11b says.

**Everything else**

| Data | Web | Apps | At rest | Retention | Cleared by |
|---|---|---|---|---|---|
| Friends, invitations | `friends`, `friend-invitations-incoming`, `-outgoing` | Account tables, added by Friends | OS | replaced each fetch | sign-out |
| Vehicles | `vehicles` | Account `documents` `vehicles` (Directions) | OS | replaced each fetch | sign-out |
| Available integrations, integration configs | `available-integrations`, `integration-configurations` | Account `documents` | OS | replaced each fetch | sign-out |
| Degraded integrations | `degraded-integrations` | Account `settings` (Integrations settings) | OS | until recovered | sign-out |
| Mangrove signer session | `mangrove-session` (a signing token, **plain**) | Secure, `mangrove:<accountId>` (10b) | Keychain / Keystore | until it expires | sign-out |
| Place cache | memory, 50 entries, 10 min | memory (today's) | — | LRU | sign-out, server switch |
| Categories, palette, place types | `useAppDataCache` keys | Device DB `server_documents` | OS | 24 h, schema and app version | never; per server |
| OSM notes | `notes-cache`, 24 h, 500 notes | Device DB, added by Notes | OS | 24 h | never |
| Offline regions | `parchment-offline-regions` and Cache Storage `offline-regions`, `map-tiles` | Device DB plus the engine's offline database, added by Offline maps | OS | until deleted | the user |
| Barrelman buildings per server | `parchment-barrelman-buildings` | Device | OS | forever | never |
| Onboarding step | `onboarding-step` | Account `settings` (Onboarding) | OS | until done | sign-out |
| Last trip plan | `parchment:last-plan` (sessionStorage) | memory (14) | — | one launch | relaunch |
| Command usage, sidebar width and collapse, dev flags | `parchment-command-uses`, `sidebar-*`, `dev-*`, `parchment.portolan-transit`, `parchment-bench` | not kept | — | — | — |

## Connectivity and the API client

### Connectivity (`lib/connectivity.ts`)

One observable status, read by everything that needs to know whether the network works. Nothing else reads the platform's network APIs.

| Status | When |
|---|---|
| `offline` | the platform reports no usable path: `NWPathMonitor` status not `.satisfied`; on Android, no network with `NET_CAPABILITY_INTERNET` and `NET_CAPABILITY_VALIDATED` (`ConnectivityManager.registerDefaultNetworkCallback`) |
| `reconnecting` | a path exists, but the last request to the selected server died without a response |
| `online` | otherwise |

- **`isOffline`** is true for `offline` and `reconnecting`.
- **`onReconnected`** fires on each change from offline to online.
- **Server reachability:**
  - Any HTTP response, even an error status, reports the server as reachable.
  - A request that dies without a response reports it unreachable, and starts the probe: `GET /` with a 5 s timeout, retried every `min(30 s, 5 s × 2ⁿ)`, until any response arrives.
  - The probe stops while there's no path, and restarts when one appears.

Guidance: [`NWPathMonitor`](https://developer.apple.com/documentation/network/nwpathmonitor), [reading network state](https://developer.android.com/training/basics/network-ops/reading-network-state).

### API client additions

- **Verbs:** PUT, PATCH, and DELETE with a JSON body (`DELETE /library/bookmarks/:id { collectionIds }`). Responses expose the status, so callers can tell 200 from 204 (`PUT /library/bookmarks/:id`). Android's `send` already allows any verb; iOS adds them.
- **Offline reads:** while `isOffline`, a GET fails at once with an offline error and never reaches the network, unless the call opts in with `allowOffline` (the probe does). Writes go out anyway; the queue decides what to do with them.
- **Error kinds** (`NetworkErrorKind`), stamped on every failure:

  | Kind | iOS | Android |
  |---|---|---|
  | `offline` | the offline short-circuit; `URLError.notConnectedToInternet`, `.networkConnectionLost` or `.dataNotAllowed` while the path is unsatisfied | the offline short-circuit; an `IOException` while connectivity is `offline` |
  | `unreachable` | `.cannotConnectToHost`, `.cannotFindHost`, `.dnsLookupFailed`, or the codes above while a path exists | `ConnectException`, `UnknownHostException`, `SSLHandshakeException` |
  | `timeout` | `.timedOut` | `SocketTimeoutException`, or an `InterruptedIOException` from the call timeout |
  | `client` / `server` | status 4xx / 5xx | `ApiException` 4xx / 5xx |
  | `cancelled` | `CancellationError`, `.cancelled` | `CancellationException` |
  | `unknown` | anything else | anything else |

  The retriable kinds are `offline`, `unreachable` and `timeout` (`isRetriableNetworkError`).
- **Unchanged:** the 15 s timeout, `Accept-Language`, the token per server and `onUnauthorized` per server (01).

## Sync

### Reading

The read-through cache, for every entity:

1. **Open:** the store paints from its table. That's all an offline launch has, and it's enough to show the user's data.
2. **Fetch:** the service calls the API when one of these fires:
   - the bootstrap
   - the view appearing
   - `realtime:reconnected`
   - for entities with no realtime events, the lifecycle's `foreground` signal
3. **Apply:** the answer goes through the store's `replace`, in memory first. Then `RowTable.replaceAll` runs, which keeps offline rows, and `list_state` is updated.
4. **Coalesce:** one fetch per list at a time. A second caller gets the first one's result.
5. **Offline or failed:** the cached rows stay. An empty list with no connection shows the feature's offline state (13b).

### Writing

Three kinds, following each feature spec:

| Kind | When | Steps |
|---|---|---|
| **Server first** (the default) | most writes: create, edit, delete | Send the request. On success, apply the server's answer (`apply*`, idempotent). On failure, show the error. Nothing local changed, so nothing rolls back. |
| **Optimistic** (`setArchived` in `archive.service.ts`) | archive, 11b's settings, recents | Snapshot the row, apply the change, then send. On success, apply the server's answer. On failure, restore the snapshot and show the error. Use one helper, `optimisticWrite(snapshot:apply:request:)`, so every optimistic write rolls back the same way. |
| **Queued** | offline, for types with a handler (Offline maps) | See *Mutation queue* |

**`apply*` conventions** (the web's `applyRemote*`). Refetches, realtime events and queue replays all go through the same store methods, so each one has to be idempotent:

- `upsert(row)` by id
- `remove(id)` by id, which is a no-op when the row is missing
- `linkIfAbsent(collectionId, bookmark)`
- `replaceOffline(tempId, row)`, which also drops a copy a replayed create already added

Applying the same event twice changes nothing.

**Conflicts.** The server is the truth, and each row is last write wins (13b, *Concurrency*).

- A realtime event or a refetch replaces the local row.
- Rows with offline ids are kept until their create replays.
- A row with a pending queued update isn't protected: a refetch shows the server's value until the replay lands, as on the web (see *Open questions*).
- Personal blobs are last write wins for the whole blob, with recents merging first (13d).
- Preferences are last write wins per section (11b).
- **Echoes:**
  - A write's own realtime echo is harmless, because it's an upsert of the same row.
  - `preferences:updated` carries an `origin`. Each app sends a random UUID made once per launch (`PREFERENCES_ORIGIN`) and ignores events carrying it.

### Mutation queue (`sync.store.ts`)

The engine is in this phase; the handlers come with Offline maps.

- **Entry:** `{ id (uuid), type, key?, payload, label, createdAt, attempts, status: pending | syncing | failed, error? }`, stored in `mutations` with the payload and label sealed.
- **Handlers:** `MutationHandler { execute(payload, ctx) async throws; rollback(payload)? }`, kept in a registry by `type`.
  - Every handler is registered at app start, as `mutation-handlers.ts` does, so an entry from an earlier launch always finds its handler.
  - An entry whose type has no handler is skipped and kept, never dropped.
- **Context:**
  - `ctx.resolveId(id)` returns the server id mapped to an offline id, or the id itself.
  - `ctx.mapId(tempId, serverId)` records a mapping in `offline_ids`.
- **`enqueue(type, payload, label)`:** the caller has already applied the optimistic change. Insert as `pending`, then flush if online.
- **`enqueueLatest(type, key, payload, label)`:** a pending entry with the same `key` takes the new payload, label and `createdAt` instead of adding a row.
- **Flush:** one at a time, oldest first (`seq`), while online:
  1. Mark the entry `syncing` and increment `attempts`.
  2. Run `execute`.
     - **Success:** delete the entry. When the queue empties, clear `offline_ids`.
     - **Retriable error** (by kind): set it back to `pending` and stop the flush.
     - **Any other error:** set `failed` with the message, and run `rollback`; a rollback that throws is logged. Carry on with the next entry. Report the failure count to the observable `SyncStore` for the Offline maps UI.
- **When it flushes:**
  - after an enqueue while online
  - on `onReconnected`
  - when the account opens with pending entries
  - on `foreground` (apps only; see *Platform differences*)
- **On open,** entries left `syncing` go back to `pending`. A request that did land replays idempotently.
- **Also:** `cancel(id)` (rollback, then remove; not while syncing), `retry(id)`, `dismiss(id)`, `hasPendingFor(entityId)` (checks the payload's `id` or `tempId`) and `cancelPendingCreate(type, entityId)`.
- **Offline ids:** `offline-<uuid v4>` (`newOfflineId`, `isOfflineId`). `keepOfflineRows` and `replaceOfflineRow` are ported from `lib/sync/offline-rows.ts` with their tests.

### Catch-up

| Trigger | What runs |
|---|---|
| The socket reopens (any open after the first since `connect`) | `realtime:reconnected`: every owner's catch-up handler (catalogue) |
| Connectivity returns | the queue flushes; the socket reconnects at once, which then fires the row above |
| Foreground | the `foreground` signal: queue flush, 11b's preference refresh, and the refetch for lists without events (routes, trips, canvases, layers) |

The `foreground` signal fires on `scenePhase` becoming `.active` after `.background` (iOS), and on `ProcessLifecycleOwner` `ON_START` after `ON_STOP` (Android). It doesn't fire on the first launch.

## Realtime

### Ticket and URL

1. **Ticket:** `POST /realtime/ticket` on the account's server, with the session → `{ ticket, expiresAt }`.
   - The ticket is 32 random bytes in base64url. It can be used once, and lives 30 s.
   - Mint it right before each open, never ahead.
2. **URL** (`buildWsUrl`): take the server, replace a leading `http` with `ws` (so `https` becomes `wss`), drop one trailing `/`, then append `/realtime?ticket=` and the percent-encoded ticket (`encodeURIComponent`).

   | Server | Ticket | URL |
   |---|---|---|
   | `https://api.parchment.app` | `abc` | `wss://api.parchment.app/realtime?ticket=abc` |
   | `http://localhost:5000/` | `abc` | `ws://localhost:5000/realtime?ticket=abc` |
   | `https://example.com/api` | `a+b/c=` | `wss://example.com/api/realtime?ticket=a%2Bb%2Fc%3D` |

3. **Upgrade:** the server redeems the ticket. A missing, used or expired ticket gets 401 ("Invalid or expired ticket"), so the upgrade fails. The socket is bound to the user and session.

Use [`URLSessionWebSocketTask`](https://developer.apple.com/documentation/foundation/urlsessionwebsockettask) on its own default-configuration `URLSession` on iOS, and [OkHttp's `WebSocket`](https://square.github.io/okhttp/5.x/okhttp/okhttp3/-web-socket/index.html) from a client derived from the API client's on Android. Neither sends cookies or `Authorization`; the ticket is the auth.

### Connection

The state the app can observe is `connectionState`: `idle`, `connecting`, `open` or `closed`.

Internally the service keeps these flags:

| Flag | Meaning |
|---|---|
| `desiredConnected` | `connect` has been called and `disconnect` hasn't |
| `opening` | a ticket is being minted |
| `generation` | bumped by each `disconnect`, so a ticket that arrives afterwards is thrown away |
| `reconnectAttempts` | how many reconnects are scheduled in a row |
| `haveConnectedBefore` | an open has happened since the last `connect` |

- **`connect()`:**
  - Called when the account opens (cached or fresh), after the bootstrap's other steps have started, and only in the foreground.
  - Sets `desiredConnected`, then opens if no socket exists and none is opening.
  - It's idempotent.
- **Open:**
  1. Set `connecting` and mint a ticket.
     - **Mint fails** (any error, a 401 included): set `closed` and schedule a reconnect. A 401 also ends the session through `onUnauthorized`, which disconnects.
  2. Drop the ticket if the generation moved on.
  3. Open the socket.
     - **On open:** set `open`, reset the attempts, and dispatch `realtime:reconnected` with `{}` if `haveConnectedBefore`. Then set `haveConnectedBefore`.
     - **On close** (any code), for the current socket only: set `closed`, drop the socket and schedule a reconnect.
     - An error is logged; the close that follows handles it.
- **`disconnect()`:**
  - Called at sign-out, on a 401, on a server switch, and when the account closes.
  - Clears `desiredConnected`, bumps the generation, cancels the timer, and closes with `1000 "client disconnect"`.
  - Resets the attempts and `haveConnectedBefore`, and sets `idle`.
- **`send(message)`:** JSON text. It's a no-op unless `open`.

### Reconnect (`backoffMs`)

```
delay(attempt) = round(min(30_000, 500 × 2^attempt) × (0.9 + 0.2 × r)),  r uniform in [0, 1)
```

| attempt | 0 | 1 | 2 | 3 | 4 | 5 | 6+ |
|---|---|---|---|---|---|---|---|
| base (ms) | 500 | 1,000 | 2,000 | 4,000 | 8,000 | 16,000 | 30,000 |

- **Scheduling.** A reconnect is scheduled only while `desiredConnected`, when no timer is pending, and **not while offline**. Each one computes the delay with the current attempt count, then increments it.
- **Network back** (`onReconnected`), while `desiredConnected` and the socket is closed: cancel the timer, reset the attempts to 0, and open now.
- **Close codes need no special handling:**

  | Code | Sent when |
  |---|---|
  | 1000 | normal closure |
  | 1008 | policy violation |
  | 1011 | an internal error, or a failed send |
  | 4001 | "Session ended": the session watchdog (every 5 min) or a sign-out elsewhere |

  After a 4001, the next ticket mint gets 401, which ends the session through `onUnauthorized`.

### Background (apps only)

Apps lose their sockets in the background, so the socket is **suspended** there. Suspending is not `disconnect`:

- The socket closes with `1000 "background"`, and the timer is cancelled.
- `desiredConnected` and `haveConnectedBefore` are kept.

| | iOS | Android |
|---|---|---|
| Platform rule | Apps are [suspended](https://developer.apple.com/documentation/uikit/extending-your-app-s-background-execution-time) shortly after entering the background, and their sockets are torn down. Background `URLSession`s can't hold WebSocket tasks. | No immediate suspension, but [Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby) cut network access and defer timers, and cached processes are frozen. A socket kept open would die silently, and reconnect loops would drain the battery. |
| Suspend | 20 s after `scenePhase` becomes `.background`, while holding a `beginBackgroundTask(withName: "realtime-grace")` assertion. Suspend early if its expiration handler fires, and end the assertion either way. `.inactive` (the app switcher, Control Centre) doesn't count. | 20 s after `ProcessLifecycleOwner` reaches `ON_STOP`, on a main-thread timer |
| Resume | `.active` | `ON_START` |

- **Coming back within 20 s** cancels the suspend. The socket was never closed, so there's no catch-up.
- **Resuming** opens straight away with the attempts reset. Because `haveConnectedBefore` holds, the open dispatches `realtime:reconnected`, which is the catch-up for everything missed.
- **Guidance (14e) running in the background** doesn't keep the socket; nothing in guidance uses it.

### Heartbeats

- **Server.** Elysia sets no WebSocket options, so Bun's defaults apply: the server pings, and closes a socket that's been idle for 120 s. Both client libraries answer pings automatically.
- **Client (apps only; browsers can't send pings).** Mobile networks drop idle connections without a close, so each app pings too, with the same rule on both:
  - Send a ping every 30 s while `open`.
  - If the previous ping's pong hasn't arrived when the next is due, treat the socket as dead: cancel it, which runs the close path and so a reconnect.
  - Android: `OkHttpClient.Builder().pingInterval(30, SECONDS)`, which already behaves this way.
  - iOS: `sendPing(pongReceiveHandler:)` on a 30 s timer, with a flag for the outstanding pong.

### Frames and dispatch (`realtime-events.ts`)

- **Inbound frame:** a text frame `{ id?, event, timestamp?, payload }`. `id` is `evt_<uuid>` and `timestamp` is ISO; `transit:vehicles` carries neither.
  - Ignore binary frames, unparseable JSON and frames without `event`.
  - Then `dispatch(event, payload)`.
- **Registry:** owner → event → handler, one handler per owner per event.
  - `register(owner, handlers)` replaces that owner's whole map.
  - `unregister(owner)` removes it. The apps add this; the web registers `{}` instead.
  - Owner keys are the web's: `collections`, `encrypted-points`, `bookmarks`, `friends`, `identity`, `friend-locations`, `location-broadcast`, `subscription`, `integrations`, `preferences`, `transit-vehicles`, `admin-users-table`.
- **Dispatch:**
  - Calls every owner's handler for the event, in registration order, on the main actor or main thread, in frame order.
  - **Isolated:** a handler that throws is logged, and the others still run.
    - iOS handlers are non-throwing closures; any async work is a `Task` owned by the handler.
    - Kotlin wraps each call in `try`/`catch`. Async work launches on a `SupervisorJob` scope, so one failure doesn't cancel the rest.
  - An event nobody handles is a no-op.
- **Payloads** reach handlers as a raw JSON value (`JSONValue` / `JsonElement`). Each handler decodes leniently and ignores a payload that doesn't match its shape, as the web's type guards do. No duplicate check by `id`: handlers are idempotent.
- **Bootstrap** (`RealtimeBootstrap`), at app start: every owner whose store exists registers before the first `connect`, as `realtime-bootstrap.ts` does. Screens that register, like the admin table, `unregister` when they go.

### Event catalogue

Server to client: **35 events**. Payload types are the server's (`server/src/schema/*` rows, sent as JSON, so dates are ISO strings). "Lands in" is the phase whose store registers the handler.

| # | Event | Sent by | To | Payload | Web owner: handling | Lands in |
|---|---|---|---|---|---|---|
| 1 | `collection:created` | `collections.service` create | owner, share recipients, remote handles | `Collection` row, no `publicToken` | collections: upsert, keeping `role` and list-only fields; with `metadataEncrypted`, refetch that collection to hydrate | 13b |
| 2 | `collection:updated` | `collections.service` update | same | same | same | 13b |
| 3 | `collection:deleted` | `collections.service` delete (recipients taken before the delete) | same | `{ id }` | collections: remove | 13b |
| 4 | `collection:archive-changed` | `setCollectionArchived` | the caller's devices | `{ id, archivedAt: string \| null }` | collections: `setArchivedAt` | 13b |
| 5 | `collection:rotated` | `collection-rotation.service` | owner, recipients | `Collection` row | collections: clear its points and refetch; re-decrypt if they were showing | 13g |
| 6 | `collection:scheme-changed` | `collection-scheme.service` | owner, recipients | `Collection` row | same as rotated | 13g |
| 7 | `collection:public-link-changed` | `collection-public-link.service` create or revoke | owner only | `Collection` row, **with** `publicToken` | collections: upsert | 13h |
| 8 | `encrypted-point:created` | `encrypted-points.service` | collection recipients | `{ id, collectionId, userId, encryptedData, nonce, createdAt, updatedAt }` | encrypted-points: if loaded this session, clear and re-decrypt | 13b |
| 9 | `encrypted-point:updated` | same | same | same | same | 13b |
| 10 | `encrypted-point:deleted` | same | same | `{ id, collectionId }` | same | 13b |
| 11 | `bookmark:created` | `bookmarks.service` create | everyone who can see its collections | `Bookmark & { collectionIds }` | bookmarks: add; `linkIfAbsent` per collection | 13b |
| 12 | `bookmark:updated` | `bookmarks.service` update | its current collections' recipients | `Bookmark & { collectionIds }` | bookmarks: update; replace its membership in collections | 13b |
| 13 | `bookmark:deleted` | update or unbookmark that orphans it | the collections it was in | `{ id, collectionIds }` | bookmarks: remove; unlink everywhere | 13b |
| 14 | `bookmark:unlinked` | removed from some collections | those collections' recipients | `{ id, collectionIds }` | collections: unlink from these; prune the bookmark's own `collectionIds` | 13b |
| 15 | `share:created` | `sharing.service` create | owner, local recipient or remote handle | `Share` row | collections: refetch the list | 13g |
| 16 | `share:revoked` | revoke | owner and recipient | `{ id, resourceId }` | collections: a recipient drops the row at once; refetch | 13g |
| 17 | `share:role-updated` | role change | owner and recipient | `Share` row | collections: refetch the list | 13g |
| 18 | `share:envelope-updated` | envelope reissued | owner and recipient | `Share` row | collections: refetch `resourceId` | 13g |
| 19 | `incoming-share:accepted` | accept | the recipient | `IncomingShare` row | none | — |
| 20 | `incoming-share:rejected` | reject | the recipient | `IncomingShare` row | none | — |
| 21 | `incoming-share:deleted` | delete | the recipient | `{ id, resourceId }` | none | — |
| 22 | `friendship:created` | invitation accepted | both users | `{ fromHandle, toHandle }` | friends: reload all; location-broadcast: reload | Friends |
| 23 | `friendship:removed` | `friendships.service` remove | both users | `{ userId, friendHandle }` | friends: reload friends; location-broadcast: reload | Friends |
| 24 | `friend-invitation:created` | send (local or remote) | both users | `FriendInvitation` row | friends: reload invitations | Friends |
| 25 | `friend-invitation:rejected` | reject | both users | `{ id, fromHandle, toHandle }` | same | Friends |
| 26 | `friend-invitation:cancelled` | cancel | both users | `{ id, fromHandle, toHandle }` | same | Friends |
| 27 | `user:profile-updated` | alias, name or picture change; onboarding done | the user, their friends, admins | `{ id, alias? , firstName?, lastName?, picture?, onboardingCompletedAt? }` | friends: reload friends; admin-users-table: reload the page | Friends; Admin |
| 28 | `location:updated` | `location-e2ee.service` store | the friend it's for | `{ id, fromUserId, senderHandle, encryptedLocation, nonce, updatedAt }` | friend-locations: decrypt and upsert | Lookout |
| 29 | `location:cleared` | sharing stopped | the friend it was for | `{ senderHandle }` | friend-locations: remove | Lookout |
| 30 | `preferences:updated` | `preferences-sync.service` save | the user | `UserPreferences & { origin? }` | preferences: adopt unless the origin is its own or signed out | 13a (if 11b shipped), else 11b |
| 31 | `integration:updated` | integration edit; a personal blob write under `integration-config:*` | the user | `{ integrationId }` | integrations: clear degraded, refetch configured | **13a** |
| 32 | `integration:degraded` | `integration-health.service` first failure | the user | `{ integrationId }` | integrations: mark degraded | Integrations settings |
| 33 | `integration:recovered` | first success after a failure | the user | `{ integrationId }` | integrations: clear degraded | Integrations settings |
| 34 | `subscription:updated` | Polar webhook | the user | `{ tier }` | subscription: refresh status | Billing |
| 35 | `transit:vehicles` | `transit-poller.service`, every poll, bypassing the bus | subscribed sockets | `{ vehicles: TransitVehiclePosition[], feedTimestamps? }` | transit-vehicles: replace, dropping reports older than 2 min | Transit layer |
| 36 | `device:updated` | `devices.service` register, report, primary change | the user's sessions | the device row as `GET /devices` (`isCurrent` false; clients compare ids) | devices: upsert, opening the sealed name and report | 20h |
| 37 | `device:removed` | device removed, signed out or its session ended | the user's sessions | `{ deviceId }` | devices: remove | 20h |
| 38 | `device:primary-changed` | primary set, or the primary removed | the user's sessions | `{ primaryDeviceId: string \| null }` | devices: move the flag; the broadcaster starts or stops | 20h |
| 39 | `location:requested` | `location-request.service` request or locate | the asked device's session only | `{ requestId }` | answer the request (20h *The device's answer*) | 20h |
| 40 | `location-share:changed` | `POST` / `DELETE /location/e2ee/config` | the user's sessions | `{}` | the broadcaster re-reads configs; web: refresh share toggles | 20h |
| 41 | `location-settings:changed` | `PUT /location/e2ee/settings` | friends with an active share; the user's sessions | `{ senderHandle, locationOnRequest }` to friends, `{ notifyOnLook }` to the user | friends: set `locationOnRequest`, drop the marker when on; the user's setting | 20h |

**Synthetic, from the client:** `realtime:reconnected` with `{}`. Its owners and what each does:

| Owner | Does |
|---|---|
| `collections` | refetches the list |
| `friends` | reloads all (needs `social:read`) |
| `identity` | `retryPendingRevocations` |
| `friend-locations` | refetches |
| `devices` | refetches when loaded |
| `location-broadcast` | reloads |
| `subscription` | refreshes |
| `integrations` | refetches configured |
| `preferences` | fetches and adopts |
| `transit-vehicles` | resubscribes |

**Client to server:** three messages, only while open; the server ignores anything else.

| Message | Payload |
|---|---|
| `transit:subscribe` | `{ type, bounds: { north, south, east, west } }`, finite and in range |
| `transit:unsubscribe` | `{ type }` |
| `transit:viewport` | `{ type, bounds }` |

**Peer events.** `federation-inbound.ts` accepts 17 of these from other servers (`PEER_EVENT_TYPES`) and republishes them locally, so the client sees the same names.

## Copy

None. The pending-changes strings (`offline.sync.*`, `offline.badge`, `offline.reconnecting`) come with Offline maps. The offline empty states (`offline.emptyState.*`) come with each list (13b).

## Components

The files mirror the web's modules. Each platform has the same set.

### iOS

- **`services/storage/`:**
  - `AppDatabase.swift`: opens a GRDB `DatabasePool` with WAL, file protection and backup exclusion.
  - `AccountSchema.swift` and `DeviceSchema.swift`: `DatabaseMigrator` `v1`.
  - `RowTable.swift`.
  - `SecureStore.swift`: generic Keychain. `SessionStorage` becomes a thin use of it.
  - `LocalVault.swift`.
  - `AccountScope.swift`: `AccountSession`, the `AccountScoped` protocol, the registry, generations, and open and close.
  - `ServerDocumentCache.swift`: the `useAppDataCache` port.
- `lib/storage/AccountId.swift`.
- `services/auth/UserCacheService.swift` (the sign-out pipeline) and `AuthBootstrap.swift` (`bootstrapAuthenticatedUser`).
- `services/connectivity/ConnectivityService.swift`: `NWPathMonitor` and the probe. It publishes into an `@Observable` `stores/ConnectivityStore.swift`.
- `lib/api/NetworkErrorKind.swift`.
- `services/sync/MutationQueue.swift` and `MutationRegistry.swift`, with `stores/SyncStore.swift` holding the counts the UI reads. `lib/sync/OfflineId.swift` and `OfflineRows.swift`.
- `services/realtime/RealtimeService.swift` (`URLSessionWebSocketTask`, state machine, ping timer, background grace), `RealtimeEvents.swift` (the registry) and `RealtimeBootstrap.swift`.
- `lib/realtime/Backoff.swift`, `RealtimeURL.swift` and `RealtimeFrame.swift`. `lib/json/JSONValue.swift`.
- `stores/layers/IntegrationsRealtime.swift`, and `stores/preferences/PreferencesRealtime.swift` if 11b has shipped.
- **Package:** GRDB in `project.yml` under `packages:`, with an exact version.

### Android

- **`services/storage/`:**
  - `AccountDatabase.kt` and `DeviceDatabase.kt`: Room `@Database` with `exportSchema = true`, and hand-written `Migration`s.
  - `RowTable.kt`: a generic DAO over `@RawQuery`, or one `@Dao` per table built on a shared abstract base.
  - `SecureStore.kt`: generalises `DeviceStore` and `KeystoreCipher`. The `sessions` file and its keys are unchanged, so nobody is signed out.
  - `LocalVault.kt`, `AccountScope.kt` and `ServerDocumentCache.kt`.
- `lib/storage/AccountId.kt`.
- `services/auth/UserCacheService.kt` and `AuthBootstrap.kt`.
- `services/connectivity/ConnectivityService.kt`: `ConnectivityManager.NetworkCallback` and the probe. Its state goes to `stores/ConnectivityStore.kt`.
- `lib/api/NetworkErrorKind.kt`.
- `services/sync/MutationQueue.kt`, `MutationRegistry.kt`, `stores/SyncStore.kt`, and `lib/sync/OfflineId.kt`, `OfflineRows.kt`.
- `services/realtime/RealtimeService.kt` (OkHttp `WebSocket` with `pingInterval`), `RealtimeEvents.kt` and `RealtimeBootstrap.kt`.
- `lib/realtime/Backoff.kt`, `RealtimeUrl.kt` and `RealtimeFrame.kt`.
- `stores/IntegrationsRealtime.kt`, and `stores/PreferencesRealtime.kt` if 11b has shipped.
- `AppContainer` builds the device-scoped pieces and `AccountScope`; account-scoped repositories hang off `AccountSession`.
- **Manifest:** `android:dataExtractionRules` and `android:fullBackupContent` (XML in `res/xml/`) with the exclusions above.
- **Dependencies:** Room (`room-runtime`, `room-ktx`, `room-compiler` through KSP, `room-testing`), the KSP plugin, and `androidx.lifecycle:lifecycle-process`. OkHttp and `mockwebserver3` are already there.

### Refactors in the existing code

| What | iOS | Android |
|---|---|---|
| API client | add PUT, PATCH, DELETE with a body, status-aware results, error kinds, reachability reports and offline GET suppression | add error kinds, reachability reports and offline GET suppression |
| Session storage | `SessionStorage` sits on `SecureStore`; the Keychain service and account stay the same | `DeviceStore` sits on `SecureStore`; same file and keys |
| Auth | `AuthStore` opens and closes the account through `AccountScope`. `end()` and `unauthorized` call `UserCacheService`. Cache the subscription and roles too. | `AuthStore.endSession` calls `UserCacheService`. Add the per-server user and permissions cache. |
| Sign-out wiring | remove the `AppView` `onChange` clearing (place cache, `LayersStore.signOut`); both become `AccountScoped` | remove `LayersStore`'s and `PlaceStore`'s own session watchers; both become `AccountScoped` |
| Layers (09) | `LayersService`: templates and configured integrations go to `server_documents`, default state to account `documents`. Delete `layers/sources.json`. | `LayersStore`: the same moves. Delete the four DataStore keys. |
| Category palette | `CategoryPaletteService` moves to `ServerDocumentCache` | `CategoryPaletteStore` moves to `ServerDocumentCache` |
| Place cache | stays in memory; `PlaceService` registers it so close clears it | same |
| Settings stores | `MapSettingsStore`, `ThemeStore`, `LayerAppearanceStore`, `MapTimeStore` and the visibility maps stay on device prefs | `MapStore`, `ThemeStore`, `LayerAppearanceStore` and the visibility maps stay on `PreferenceStorage` |
| Foreground | `MapView`'s `scenePhase` handler stays for the map; app-level foreground moves to `AuthBootstrap` | `ProcessLifecycleOwner` observer in `AuthBootstrap` |

## Dependencies (outside the apps)

1. **Realtime fixture server**, `scripts/native/realtime-fixture.ts` (Bun), on port 5055. Done in `da77c91e7`; its file header is the full control reference.
   - Proxies every HTTP request to the local API (`http://localhost:5000`), except the ones below.
   - Answers `POST /realtime/ticket` itself, with tickets that work once and last 30 s, and serves `GET /realtime?ticket=`.
   - Logs every ticket, upgrade, close, ping and frame.
   - Control endpoints:

     | Endpoint | Does |
     |---|---|
     | `POST /__fixture/emit { event, payload }` | sends a frame to every socket |
     | `POST /__fixture/close { code, reason }` | closes them |
     | `POST /__fixture/stall { on? }` | stops answering pings and sending anything, without closing; `{ on: false }` resumes |
     | `POST /__fixture/end-session` | closes with 4001 and rejects the next ticket, as the server does when a session ends |
     | `POST /__fixture/drop` | cuts every socket without a close frame |
     | `POST /__fixture/echo-mode { status?, delayMs? }` | sets how `/__fixture/echo` answers, for the queue's 400 and timeout checks |
     | `GET /__fixture/state` | open sockets and current flags |
     | `POST /__fixture/reject-upgrades { on }` | answers upgrades with 401 |
     | `POST /__fixture/reject-tickets { on }` | answers the ticket call with 401 |

   - Point a debug build at it by adding `http://localhost:5055` as a server (Android emulator: `http://10.0.2.2:5055`), then signing in with `bun run dev:sign-in`'s token through `--session-token`.
2. **Server (suggested, not needed by the apps):** set `idleTimeout` and `sendPings` explicitly on the `/realtime` WebSocket, so the heartbeat contract doesn't rest on Bun's defaults (see *Open questions*).
3. **`parchment-docs`:** a "Realtime events" page from *Event catalogue*, and a "Local data" page from *Inventory*.

## Acceptance checks

All of them run against the local stack (Docker `parchment-server`, `bun run dev:sign-in`) and the fixture server. None needs a production account.

1. **Account database.** After sign-in, the account database exists at the documented path with `meta` filled in. On iOS its directory has `completeUntilFirstUserAuthentication` and is excluded from backup. On Android, `adb backup` and the device-transfer rules leave it out.
2. **Offline launch.** With a warm database, relaunching in airplane mode paints everything already cached, without errors: the layers (09), the cached user and, as each later phase lands, its lists. No GET reaches the network.
3. **Sign-out wipes the account.** After signing out:
   - The account directory or database files, the vault key, the seed and the per-server session cache are gone.
   - Device prefs and the device database remain.
   - Signing in as a second user on the same server shows none of the first user's data, even offline.
4. **Server switch.** Signed in on two servers, switching keeps both databases. Switching back reopens the first without a network. A request in flight during the switch never shows up in the other account.
5. **Ticket and URL.** Through the fixture, a connect shows one `POST /realtime/ticket` and then an upgrade to `/realtime?ticket=…` with that ticket. A second upgrade with the same ticket fails.
6. **Dispatch:**
   - `emit integration:updated` refetches `/integrations/configured`.
   - With 11b: `emit preferences:updated` with another origin is adopted; with the app's own origin, it's ignored.
   - An unknown event does nothing.
7. **Isolation.** With the debug owner from `--realtime-throwing-handler` registered first, an emitted event still reaches the other owners.
8. **Reconnect:**
   - `close 1011` five times in a row: the logged delays fall inside each attempt's ±10 % window.
   - The first open dispatches no `realtime:reconnected`; every reopen dispatches exactly one.
9. **Network loss.** In airplane mode, no reconnect attempts are logged. Restoring the network reconnects at once (attempt 0) and runs the catch-up.
10. **Background:**
    - Backgrounded for over 20 s: the fixture logs a close with 1000 "background". Foregrounding mints a new ticket, opens, and dispatches `realtime:reconnected`.
    - Backgrounded for 5 s: same socket, no catch-up.
11. **Heartbeat.** After `stall`, the app drops the socket within 60 s and reconnects. When stall ends, it's open again.
12. **Rejections:**
    - `reject-upgrades`: the app backs off and recovers when it's turned off.
    - `reject-tickets`: the session ends and the app shows sign-in.
    - Against the real server, signing this session out from the web's Sessions page closes the socket with 4001, and the app returns to sign-in.
13. **Queue engine** (with the debug-only handler `debug:echo`, from `--debug-mutations`):
    - An entry survives kill and relaunch, and replays in order once online.
    - An entry killed while `syncing` resumes as `pending`.
    - A timeout leaves it pending.
    - A 400 marks it failed and calls rollback.
    - `enqueueLatest` keeps one row.
    - An unknown type is kept.
14. **Encryption at rest.**
    - After recording a recent place named "Fixture Bakery" (13d) or queueing a `debug:echo` labelled with it, neither `strings` on the database files nor a raw SQLite dump finds that text.
    - Deleting the vault key makes every `sealed` and `mutations` envelope fail to open. They're then cleaned up and treated as missing.
15. **Upgrade.** Installing this build over the previous one deletes the legacy layer and palette caches, keeps every setting and the session, and repaints layers after the first fetch.
16. **Unit tests**, on both platforms:
    - **Backoff:** the base table, the jitter bounds with an injected random source (r = 0 gives 0.9×, r → 1 gives 1.1×), the 30 s cap, the reset on open and on network back, and no scheduling while offline.
    - **URL building:** the three vectors in *Ticket and URL*.
    - **Frames:** binary, bad JSON and no `event` are ignored; `id` and `timestamp` are optional.
    - **Dispatch:** ports of `realtime-events.test.ts`: one handler; several owners; unknown events; re-registering replaces; a throwing handler doesn't block others; plus `unregister`.
    - **Connection state machine,** with a fake transport and clock:
      - a stale ticket after `disconnect` is dropped
      - `realtime:reconnected` fires only after the first open
      - suspend keeps `haveConnectedBefore` and disconnect resets it
      - a missed pong closes the socket
    - **Queue:** ports of `sync.store.test.ts` (order, retriable, definitive with rollback, later entries keep flowing, cancel, retry, temp-id mapping, persistence, interrupted syncing, `enqueueLatest`, `cancelPendingCreate`, unknown handlers kept), and `offline-rows.test.ts`.
    - **Migrations:** the schema matches *Account database* and *Device database*; a v1 fixture database opens; a newer-than-known database is deleted; the legacy-cache cleanup.
    - **Vault round trip:** seal then open returns the bytes; the wrong `recordId`, the wrong account or a flipped byte fails; a new key can't open old envelopes.
    - **Account id:** the two vectors.
    - **Error kinds:** each platform error in the table maps to its kind.
    - **Connectivity:** status from path and reachability, the probe delays (5, 10, 20, 30, 30 s), and `onReconnected` firing once per recovery.
    - **Generation guard:** a fetch that resolves after `close` doesn't touch the store.

## Screenshots

None: this phase has no UI. Compare the platforms through the acceptance checks and both apps' test output.

Debug launch arguments, the same on both platforms:

| Argument | Does |
|---|---|
| `--realtime-log` | prints state changes and frames |
| `--realtime-throwing-handler` | registers an owner that throws, for the isolation check |
| `--debug-mutations` | registers `debug:echo`, which `POST`s its payload to `/__fixture/echo` |

## Platform differences

- **Background (both):** the socket suspends 20 s after the app leaves the foreground, and catches up when it comes back. The web keeps its socket for as long as the tab is open.
- **Client pings (both):** the apps ping every 30 s and treat a missing pong as a dead socket. Browsers can't send pings, so the web relies on the server's.
- **Foreground triggers (both):** returning to the foreground flushes the queue and refetches the lists that have no events. The web has no foreground moment, and flushes only on reconnect.
- **Nothing decrypted on disk unsealed (both).** The apps seal the recents mirror and queued payloads and labels with the local vault, and store routes and canvases as envelopes only. The web seals all four whole with its own vault (see *Persistence*).
- **A database per account (both),** keyed by server and user, deleted at sign-out. The web shares one `localStorage` across accounts and removes every account key at sign-out.
- **Sign-out clears every account-scoped value (both),** through the `AccountScoped` registry, as the web's `ACCOUNT_SCOPES` does.
- **Mangrove session (both):** in the secure store, because it's a signing token. The web keeps it in plain `localStorage`.
- **`unregister` (both):** the apps remove an owner. The web registers an empty map.
- **Android caches the user and permissions** per server, as iOS and the web do, so the shell paints offline.
- **Android 15 cuts a background app's network about 5 s after it leaves the foreground** (the background firewall chain), so the socket usually drops before the 20 s suspend. The fixture then logs a disconnect instead of the 1000 "background" close, and a return after that point reconnects with catch-up even within 20 s. A socket that closes while the app is in the background counts as suspended: Android schedules no reconnects until `ON_START`, instead of minting tickets that can't get through.
- **Android creates each database from this spec's SQL before Room opens it.** Room then checks its entities against the file and runs later migrations. This keeps the `CHECK` constraint and the partial `mutations_key` index, which Room's own `CREATE` statements can't express.
- **Android debug extras:** `--ez realtime-log true`, `--ez realtime-throwing-handler true`, `--ez debug-mutations true`. With `debug-mutations`, `--es debug-enqueue <label>` queues one `debug:echo` once the account opens, for the queue checks. `--realtime-log` also logs connectivity changes.
- **iOS realtime handlers throw (iOS):** handlers are `(JSONValue) throws -> Void`, not non-throwing closures, so a failing owner can be logged and skipped as *Dispatch* and the isolation check require. Async work is still a `Task` the handler owns.
- **`--debug-enqueue <n>` (iOS):** with `--debug-mutations`, queues `n` `debug:echo` writes labelled "Fixture Bakery n" when the account opens, so the queue checks can be driven without UI.
- **Subscription and roles cache (iOS):** sign-out clears `parchment-subscription` and `parchment-roles`, but the app doesn't fetch either yet, so there's nothing to cache until Billing and the roles UI land.

## Known gaps

- **No push.** While the app is suspended, nothing arrives. Changes land when it comes back to the foreground.
- **No flushing in the background.** Queued writes wait for the next foreground with a network, as on the web.

## Open questions

1. **Decrypted data in `localStorage` on the web.** Fixed on the web: routes, canvases, the offline queue and the recents mirrors are sealed by the web's local vault, and plaintext from older builds is sealed on first load.
2. **Sign-out leaves account data behind on the web.** Fixed on the web: `clearAllUserCaches` runs every store's `AccountScope`, removes their keys (including `bookmarks`, `collections`, `routes`, `canvases`, `canvases-active`, `last-saved-collection-id`, `mangrove-session` and `onboarding-step`) and deletes the vault keys.
3. **09's open question 6 is out of date.** `clearAllUserCaches` does call `layersStore.clearCache()`. 09's note should be dropped.
4. **The sign-out comment is wrong.** `auth.service.ts` says the device id is cleared at sign-out. It isn't, and per 11 it shouldn't be.
5. **Heartbeat settings are implicit.** The `/realtime` route sets no `idleTimeout` or `sendPings`, so liveness depends on Bun's defaults (120 s, pings on). Set them explicitly (Dependency 2)?
6. **No handling for close code 4001.** After a session ends, the client reconnects, mints a ticket, gets 401, and only then signs out. It works, but it makes one wasted round trip and the reason is invisible. Should 4001 check the session straight away?
7. **Three events nobody handles.** `incoming-share:accepted`, `incoming-share:rejected` and `incoming-share:deleted` go out with no client handler, and there's no incoming-share UI. Drop them, or add the UI?
8. **`transit:vehicles` skips the event bus,** so it has no `id` or `timestamp`, unlike every other frame. Fine for a high-rate stream, but worth a comment in the poller.
9. **Transit subscribes twice on every reconnect.** `transit-vehicles.store.ts` sends `transit:subscribe` both from its `connectionState === 'open'` watcher and from its `realtime:reconnected` handler. The apps (Transit layer) should do one.
10. **Pending edits flicker on refetch.** A bookmark edited offline shows the server's old value after any refetch, until the queued update replays. Only offline-created rows are protected (`keepOfflineRows`). Should rows with `hasPendingFor` keep their local version too? The apps match the web for now.
11. **Sign-out drops queued writes without a word.** Fixed on the web: the sign-out confirmation warns that offline changes will be lost when `hasWork` is true.
12. **The registry has no unregister.** `UserTable.vue` "unregisters" by registering `{}`, which leaves an empty owner behind. Add `unregisterRealtimeHandlers`, as the apps do?
13. **Background flushing.** Should Android flush the queue through WorkManager with a network constraint, and iOS through `BGProcessingTask`, so offline edits sync without opening the app? Neither the web nor this spec does.
