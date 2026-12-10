import Foundation
import Observation
import ParchmentKit

/// Where the dashboard sheet rests at launch, the web's `HomeSheetStart`.
nonisolated enum HomeSheetStart: String, CaseIterable, Sendable {
    case search, library
}

/// App-wide choices from the web's `app.store.ts`.
@Observable
final class AppStore {
    static let shared = AppStore()

    private enum Key {
        static let unitSystem = "unit-system"
        static let homeSheetStart = "home-sheet-start"
    }

    var unitSystem: UnitSystem { didSet { defaults.set(unitSystem.rawValue, forKey: Key.unitSystem) } }
    var homeSheetStart: HomeSheetStart { didSet { defaults.set(homeSheetStart.rawValue, forKey: Key.homeSheetStart) } }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard, locale: Locale = .current) {
        self.defaults = defaults
        unitSystem = defaults.string(forKey: Key.unitSystem).flatMap(UnitSystem.init) ?? .device(locale)
        homeSheetStart = defaults.string(forKey: Key.homeSheetStart).flatMap(HomeSheetStart.init) ?? .search
    }
}
