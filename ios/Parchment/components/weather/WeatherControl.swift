import ParchmentKit
import SwiftUI

/// `WeatherControl.vue`: the temperature at the map's centre, with the air quality under it, on a glass chip.
struct WeatherControl: View {
    @State private var details: Shown?

    private let store = WeatherStore.shared
    private let map = MapStore.shared
    private let settings = MapSettingsStore.shared
    private let app = AppStore.shared

    var body: some View {
        Group {
            if settings.weatherControl == .always, !store.loading, let weather = store.weather {
                chip(weather).transition(.opacity)
            }
        }
        .animation(.smooth, value: store.weather == nil || store.loading)
        .task(id: map.restCount) {
            try? await Task.sleep(for: .milliseconds(500))
            guard !Task.isCancelled, let center = map.engine?.center, let zoom = map.engine?.cameraState?.zoom else { return }
            await store.update(center: center, zoom: zoom)
        }
        .sheet(item: $details) { WeatherDetailsSheet(weather: $0.weather) }
    }

    private var imperial: Bool { app.unitSystem == .imperial }

    private func chip(_ weather: WeatherData) -> some View {
        Button { details = Shown(weather: weather) } label: {
            VStack(spacing: 2) {
                HStack(spacing: 4) {
                    Image(systemName: WeatherGlyph.of(condition: weather.condition, description: weather.conditionDescription,
                                                      icon: weather.conditionIcon).symbol)
                        .symbolRenderingMode(.multicolor)
                        .scaledFont(15, weight: .medium, relativeTo: .subheadline, cap: .xxxLarge)
                    Text(verbatim: WeatherUnits.degrees(weather.temperature, imperial: imperial))
                        .scaledFont(15, weight: .bold, relativeTo: .subheadline, cap: .xxxLarge)
                        .monospacedDigit()
                }
                if let quality = weather.airQuality {
                    HStack(spacing: 3) {
                        Text(LocalizedStringKey(AirQualityLabel.levelKey(quality.severity)))
                            .scaledFont(10, weight: .semibold, relativeTo: .caption2, cap: .xxxLarge)
                            .foregroundStyle(.secondary)
                        Circle().fill(AirQualityColor.of(quality.severity)).frame(width: 6, height: 6)
                    }
                }
            }
            .padding(.horizontal, 4)
            .frame(minWidth: 36, minHeight: 28)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.capsule)
        .controlSize(.large)
        .help(Text(verbatim: label(weather)))
        .accessibilityLabel(Text(verbatim: label(weather)))
    }

    /// The web's tooltip: "overcast clouds, 8°F • Air quality: Good".
    private func label(_ weather: WeatherData) -> String {
        let unit = imperial ? "°F" : "°C"
        let temperature = WeatherUnits.temperature(weather.temperature, imperial: imperial).map(String.init) ?? "–"
        var text = "\(weather.conditionDescription), \(temperature)\(unit)"
        if let quality = weather.airQuality {
            text += " • \(t("weather.airQuality")): \(t(AirQualityLabel.levelKey(quality.severity)))"
        }
        return text
    }
}

/// The reading the sheet opened with; it doesn't change while the sheet is up.
private struct Shown: Identifiable {
    let id = UUID()
    let weather: WeatherData
}

/// The severity scale's colours, green to maroon. A data scale like a transit line's colour, so it ignores the theme.
enum AirQualityColor {
    static func of(_ severity: Int) -> Color {
        switch AirQualityLabel.severity(severity) {
        case 1: .green
        case 2: .yellow
        case 3: .orange
        case 4: .red
        case 5: .purple
        default: Color(red: 0.49, green: 0.05, blue: 0.14)
        }
    }
}

extension WeatherGlyph {
    var symbol: String {
        switch self {
        case .sun: "sun.max.fill"
        case .moon: "moon.stars.fill"
        case .cloud: "cloud.fill"
        case .cloudSun: "cloud.sun.fill"
        case .cloudMoon: "cloud.moon.fill"
        case .rain: "cloud.rain.fill"
        case .sunRain: "cloud.sun.rain.fill"
        case .heavyRain: "cloud.heavyrain.fill"
        case .drizzle: "cloud.drizzle.fill"
        case .sleet: "cloud.sleet.fill"
        case .snow: "cloud.snow.fill"
        case .snowflake: "snowflake"
        case .fog: "cloud.fog.fill"
        case .wind: "wind"
        case .thunderstorm: "cloud.bolt.rain.fill"
        }
    }
}
