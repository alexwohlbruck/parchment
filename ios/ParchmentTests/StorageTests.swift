import Foundation
import GRDB
import Testing
@testable import Parchment

struct AccountIdTests {
    @Test func matchesTheSpecVectors() {
        #expect(AccountId.of(server: "HTTPS://API.parchment.app/", userId: "65f0c0ffee0123456789abcd") == "89c44f17fc36e49e120efc2949c0fc96")
        #expect(AccountId.of(server: "http://localhost:5000", userId: "65f0c0ffee0123456789abcd") == "d135be2d3953a3a1839a5ad06bda3d28")
    }
}

struct SchemaTests {
    /// Each table's columns as `name type notnull pk`, from the spec's SQL.
    private static let account: [String: [String]] = [
        "meta": ["key TEXT 1 1", "value TEXT 1 0"],
        "settings": ["key TEXT 1 1", "value TEXT 1 0"],
        "collections": ["id TEXT 1 1", "position INTEGER 1 0", "scheme TEXT 1 0", "role TEXT 0 0", "archived_at TEXT 0 0",
                        "updated_at TEXT 1 0", "row TEXT 1 0"],
        "bookmarks": ["id TEXT 1 1", "position INTEGER 1 0", "updated_at TEXT 1 0", "row TEXT 1 0"],
        "routes": ["id TEXT 1 1", "position INTEGER 1 0", "archived_at TEXT 0 0", "updated_at TEXT 1 0", "row TEXT 1 0"],
        "canvases": ["id TEXT 1 1", "position INTEGER 1 0", "scheme TEXT 1 0", "archived_at TEXT 0 0", "updated_at TEXT 1 0", "row TEXT 1 0"],
        "user_layers": ["id TEXT 1 1", "position INTEGER 1 0", "row TEXT 1 0"],
        "user_layer_groups": ["id TEXT 1 1", "position INTEGER 1 0", "row TEXT 1 0"],
        "documents": ["key TEXT 1 1", "row TEXT 1 0", "fetched_at INTEGER 1 0"],
        "sealed": ["key TEXT 1 1", "envelope BLOB 1 0", "updated_at INTEGER 1 0"],
        "list_state": ["list TEXT 1 1", "fetched_at INTEGER 1 0"],
        "mutations": ["seq INTEGER 0 1", "id TEXT 1 0", "type TEXT 1 0", "key TEXT 0 0", "envelope BLOB 1 0", "created_at INTEGER 1 0",
                      "attempts INTEGER 1 0", "status TEXT 1 0", "error TEXT 0 0"],
        "offline_ids": ["temp_id TEXT 1 1", "server_id TEXT 1 0"],
        "recording_points": ["seq INTEGER 0 1", "recorded_at INTEGER 1 0", "point BLOB 1 0"],
        "friends": ["id TEXT 1 1", "position INTEGER 1 0", "handle TEXT 1 0", "row TEXT 1 0"],
        "friend_invitations": ["id TEXT 1 1", "position INTEGER 1 0", "direction TEXT 1 0", "row TEXT 1 0"],
    ]

    private static let device: [String: [String]] = [
        "meta": ["key TEXT 1 1", "value TEXT 1 0"],
        "server_documents": ["server TEXT 1 1", "key TEXT 1 2", "row TEXT 1 0", "fetched_at INTEGER 1 0", "schema_version INTEGER 1 0",
                             "app_version TEXT 1 0"],
        "offline_regions": ["id TEXT 1 1", "server TEXT 1 0", "created_at TEXT 1 0", "row TEXT 1 0"],
    ]

    private func columns(_ pool: DatabasePool) throws -> [String: [String]] {
        try pool.read { db in
            let tables = try String.fetchAll(db, sql: """
                SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'grdb_%'
                """)
            return try Dictionary(uniqueKeysWithValues: tables.map { table in
                (table, try Row.fetchAll(db, sql: "PRAGMA table_info(\(table))").map {
                    "\($0["name"] as String) \($0["type"] as String) \($0["notnull"] as Int) \($0["pk"] as Int)"
                })
            })
        }
    }

