import Foundation
import ParchmentKit

/// `vehicles.service.ts`: the six `/vehicles` routes.
struct VehiclesService {
    var api: ApiClient = .shared

    nonisolated struct Draft: Encodable, Equatable, Sendable {
        var type: String
        var energyType: String?
        var name: String?

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(type, forKey: .type)
            try container.encode(energyType, forKey: .energyType)
            try container.encode(name, forKey: .name)
        }

        enum CodingKeys: String, CodingKey { case type, energyType, name }
    }

    private struct One: Decodable { var vehicle: UserVehicle }

    func list(server: URL? = nil) async throws -> [UserVehicle] {
        struct Response: Decodable { var vehicles: [UserVehicle] }
        let response: Response = try await api.get("vehicles/", server: server)
        return response.vehicles
    }

    func create(_ draft: Draft) async throws -> UserVehicle {
        let response: One = try await api.post("vehicles/", body: draft)
        return response.vehicle
    }

    func update(_ id: String, _ draft: Draft) async throws -> UserVehicle {
        let response: One = try await api.patch("vehicles/\(id)", body: draft)
        return response.vehicle
    }

    func delete(_ id: String) async throws {
        try await api.delete("vehicles/\(id)")
    }

    func activate(_ id: String) async throws {
        let _: One = try await api.post("vehicles/\(id)/activate")
    }

    func setLocation(_ id: String, _ point: Coordinates) async throws -> UserVehicle {
        struct Body: Encodable { var lat: Double; var lng: Double; var source = "manual" }
        let response: One = try await api.put("vehicles/\(id)/location", body: Body(lat: point.lat, lng: point.lng))
        return response.vehicle
    }
}
