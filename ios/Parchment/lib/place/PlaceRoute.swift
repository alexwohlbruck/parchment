import ParchmentKit

/// Port of `web/src/lib/place/place-route.ts`: the route that opens a place id.
enum PlaceRoute {
    static func route(for placeId: String) -> AppRoute {
        if placeId.hasPrefix("pelias/") {
            return .placeProvider(provider: "pelias", placeId: String(placeId.dropFirst("pelias/".count)))
        }
        if placeId.hasPrefix("transit-route/") {
            let rest = placeId.dropFirst("transit-route/".count)
            if let colon = rest.firstIndex(of: ":"), colon > rest.startIndex {
                return .transitRoute(feedId: String(rest[..<colon]), routeId: String(rest[rest.index(after: colon)...]))
            }
        }
        if placeId.hasPrefix("osm/") {
            let parts = placeId.dropFirst(4).split(separator: "/", omittingEmptySubsequences: false)
            return parts.count >= 2 ? .place(type: String(parts[0]), id: String(parts[1])) : fallback(placeId)
        }
        if placeId.hasPrefix("coords/") {
            let parts = placeId.dropFirst(7).split(separator: "/", omittingEmptySubsequences: false)
            guard parts.count >= 2, let lat = Double(parts[0]), let lng = Double(parts[1]) else { return fallback(placeId) }
            return .placeCoords(lat: lat, lng: lng)
        }
        if placeId.hasPrefix("location/") {
            let parts = placeId.dropFirst(9).split(separator: "/", omittingEmptySubsequences: false)
            guard parts.count >= 3, let lat = Double(parts[1]), let lng = Double(parts[2]) else { return fallback(placeId) }
            return .placeLocation(name: String(parts[0]), lat: lat, lng: lng)
        }
        if let slash = placeId.firstIndex(of: "/") {
            return .placeProvider(provider: String(placeId[..<slash]), placeId: String(placeId[placeId.index(after: slash)...]))
        }
        return fallback(placeId)
    }

    /// A saved place's route from its external ids: OSM first, then coordinates, then any provider.
    static func route(externalIds: [String: String]?) -> AppRoute? {
        primaryPlaceId(externalIds).map(route(for:))
    }

    /// A trip waypoint's place, else its coordinates.
    static func route(waypointPlaceId: String?, location: Coordinates?) -> AppRoute? {
        if let waypointPlaceId { return route(for: waypointPlaceId) }
        return location.map { .placeCoords(lat: $0.lat, lng: $0.lng) }
    }

    /// A GTFS-only stop: the location view at its point with the transit widget expanded.
    /// The station an `osm` ref (`node/123`) names, opened as a complex.
    static func stationRoute(osm: String?) -> AppRoute? {
        guard let parts = osm?.split(separator: "/"), parts.count == 2 else { return nil }
        return .place(type: String(parts[0]), id: String(parts[1]), query: PlaceQuery(complex: true))
    }

    static func transitStopRoute(name: String, lat: Double, lng: Double) -> AppRoute {
        .placeLocation(name: name.isEmpty ? "Station" : name, lat: lat, lng: lng, query: PlaceQuery(complex: true))
    }

    /// `getResultPlaceRoute`: a search result's place, opening a GTFS-only stop by name and point.
    static func resultRoute(_ place: Place, name: String, isTransitStop: Bool) -> AppRoute {
        guard isTransitStop else { return route(for: place.id) }
        let center = place.geometry?.value.center
        return transitStopRoute(name: name, lat: center?.lat ?? 0, lng: center?.lng ?? 0)
    }

    /// A listed place's route (`getResultPlaceRoute` with the place's own name).
    static func resultRoute(_ place: Place) -> AppRoute {
        resultRoute(place, name: PlaceDisplay.name(place), isTransitStop: place.transitStop != nil)
    }

    nonisolated static func primaryPlaceId(_ externalIds: [String: String]?) -> String? {
        let ids = externalIds ?? [:]
        let entry = ids["osm"].map { ("osm", $0) } ?? ids["coords"].map { ("coords", $0) } ?? ids.sorted { $0.key < $1.key }.first
        guard let (key, value) = entry, !key.isEmpty, !value.isEmpty else { return nil }
        return "\(key)/\(value)"
    }

    /// A malformed id falls through to the web's last resort: a Google place id.
    private static func fallback(_ placeId: String) -> AppRoute {
        .placeProvider(provider: "google", placeId: placeId)
    }
}