    @Test func accountDatabaseMatchesTheSpec() throws {
        let paths = temporaryPaths()
        let pool = try AppDatabase.open(at: paths.accountDatabase("a"), migrator: AccountSchema.migrator)
        #expect(try columns(pool) == Self.account)
        let index = try pool.read { try String.fetchOne($0, sql: "SELECT sql FROM sqlite_master WHERE name = 'mutations_key'") }
        #expect(index == "CREATE INDEX mutations_key ON mutations(key) WHERE key IS NOT NULL")
    }

    @Test func deviceDatabaseMatchesTheSpec() throws {
        let pool = try AppDatabase.open(at: temporaryPaths().device, migrator: DeviceSchema.migrator)
        #expect(try columns(pool) == Self.device)
    }

    @Test func aVersionOneFixtureOpensWithItsRows() throws {
        let url = temporaryPaths().accountDatabase("fixture")
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        let fixture = try DatabaseQueue(path: url.path)
        try fixture.write { db in
            for statement in AccountSchema.v1 { try db.execute(sql: statement) }
            try db.execute(sql: "CREATE TABLE grdb_migrations (identifier TEXT NOT NULL PRIMARY KEY)")
            try db.execute(sql: "INSERT INTO grdb_migrations VALUES ('v1')")
            try db.execute(sql: "INSERT INTO offline_ids VALUES ('offline-1', 'server-1')")
            try db.execute(sql: "INSERT INTO sealed VALUES ('blob:recent-places', x'0201', 1)")
            try db.execute(sql: """
                INSERT INTO mutations (id, type, envelope, created_at, status) VALUES ('m1', 'bookmark:create', x'02', 1, 'pending')
                """)
        }
        try fixture.close()

        let pool = try AppDatabase.open(at: url, migrator: AccountSchema.migrator)
        #expect(try pool.read { try String.fetchOne($0, sql: "SELECT server_id FROM offline_ids") } == "server-1")
        #expect(try pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM sealed") } == 1)
        #expect(try pool.read { try String.fetchOne($0, sql: "SELECT type FROM mutations") } == "bookmark:create")
    }

    @Test func aDatabaseFromANewerBuildIsDeleted() throws {
        let url = temporaryPaths().accountDatabase("newer")
        var future = AccountSchema.migrator
        future.registerMigration("v-future") { db in
            try db.execute(sql: "CREATE TABLE vehicles_future (id TEXT PRIMARY KEY NOT NULL)")
            try db.execute(sql: "INSERT INTO settings VALUES ('kept', 'no')")
        }
        try AppDatabase.open(at: url, migrator: future).close()

        let pool = try AppDatabase.open(at: url, migrator: AccountSchema.migrator)
        #expect(try pool.read { try $0.tableExists("vehicles_future") } == false)
        #expect(try pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM settings") } == 0)
    }

    @Test func protectsAndExcludesTheAccountDirectory() throws {
        let paths = temporaryPaths()
        _ = try AppDatabase.open(at: paths.accountDatabase("p"), migrator: AccountSchema.migrator)
        let values = try paths.accountDirectory("p").resourceValues(forKeys: [.isExcludedFromBackupKey])
        #expect(values.isExcludedFromBackup == true)
        #if !targetEnvironment(simulator)
        let attributes = try FileManager.default.attributesOfItem(atPath: paths.accountDirectory("p").path)
        #expect(attributes[.protectionKey] as? FileProtectionType == .completeUntilFirstUserAuthentication)
        #endif
    }

    @Test func legacyCachesAreRemovedAndSettingsKept() throws {
        let paths = temporaryPaths()
        let defaults = ephemeralDefaults()
        let legacy = paths.root.appending(path: "layers/sources.json")
        try FileManager.default.createDirectory(at: legacy.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data("{}".utf8).write(to: legacy)
        defaults.set(Data(), forKey: "parchment-category-palette")
        defaults.set("{}", forKey: "parchment-layer-visibility")

        LegacyCaches.remove(paths: paths, defaults: defaults)
        #expect(!FileManager.default.fileExists(atPath: legacy.deletingLastPathComponent().path))
        #expect(defaults.object(forKey: "parchment-category-palette") == nil)
        #expect(defaults.string(forKey: "parchment-layer-visibility") == "{}")
    }
}

struct RowTableTests {
    private func table() throws -> RowTable {
        let database = try AccountDatabase.open(at: temporaryPaths().accountDatabase("rows"))
        return RowTable(database: database, name: "bookmarks", columns: ["updated_at"])
    }

