import Foundation
import ParchmentKit

nonisolated struct ArrivalPointsResponse: Decodable, Equatable, Sendable {
    var parent: Place?
    var places: [Place] = []
}

/// `GET /places/arrival-points`: a big place's precise destinations in a mode (`arrival-points.service`).
final class ArrivalPointsService {
    static let shared = ArrivalPointsService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func points(id: String?, lat: Double? = nil, lng: Double? = nil, mode: String) async throws -> ArrivalPointsResponse {
        var query = ["mode": mode]
        if let id { query["id"] = id }
        if let lat, let lng {
            query["lat"] = JSONText.number(lat)
            query["lng"] = JSONText.number(lng)
        }
        return try await api.get("/places/arrival-points", query: query)
    }
}
