import Foundation

/// What the phone draws for the watch (31, *Map rendering*): a route, the map around guidance, or a friend.
public nonisolated struct WatchSnapshotRequest: Codable, Equatable, Sendable {
    public enum Kind: String, Codable, Sendable { case route, guidance, friend }

    public var kind: Kind
    /// The image's key on the watch.
    public var key: String
    /// The route to draw, simplified (`WatchPolyline`).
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
    public static let guidanceKey = "guidance"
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

/// A route's line cut to what a watch-sized map shows, so a request stays small.
public nonisolated enum WatchPolyline {
    public static let maxPoints = 120

    /// Douglas–Peucker to a tolerance that halves until the line fits under `limit`; then even sampling as a last resort.
    public static func simplified(_ line: [Coordinates], limit: Int = maxPoints) -> [Coordinates] {
        guard line.count > limit else { return line }
        var tolerance = 0.0001
        var result = line
        for _ in 0..<12 {
            result = douglasPeucker(line, tolerance: tolerance)
            if result.count <= limit { return result }
            tolerance *= 2
        }
        let step = Double(result.count - 1) / Double(limit - 1)
        return (0..<limit).map { result[Int((Double($0) * step).rounded())] }
    }

    static func douglasPeucker(_ points: [Coordinates], tolerance: Double) -> [Coordinates] {
        guard points.count > 2 else { return points }
        var keep = Array(repeating: false, count: points.count)
        keep[0] = true
        keep[points.count - 1] = true
        var stack = [(0, points.count - 1)]
        while let (start, end) = stack.popLast() {
            var farthest = 0.0
            var index = start
            for i in (start + 1)..<end {
                let d = distance(points[i], from: points[start], to: points[end])
                if d > farthest {
                    farthest = d
                    index = i
                }
            }
            if farthest > tolerance, index != start {
                keep[index] = true
                stack.append((start, index))
                stack.append((index, end))
            }
        }
        return points.indices.filter { keep[$0] }.map { points[$0] }
    }

    /// Distance in degrees from a point to a segment, near enough on a watch-sized map.
    private static func distance(_ p: Coordinates, from a: Coordinates, to b: Coordinates) -> Double {
        let dx = b.lng - a.lng, dy = b.lat - a.lat
        let length = dx * dx + dy * dy
        guard length > 0 else { return hypot(p.lng - a.lng, p.lat - a.lat) }
        let t = max(0, min(1, ((p.lng - a.lng) * dx + (p.lat - a.lat) * dy) / length))
        return hypot(p.lng - (a.lng + t * dx), p.lat - (a.lat + t * dy))
    }
}
