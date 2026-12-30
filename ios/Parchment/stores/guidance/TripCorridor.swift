import Foundation
import ParchmentKit

/// The driving graph around the route being guided (14i): fetched when a drive starts, again once the route leaves it.
final class TripCorridor {
    /// A position with no drivable street this close has left the corridor.
    static let reachMetres = 150.0
    /// Points sent for a corridor; the server thins them again.
    private static let points = 2_000
    private static let coverStepMetres = 250.0
    /// How far ahead a corridor must reach before a fresh one is fetched; the server serves 80 km.
    private static let coverAheadMetres = 60_000.0
    /// A corridor fetched for this route isn't fetched again sooner, whatever gaps it has, such as a ferry.
    private static let refetchMetres = 15_000.0
    private static let maxSkippedChecks = 9

    private(set) var graph: StreetGraph?
    private var task: Task<Void, Never>?
    private var fetched: (route: NavRoute, s: Double)?
    private var failures = 0
    private var checksToSkip = 0
    private let fetch: ([Coordinates]) async throws -> StreetsPackage?

    init(fetch: @escaping ([Coordinates]) async throws -> StreetsPackage? = { try await CorridorService.shared.corridor($0) }) {
        self.fetch = fetch
    }

    /// Fetches a corridor for `route` from `s` on, when it drives anywhere and the current one doesn't cover it.
    func follow(_ route: NavRoute, s: Double) {
        guard route.segments.contains(where: { TravelMode.canonical($0.mode) == "driving" }) else { return clear() }
        let last = fetched.flatMap { $0.route == route ? $0 : nil }
        if last != nil, task != nil { return }
        if graph == nil, checksToSkip > 0 {
            checksToSkip -= 1
            return
        }
        if graph != nil, last.map({ s - $0.s < Self.refetchMetres }) == true || covers(route, s: s) { return }
        task?.cancel()
        fetched = (route, s)
        let line = route.ahead(from: s, maxPoints: Self.points)
        task = Task { [weak self, fetch] in
            let pkg = try? await fetch(line)
            let graph = if let pkg { await Task.detached { StreetGraph(pkg) }.value } else { nil as StreetGraph? }
            guard !Task.isCancelled, let self else { return }
            self.task = nil
            guard let graph, graph.nodeCount > 0 else { return self.retryLater() }
            self.graph = graph
            self.failures = 0
        }
    }

    func clear() {
        task?.cancel()
        task = nil
        graph = nil
        fetched = nil
        failures = 0
        checksToSkip = 0
    }

    /// Without a corridor rerouting falls back to the server alone, so each failure waits twice as long to try again.
    private func retryLater() {
        failures += 1
        checksToSkip = min((1 << min(failures, 5)) - 2, Self.maxSkippedChecks)
    }

    private func covers(_ route: NavRoute, s: Double) -> Bool {
        guard let graph else { return false }
        let end = min(route.length, s + Self.coverAheadMetres)
        var at = s
        while at < end {
            if TravelMode.canonical(route.segment(at: at)?.mode ?? "") == "driving",
               !StreetReroute.reaches(graph, route.point(at: at), metres: Self.reachMetres) { return false }
            at += Self.coverStepMetres
        }
        return true
    }

    func reroute(_ request: LocalRerouteRequest) async -> LocalReroute? {
        guard let graph else { return nil }
        return await Task.detached { StreetReroute.reroute(graph, request) }.value
    }
}
