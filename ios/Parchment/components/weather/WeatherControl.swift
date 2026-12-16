import ParchmentKit
import SwiftUI

/// `WeatherControl.vue`: the temperature at the map's centre, with the air quality under it, on a glass chip.
struct WeatherControl: View {
    /// In the Mac window's toolbar, which draws its own glass and sizes the item.
    var inToolbar = false
    @State private var details: Shown?
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale

    private let store = WeatherStore.shared
    private let settings = MapSettingsStore.shared
    private let app = AppStore.shared

    var body: some View {
        // A ZStack, unlike a Group, stays in the hierarchy without a reading, so the sheet can present from it.
        ZStack {
            if settings.weatherControl == .always, !store.loading, let weather = store.weather {
                if inToolbar { toolbarItem(weather) } else { chip(weather).padding(.bottom, 8).transition(.opacity) }
            }
        }
        .animation(.smooth, value: store.weather == nil || store.loading)
        .onChange(of: store.weather) { _, weather in
            #if DEBUG
            if LaunchOptions.weatherDetails, let weather, !LaunchOptions.consumed("weather-details") { details = Shown(weather: weather) }
            #endif
        }
        .sheet(item: $details) { WeatherDetailsSheet(weather: $0.weather) }
    }

    private var imperial: Bool { app.unitSystem == .imperial }

    /// The condition in colour beside the temperature, the air quality under it, on the map controls' glass and height.
    private func chip(_ weather: WeatherData) -> some View {
        Button { details = Shown(weather: weather) } label: {
            HStack(spacing: 6) {
                Image(systemName: WeatherGlyph.of(condition: weather.condition, description: weather.conditionDescription,
                                                  icon: weather.conditionIcon).symbol)
                    .symbolRenderingMode(.multicolor)
                    .scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: WeatherUnits.degrees(weather.temperature, imperial: imperial))
                        .scaledFont(15, weight: .semibold, relativeTo: .subheadline, cap: .xxxLarge)
                        .monospacedDigit()
                    if let quality = weather.airQuality {
                        HStack(spacing: 3) {
                            Circle().fill(AirQualityColor.of(quality.severity)).frame(width: 5, height: 5)
                            Text(LocalizedStringKey(AirQualityLabel.levelKey(quality.severity)))
                                .scaledFont(10, weight: .medium, relativeTo: .caption2, cap: .xxxLarge)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .foregroundStyle(.primary)
            .padding(.leading, 10)
            .padding(.trailing, 14)
            .frame(minHeight: MapControlMetrics.size)
            .contentShape(.capsule)
        }
        .buttonStyle(.plain)
        .glassEffect(.regular.interactive(), in: .capsule)
        .hoverEffect(.highlight)
        .help(Text(verbatim: label(weather)))
        .accessibilityLabel(Text(verbatim: label(weather)))
    }

    /// The Mac toolbar draws a button's symbol in one colour and drops a custom label, so the full-colour symbol and the
    /// temperature are drawn to an image first, as the account button draws its photo. The air quality stays in the tooltip.
    private func toolbarItem(_ weather: WeatherData) -> some View {
        Button { details = Shown(weather: weather) } label: {
            if let image = toolbarImage(weather) {
                Image(uiImage: image)
            } else {
                Text(verbatim: WeatherUnits.degrees(weather.temperature, imperial: imperial))
            }
        }
        .tint(nil)
        .help(Text(verbatim: label(weather)))
        .accessibilityLabel(Text(verbatim: label(weather)))
    }

    private func toolbarImage(_ weather: WeatherData) -> UIImage? {
        let content = HStack(spacing: 5) {
            Image(systemName: symbol(weather))
                .symbolRenderingMode(.multicolor)
                .font(.system(size: 16, weight: .medium))
            Text(verbatim: WeatherUnits.degrees(weather.temperature, imperial: imperial))
                .font(.system(size: 15, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(colorScheme == .dark ? Color.white : Color.black)
        }
        .environment(\.colorScheme, colorScheme)
        let renderer = ImageRenderer(content: content)
        renderer.scale = displayScale
        return renderer.uiImage?.withRenderingMode(.alwaysOriginal)
    }

    private func symbol(_ weather: WeatherData) -> String {
        WeatherGlyph.of(condition: weather.condition, description: weather.conditionDescription, icon: weather.conditionIcon).symbol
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

/// Keeps the reading current as the camera comes to rest, on a view that's always there (the chip often isn't).
struct WeatherRefreshing: ViewModifier {
    private let store = WeatherStore.shared
    @Environment(MapStore.self) private var map

    func body(content: Content) -> some View {
        content.task(id: map.restCount) {
            try? await Task.sleep(for: .milliseconds(500))
            // The launch camera doesn't come to rest through a gesture, so the first run waits for the map.
            while !Task.isCancelled, map.engine?.cameraState == nil { try? await Task.sleep(for: .milliseconds(250)) }
            guard !Task.isCancelled, let center = map.engine?.center, let zoom = map.engine?.cameraState?.zoom else { return }
            await store.update(center: center, zoom: zoom)
        }
    }
}

extension View {
    func refreshesWeather() -> some View { modifier(WeatherRefreshing()) }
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
