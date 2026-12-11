import Foundation

/// The web's `lib/transit/portolan/route-ref.ts`: what a tapped line bullet names, where it was, and its cache key.
nonisolated struct PortolanRouteRef: Equatable, Sendable {
    var routeId: String
    var mode: String?
    var lat: Double
    var lng: Double
    var key: String

    /// `routeRefFor`: nil when the bullet carries no route.
    init?(_ p: StationSymbols.Props, lng: Double, lat: Double) {
        let token = (p["route"]).map { $0 as? String ?? "\($0)" } ?? ""
        guard !token.isEmpty, !(p["route"] is NSNull), lat.isFinite, lng.isFinite else { return nil }
        routeId = Self.bareRouteId(token)
        mode = (p["mode"] as? String).flatMap { $0.isEmpty ? nil : $0 }
        self.lat = lat
        self.lng = lng
        key = "\(p["_feed"] as? String ?? "")|\(token)"
    }

    /// A merged pyramid prefixes every feed after the first (`f3:2`); only that exact shape is a prefix.
    static func bareRouteId(_ token: String) -> String {
        token.wholeMatch(of: /f\d+:(.+)/).map { String($0.1) } ?? token
    }
}
