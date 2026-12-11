import Foundation
import ParchmentKit

/// What can be reached from a point (`isochrone.service.ts`), for the Travel time tool and the canvas's.
nonisolated struct IsochroneRequest: Equatable, Sendable {
    var origin: Coordinates
    var mode: IsochroneMode
    /// Seconds, innermost first.
    var durations: [Int]
    var arriveBy: Bool
}

nonisolated struct IsochroneResult: Sendable {
    var bands: [IsochroneBand]
    var meta: IsochroneResponse.Meta?
}

final class IsochroneService {
    static let shared = IsochroneService()

    /// Just above the server's 60 s Barrelman budget, so a slow engine surfaces as its 502.
    static let timeout: TimeInterval = 65

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func fetchBands(_ request: IsochroneRequest) async throws -> IsochroneResult {
        let response: IsochroneResponse = try await api.get("/isochrone", query: Self.query(request), timeout: Self.timeout)
        let features = response.isochrones?.features ?? []
        let bands = await Task.detached(priority: .userInitiated) { Isochrone.bands(features) }.value
        return IsochroneResult(bands: bands, meta: response.meta)
    }

    /// `arriveBy` goes only when on, since a reverse isochrone costs more.
    nonisolated static func query(_ request: IsochroneRequest) -> [String: String] {
        var query = [
            "lat": String(request.origin.lat), "lng": String(request.origin.lng), "mode": request.mode.rawValue,
            "durations": request.durations.map(String.init).joined(separator: ","),
        ]
        if request.arriveBy { query["arriveBy"] = "true" }
        return query
    }
}
