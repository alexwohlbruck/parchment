import Foundation

/// What the phone draws for the watch (31, *Map rendering*): a route, the map around guidance, or a friend.
public nonisolated struct WatchSnapshotRequest: Codable, Equatable, Sendable {
    public enum Kind: String, Codable, Sendable { case route, guidance, friend }

    public var kind: Kind
    /// The image's key on the watch.
    public var key: String
    /// The route to draw.
    public var line: [Coordinates]
    /// The destination's pin, or the friend.
    public var pin: Coordinates?
    /// The friend whose picture marks the pin.
    public var friend: String?
    public var screen: WatchScreen

    public init(kind: Kind, key: String, line: [Coordinates] = [], pin: Coordinates? = nil, friend: String? = nil, screen: WatchScreen) {
        self.kind = kind
        self.key = key
        self.line = line
        self.pin = pin
        self.friend = friend
        self.screen = screen
    }

    /// The route overview's map is 16:10 across the screen; the others fill it.
    public var size: (width: Double, height: Double) {
        kind == .route ? (screen.width, (screen.width * 10 / 16).rounded()) : (screen.width, screen.height)
    }

    /// A route's map key: the same route in the same mode draws once.
    public static func routeKey(_ line: [Coordinates], mode: String) -> String {
        guard let first = line.first, let last = line.last else { return "route-\(mode)" }
        return String(format: "route-%@-%.4f,%.4f-%.4f,%.4f-%d", mode, first.lat, first.lng, last.lat, last.lng, line.count)
    }

    public static func friendKey(_ handle: String) -> String { "friend-\(handle)" }
}

/// A picture sent to the watch as a file: its key and kind ride along as the transfer's metadata.
public nonisolated struct WatchImage: Equatable, Sendable {
    public enum Kind: String, Sendable { case snapshot, avatar }

    public var key: String
    public var kind: Kind

    public init(key: String, kind: Kind) {
        self.key = key
        self.kind = kind
    }

    public static func avatarKey(_ handle: String) -> String { "avatar-\(handle)" }

    public var metadata: [String: Any] { ["kind": "image", "key": key, "imageKind": kind.rawValue] }

    public init?(metadata: [String: Any]?) {
        guard metadata?["kind"] as? String == "image", let key = metadata?["key"] as? String,
              let kind = (metadata?["imageKind"] as? String).flatMap(Kind.init) else { return nil }
        self.init(key: key, kind: kind)
    }
}
