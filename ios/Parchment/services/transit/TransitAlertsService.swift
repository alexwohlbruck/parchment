import Foundation
import ParchmentKit

/// `transit-alerts.service.ts`: `GET /transit/alerts`.
enum TransitAlertsService {
    private nonisolated struct Response: Decodable {
        var alerts: [ServiceAlert]

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            alerts = c.lenientArray(ServiceAlert.self, .alerts)
        }

        enum CodingKeys: CodingKey { case alerts }
    }

    static func fetch(_ query: AlertQuery, api: ApiClient = .shared) async throws -> [ServiceAlert] {
        var params: [String: String] = [:]
        if let feedId = query.feedId { params["feedId"] = feedId }
        if !query.routeIds.isEmpty { params["routeIds"] = query.routeIds.joined(separator: ",") }
        if !query.stopIds.isEmpty { params["stopIds"] = query.stopIds.joined(separator: ",") }
        if !query.tripIds.isEmpty { params["tripIds"] = query.tripIds.joined(separator: ",") }
        if query.includeUpcoming { params["includeUpcoming"] = "true" }
        let response: Response = try await api.get("/transit/alerts", query: params)
        return response.alerts
    }
}
