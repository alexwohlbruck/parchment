import Foundation
import ParchmentKit
import WidgetKit

/// Keeps the Smart Stack's guidance card in step with the watch's own trip. While the watch uses location, WidgetKit
/// doesn't count these reloads against the widget's budget.
enum GuidanceGlance {
    static let kind = "app.parchment.watch.guidance"
    private static var reloadedAt = Date.distantPast

    static func publish(_ state: WatchGuidanceState?, now: Date = .now) {
        let card = WatchGuidanceGlance.card(state)
        let before = WatchGlancesFile.read().guidance
        guard WatchGuidanceGlance.needsReload(from: before, to: card, lastReload: reloadedAt, now: now) else { return }
        WatchGlancesFile.update { $0.guidance = card }
        reloadedAt = now
        WidgetCenter.shared.reloadTimelines(ofKind: kind)
    }
}
