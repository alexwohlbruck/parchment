import Foundation
import ParchmentKit

/// `POST /directions/reroute`: a fresh segment from where the traveller is to the current segment's end.
final class RerouteService {
    static let shared = RerouteService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    private struct Body: Encodable {
        var position: Coordinates
        var heading: Double?
        var speed: Double?
        var destination: Coordinates
        var mode: String
        var routingPreferences: JSONValue
    }

    /// The server's segment object, or nil when there's no route there.
    func reroute(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String,
                 preferences: JSONValue) async throws -> [String: JSONValue]? {
        let body = Body(position: position, heading: heading, speed: speed, destination: destination,
                        mode: TravelMode.canonical(mode), routingPreferences: preferences)
        do {
            let response: JSONValue = try await api.post("/directions/reroute", body: body)
            return response["segment"]?.objectValue
        } catch where error.networkErrorKind.isRetriable {
            guard let segment = await rerouteFromSavedAreas(position: position, destination: destination, mode: mode) else { throw error }
            return segment
        }
    }

    /// Walking and cycling plan again from a saved area when the server can't be reached; driving can't.
    private func rerouteFromSavedAreas(position: Coordinates, destination: Coordinates, mode: String) async -> [String: JSONValue]? {
        let canonical = TravelMode.canonical(mode)
        guard canonical == "walking" || canonical == "cycling", OfflineEngine.hasRegions else { return nil }
        let request = OfflineTrips.Request(origin: position, destination: destination, selectedMode: canonical == "cycling" ? "biking" : "walking",
                                           departAfter: .now)
        guard let response = await OfflineEngine.shared.plan(request),
              let segment = DirectionsService.worded(response)["trips"]?.arrayValue?.first?["trip"]?["segments"]?.arrayValue?.first?.objectValue
        else { return nil }
        return ["mode": .string(mode), "duration": segment["duration"] ?? .number(0), "distance": segment["distance"] ?? .number(0),
                "geometry": segment["geometry"] ?? .array([]), "instructions": segment["instructions"] ?? .array([])]
    }

    /// `POST /directions/alternatives`: up to three other ways to the same end, each a server segment with `metrics`.
    func alternatives(position: Coordinates, heading: Double?, speed: Double?, destination: Coordinates, mode: String,
                      preferences: JSONValue) async throws -> [[String: JSONValue]] {
        let body = Body(position: position, heading: heading, speed: speed, destination: destination,
                        mode: TravelMode.canonical(mode), routingPreferences: preferences)
        let response: JSONValue = try await api.post("/directions/alternatives", body: body)
        return (response["alternatives"]?.arrayValue ?? []).compactMap(\.objectValue)
    }

    /// `POST /directions/` in transit only, from where the rider is now: the plans a missed or slow trip could switch to.
    func transitItineraries(position: Coordinates, destination: Coordinates, departAt: Date = .now,
                            directions: DirectionsService = .shared) async throws -> [TripOption] {
        let body = TripRequestBody(
            waypoints: [.init(location: position, type: "origin", label: ""), .init(location: destination, type: "destination", label: "")],
            selectedMode: SelectedMode.transit, excludedModes: [], availableVehicles: [], routingPreferences: .object([:]),
            preferredDepartureTime: ISODate.format(departAt), requestId: UUID().uuidString)
        let data = try await directions.plan(body)
        return TripResponse.tripsResponse(data, waypoints: []).trips
    }
}
