import Foundation
import ParchmentKit

/// `GET /weather`: current conditions and air quality at a point, described in the app's language.
final class WeatherService {
    static let shared = WeatherService()

    private let api: ApiClient

    init(api: ApiClient = .shared) {
        self.api = api
    }

    func weather(at point: Coordinates) async throws -> WeatherData {
        try await api.get("/weather", query: [
            "lat": String(format: "%.5f", point.lat), "lng": String(format: "%.5f", point.lng),
            "lang": String(AppLanguage.current.rawValue.prefix(2)),
        ])
    }
}
