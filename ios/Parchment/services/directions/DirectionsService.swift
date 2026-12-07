import Foundation

/// The web's directions.service.ts requests, mode-estimates.service.ts, trip-snapshot.service.ts and the reverse
/// geocode they use.
final class DirectionsService {
    static let shared = DirectionsService()

    private static let planTimeout: TimeInterval = 30
    private static let estimatesTimeout: TimeInterval = 20

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    /// `POST /directions/`: the planner's raw answer, which `TripResponse.tripsResponse` maps.
    func plan(_ body: TripRequestBody) async throws -> JSONValue {
        try await api.post("/directions/", body: body, timeout: Self.planTimeout)
    }

    /// `POST /directions/estimates`: seconds per mode, nil where a mode has no route. Premium only.
    func estimates(_ points: [Coordinates], modes: [String], preferences: JSONValue, departureTime: String?) async throws -> TravelTimes {
        let body = EstimatesRequest(waypoints: points, modes: modes, routingPreferences: preferences, departureTime: departureTime)
        let response: EstimatesResponse = try await api.post("/directions/estimates", body: body, timeout: Self.estimatesTimeout)
        return response.estimates
    }

    /// `POST /directions/snapshots`: stores the trip and returns its `pt` token.
    func snapshot(request: JSONValue, trip: JSONValue) async throws -> String {
        let response: SnapshotResponse = try await api.post("/directions/snapshots", body: JSONValue.object(["request": request, "trip": trip]))
        return response.id
    }

    /// `GET /directions/snapshots/:id`: the trip a `pt` token holds, in the web's `TripOption` shape. Throws when unknown or expired.
    func fetchSnapshot(_ pt: String) async throws -> JSONValue {
        let encoded = pt.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? pt
        let response: JSONValue = try await api.get("/directions/snapshots/\(encoded)")
        guard let trip = response["trip"], trip.objectValue != nil else { throw ApiError.emptyResponse }
        return trip
    }

    /// The place at a point, for naming a dropped or dragged stop.
    func reverseGeocode(_ point: Coordinates) async throws -> Place? {
        let response: ReverseGeocodeResponse = try await api.get("/geocoding/reverse", query: [
            "lat": String(format: "%.6f", point.lat), "lng": String(format: "%.6f", point.lng), "limit": "1",
        ])
        return response.results.first
    }
}

private nonisolated struct EstimatesRequest: Encodable {
    var waypoints: [Coordinates]
    var modes: [String]
    var routingPreferences: JSONValue
    var departureTime: String?
}

private nonisolated struct EstimatesResponse: Decodable {
    var estimates: [String: Double?] = [:]
}

private nonisolated struct SnapshotResponse: Decodable {
    var id: String
}

private nonisolated struct ReverseGeocodeResponse: Decodable {
    var results: [Place] = []
}
