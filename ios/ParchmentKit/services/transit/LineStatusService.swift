import Foundation

/// Line status's fetches: the lines at the saved stops, and the alerts about the watched lines.
public enum LineStatusService {
    public static func lines(at stops: [PlatformSnapshot.Stop], api: ApiClient, now: Date = .now) async -> [WatchedLine] {
        var boards: [NearbyBoard] = []
        for stop in stops.prefix(8) {
            let found: [LenientElement<NearbyBoard>]? = try? await api.get("/transit/departures", query: [
                "lat": String(stop.coordinates.lat), "lng": String(stop.coordinates.lng), "radius": "50", "n": "30",
                "name": stop.name, "time": ISODate.format(now),
            ])
            boards += found?.compactMap(\.value) ?? []
        }
        let index = await BulletIndexService.load(at: stops.map(\.coordinates), api: api, now: now)
        return LineStatus.watched(boards) { route, at in index.bullet(route, at: at) }
    }

    public static func problems(_ lines: [WatchedLine], api: ApiClient, now: Date = .now) async -> [LineProblem] {
        var alerts: [ServiceAlert] = []
        for query in LineStatus.queries(lines) {
            alerts += (try? await TransitAlertsService.fetch(query, api: api)) ?? []
        }
        return LineStatus.problems(lines, alerts: alerts, now: now)
    }
}
