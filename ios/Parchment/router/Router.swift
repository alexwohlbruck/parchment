import Foundation
import Observation

@Observable
final class Router {
    static let shared = Router()

    private(set) var route: AppRoute = .map
    var settingsPath: [AppRoute] = []

    init() {
        #if DEBUG
        if let launchRoute = UserDefaults.standard.string(forKey: "route").flatMap(AppRoute.init) {
            push(launchRoute)
        }
        #endif
    }

    func push(_ next: AppRoute) {
        if next.isSettingsPage {
            route = .settings
            settingsPath = [next]
        } else {
            route = next
            settingsPath = []
        }
    }

    func dismiss() {
        route = .map
        settingsPath = []
    }
}
