import Foundation

/// The App Group the app shares with its widgets and share extension.
public nonisolated enum AppGroup {
    public static let id = "group.app.parchment"

    public static var container: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id)
    }

    /// Readable once the device has been unlocked after a restart, so widgets refresh on a locked phone.
    public static func write(_ data: Data, to name: String) throws {
        guard let url = container?.appending(path: name) else { return }
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    public static func read(_ name: String) -> Data? {
        container.flatMap { try? Data(contentsOf: $0.appending(path: name)) }
    }

    public static func remove(_ name: String) {
        guard let url = container?.appending(path: name) else { return }
        try? FileManager.default.removeItem(at: url)
    }
}
