import Foundation
import ParchmentKit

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
        try await Self.decodePlan(api.postData("/directions/", body: body, timeout: Self.planTimeout))
    }

    /// A plan runs to megabytes, so it decodes off the main thread.
    @concurrent private nonisolated static func decodePlan(_ data: Data) async throws -> JSONValue {
        try JSONDecoder().decode(JSONValue.self, from: data)
    }

    /// `planFromSavedAreas`: trips planned on the device between the first and last stops, worded in the app's language;
    /// nil when no saved area covers both ends or none is found.
    func planFromSavedAreas(_ body: TripRequestBody) async -> JSONValue? {
        guard OfflineEngine.hasRegions, let first = body.waypoints.first, let last = body.waypoints.last, body.waypoints.count >= 2 else { return nil }
        let departAfter = body.preferredDepartureTime.flatMap(ISODate.parse) ?? .now
        let request = OfflineTrips.Request(origin: first.location, destination: last.location, selectedMode: body.selectedMode,
                                           departAfter: departAfter, requestId: body.requestId)
        guard let response = await OfflineEngine.shared.plan(request) else { return nil }
        return Self.worded(response)
    }

    /// Fills each instruction's text with `stepText`, as the web does after the worker answers.
    static func worded(_ response: JSONValue) -> JSONValue {
        guard case .object(var root) = response, let trips = root["trips"]?.arrayValue else { return response }
        root["trips"] = .array(trips.map { candidate in
            guard case .object(var c) = candidate, case .object(var trip)? = c["trip"], let segments = trip["segments"]?.arrayValue else { return candidate }
            trip["segments"] = .array(segments.map { segment in
                guard case .object(var s) = segment, let steps = s["instructions"]?.arrayValue else { return segment }
                s["instructions"] = .array(steps.map { step in
                    guard case .object(var o) = step, let instruction = NavInstruction(json: o) else { return step }
                    o["text"] = .string(InstructionText.stepText(instruction))
                    return .object(o)
                })
                return .object(s)
            })
            c["trip"] = .object(trip)
            return .object(c)
        })
        return .object(root)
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
