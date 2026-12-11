import Foundation
import ParchmentKit

/// `route-snapping.service.ts`: a path through dropped points. The engine sometimes answers a valid pair with no
/// candidates, so an empty answer is asked again before it counts as no route.
final class RouteSnappingService {
    static let shared = RouteSnappingService()

    private static let timeout: TimeInterval = 30
    private static let retryDelay: Duration = .milliseconds(250)

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func snap(_ waypoints: [[Double]], mode: String, attempts: Int = 4) async throws -> SnappedPath? {
        guard waypoints.count >= 2 else { return nil }
        return try await trip(SnappedPath.request(waypoints, mode: mode, id: Self.requestId()), attempts: attempts).flatMap(SnappedPath.init(trip:))
    }

    /// `routeWaypointsToPath`: each stretch of road-following legs is one request, straight stretches are drawn; nil
    /// when any request comes back empty.
    func path(_ waypoints: [RouteBody.Waypoint], mode: String, preferences: RoutePreferences) async throws -> TripPath? {
        let runs = RoutePathJoin.runs(waypoints)
        guard !runs.isEmpty else { return nil }
        let paths = try await withThrowingTaskGroup(of: (Int, TripPath?).self) { group in
            for (index, run) in runs.enumerated() {
                let stretch = Array(waypoints[run.from...run.to])
                group.addTask {
                    if run.straight { return (index, RoutePathJoin.straightPath(stretch, mode: mode)) }
                    var body = SnappedPath.request(stretch.map { [$0.lng, $0.lat] }, mode: mode, id: Self.requestId())
                    if case .object(var object) = body, case .array(let points) = object["waypoints"] {
                        object["waypoints"] = .array(zip(points, stretch).map { point, waypoint in
                            guard case .object(var p) = point else { return point }
                            p["label"] = .string(waypoint.name ?? "")
                            return .object(p)
                        })
                        object["routingPreferences"] = preferences.routing(mode)
                        body = .object(object)
                    }
                    return (index, try await self.trip(body, attempts: 4).map(TripPath.init(trip:)))
                }
            }
            var out = [TripPath?](repeating: nil, count: runs.count)
            for try await (index, path) in group { out[index] = path }
            return out
        }
        let found = paths.compactMap { $0 }
        return found.count == runs.count ? RoutePathJoin.join(found) : nil
    }

    private nonisolated static func requestId() -> String { "snap-\(Int(Date().timeIntervalSince1970 * 1000))" }

    /// The first trip of `POST /directions/`, asked again while the engine answers with none.
    private func trip(_ body: JSONValue, attempts: Int) async throws -> JSONValue? {
        for attempt in 0..<attempts {
            if attempt > 0 { try await Task.sleep(for: Self.retryDelay) }
            try Task.checkCancellation()
            let response: JSONValue = try await api.post("/directions/", body: body, timeout: Self.timeout)
            if let trip = response["trips"]?.arrayValue?.first?["trip"] { return trip }
        }
        return nil
    }
}
