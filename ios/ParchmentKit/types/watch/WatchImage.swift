import Foundation

/// A friend's picture sent to the watch as a file: its key rides along as the transfer's metadata.
public nonisolated struct WatchImage: Equatable, Sendable {
    public var key: String

    public init(key: String) {
        self.key = key
    }

    public static func avatarKey(_ handle: String) -> String { "avatar-\(handle)" }

    public var metadata: [String: Any] { ["kind": "image", "key": key] }

    public init?(metadata: [String: Any]?) {
        guard metadata?["kind"] as? String == "image", let key = metadata?["key"] as? String else { return nil }
        self.init(key: key)
    }
}
