import Observation
import SwiftUI

enum ColorSchemePreference: String, CaseIterable, Identifiable {
    case auto, light, dark

    var id: Self { self }

    var label: LocalizedStringKey {
        switch self {
        case .auto: "settings.appearance.appTheme.theme.values.auto"
        case .light: "settings.appearance.appTheme.theme.values.light"
        case .dark: "settings.appearance.appTheme.theme.values.dark"
        }
    }

    var interfaceStyle: UIUserInterfaceStyle {
        switch self {
        case .auto: .unspecified
        case .light: .light
        case .dark: .dark
        }
    }
}

@Observable
final class ThemeStore {
    static let shared = ThemeStore()

    private static let colorSchemeKey = "color-scheme"
    private static let accentColorKey = "app.theme.accentColor"

    var colorScheme: ColorSchemePreference {
        didSet {
            defaults.set(colorScheme.rawValue, forKey: Self.colorSchemeKey)
            apply()
        }
    }

    var accentColor: AccentColor {
        didSet {
            defaults.set(accentColor.rawValue, forKey: Self.accentColorKey)
            apply()
        }
    }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        colorScheme = defaults.string(forKey: Self.colorSchemeKey)
            .flatMap(ColorSchemePreference.init) ?? .auto
        accentColor = AccentColor(stored: defaults.string(forKey: Self.accentColorKey))
    }

    /// Styles whole windows rather than the view tree, so presented sheets follow too.
    func apply() {
        let windows = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
        for window in windows {
            window.overrideUserInterfaceStyle = colorScheme.interfaceStyle
            window.tintColor = accentColor.primaryUIColor
        }
    }
}
