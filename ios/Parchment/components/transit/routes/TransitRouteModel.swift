import Foundation
import Observation
import ParchmentKit

/// One line page's state, as `transit-route.store.ts` holds it for the open line: the route, which of its stops are
/// served now, its alerts, the chosen direction, the followed run's calls and the live vehicles.
@Observable
final class TransitRouteModel {
    enum Phase: Equatable { case loading, loaded, notFound, unavailable(offline: Bool) }

    let feedId: String
    let routeId: String

    private(set) var phase = Phase.loading
    private(set) var route: TransitRouteDetail?
    private(set) var alerts: [ServiceAlert] = []
    private(set) var selectedDirection: String?
    private(set) var followedTrip: String?
    private(set) var tripCalls: [TripStopTime] = []
    private(set) var feedOnestopId: String?
    private var stopRunningRoutes: [String: Set<String>] = [:]
    private(set) var stopServiceKnown: Set<String> = []
    private(set) var vehicles: [TransitVehiclePosition] = []
    @ObservationIgnored private var polled: [TransitVehiclePosition] = []
    @ObservationIgnored private var curatedColor: String?
    private(set) var selectedVehicle: String?
    /// A vehicle the page was opened for, chosen once it shows up within 30 s.
    @ObservationIgnored private var awaitedVehicle: (id: String, until: Date)?

    @ObservationIgnored private var generation = 0
    @ObservationIgnored private var orientToTrip = false
    @ObservationIgnored private let alertsStore: TransitAlertsStore
    @ObservationIgnored private let api: ApiClient
    @ObservationIgnored private let recents: (TransitRouteDetail) -> Void

    init(feedId: String, routeId: String, query: TransitRouteQuery = TransitRouteQuery(), alertsStore: TransitAlertsStore = .shared,
         api: ApiClient = .shared, recents: @escaping (TransitRouteDetail) -> Void = { RecentsStore.shared.record(place: TransitRouteRecent.entry($0)) }) {
        self.feedId = feedId
        self.routeId = routeId
        self.alertsStore = alertsStore
        self.api = api
        self.recents = recents
        selectedDirection = query.direction
        if query.vehicle == nil { followedTrip = query.trip }
        awaitedVehicle = query.vehicle.map { ($0, Date.now.addingTimeInterval(30)) }
    }

    // MARK: Derived

    var stops: [TransitRouteDetail.Stop] { route?.stops ?? [] }
    var directions: [String] { TransitLine.directions(stops) }
    var activeDirection: String? { TransitLine.activeDirection(selectedDirection, directions: directions) }
    var isReversed: Bool { TransitLine.isReversed(activeDirection, directions: directions) }
    var alertQuery: AlertQuery { AlertQuery(feedId: feedId, routeIds: [routeId], includeUpcoming: true) }

    func inEffect(_ now: Date) -> [ServiceAlert] {
        TransitAlerts.sortedByRelevance(alerts.filter { TransitAlerts.isInEffect($0, now: now) }, now: now)
    }

    func upcoming(_ now: Date) -> [ServiceAlert] {
        TransitAlerts.sortedByRelevance(alerts.filter { TransitAlerts.isUpcoming($0, now: now) }, now: now)
    }

    /// Board answers less what the in-effect alerts skip, which every judgement of "running here" reads.
    func runningAtStops(_ now: Date) -> [String: Set<String>] {
        ServedStops.runningAt(stopRunningRoutes, stops: stops, skips: TransitAlerts.stopSkips(inEffect(now)))
    }

    func servedStops(_ now: Date) -> [TransitRouteDetail.Stop] {
        let live = inEffect(now)
        return ServedStops.served(stops, routeId: route?.routeId, overrides: TransitAlerts.serviceOverrides(live, routeId: routeId),
                                  boardsRead: stopServiceKnown, runningAt: runningAtStops(now),
                                  shapeDistance: ServedStops.shapeDistances(stops, coordinates: route?.coordinates))
    }

    /// Served stops in the shown direction's order.
    func displayStops(_ now: Date) -> [TransitRouteDetail.Stop] {
        let served = servedStops(now)
        return isReversed ? served.reversed() : served
    }

    var stopTimes: [String: Date] { followedTrip == nil ? [:] : TransitLine.stopTimes(tripCalls) }
    var followedDestination: String? { TransitLine.destination(tripCalls, stops: stops) }

    /// What the map draws: the line cut to the served span, else whole, and the served stops with the bullets of every
    /// line there, this one included.
    func overlay(_ now: Date, bullets: ([TransitRouteDetail.TransferRoute], Coordinates) -> [DrawnRoute.Bullet] = { _, _ in [] }) -> TransitRouteOverlay? {
        guard let route else { return nil }
        let served = servedStops(now)
        let line = ServedStops.runningSlice(route.coordinates, served: served) ?? route.coordinates
        let own = TransitRouteDetail.TransferRoute(routeId: route.routeId, routeShortName: route.routeShortName, routeLongName: route.routeLongName,
                                                   routeType: route.routeType, routeColor: route.routeColor, routeTextColor: route.routeTextColor)
        return TransitRouteOverlay(key: "\(feedId)/\(routeId)", color: route.routeColor, line: line,
                                   stops: (served.isEmpty ? route.stops : served).map { stop in
                                       .init(name: stop.stopName, lat: stop.lat, lng: stop.lng,
                                             bullets: bullets([own] + stop.routes.filter { $0.routeId != route.routeId }, stop.point))
                                   })
    }

    /// The vehicles running the shown direction, down the stop list as displayed.
    func vehiclesOnRoute(_ now: Date) -> [VehicleOnRoute] {
        RouteProjection.onRoute(vehicles, stops: servedStops(now), coordinates: route?.coordinates, reversed: isReversed)
    }

