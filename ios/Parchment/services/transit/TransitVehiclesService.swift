import Foundation
import ParchmentKit

/// `transit-vehicles.service.ts` and `transit-shapes.service.ts`: the live vehicles on a feed's lines, and a line's
/// shape to snap them to.
enum TransitVehiclesService {
    private nonisolated struct Vehicles: Decodable {
        var vehicles: [TransitVehiclePosition]

        init(from decoder: Decoder) throws {
            vehicles = try decoder.container(keyedBy: CodingKeys.self).lenientArray(TransitVehiclePosition.self, .vehicles)
        }

        enum CodingKeys: CodingKey { case vehicles }
    }

    private nonisolated struct Shape: Decodable {
        var coordinates: [[Double]]
    }

    /// Every 5 s, as the web's `VEHICLE_POLL_MS`.
    static let pollSeconds = 5.0

    static func vehicles(feedId: String, routeIds: [String], api: ApiClient = .shared) async throws -> [TransitVehiclePosition] {
        let response: Vehicles = try await api.get("/transit/route-vehicles",
                                                   query: ["feedId": feedId, "routeIds": routeIds.prefix(500).joined(separator: ",")])
        return response.vehicles
    }

    /// `[lng, lat]` pairs; nil when the feed has no shape for the line.
    static func shape(feedId: String, routeId: String, api: ApiClient = .shared) async -> [[Double]]? {
        let shape: Shape? = try? await api.get("/transit/shapes", query: ["feedId": feedId, "routeId": routeId])
        return shape?.coordinates
    }
}
