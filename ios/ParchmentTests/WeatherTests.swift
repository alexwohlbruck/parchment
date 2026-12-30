import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct WeatherUnitsTests {
    @Test func temperatureRoundsAndConverts() {
        #expect(WeatherUnits.temperature(8.4, imperial: false) == 8)
        #expect(WeatherUnits.temperature(0, imperial: true) == 32)
        #expect(WeatherUnits.temperature(-40, imperial: true) == -40)
        #expect(WeatherUnits.temperature(.nan, imperial: false) == nil)
        #expect(WeatherUnits.degrees(nil, imperial: false) == "–°")
    }

    @Test func windAndVisibility() {
        #expect(WeatherUnits.windSpeed(6.71, imperial: true) == 15)
        #expect(WeatherUnits.windSpeed(6.71, imperial: false) == 24)
        #expect(WeatherUnits.visibility(10_000, imperial: false) == "10")
        #expect(WeatherUnits.visibility(10_000, imperial: true) == "6.2")
    }

    @Test func compassPointWrapsAtNorth() {
        #expect(WeatherUnits.compassPoint(331) == "NNW")
        #expect(WeatherUnits.compassPoint(355) == "N")
        #expect(WeatherUnits.compassPoint(90) == "E")
    }
}

struct WeatherGlyphTests {
    @Test func picksByConditionDescriptionAndNight() {
        #expect(WeatherGlyph.of(condition: "Clouds", description: "overcast clouds", icon: "04n") == .cloud)
        #expect(WeatherGlyph.of(condition: "Clouds", description: "few clouds", icon: "02n") == .cloudMoon)
        #expect(WeatherGlyph.of(condition: "Rain", description: "light rain", icon: "10d") == .sunRain)
        #expect(WeatherGlyph.of(condition: "Rain", description: "light rain", icon: "10n") == .rain)
        #expect(WeatherGlyph.of(condition: "Rain", description: "freezing rain", icon: "13d") == .sleet)
        #expect(WeatherGlyph.of(condition: "Snow", description: "heavy snow", icon: "13d") == .snowflake)
        #expect(WeatherGlyph.of(condition: "Thunderstorm", description: "thunderstorm with rain", icon: "11d") == .thunderstorm)
        #expect(WeatherGlyph.of(condition: "Smoke", description: "smoke", icon: "50d") == .fog)
        #expect(WeatherGlyph.of(condition: "Clear", description: "clear sky", icon: "01n") == .moon)
    }
}

struct WeatherRefreshTests {
    private let here = Coordinates(lat: 40.71, lng: -74.0)
    private let now = Date(timeIntervalSince1970: 1_000_000)

    @Test func waitsForZoomNine() {
        #expect(!WeatherRefresh.shouldFetch(nil, center: here, zoom: 8.9, now: now))
        #expect(WeatherRefresh.shouldFetch(nil, center: here, zoom: 9, now: now))
    }

    @Test func keepsAFreshNearbyReading() {
        let taken = WeatherRefresh.Taken(at: here, time: now)
        #expect(!WeatherRefresh.shouldFetch(taken, center: Coordinates(lat: 40.8, lng: -74.0), zoom: 12, now: now + 60))
        #expect(WeatherRefresh.shouldFetch(taken, center: here, zoom: 12, now: now + 601))
        #expect(WeatherRefresh.shouldFetch(taken, center: Coordinates(lat: 41.0, lng: -74.0), zoom: 12, now: now + 60))
    }

    @Test func airQualityFallsBackToTheSeverityWord() {
        let quality = WeatherData.AirQuality(standard: "us_epa", index: 120, severity: 3, dominant: "pm2_5")
        #expect(AirQualityLabel.categoryKey(quality) { _ in true } == "weather.aqi.categories.us_epa.3")
        #expect(AirQualityLabel.categoryKey(quality) { _ in false } == "weather.aqi.levels.3")
        #expect(AirQualityLabel.levelKey(9) == "weather.aqi.levels.6")
    }
}

struct MyLocationTextTests {
    private let here = Coordinates(lat: 35.227123, lng: -80.843129)

    @Test func labelPrefersNameThenAddressThenCoordinates() {
        #expect(MyLocationText.label(nil, at: nil) == nil)
        #expect(MyLocationText.label(nil, at: here) == "35.22712, -80.84313")
        var place = MyLocationText.pointPlace(at: here)
        place.address = AttributedValue(value: Address(street1: "100 N Tryon St", locality: "Charlotte"), sourceId: "osm")
        #expect(MyLocationText.label(place, at: here) == "100 N Tryon St, Charlotte")
        place.name = AttributedValue(value: "Bank of America Plaza", sourceId: "osm")
        #expect(MyLocationText.label(place, at: here) == "Bank of America Plaza")
        place.id = "coords/35.2271/-80.8431"
        place.name = AttributedValue(value: "35.2271, -80.8431", sourceId: "geocoding")
        #expect(MyLocationText.label(place, at: here) == "100 N Tryon St, Charlotte")
    }

    @Test func accuracyRoundsAsTheBanner() {
        #expect(MyLocationText.accuracy(12, metric: true)! == ("10", "m"))
        #expect(MyLocationText.accuracy(9, metric: false)! == ("30", "ft"))
        #expect(MyLocationText.accuracy(-1, metric: true) == nil)
    }
}
