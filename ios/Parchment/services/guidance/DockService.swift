import Foundation
import ParchmentKit

/// A bike share station's live counts.
nonisolated struct StationStatus: Equatable, Sendable {
    var stationId: String
    var name: String
    var bikes: Int
    var docks: Int
}

/// The bike share station a ride depends on, and others nearby (`dock-watch.service.ts`).
final class DockService {
    static let shared = DockService()

    private static let stationRadiusMeters = 60

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    private struct StationResponse: Decodable {
        var stationId: String?
        var name: String?
        var numBikesAvailable: Int?
        var numEbikesAvailable: Int?
        var numDocksAvailable: Int?
    }

    /// `GET /gbfs/station`: the station at `location`, or nil when there's none.
    func station(at location: Coordinates) async throws -> StationStatus? {
        let response: StationResponse = try await api.get("/gbfs/station", query: [
            "lat": String(location.lat), "lng": String(location.lng), "radius": String(Self.stationRadiusMeters),
        ])
        guard let id = response.stationId else { return nil }
        return StationStatus(stationId: id, name: response.name ?? "", bikes: (response.numBikesAvailable ?? 0) + (response.numEbikesAvailable ?? 0),
                             docks: response.numDocksAvailable ?? 0)
    }

    private struct AlternativesResponse: Decodable {
        var alternatives: LenientList<DockAlternative>
    }

    /// `GET /gbfs/station/alternatives`: other stations with what's needed, nearest the way on first.
    func alternatives(near location: Coordinates, need: DockNeed, toward target: Coordinates?) async throws -> [DockAlternative] {
        var query = ["lat": String(location.lat), "lng": String(location.lng), "need": need.rawValue]
        if let target {
            query["toLat"] = String(target.lat)
            query["toLng"] = String(target.lng)
        }
        return (try await api.get("/gbfs/station/alternatives", query: query) as AlternativesResponse).alternatives.items
    }
}
