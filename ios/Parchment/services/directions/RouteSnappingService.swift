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
        let body = SnappedPath.request(waypoints, mode: mode, id: "snap-\(Int(Date().timeIntervalSince1970 * 1000))")
        for attempt in 0..<attempts {
            if attempt > 0 { try await Task.sleep(for: Self.retryDelay) }
            try Task.checkCancellation()
            let response: JSONValue = try await api.post("/directions/", body: body, timeout: Self.timeout)
            if let trip = response["trips"]?.arrayValue?.first?["trip"], let path = SnappedPath(trip: trip) { return path }
        }
        return nil
    }
}
