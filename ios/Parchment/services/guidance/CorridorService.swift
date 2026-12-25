import Foundation
import ParchmentKit

/// `POST /offline/corridor` (14i): the driving graph around a route, for rerouting on the device after a wrong turn.
final class CorridorService {
    static let shared = CorridorService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    private struct Body: Encodable {
        var geometry: [Coordinates]
    }

    func corridor(_ geometry: [Coordinates]) async throws -> StreetsPackage? {
        let data = try await api.postData("/offline/corridor", body: Body(geometry: geometry))
        let pkg = try await Task.detached { try JSONDecoder().decode(StreetsPackage.self, from: data) }.value
        return pkg.profile == "driving" ? pkg : nil
    }
}
