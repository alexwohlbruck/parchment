import Foundation

/// One pyramid in `/proxy/portolan/index.json`.
public nonisolated struct PortolanIndexEntry: Codable, Equatable, Sendable {
    public var feed: String
    public var name: String?
    /// [w, s, e, n]
    public var bounds: [Double]?
    public var maxzoom: Double?

    public init(feed: String, name: String? = nil, bounds: [Double]? = nil, maxzoom: Double? = nil) {
        self.feed = feed
        self.name = name
        self.bounds = bounds
        self.maxzoom = maxzoom
    }
}

/// A route's curated bullet in `<feed>/routes.json`.
public nonisolated struct PortolanBullet: Codable, Equatable, Sendable {
    public var label: String
    public var color: String?
    public var shape: String?
    public var mode: String?

    public init(label: String, color: String? = nil, shape: String? = nil, mode: String? = nil) {
        self.label = label
        self.color = color
        self.shape = shape
        self.mode = mode
    }
}

/// The pure part of `portolan-bullets.service.ts` and `portolan-stops.service.ts`: which pyramid covers a point, and
/// what its indexes say about a route or a stop. A nil index is a feed that publishes none.
public nonisolated enum PortolanBullets {
    public typealias RouteIndex = [String: PortolanBullet]
    public typealias StopIndex = [String: String]

    private static func area(_ b: [Double]?) -> Double {
        guard let b, b.count == 4 else { return .infinity }
        return abs(b[2] - b[0]) * abs(b[3] - b[1])
    }

    private static func covers(_ b: [Double]?, lat: Double, lng: Double) -> Bool {
        guard let b, b.count == 4 else { return false }
        return lng >= b[0] && lng <= b[2] && lat >= b[1] && lat <= b[3]
    }

    /// Feeds whose pyramid covers the point, tightest first, so a city feed beats a continental one.
    public static func feeds(at lat: Double, _ lng: Double, regions: [PortolanIndexEntry]) -> [String] {
        regions.enumerated()
            .filter { covers($0.element.bounds, lat: lat, lng: lng) }
            .sorted { (area($0.element.bounds), $0.offset) < (area($1.element.bounds), $1.offset) }
            .map(\.element.feed)
    }

    /// The exact id first, then a group pyramid's `:id` suffix narrowed to the route's mode class; across agencies one
    /// of the route's names must agree, and several candidates without agreement are no answer.
    public static func bullet(routeId: String, feeds: [String], indexes: [String: RouteIndex?],
                       routeType: RouteType.Value? = nil, names: [String?] = []) -> PortolanBullet? {
        guard !routeId.isEmpty else { return nil }
        let wanted = RouteType.portolanClass(routeType)
        let usable = { (b: PortolanBullet?) -> Bool in
            guard let b else { return false }
            return wanted == nil || b.mode == nil || b.mode == wanted
        }
        let norm = { (v: String?) in (v ?? "").trimmingCharacters(in: .whitespaces).lowercased() }
        let wantedNames = Set(names.map(norm).filter { !$0.isEmpty })
        let suffix = ":\(routeId)"
        for feed in feeds {
            guard let index = indexes[feed] ?? nil else { continue }
            if let exact = index[routeId], usable(exact) { return exact }
            let candidates = index.keys.sorted().filter { $0.hasSuffix(suffix) }.compactMap { index[$0] }.filter(usable)
            guard !candidates.isEmpty else { continue }
            if let named = candidates.first(where: { wantedNames.contains(norm($0.label)) }) { return named }
            return candidates.count == 1 ? candidates[0] : nil
        }
        return nil
    }

    /// The OSM object (`node/123`) a GTFS stop is, keyed `<feedOnestop>:<stopId>`.
    public static func osm(feedOnestopId: String?, stopId: String?, feeds: [String], indexes: [String: StopIndex?]) -> String? {
        guard let feedOnestopId, !feedOnestopId.isEmpty, let stopId, !stopId.isEmpty else { return nil }
        let key = "\(feedOnestopId):\(stopId)"
        return feeds.lazy.compactMap { indexes[$0]??[key] }.first
    }

    /// `splitFeedId`: a planner route id's part after the feed prefix.
    public static func localId(_ id: String) -> String {
        guard let sep = id.firstIndex(of: "_") else { return id }
        return String(id[id.index(after: sep)...])
    }

    /// Where a transit segment boards, which picks the pyramid its line is curated in.
    public static func boardingPoint(_ segment: TimelineSegment) -> Coordinates? {
        guard segment.mode == "transit", let location = segment.transitDetails?["departureStop"]?["location"],
              let lat = location["lat"]?.numberValue, let lng = location["lng"]?.numberValue
        else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }
}
