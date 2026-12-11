import Foundation
import GRDB
import OSLog

/// Where the databases live. `root` is Application Support, swapped for a temporary directory in tests.
nonisolated struct StoragePaths: Sendable {
    var root: URL

    static let standard = StoragePaths(root: .applicationSupportDirectory)

    var accounts: URL { root.appending(path: "accounts", directoryHint: .isDirectory) }
    var device: URL { root.appending(path: "device.sqlite") }

    func accountDirectory(_ accountId: String) -> URL {
        accounts.appending(path: accountId, directoryHint: .isDirectory)
    }

    func accountDatabase(_ accountId: String) -> URL {
        accountDirectory(accountId).appending(path: "account.sqlite")
    }
}

/// Opens the app's SQLite databases: a GRDB pool in WAL mode, protected until first unlock and kept out
/// of backups, since a restored database would arrive without its keys or session.
nonisolated enum AppDatabase {
    static let log = Logger(subsystem: "app.parchment", category: "storage")

    /// A database written by a newer build is deleted and opened empty: it may hold tables this build
    /// can't keep in step.
    static func open(at url: URL, migrator: DatabaseMigrator) throws -> DatabasePool {
        let directory = url.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        protect(directory)

        var pool = try DatabasePool(path: url.path)
        if try pool.read(migrator.hasBeenSuperseded) {
            log.error("\(url.lastPathComponent, privacy: .public) is newer than this build; deleting it")
            try pool.close()
            delete(at: url)
            pool = try DatabasePool(path: url.path)
        }
        try migrator.migrate(pool)
        for file in files(of: url) where FileManager.default.fileExists(atPath: file.path) { protect(file) }
        return pool
    }

    /// The database and its `-wal` and `-shm` files.
    static func delete(at url: URL) {
        for file in files(of: url) { try? FileManager.default.removeItem(at: file) }
    }

    static func files(of url: URL) -> [URL] {
        [url, URL(fileURLWithPath: url.path + "-wal"), URL(fileURLWithPath: url.path + "-shm")]
    }

    /// Not `.complete`: the socket, the queue and guidance write while the phone is locked.
    static func protect(_ url: URL) {
        try? FileManager.default.setAttributes([.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication],
                                               ofItemAtPath: url.path)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var url = url
        try? url.setResourceValues(values)
    }
}
