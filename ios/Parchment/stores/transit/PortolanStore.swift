import Foundation
import Observation
import ParchmentKit

/// The state behind `portolan-bullets.service.ts` and `portolan-stops.service.ts`: the pyramid index, fetched once
/// per account, and each feed's route and stop indexes, fetched once per feed. Views read `version`, so a bullet
/// drawn from the feed's own colours redraws when its curated one arrives.
@Observable
final class PortolanStore: AccountScoped {
    static let shared = PortolanStore()

    private(set) var version = 0

    @ObservationIgnored private var regions: [PortolanIndexEntry] = []
    @ObservationIgnored private var regionsTask: Task<Void, Never>?
    @ObservationIgnored private var routeIndexes: [String: PortolanBullets.RouteIndex?] = [:]
    @ObservationIgnored private var stopIndexes: [String: PortolanBullets.StopIndex?] = [:]
    @ObservationIgnored private var pending: [String: Task<Void, Never>] = [:]
    @ObservationIgnored private var generation = 0
    @ObservationIgnored private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func open(_ account: AccountSession) async {}

    func close() {
        generation += 1
        regionsTask?.cancel()
        regionsTask = nil
        pending.values.forEach { $0.cancel() }
        pending = [:]
        regions = []
        routeIndexes = [:]
        stopIndexes = [:]
        version += 1
    }

    func feeds(at point: Coordinates) -> [String] {
        PortolanBullets.feeds(at: point.lat, point.lng, regions: regions)
    }

    /// Loads what lettering bullets at the point needs. Safe to call on every appearance.
    func ensureBullets(at point: Coordinates?) async {
        guard let point else { return }
        await hydrateRegions()
        await withTaskGroup { group in
            for feed in feeds(at: point) {
                group.addTask { await self.ensure(feed, kind: .routes) }
            }
        }
    }

    /// Loads what resolving stops near the point needs.
    func ensureStopIndex(at point: Coordinates?) async {
        guard let point else { return }
        await hydrateRegions()
        await withTaskGroup { group in
            for feed in feeds(at: point) {
                group.addTask { await self.ensure(feed, kind: .stops) }
            }
        }
    }

    /// The curated bullet for a route seen from a point, or nil for the feed's own name and colours.
    func bullet(routeId: String, at point: Coordinates?, routeType: RouteType.Value? = nil, name: String? = nil) -> PortolanBullet? {
        _ = version
        let feeds = point.map(feeds(at:)) ?? Array(routeIndexes.keys)
        return PortolanBullets.bullet(routeId: routeId, feeds: feeds, indexes: routeIndexes, routeType: routeType, name: name)
    }

    /// `stopBulletsFor`: each line at a stop, curated as seen from it, in bullet order.
    func stopBullets(_ routes: [TransitRouteDetail.TransferRoute], at point: Coordinates) -> [StopBullet] {
        let resolved = routes.map { route -> StopBullet in
            let type = RouteType.Value(gtfs: route.routeType)
            let curated = bullet(routeId: route.routeId, at: point, routeType: type, name: route.routeShortName?.nilIfEmpty ?? route.routeLongName)
            return StopBullet(route: route,
                              label: curated?.label.nilIfEmpty ?? RouteType.bulletLabel(shortName: route.routeShortName, longName: route.routeLongName, type: type),
                              color: curated?.color ?? route.routeColor, textColor: curated?.color == nil ? route.routeTextColor : nil,
                              shape: curated?.shape)
        }
        return TransitBullets.order(resolved) { TransitBullets.Route(label: $0.label, color: $0.color, id: $0.route.routeId) }
    }

    /// The OSM object a GTFS stop is, as `node/123`.
    func osm(feedOnestopId: String?, stopId: String?, at point: Coordinates?) -> String? {
        _ = version
        let feeds = point.map(feeds(at:)) ?? Array(stopIndexes.keys)
        return PortolanBullets.osm(feedOnestopId: feedOnestopId, stopId: stopId, feeds: feeds, indexes: stopIndexes)
    }

    /// `withCuratedTripColors`: trips with their lines in the map's colours, once the indexes covering them load.
    func curatedColors(_ trips: [TripOption]) async -> [TripOption] {
        let points = trips.flatMap(\.segments).compactMap(PortolanBullets.boardingPoint)
        for point in points { await ensureBullets(at: point) }
        return trips.map { PortolanBullets.curatedColors($0) { self.bullet(routeId: $0, at: $1, routeType: $2, name: $3) } }
    }

    #if DEBUG
    /// Test seam: install regions and indexes without fetching.
    func install(regions: [PortolanIndexEntry], routes: [String: PortolanBullets.RouteIndex?] = [:],
                 stops: [String: PortolanBullets.StopIndex?] = [:]) {
        self.regions = regions
        regionsTask = Task {}
        routeIndexes = routes
        stopIndexes = stops
        version += 1
    }
    #endif

    private enum Kind: String { case routes, stops }

    private func hydrateRegions() async {
        if regionsTask == nil {
            let opening = generation
            regionsTask = Task {
                let list = await PortolanService.regions(api: api)
                guard generation == opening else { return }
                regions = list
                version += 1
            }
        }
        await regionsTask?.value
    }

    private func ensure(_ feed: String, kind: Kind) async {
        let key = "\(kind.rawValue):\(feed)"
        if let inFlight = pending[key] { return await inFlight.value }
        switch kind {
        case .routes where routeIndexes.keys.contains(feed), .stops where stopIndexes.keys.contains(feed): return
        default: break
        }
        let opening = generation
        let task = Task {
            switch kind {
            case .routes:
                let index = await PortolanService.routeIndex(feed: feed, api: api)
                guard generation == opening else { return }
                routeIndexes[feed] = .some(index)
            case .stops:
                let index = await PortolanService.stopIndex(feed: feed, api: api)
                guard generation == opening else { return }
                stopIndexes[feed] = .some(index)
            }
            pending[key] = nil
            version += 1
        }
        pending[key] = task
        await task.value
    }
}

/// A line's bullet as a stop shows it.
struct StopBullet: Equatable, Sendable {
    var route: TransitRouteDetail.TransferRoute
    var label: String
    var color: String?
    var textColor: String?
    var shape: String?

    var drawn: DrawnRoute.Bullet { DrawnRoute.Bullet(label: label, color: color, shape: shape) }
}
