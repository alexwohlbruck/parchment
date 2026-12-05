import Observation
import UIKit

enum ColorSchemePreference: String, CaseIterable, Identifiable {
    case auto, light, dark

    var id: Self { self }

    var label: String {
        switch self {
        case .auto: "Match device"
        case .light: "Light"
        case .dark: "Dark"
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

    var colorScheme: ColorSchemePreference {
        didSet {
            defaults.set(colorScheme.rawValue, forKey: Self.colorSchemeKey)
            apply()
        }
    }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        colorScheme = defaults.string(forKey: Self.colorSchemeKey)
            .flatMap(ColorSchemePreference.init) ?? .auto
    }

    /// Styles whole windows rather than the view tree, so presented sheets follow too.
    func apply() {
        let windows = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
        for window in windows {
            window.overrideUserInterfaceStyle = colorScheme.interfaceStyle
            window.tintColor = Theme.primaryUIColor
        }
    }
}
