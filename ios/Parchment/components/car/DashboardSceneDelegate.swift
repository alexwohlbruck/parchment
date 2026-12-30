import CarPlay
import UIKit

/// The CarPlay Dashboard (14h-c): a small map following the puck, and Home and Work as shortcuts with their drive times
/// while not guiding. CarPlay hides the shortcuts during guidance and shows the maneuver from `CarGuidance` instead.
final class DashboardSceneDelegate: UIResponder, CPTemplateApplicationDashboardSceneDelegate {
    private var map: CarMapController?
    private var scene: CPTemplateApplicationDashboardScene?
    private var controller: CPDashboardController?
    private var refreshing: Task<Void, Never>?
    private var driveTimes: [String: Double] = [:]

    func templateApplicationDashboardScene(_ scene: CPTemplateApplicationDashboardScene,
                                           didConnect dashboardController: CPDashboardController, to window: UIWindow) {
        self.scene = scene
        controller = dashboardController
        let map = CarMapController(dark: window.traitCollection.userInterfaceStyle != .light, role: .dashboard)
        window.rootViewController = map
        self.map = map
        observeFrequents()
    }

    func templateApplicationDashboardScene(_ scene: CPTemplateApplicationDashboardScene,
                                           didDisconnect dashboardController: CPDashboardController, from window: UIWindow) {
        refreshing?.cancel()
        refreshing = nil
        map?.tearDown()
        map = nil
        controller = nil
        self.scene = nil
        window.rootViewController = nil
    }

    private var frequents: [CarPlace] { CarPlaces.frequents(BookmarksStore.shared.bookmarks) }

    private func observeFrequents() {
        guard controller != nil else { return }
        withObservationTracking {
            showShortcuts(frequents)
        } onChange: { [weak self] in
            Task { @MainActor in self?.observeFrequents() }
        }
        refreshDriveTimes()
    }

    /// Drive times refill as the planner's 5 min cache lapses while the Dashboard is up, and sooner while one is
    /// missing, as before the first location fix.
    private func refreshDriveTimes() {
        refreshing?.cancel()
        refreshing = Task { [weak self] in
            while !Task.isCancelled {
                guard let places = self?.frequents.prefix(CarDashboard.maxShortcuts) else { return }
                var missing = false
                for place in places {
                    guard let seconds = await CarPlanner.shared.driveTime(to: place) else {
                        missing = true
                        continue
                    }
                    self?.driveTimes[place.id] = seconds
                }
                if let self { self.showShortcuts(self.frequents) }
                try? await Task.sleep(for: .seconds(missing ? Self.retryAfter : CarPlanner.driveTimeTTL))
            }
        }
    }

    private static let retryAfter: TimeInterval = 15

    private func showShortcuts(_ frequents: [CarPlace]) {
        let shortcuts = CarDashboard.shortcuts(frequents, driveTimes: driveTimes)
        // CarPlay's Dashboard aborts on an empty list; with no frequents it keeps its own.
        guard !shortcuts.isEmpty else { return }
        controller?.shortcutButtons = shortcuts.map { shortcut in
            let image = UIImage(systemName: shortcut.symbol, withConfiguration: UIImage.SymbolConfiguration(pointSize: 22, weight: .semibold))
            return CPDashboardButton(titleVariants: [shortcut.place.title], subtitleVariants: shortcut.subtitle.map { [$0] } ?? [],
                                     image: image ?? UIImage()) { [weak self] _ in self?.open(shortcut.place) }
        }
    }

    /// Brings the CarPlay app to the front on the place's route preview.
    private func open(_ place: CarPlace) {
        CarStore.shared.requestPreview(place)
        scene?.open(CarStore.link, options: nil, completionHandler: nil)
    }
}
