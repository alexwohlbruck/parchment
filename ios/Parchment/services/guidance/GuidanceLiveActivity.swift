#if !targetEnvironment(macCatalyst)
import ActivityKit
#endif
import Foundation
import ParchmentKit

#if !targetEnvironment(macCatalyst)
/// Requests, updates and ends guidance's Live Activity, updated locally: only when what it shows changes, at most once
/// a second, and at least every 60 s with a stale date 2 minutes on.
final class GuidanceLiveActivity {
    private var activity: Activity<GuidanceActivityAttributes>?
    private var shown: GuidanceActivityAttributes.ContentState?
    private var shownAt = Date.distantPast

    static let minGap: TimeInterval = 1
    static let refresh: TimeInterval = 60
    static let staleAfter: TimeInterval = 120
    static let arrivedDismissal: TimeInterval = 120

    var id: String? { activity?.id }

    func start(destination: String, mode: String) {
        endOrphans()
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
        let state = GuidanceActivityAttributes.ContentState(status: .navigating, maneuver: ManeuverKind.straight.rawValue, distance: "",
                                                            headline: t("guidance.waitingForLocation"), arrival: .now, remaining: "", muted: false)
        activity = try? Activity.request(attributes: GuidanceActivityAttributes(destination: destination, mode: mode),
                                         content: ActivityContent(state: state, staleDate: .now.addingTimeInterval(Self.staleAfter)))
        shown = state
        shownAt = .now
    }

    func update(_ state: GuidanceActivityAttributes.ContentState) {
        guard let activity else { return }
        let elapsed = Date.now.timeIntervalSince(shownAt)
        guard (state != shown && elapsed >= Self.minGap) || elapsed >= Self.refresh else { return }
        shown = state
        shownAt = .now
        Task { await activity.update(ActivityContent(state: state, staleDate: .now.addingTimeInterval(Self.staleAfter))) }
    }

    /// A time-sensitive alert on the lock screen, for a prompt the rider mustn't miss (the get-off).
    func alert(_ text: String) {
        guard let activity, let state = shown, !text.isEmpty else { return }
        let alert = AlertConfiguration(title: LocalizedStringResource(String.LocalizationValue(text)), body: "", sound: .default)
        Task { await activity.update(ActivityContent(state: state, staleDate: .now.addingTimeInterval(Self.staleAfter)), alertConfiguration: alert) }
    }

    /// Ends at once on End; after a final arrival it stays a while showing Arrived.
    func end(immediately: Bool) {
        guard let activity else { return }
        let state = shown
        self.activity = nil
        Task {
            await activity.end(state.map { ActivityContent(state: $0, staleDate: nil) },
                               dismissalPolicy: immediately ? .immediate : .after(.now.addingTimeInterval(Self.arrivedDismissal)))
        }
    }

    /// Activities left by a session that no longer runs, such as one cut short by a force quit.
    func endOrphans() {
        for orphan in Activity<GuidanceActivityAttributes>.activities where orphan.id != activity?.id {
            Task { await orphan.end(nil, dismissalPolicy: .immediate) }
        }
    }
}
#else
/// The Mac has no Live Activities.
final class GuidanceLiveActivity {
    var id: String? { nil }
    func start(destination: String, mode: String) {}
    func update(_ state: GuidanceActivityAttributes.ContentState) {}
    func alert(_ text: String) {}
    func end(immediately: Bool) {}
    func endOrphans() {}
}
#endif

extension GuidanceText {
    /// The banner's road, or the premium instruction's title when there is one.
    nonisolated static func nextRoad(_ route: NavRoute, _ next: NavStep, s: Double, rich: RichInstruction?, destination: String?) -> String? {
        guard let rich, next.instruction.kind != .arrive else { return nextRoad(route, next, s: s, destination: destination) }
        return InstructionText.bannerTitle(rich)
    }
}
