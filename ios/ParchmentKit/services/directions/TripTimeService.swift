import Foundation

/// One plan from here to a saved place in one mode, for the trip time widget. The planner's request, cut to what a
/// widget knows.
public enum TripTimeService {
    private nonisolated struct Body: Encodable {
        struct Stop: Encodable {
            var location: Coordinates
            var type: String
            var label: String
        }

        var waypoints: [Stop]
        var selectedMode: String
        var excludedModes: [String] = []
        var availableVehicles: [String] = []
        var routingPreferences: [String: String] = [:]
        var requestId = UUID().uuidString
    }

    public static func plan(from origin: Coordinates, to destination: PlatformSnapshot.Frequent, mode: String, api: ApiClient) async throws -> TripTime? {
        let body = Body(waypoints: [.init(location: origin, type: "origin", label: ""),
                                    .init(location: destination.coordinates, type: "destination", label: destination.name)],
                        selectedMode: mode)
        let response: TripTime.Response = try await api.post("/directions/", body: body, timeout: 25)
        return TripTime.first(response, requested: mode)
    }
}
