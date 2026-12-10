import Foundation
import ParchmentKit

/// `place-widgets.service.ts`: one widget's data for a place.
enum PlaceWidgetsService {
    static func fetch<Value>(_ type: WidgetType, params: [String: String], api: ApiClient = .shared) async throws
        -> WidgetResponse<Value> {
        try await api.get("/places/widgets/\(type.rawValue)", query: params)
    }

    /// The undecoded response, for widgets whose data keeps its key order.
    static func fetchData(_ type: String, params: [String: String], api: ApiClient = .shared) async throws -> Data {
        try await api.getData("/places/widgets/\(type)", query: params)
    }
}
