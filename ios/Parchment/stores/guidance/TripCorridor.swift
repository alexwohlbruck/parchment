import Foundation
import ParchmentKit

/// The driving graph around the route being guided (14i): fetched when a drive starts, again once the route leaves it.
final class TripCorridor {
    /// A position with no driving node this close has left the corridor.
    static let reachMetres = 150.0
    /// Points sent for a corridor; the server thins them again.
    private static let points = 2_000
    private static let coverStepMetres = 250.0
    /// How far ahead a corridor must reach before a fresh one is fetched; the server serves 80 km.
    private static let coverAheadMetres = 60_000.0

    private(set) var graph: StreetGraph?
    private var task: Task<Void, Never>?
    private let fetch: ([Coordinates]) async throws -> StreetsPackage?

    init(fetch: @escaping ([Coordinates]) async throws -> StreetsPackage? = { try await CorridorService.shared.corridor($0) }) {
        self.fetch = fetch
    }

    /// Fetches a corridor for `route` from `s` on, when it drives anywhere and the current one doesn't cover it.
    func follow(_ route: NavRoute, s: Double) {
        guard route.segments.contains(where: { TravelMode.canonical($0.mode) == "driving" }) else { return clear() }
        if covers(route, s: s) { return }
        task?.cancel()
        let line = route.ahead(from: s, maxPoints: Self.points)
        task = Task { [weak self, fetch] in
            guard let pkg = try? await fetch(line), !Task.isCancelled else { return }
            let graph = await Task.detached { StreetGraph(pkg) }.value
            guard !Task.isCancelled, graph.nodeCount > 0 else { return }
            self?.graph = graph
        }
    }

    func clear() {
        task?.cancel()
        task = nil
        graph = nil
    }

    func covers(_ position: Coordinates) -> Bool {
        graph?.nodesNear(lng: position.lng, lat: position.lat, maxMeters: Self.reachMetres).isEmpty == false
    }

    private func covers(_ route: NavRoute, s: Double) -> Bool {
        guard graph != nil else { return false }
        let end = min(route.length, s + Self.coverAheadMetres)
        var at = s
        while at < end {
            if !covers(route.point(at: at)) { return false }
            at += Self.coverStepMetres
        }
        return covers(route.point(at: end))
    }

    func reroute(_ request: LocalRerouteRequest) -> LocalReroute? {
        guard let graph, covers(request.position) else { return nil }
        return StreetReroute.reroute(graph, request)
    }
}
