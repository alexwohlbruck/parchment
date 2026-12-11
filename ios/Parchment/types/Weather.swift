import Foundation

/// `WeatherData` from `server/src/types/integration/weather.types.ts`: temperatures in Celsius, wind in m/s.
nonisolated struct WeatherData: Codable, Sendable, Equatable {
    var locationName: String?
    var temperature: Double?
    var temperatureFeelsLike: Double?
    var temperatureMin: Double?
    var temperatureMax: Double?
    var humidity: Double?
    var pressure: Double?
    var windSpeed: Double?
    var windDirection: Double?
    var cloudiness: Double?
    var visibility: Double?
    var condition: String
    var conditionDescription: String
    var conditionIcon: String
    var airQuality: AirQuality?
    var sunrise: String?
    var sunset: String?

    struct AirQuality: Codable, Sendable, Equatable {
        var standard: String
        var index: Double
        var severity: Int
        var dominant: String
        var stationName: String?
    }
}
