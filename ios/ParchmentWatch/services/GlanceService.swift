import Foundation
import ParchmentKit
import WidgetKit

/// Writes what the complications show (31g) and reloads them, within WidgetKit's budget.
enum GlanceService {
    enum Kind: String, CaseIterable {
        case leaveBy = "app.parchment.watch.leaveBy"
        case nearby = "app.parchment.watch.nearby"
        case directionsHome = "app.parchment.watch.directionsHome"
    }

    /// Departures change every refresh; their complication counts down by itself, so it reloads at most this often.
    static let nearbyReloadGap: TimeInterval = 5 * 60
    private static var reloadedAt: [Kind: Date] = [:]

    /// `force` reloads at once, for a change the user just made.
    static func update(_ kind: Kind, now: Date = .now, force: Bool = false, _ change: (inout WatchGlances) -> Void) {
        let before = WatchGlancesFile.read()
        WatchGlancesFile.update(change)
        guard WatchGlancesFile.read() != before else { return }
        if !force, kind == .nearby, let last = reloadedAt[kind], now.timeIntervalSince(last) < nearbyReloadGap { return }
        reloadedAt[kind] = now
        WidgetCenter.shared.reloadTimelines(ofKind: kind.rawValue)
    }

    static func wipe() {
        WatchGlancesFile.clear()
        reloadedAt = [:]
        WidgetCenter.shared.reloadAllTimelines()
    }
}
