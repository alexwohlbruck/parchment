import Foundation
import ParchmentKit

/// `useStopBoard.ts`: a stop's runs grouped by route, less what alerts say skip it, and each connecting station's own
/// board at two runs per direction.
nonisolated struct StopBoard: Equatable, Sendable {
    struct TransferStation: Equatable, Sendable {
        var name: String
        var point: Coordinates?
        /// Portolan's OSM object for the station, which tells same-named stations apart.
        var osm: String?
        var groups: [TransitDepartures.RouteGroup]
    }

    var groups: [TransitDepartures.RouteGroup]
    var transferStations: [TransferStation]

    static func labels() -> TransitDepartures.DayLabels {
        TransitDepartures.DayLabels(tonight: t("place.transit.tonight"), tomorrow: t("place.transit.tomorrow"))
    }

    static func make(_ info: TransitStopInfo, departures: [TransitDeparture]? = nil, alerts: [ServiceAlert], now: Date, limit: Int? = nil,
                     osm: (TransitTransferStation) -> String? = { _ in nil }) -> StopBoard {
        let unknown = t("place.transit.unknownDirection")
        let runs = TransitAlerts.withoutSkipped(departures ?? info.departures, alerts: alerts, stopIds: [info.stopId, info.parentStation])
        let groups = TransitDepartures.group(runs, now: now, unknownDirection: unknown, limit: limit, dayLabels: labels())
        let stations = info.transferStations.compactMap { station -> TransferStation? in
            let groups = TransitDepartures.group(station.departures, now: now, unknownDirection: unknown, limit: 2, dayLabels: labels())
            guard !groups.isEmpty else { return nil }
            let point = station.lat.flatMap { lat in station.lng.map { Coordinates(lat: lat, lng: $0) } }
            return TransferStation(name: station.name, point: point, osm: osm(station), groups: groups)
        }
        return StopBoard(groups: groups, transferStations: stations)
    }

    /// Where a connecting station opens: its OSM object, else its name and point; nil when neither is known.
    @MainActor static func route(_ station: TransferStation) -> AppRoute? {
        PlaceRoute.stationRoute(osm: station.osm)
            ?? station.point.map { PlaceRoute.transitStopRoute(name: station.name, lat: $0.lat, lng: $0.lng) }
    }

    /// The board's alert query: the stop, and every route on it, with scheduled work.
    static func alertQuery(_ info: TransitStopInfo, departures: [TransitDeparture]? = nil) -> AlertQuery? {
        guard let feedId = info.feedId, let stopId = info.stopId else { return nil }
        var routes: [String] = []
        for dep in departures ?? info.departures where !routes.contains(dep.route.id) { routes.append(dep.route.id) }
        return AlertQuery(feedId: feedId, routeIds: routes, stopIds: [stopId] + [info.parentStation].compactMap { $0 }, includeUpcoming: true)
    }
}
