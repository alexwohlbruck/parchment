import Foundation

/// Each area's region styles and packages, under `Application Support/offline/<area id>/`, out of backups.
nonisolated enum OfflineFiles {
    static var root: URL { URL.applicationSupportDirectory.appending(path: "offline", directoryHint: .isDirectory) }

    static func directory(_ area: String) -> URL { root.appending(path: area, directoryHint: .isDirectory) }
    static func style(_ area: String, _ part: OfflinePart) -> URL { directory(area).appending(path: "\(part.rawValue).style.json") }
    static func package(_ area: String, _ kind: OfflinePackageKind) -> URL { directory(area).appending(path: "\(kind.rawValue).json") }

    /// Written beside the target and moved into place, so a half-written file is never read.
    static func write(_ data: Data, to url: URL) throws {
        let directory = url.deletingLastPathComponent()
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        AppDatabase.protect(root)
        let temporary = directory.appending(path: ".\(UUID().uuidString).tmp")
        try data.write(to: temporary, options: .completeFileProtectionUntilFirstUserAuthentication)
        try move(temporary, to: url)
    }

    static func move(_ file: URL, to url: URL) throws {
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        _ = try? FileManager.default.removeItem(at: url)
        try FileManager.default.moveItem(at: file, to: url)
        AppDatabase.protect(url)
    }

    static func writeStyle(_ style: [String: Any], area: String, part: OfflinePart) throws {
        try write(JSONSerialization.data(withJSONObject: style, options: [.sortedKeys, .withoutEscapingSlashes]), to: self.style(area, part))
    }

    static func size(_ url: URL) -> Int {
        (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
    }

    static func exists(_ url: URL) -> Bool { FileManager.default.fileExists(atPath: url.path) }

    static func remove(_ url: URL) { try? FileManager.default.removeItem(at: url) }

    static func removeArea(_ area: String) { remove(directory(area)) }

    /// Space the system will free up for something the user asked for.
    static func freeBytes() -> Int64 {
        let values = try? URL.applicationSupportDirectory.resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return values?.volumeAvailableCapacityForImportantUsage ?? 0
    }
}
