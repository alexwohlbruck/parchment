import Foundation

/// Nearby departures' fetch: boards near a point from `GET /transit/departures`, lettered as the stop page letters
/// them, with the lines that have an alert in effect marked.
public enum NearbyDeparturesService {
    /// Far enough for the stations a short walk away.
    static let radius = 400

    public static func stations(near point: Coordinates, api: ApiClient, now: Date = .now, maxStations: Int = 2, runs: Int = 3) async throws -> [NearbyStation] {
        let boards: [LenientElement<NearbyBoard>] = try await api.get("/transit/departures", query: [
            "lat": String(point.lat), "lng": String(point.lng), "radius": String(radius), "n": "12", "windowMinutes": "90",
            "time": ISODate.format(now),
        ])
        let index = await BulletIndexService.load(at: [point], api: api, now: now)
        let stations = NearbyDepartures.stations(boards.compactMap(\.value), here: point, now: now, unknownDirection: t("place.transit.unknownDirection"),
                                                 maxStations: maxStations, runs: runs) { route, at in index.bullet(route, at: at) }
        var alerts: [ServiceAlert] = []
        for station in stations {
            let query = AlertQuery(feedId: station.feedId, routeIds: Array(Set(station.lines.map(\.routeId))))
            alerts += (try? await TransitAlertsService.fetch(query, api: api)) ?? []
        }
        return NearbyDepartures.marking(stations, alerts: alerts, now: now)
    }
}
