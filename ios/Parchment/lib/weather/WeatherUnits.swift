import Foundation
import ParchmentKit

/// `lib/weather/weather-units.ts`.
nonisolated enum WeatherUnits {
    private static let compassPoints = ["N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"]

    /// Whole degrees, or nil for a missing reading.
    static func temperature(_ celsius: Double?, imperial: Bool) -> Int? {
        guard let celsius, !celsius.isNaN else { return nil }
        return Int((imperial ? celsius * 9 / 5 + 32 : celsius).rounded())
    }

    /// `8°`, or `–°` with no reading.
    static func degrees(_ celsius: Double?, imperial: Bool) -> String {
        "\(temperature(celsius, imperial: imperial).map(String.init) ?? "–")°"
    }

    static func windSpeed(_ metersPerSecond: Double, imperial: Bool) -> Int {
        Int((metersPerSecond * (imperial ? 2.237 : 3.6)).rounded())
    }

    /// Whole from 10 up, one decimal below.
    static func visibility(_ meters: Double, imperial: Bool) -> String {
        let value = meters / (imperial ? 1609.34 : 1000)
        return value >= 10 ? String(Int(value.rounded())) : String(format: "%.1f", value)
    }

    static func compassPoint(_ degrees: Double) -> String {
        compassPoints[Int((degrees / 22.5).rounded()) % 16]
    }
}

/// The condition glyph `WeatherControl.vue` picks from OpenWeatherMap's condition, description and icon code.
nonisolated enum WeatherGlyph: Equatable, Sendable {
    case sun, moon, cloud, cloudSun, cloudMoon, rain, sunRain, heavyRain, drizzle, sleet, snow, snowflake, fog, wind, thunderstorm

    static func of(condition: String, description: String, icon: String) -> WeatherGlyph {
        let condition = condition.lowercased(), description = description.lowercased()
        let night = icon.hasSuffix("n")
        func has(_ text: String, _ words: String...) -> Bool { words.contains { text.contains($0) } }

        if has(condition, "thunder", "storm") { return .thunderstorm }
        if has(condition, "drizzle") { return has(description, "light") && !night ? .sunRain : .drizzle }
        if has(condition, "rain") {
            if has(description, "freezing", "sleet") { return .sleet }
            if has(description, "light", "shower") && !night { return .sunRain }
            if has(description, "heavy", "extreme", "ragged") { return .heavyRain }
            return .rain
        }
        if has(condition, "snow") {
            if has(description, "sleet", "rain") { return .sleet }
            return has(description, "heavy") ? .snowflake : .snow
        }
        if has(condition, "mist", "fog", "haze", "dust", "sand", "ash", "smoke") { return .fog }
        if has(condition, "squall", "tornado") { return .wind }
        if has(condition, "cloud") {
            return has(description, "few", "scattered") ? (night ? .cloudMoon : .cloudSun) : .cloud
        }
        return night ? .moon : .sun
    }
}

/// When `weather.service.ts` asks again: zoomed in to 9, and with no reading, an old one, or one taken far away.
nonisolated enum WeatherRefresh {
    static let minZoom = 9.0
    static let maxDistance = 25_000.0
    static let maxAge: TimeInterval = 10 * 60

    struct Taken: Equatable, Sendable {
        var at: Coordinates
        var time: Date
    }

    static func shouldFetch(_ taken: Taken?, center: Coordinates, zoom: Double, now: Date) -> Bool {
        guard zoom >= minZoom else { return false }
        guard let taken else { return true }
        if now.timeIntervalSince(taken.time) > maxAge { return true }
        return GeoLine.haversineMeters(taken.at.lat, taken.at.lng, center.lat, center.lng) > maxDistance
    }
}

/// `lib/weather/aqi.ts`: the reading's own regional category name, else the generic severity word.
nonisolated enum AirQualityLabel {
    static func severity(_ severity: Int) -> Int { min(max(severity, 1), 6) }

    static func levelKey(_ severity: Int) -> String { "weather.aqi.levels.\(Self.severity(severity))" }

    static func categoryKey(_ quality: WeatherData.AirQuality, exists: (String) -> Bool) -> String {
        let key = "weather.aqi.categories.\(quality.standard).\(severity(quality.severity))"
        return exists(key) ? key : levelKey(quality.severity)
    }
}
