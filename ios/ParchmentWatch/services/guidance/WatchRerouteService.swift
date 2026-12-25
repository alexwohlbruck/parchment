import Foundation
import ParchmentKit

/// `POST /directions/reroute` from the watch (31k): one fresh segment from the fix to the end of the segment underway,
/// the phone's lighter call rather than a whole plan.
enum WatchRerouteService {
    private struct Body: Encodable {
        var position: Coordinates
        var heading: Double?
        var speed: Double?
        var destination: Coordinates
        var mode: String
        var routingPreferences: JSONValue = .object([:])
    }

    /// The server's segment object, or nil when there's no way there.
    static func reroute(from fix: Fix, to destination: Coordinates, mode: String, api: ApiClient, timeout: TimeInterval) async throws -> [String: JSONValue]? {
        let body = Body(position: fix.position, heading: fix.heading, speed: fix.speed, destination: destination, mode: TravelMode.canonical(mode))
        let response: JSONValue = try await api.post("/directions/reroute", body: body, timeout: timeout)
        return response["segment"]?.objectValue
    }
}
