import ParchmentKit
import SwiftUI

/// `WeatherDetailsDialog.vue`: the conditions now, air quality, the other readings and the sun's times, as grouped rows.
struct WeatherDetailsSheet: View {
    let weather: WeatherData

    @Environment(\.dismiss) private var dismiss
    private let app = AppStore.shared

    private var imperial: Bool { app.unitSystem == .imperial }

    var body: some View {
        NavigationStack {
            List {
                Group {
                    Section { now }
                    if let quality = weather.airQuality { Section { airQuality(quality) } }
                    let readings = readings
                    if !readings.isEmpty {
                        Section {
                            ForEach(readings, id: \.title) { reading in
                                LabeledContent {
                                    Text(verbatim: reading.value).monospacedDigit()
                                } label: {
                                    Label(LocalizedStringKey(reading.title), systemImage: reading.symbol)
                                }
                            }
                        }
                    }
                    let sun = sunTimes
                    if !sun.isEmpty {
                        Section {
                            ForEach(sun, id: \.title) { time in
                                LabeledContent {
                                    Text(time.date, style: .time)
                                } label: {
                                    Label(LocalizedStringKey(time.title), systemImage: time.symbol)
                                }
                            }
                        }
                    }
                }
                .platterRows()
            }
            .listStyle(.insetGrouped)
            .groupedList()
            .listSectionSpacing(.compact)
            .navigationTitle(weather.locationName.flatMap(\.nilIfEmpty) ?? t("weather.title"))
            .navigationSubtitle(Text("weather.subtitle"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                CloseItem { dismiss() }
            }
        }
        .sheetDetents([.medium, .large])
    }

    private var now: some View {
        HStack(alignment: .center, spacing: 16) {
            Image(systemName: glyph.symbol)
                .symbolRenderingMode(.hierarchical)
                .foregroundStyle(Theme.primary)
                .font(.system(size: 44))
                .frame(width: 56)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: WeatherUnits.degrees(weather.temperature, imperial: imperial))
                    .font(.system(.largeTitle, design: .rounded, weight: .semibold))
                    .monospacedDigit()
                Text(verbatim: weather.conditionDescription.localizedCapitalized)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(.secondary)
                if let high = WeatherUnits.temperature(weather.temperatureMax, imperial: imperial),
                   let low = WeatherUnits.temperature(weather.temperatureMin, imperial: imperial) {
                    Text(verbatim: "H: \(high)°  L: \(low)°")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                }
            }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    private func airQuality(_ quality: WeatherData.AirQuality) -> some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Label("weather.airQuality", systemImage: "aqi.medium")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                Text(LocalizedStringKey(AirQualityLabel.categoryKey(quality) { Localized.string($0) != nil }))
                    .font(.title3.weight(.semibold))
                Text(verbatim: [
                    String(Int(quality.index.rounded())),
                    t("weather.aqi.standards.\(quality.standard)"),
                    "\(t("weather.aqi.dominant")): \(t("weather.aqi.pollutants.\(quality.dominant)"))",
                ].joined(separator: " · "))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                Text(verbatim: quality.stationName.map { "OpenAQ · \($0)" } ?? "OpenAQ")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
            Spacer(minLength: 8)
            Circle().fill(AirQualityColor.of(quality.severity)).frame(width: 10, height: 10)
        }
        .accessibilityElement(children: .combine)
    }

    private var glyph: WeatherGlyph {
        WeatherGlyph.of(condition: weather.condition, description: weather.conditionDescription, icon: weather.conditionIcon)
    }

    private struct Reading {
        var title: String
        var symbol: String
        var value: String
    }

    /// The web leaves out a reading that's missing or zero; cloudiness shows at zero.
    private var readings: [Reading] {
        func present(_ value: Double?) -> Double? { value.flatMap { $0 == 0 ? nil : $0 } }
        let unit = imperial ? "°F" : "°C"
        var rows: [Reading] = []
        if let feels = WeatherUnits.temperature(present(weather.temperatureFeelsLike), imperial: imperial) {
            rows.append(Reading(title: "weather.feelsLike", symbol: "thermometer.medium", value: "\(feels)\(unit)"))
        }
        if let humidity = present(weather.humidity) {
            rows.append(Reading(title: "weather.humidity", symbol: "humidity", value: "\(Int(humidity.rounded()))%"))
        }
        if let wind = present(weather.windSpeed) {
            let speed = "\(WeatherUnits.windSpeed(wind, imperial: imperial)) \(t("guidance.units.\(imperial ? "mph" : "kmh")"))"
            let direction = present(weather.windDirection).map { " \(WeatherUnits.compassPoint($0))" } ?? ""
            rows.append(Reading(title: "weather.wind", symbol: "wind", value: speed + direction))
        }
        if let visibility = present(weather.visibility) {
            let value = "\(WeatherUnits.visibility(visibility, imperial: imperial)) \(t("guidance.units.\(imperial ? "mi" : "km")"))"
            rows.append(Reading(title: "weather.visibility", symbol: "eye", value: value))
        }
        if let pressure = present(weather.pressure) {
            rows.append(Reading(title: "weather.pressure", symbol: "gauge.with.dots.needle.50percent", value: "\(Int(pressure.rounded())) hPa"))
        }
        if let cloudiness = weather.cloudiness {
            rows.append(Reading(title: "weather.cloudiness", symbol: "cloud", value: "\(Int(cloudiness.rounded()))%"))
        }
        return rows
    }

    private struct SunTime {
        var title: String
        var symbol: String
        var date: Date
    }

    private var sunTimes: [SunTime] {
        [("weather.sunrise", "sunrise", weather.sunrise), ("weather.sunset", "sunset", weather.sunset)].compactMap { title, symbol, value in
            value.flatMap { try? Date($0, strategy: .iso8601) }.map { SunTime(title: title, symbol: symbol, date: $0) }
        }
    }
}
