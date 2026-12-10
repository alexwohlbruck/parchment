import Foundation
import ParchmentKit

/// One pyramid in `/proxy/portolan/index.json`.
nonisolated struct PortolanIndexEntry: Decodable, Equatable, Sendable {
    var feed: String
    var name: String?
    /// [w, s, e, n]
    var bounds: [Double]?
    var maxzoom: Double?
}

/// A route's curated bullet in `<feed>/routes.json`.
nonisolated struct PortolanBullet: Decodable, Equatable, Sendable {
    var label: String
    var color: String?
    var shape: String?
    var mode: String?
}

/// The pure part of `portolan-bullets.service.ts` and `portolan-stops.service.ts`: which pyramid covers a point, and
/// what its indexes say about a route or a stop. A nil index is a feed that publishes none.
nonisolated enum PortolanBullets {
    typealias RouteIndex = [String: PortolanBullet]
    typealias StopIndex = [String: String]

    private static func area(_ b: [Double]?) -> Double {
        guard let b, b.count == 4 else { return .infinity }
        return abs(b[2] - b[0]) * abs(b[3] - b[1])
    }

    private static func covers(_ b: [Double]?, lat: Double, lng: Double) -> Bool {
        guard let b, b.count == 4 else { return false }
        return lng >= b[0] && lng <= b[2] && lat >= b[1] && lat <= b[3]
    }

    /// Feeds whose pyramid covers the point, tightest first, so a city feed beats a continental one.
    static func feeds(at lat: Double, _ lng: Double, regions: [PortolanIndexEntry]) -> [String] {
        regions.enumerated()
            .filter { covers($0.element.bounds, lat: lat, lng: lng) }
            .sorted { (area($0.element.bounds), $0.offset) < (area($1.element.bounds), $1.offset) }
            .map(\.element.feed)
    }

    /// The exact id first, then a group pyramid's `:id` suffix narrowed to the route's mode class; across agencies the
    /// name must agree, and several candidates without agreement are no answer.
    static func bullet(routeId: String, feeds: [String], indexes: [String: RouteIndex?],
                       routeType: RouteType.Value? = nil, name: String? = nil) -> PortolanBullet? {
        guard !routeId.isEmpty else { return nil }
        let wanted = RouteType.portolanClass(routeType)
        let usable = { (b: PortolanBullet?) -> Bool in
            guard let b else { return false }
            return wanted == nil || b.mode == nil || b.mode == wanted
        }
        let norm = { (v: String?) in (v ?? "").trimmingCharacters(in: .whitespaces).lowercased() }
        let wantedName = norm(name)
        let suffix = ":\(routeId)"
        for feed in feeds {
            guard let index = indexes[feed] ?? nil else { continue }
            if let exact = index[routeId], usable(exact) { return exact }
            let candidates = index.keys.sorted().filter { $0.hasSuffix(suffix) }.compactMap { index[$0] }.filter(usable)
            guard !candidates.isEmpty else { continue }
            if !wantedName.isEmpty, let named = candidates.first(where: { norm($0.label) == wantedName }) { return named }
            return candidates.count == 1 ? candidates[0] : nil
        }
        return nil
    }

    /// The OSM object (`node/123`) a GTFS stop is, keyed `<feedOnestop>:<stopId>`.
    static func osm(feedOnestopId: String?, stopId: String?, feeds: [String], indexes: [String: StopIndex?]) -> String? {
        guard let feedOnestopId, !feedOnestopId.isEmpty, let stopId, !stopId.isEmpty else { return nil }
        let key = "\(feedOnestopId):\(stopId)"
        return feeds.lazy.compactMap { indexes[$0]??[key] }.first
    }

    /// `splitFeedId`: a planner route id's part after the feed prefix.
    static func localId(_ id: String) -> String {
        guard let sep = id.firstIndex(of: "_") else { return id }
        return String(id[id.index(after: sep)...])
    }

    /// Where a transit segment boards, which picks the pyramid its line is curated in.
    static func boardingPoint(_ segment: TimelineSegment) -> Coordinates? {
        guard segment.mode == "transit", let location = segment.transitDetails?["departureStop"]?["location"],
              let lat = location["lat"]?.numberValue, let lng = location["lng"]?.numberValue
        else { return nil }
        return Coordinates(lat: lat, lng: lng)
    }

    /// `withCuratedLineColors`: each line and interchangeable route takes the curated colour where `bullet` knows it;
    /// names stay the feed's own.
    static func curatedColors(_ trip: TripOption,
                              bullet: @escaping (_ routeId: String, _ at: Coordinates, _ type: RouteType.Value?, _ name: String?) -> PortolanBullet?) -> TripOption {
        var trip = trip
        trip.segments = trip.segments.map { segment in
            guard let at = boardingPoint(segment) else { return segment }
            var segment = segment
            let type = RouteType.Value(planner: segment.routeType)
            let curated = { (id: String?, name: String?) -> PortolanBullet? in
                id.flatMap { bullet(localId($0), at, type, name) }.flatMap { $0.color == nil ? nil : $0 }
            }
            if let own = curated(segment.transitDetails?["route"]?["id"]?.stringValue, segment.lineName) {
                segment.lineColor = own.color
                segment.lineTextColor = nil
                segment.lineShape = own.shape
            }
            if case .object(var details)? = segment.transitDetails, case .array(let options)? = details["routeOptions"] {
                details["routeOptions"] = .array(options.map { option in
                    guard case .object(var fields) = option,
                          let own = curated(fields["id"]?.stringValue, fields["shortName"]?.stringValue) else { return option }
                    fields["color"] = own.color.map(JSONValue.string) ?? .null
                    fields["textColor"] = .null
                    fields["shape"] = own.shape.map(JSONValue.string) ?? .null
                    return .object(fields)
                })
                segment.transitDetails = .object(details)
            }
            return segment
        }
        return trip
    }
}
