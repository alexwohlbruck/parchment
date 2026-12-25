import Foundation

/// Files only this watch reads: in Application Support, out of backups, protected while the watch is locked.
enum WatchFiles {
    static func url(_ name: String) -> URL {
        URL.applicationSupportDirectory.appending(path: name)
    }

    static func read<T: Decodable>(_ type: T.Type, from name: String) -> T? {
        (try? Data(contentsOf: url(name))).flatMap { try? JSONDecoder().decode(type, from: $0) }
    }

    static func write(_ value: some Encodable, to name: String) {
        try? FileManager.default.createDirectory(at: .applicationSupportDirectory, withIntermediateDirectories: true)
        var target = url(name)
        guard let data = try? JSONEncoder().encode(value), (try? data.write(to: target, options: [.atomic, .completeFileProtection])) != nil else { return }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? target.setResourceValues(values)
    }

    static func remove(_ name: String) {
        try? FileManager.default.removeItem(at: url(name))
    }
}
