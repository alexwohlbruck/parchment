import Foundation
import Observation
import ParchmentKit

/// A stop's board for the open place, shared by its Overview card, its Departures tab and its header bullets: the
/// widget's data, the stop's alerts and, once asked for, the day's later runs.
@Observable
final class StopBoardModel {
    /// Matches the server's expanded window.
    static let expandedWindow = 1440

    private(set) var info: TransitStopInfo
    private(set) var alerts: [ServiceAlert] = []
    private(set) var laterDepartures: [TransitDeparture]?
    private(set) var isLoadingMore = false

    @ObservationIgnored private let params: [String: String]
    @ObservationIgnored private let store: TransitAlertsStore

    init(info: TransitStopInfo, params: [String: String], store: TransitAlertsStore = .shared) {
        self.info = info
        self.params = params
        self.store = store
    }

    var departures: [TransitDeparture] { laterDepartures ?? info.departures }

    /// The stop a countdown started here names and opens.
    var countdownStop: DepartureLiveActivity.Stop? {
        guard let name = info.name?.nilIfEmpty, let point = info.point else { return nil }
        return .init(name: name, path: RouteParser.path(for: PlaceRoute.transitStopRoute(name: name, lat: point.lat, lng: point.lng)), at: point)
    }
    var canLoadMore: Bool { info.hasMore && laterDepartures == nil }
    var alertQuery: AlertQuery? { StopBoard.alertQuery(info, departures: departures) }

    func update(_ info: TransitStopInfo) {
        guard info != self.info else { return }
        self.info = info
        laterDepartures = nil
    }

    func loadAlerts() async {
        guard let query = alertQuery else { alerts = []; return }
        let result = await store.alerts(query)
        if query == alertQuery { alerts = result }
    }

    func inEffect(_ now: Date) -> [ServiceAlert] {
        TransitAlerts.sortedByRelevance(alerts.filter { TransitAlerts.isInEffect($0, now: now) }, now: now)
    }

    func upcoming(_ now: Date) -> [ServiceAlert] {
        TransitAlerts.sortedByRelevance(alerts.filter { TransitAlerts.isUpcoming($0, now: now) }, now: now)
    }

    func board(_ now: Date, limit: Int? = nil) -> StopBoard {
        let portolan = PortolanStore.shared
        return StopBoard.make(info, departures: departures, alerts: inEffect(now), now: now, limit: limit) { station in
            portolan.osm(feedOnestopId: station.feedOnestopId, stopId: station.stopId,
                         at: station.lat.flatMap { lat in station.lng.map { Coordinates(lat: lat, lng: $0) } })
        }
    }

    /// The station's own lines for the header, dimmed where the board shows no run once it shows any.
    func stationLines(_ now: Date) -> [StationLines.Line] {
        StationLines.own(info.routes, running: StationLines.served(departures, alerts: inEffect(now), stopIds: [info.stopId, info.parentStation]))
    }

    /// The board's reading for the map, keyed by its stop; nil until it shows a run. A set the skips emptied still
    /// publishes, so every bullet there fades.
    func stopService(_ now: Date) -> StationSymbols.StopService? {
        guard let stopId = info.stopId?.nilIfEmpty, !departures.isEmpty else { return nil }
        return [stopId: StationLines.served(departures, alerts: inEffect(now), stopIds: [info.stopId, info.parentStation])]
    }

    /// Refetches the same stops over the day.
    func loadLater() async {
        guard !isLoadingMore else { return }
        isLoadingMore = true
        defer { isLoadingMore = false }
        var query = params
        query["window"] = String(Self.expandedWindow)
        guard let widget: WidgetResponse<TransitStopInfo> = try? await PlaceWidgetsService.fetch(.transit, params: query) else { return }
        laterDepartures = widget.data.value.departures
    }
}