    /// What the map draws of the vehicles in the shown direction.
    func vehicleDrawing(_ now: Date) -> TransitVehicleDrawing? {
        let shown = vehiclesOnRoute(now).map(\.vehicle)
        guard !shown.isEmpty, let route else { return nil }
        return TransitVehicleDrawing(vehicles: shown, selected: selectedVehicle,
                                     shapes: route.coordinates.map { ["\(feedId):\(routeId)": $0] } ?? [:],
                                     stops: route.stops.map { VehicleTracks.ShapeStop(stopId: $0.stopId, point: $0.point) })
    }

    // MARK: Actions

    /// The line's vehicles, and its related lines', every 5 s (×3 in Low Power Mode) until cancelled.
    func pollVehicles() async {
        while !Task.isCancelled {
            if let route, let fresh = try? await TransitVehiclesService.vehicles(feedId: feedId, routeIds: [routeId] + route.relatedRouteIds, api: api) {
                polled = fresh
                vehicles = fresh.map { Self.filled($0, from: route) }
                if let awaited = awaitedVehicle {
                    if vehicles.contains(where: { $0.vehicleId == awaited.id }) {
                        selectedVehicle = awaited.id
                        awaitedVehicle = nil
                    } else if Date.now > awaited.until {
                        awaitedVehicle = nil
                    }
                }
                if let selected = selectedVehicle, !vehicles.contains(where: { $0.vehicleId == selected }) { selectedVehicle = nil }
                if let trip = followedTrip { await loadTripCalls(trip) }
            }
            let slowdown = ProcessInfo.processInfo.isLowPowerModeEnabled ? 3.0 : 1
            try? await Task.sleep(for: .seconds(TransitVehiclesService.pollSeconds * slowdown))
        }
    }

    /// Picking the selected vehicle again lets it go.
    func selectVehicle(_ id: String?) {
        selectedVehicle = id == selectedVehicle ? nil : id
        awaitedVehicle = nil
    }

    /// The line takes its curated bullet colour wherever it draws, as its bullet does.
    func useCuratedColor(_ color: String?) {
        guard let color = color?.nilIfEmpty, color != curatedColor else { return }
        curatedColor = color
        applyCuratedColor()
    }

    private func applyCuratedColor() {
        guard let color = curatedColor, route != nil else { return }
        route?.routeColor = color
        route?.routeTextColor = TransitBullets.textColor(color)
        if let route { vehicles = polled.map { Self.filled($0, from: route) } }
    }

    /// The feed sends no colour or mode on its vehicles, so they take the line's.
    private static func filled(_ v: TransitVehiclePosition, from route: TransitRouteDetail) -> TransitVehiclePosition {
        var filled = v
        if filled.routeColor?.nilIfEmpty == nil { filled.routeColor = route.routeColor }
        if filled.routeTextColor?.nilIfEmpty == nil { filled.routeTextColor = route.routeTextColor }
        if filled.routeType == nil { filled.routeType = route.routeType }
        if filled.routeShortName?.nilIfEmpty == nil { filled.routeShortName = route.routeShortName }
        return filled
    }

    /// `openRoute`, then the stops' service and the run being followed. A stale answer is dropped.
    func load() async {
        generation += 1
        let opening = generation
        phase = .loading
        do {
            let detail = try await TransitRoutesService.routeDetail(feedId: feedId, routeId: routeId, api: api)
            guard opening == generation else { return }
            route = detail
            applyCuratedColor()
            phase = .loaded
            recents(detail)
        } catch {
            guard opening == generation else { return }
            let api = error as? ApiError
            phase = api?.statusCode == 404 ? .notFound : .unavailable(offline: api?.kind == .offline)
            return
        }
        async let service: Void = loadStopService()
        async let alerts: Void = loadAlerts()
        if let trip = followedTrip { follow(trip, orient: true) }
        _ = await (service, alerts)
    }

    func loadAlerts() async {
        alerts = await alertsStore.alerts(alertQuery)
    }

    /// One request for every stop on the full list: asking only about drawn ones would narrow the next answer.
    private func loadStopService() async {
        let ids = stops.map(\.stopId)
        guard !ids.isEmpty, let answer = try? await TransitRoutesService.serviceAtStops(feedId: feedId, stopIds: ids, api: api) else { return }
        stopRunningRoutes = answer.running.mapValues(Set.init)
        stopServiceKnown = Set(answer.running.keys)
        if let onestop = answer.feedOnestopId { feedOnestopId = onestop }
    }

    func setDirection(_ direction: String) {
        selectedDirection = direction
    }

    /// Follows a run, turning the stop list to face its way when opened from a board; nil stops following.
    func follow(_ trip: String?, orient: Bool = false) {
        followedTrip = trip
        tripCalls = []
        orientToTrip = orient && trip != nil
        guard let trip else { return }
        Task { await loadTripCalls(trip) }
    }

    private func loadTripCalls(_ trip: String) async {
        guard let calls = try? await TransitRoutesService.tripStops(feedId: feedId, tripId: trip, api: api),
              followedTrip == trip, !calls.isEmpty
        else { return }
        tripCalls = calls
        if orientToTrip {
            orientToTrip = false
            if let direction = TransitLine.tripDirection(calls, stops: stops, directions: directions) { selectedDirection = direction }
        }
    }

    /// The query this page's state writes back.
    var query: TransitRouteQuery {
        TransitRouteQuery(direction: selectedDirection == nil ? nil : activeDirection, trip: followedTrip, vehicle: selectedVehicle)
    }
}
