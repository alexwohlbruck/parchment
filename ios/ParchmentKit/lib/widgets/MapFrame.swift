import Foundation

/// The view a map snapshot was drawn at, so a widget can place live overlays on it: Web Mercator, as MapLibre lays
/// out 512-point tiles.
public nonisolated struct MapFrame: Codable, Hashable, Sendable {
    public var center: Coordinates
    public var zoom: Double
    /// Points.
    public var width: Double
    public var height: Double

    public init(center: Coordinates, zoom: Double, width: Double, height: Double) {
        self.center = center
        self.zoom = zoom
        self.width = width
        self.height = height
    }

    private static func world(_ point: Coordinates, size: Double) -> (x: Double, y: Double) {
        let lat = max(-85.051_128_78, min(85.051_128_78, point.lat)) * .pi / 180
        return ((point.lng + 180) / 360 * size, (1 - log(tan(lat) + 1 / cos(lat)) / .pi) / 2 * size)
    }

    /// Where a point falls as fractions of the frame's width and height; outside 0…1 when off the map.
    public func position(_ point: Coordinates) -> (x: Double, y: Double) {
        let size = 512 * pow(2, zoom)
        let p = Self.world(point, size: size), c = Self.world(center, size: size)
        return ((p.x - c.x) / width + 0.5, (p.y - c.y) / height + 0.5)
    }

    /// Whether the point falls inside, with a margin as a fraction of the frame.
    public func contains(_ point: Coordinates, margin: Double = 0.06) -> Bool {
        let p = position(point)
        return (margin...(1 - margin)).contains(p.x) && (margin...(1 - margin)).contains(p.y)
    }
}

/// A map snapshot the app drew for Around you: its file in the App Group and the view it shows.
public nonisolated struct MapSnapshot: Codable, Hashable, Sendable {
    public var file: String
    public var frame: MapFrame
    public var drawnAt: Date
    /// The short credit line the widget draws; the image carries none.
    public var attribution: String?

    public init(file: String, frame: MapFrame, drawnAt: Date, attribution: String? = nil) {
        self.file = file
        self.frame = frame
        self.drawnAt = drawnAt
        self.attribution = attribution
    }

    /// The feed's key for a widget size and appearance.
    public static func key(_ family: String, dark: Bool) -> String { "\(family)-\(dark ? "dark" : "light")" }
}

public nonisolated enum AroundYou {
    /// The widget sizes snapshots are drawn for, in points, at the zoom each reads best.
    public static let sizes: [(family: String, width: Double, height: Double, zoom: Double)] = [
        ("small", 170, 170, 14), ("medium", 364, 170, 14), ("large", 364, 382, 14.5),
    ]
    /// Moved this far, or this long since, a snapshot is drawn again.
    public static let redrawDistance: Double = 250
    public static let redrawAfter: TimeInterval = 6 * 3600

    public static func needsRedraw(_ snapshot: MapSnapshot?, here: Coordinates, now: Date) -> Bool {
        guard let snapshot, snapshot.attribution != nil else { return true }
        return snapshot.frame.center.meters(to: here) > redrawDistance || now.timeIntervalSince(snapshot.drawnAt) > redrawAfter
    }

    /// "Sam is 6 min away" about the nearest friend on the map, else nil.
    public static func nearest(_ friends: [WidgetFriend], here: Coordinates, now: Date) -> (friend: WidgetFriend, away: TimeInterval)? {
        FriendsNearby.rows(friends, here: here, now: now).first.flatMap { row in row.meters.map { (row.friend, FriendsNearby.away($0)) } }
    }
}
