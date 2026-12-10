import Foundation
import ParchmentKit

// The web's lib/directions/directions-url.ts: directions state ⇄ the link's query, so a link reproduces the search.

nonisolated struct DirectionsUrlWaypoint: Equatable, Sendable {
    var lat: Double
    var lng: Double
    var label: String?
    var id: String?

    init(lat: Double, lng: Double, label: String? = nil, id: String? = nil) {
        self.lat = lat
        self.lng = lng
        self.label = label
        self.id = id
    }
}

nonisolated struct DirectionsUrlState: Equatable, Sendable {
    var waypoints: [DirectionsUrlWaypoint]
    var mode: String?
    var sort: String?
    var depart: String?

    init(waypoints: [DirectionsUrlWaypoint], mode: String? = nil, sort: String? = nil, depart: String? = nil) {
        self.waypoints = waypoints
        self.mode = mode
        self.sort = sort
        self.depart = depart
    }
}

/// The link's query: `wp` and `wpid` repeat in stop order.
nonisolated struct DirectionsUrlQuery: Equatable, Sendable {
    var wp: [String] = []
    var wpid: [String] = []
    var mode: String?
    var sort: String?
    var depart: String?
}

nonisolated enum DirectionsUrl {
    static let sharedWaypointPrefix = "shared-wp-"

    /// The place id worth putting in a link: one that names its source, never a local one.
    static func shareableWaypointId(_ id: String?) -> String? {
        guard let id, id.contains("/"), !id.hasPrefix(sharedWaypointPrefix) else { return nil }
        return id
    }

    static func serialize(_ state: DirectionsUrlState) -> DirectionsUrlQuery {
        let wp = state.waypoints.map { w in
            let base = "\(fixed(w.lat)),\(fixed(w.lng))"
            guard let label = w.label, !label.isEmpty else { return base }
            return "\(base),\(label)"
        }
        let wpid = state.waypoints.contains { $0.id != nil } ? state.waypoints.map { $0.id ?? "" } : []
        return DirectionsUrlQuery(wp: wp, wpid: wpid, mode: state.mode, sort: state.sort, depart: state.depart)
    }

    /// Nil when the query carries no valid stop. A malformed `wp` is skipped but keeps its `wpid` slot.
    static func parse(_ query: DirectionsUrlQuery) -> DirectionsUrlState? {
        let waypoints = query.wp.enumerated().compactMap { (i, raw) -> DirectionsUrlWaypoint? in
            let parts = raw.split(separator: ",", omittingEmptySubsequences: false).map(String.init)
            guard parts.count >= 2,
                  let lat = Double(parts[0].trimmingCharacters(in: .whitespaces)), lat.isFinite,
                  let lng = Double(parts[1].trimmingCharacters(in: .whitespaces)), lng.isFinite,
                  abs(lat) <= 90, abs(lng) <= 180
            else { return nil }
            let label = parts.dropFirst(2).joined(separator: ",").trimmingCharacters(in: .whitespaces).nilIfEmpty
            let id = i < query.wpid.count ? query.wpid[i].trimmingCharacters(in: .whitespaces).nilIfEmpty : nil
            return DirectionsUrlWaypoint(lat: lat, lng: lng, label: label, id: id)
        }
        guard !waypoints.isEmpty else { return nil }
        return DirectionsUrlState(waypoints: waypoints, mode: query.mode, sort: query.sort, depart: query.depart)
    }

    static func parse(wp: [String], wpid: [String] = [], mode: String? = nil, sort: String? = nil, depart: String? = nil) -> DirectionsUrlState? {
        parse(DirectionsUrlQuery(wp: wp, wpid: wpid, mode: mode, sort: sort, depart: depart))
    }

    private static func fixed(_ value: Double) -> String {
        String(format: "%.6f", locale: Locale(identifier: "en_US_POSIX"), value)
    }
}