    private func row(_ id: String, _ name: String = "") -> StoredRow {
        StoredRow(id: id, row: .object(["id": .string(id), "name": .string(name), "futureField": .number(1)]),
                  columns: ["updated_at": "2026-01-01T00:00:00.000Z"])
    }

    @Test func replaceAllKeepsTheServerOrderAndUnknownFields() async throws {
        let table = try table()
        try await table.replaceAll([row("b"), row("a")])
        let rows = try await table.load()
        #expect(rows.map(\.id) == ["b", "a"])
        #expect(rows[0].row["futureField"] == .number(1))
        #expect(rows[0].columns["updated_at"] == "2026-01-01T00:00:00.000Z")
    }

    @Test func replaceAllKeepsOfflineRowsInFront() async throws {
        let table = try table()
        try await table.replaceAll([row("a")])
        try await table.upsert(row("offline-1"))
        try await table.replaceAll([row("a"), row("b")])
        #expect(try await table.load().map(\.id) == ["offline-1", "a", "b"])
        try await table.replaceAll([row("gone")])
        #expect(try await table.load().map(\.id) == ["offline-1", "gone"])
    }

    @Test func upsertKeepsAPositionAndRemoveIgnoresMissingRows() async throws {
        let table = try table()
        try await table.replaceAll([row("a"), row("b")])
        try await table.upsert(row("b", "renamed"))
        try await table.remove("missing")
        let rows = try await table.load()
        #expect(rows.map(\.id) == ["a", "b"])
        #expect(rows[1].row["name"] == .string("renamed"))
    }

    @Test func replaceOfflinePutsTheServerRowInItsPlace() async throws {
        let table = try table()
        try await table.replaceAll([row("a")])
        try await table.upsert(row("offline-1"))
        try await table.upsert(row("s1", "early"))
        try await table.replaceOffline("offline-1", with: row("s1", "final"))
        let rows = try await table.load()
        #expect(rows.map(\.id) == ["s1", "a"])
        #expect(rows[0].row["name"] == .string("final"))
    }
}

struct ServerDocumentCacheTests {
    private let server = URL(string: "HTTPS://Example.com/")!

    @Test func readsBackPerServerAndAgesOut() async {
        let paths = temporaryPaths()
        let clock = Clock()
        let cache = ServerDocumentCache(paths: paths, appVersion: "1.0", now: { clock.now })
        await cache.write(["a"], server: server, key: "k")
        #expect(await cache.read([String].self, server: URL(string: "https://example.com")!, key: "k")?.value == ["a"])
        #expect(await cache.read([String].self, server: URL(string: "https://other.example")!, key: "k") == nil)
        #expect(await cache.read([String].self, server: server, key: "k")?.isStale == false)

        clock.now += 25 * 60 * 60
        #expect(await cache.read([String].self, server: server, key: "k")?.isStale == true)
        #expect(await cache.read([String].self, server: server, key: "k", maxAge: nil)?.isStale == false)
    }

    @Test func aNewSchemaOrBuildIsStale() async {
        let paths = temporaryPaths()
        await ServerDocumentCache(paths: paths, appVersion: "1.0").write(["a"], server: server, key: "k")
        let nextBuild = ServerDocumentCache(paths: paths, appVersion: "1.1")
        #expect(await nextBuild.read([String].self, server: server, key: "k")?.isStale == true)
        let sameBuild = ServerDocumentCache(paths: paths, appVersion: "1.0")
        #expect(await sameBuild.read([String].self, server: server, key: "k", schemaVersion: 2)?.isStale == true)
    }

    private nonisolated final class Clock: @unchecked Sendable {
        var now = Date(timeIntervalSince1970: 1_700_000_000)
    }
}
