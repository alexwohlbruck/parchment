import Foundation
import Observation
import ParchmentKit

/// Leave by on the watch (31d): 23i's logic against the phone's context. Feeds the home rows, the complications and,
/// when the user turned it on, a reminder five minutes before leaving.
@Observable
final class LeaveByStore {
    static let shared = LeaveByStore()

    private(set) var leave: WatchGlances.Leave?
    @ObservationIgnored private var nextRefresh = Date.distantPast
    @ObservationIgnored private var task: Task<Void, Never>?

    init() {
        leave = WatchGlancesFile.read().leave
    }

    /// When to leave for this place, if Leave by has a plan for it.
    func leave(for placeId: String) -> Date? {
        leave?.destination.id == placeId ? leave?.plan.leave : nil
    }

    func refresh(_ context: WatchContext, api: ApiClient, now: Date = .now) {
        guard task == nil, now >= nextRefresh else { return }
        #if DEBUG
        if LaunchFixture.name != nil { return useFixture(context, now: now) }
        #endif
        task = Task {
            defer { task = nil }
            guard let here = await WatchLocation.shared.here(fallback: context.phoneLocation),
                  let destination = WatchLeaveBy.ranked(context, here: here, now: now).first else { return }
            let mode = context.tripMemory.mode(to: destination.coordinates) ?? context.settings.mode ?? "driving"
            guard let plans = try? await LeavePlanService.plans(from: here, to: destination, mode: mode, api: api) else { return }
            let plan = WatchLeaveBy.current(plans, arriveBy: destination.arriveBy, now: now)
            nextRefresh = LeaveByReload.next(after: now, leave: plan?.leave)
            await receive(plan.map { WatchGlances.Leave(destination: destination, plan: $0) }, context: context, now: now)
        }
    }

    private func receive(_ leave: WatchGlances.Leave?, context: WatchContext, now: Date) async {
        self.leave = leave
        GlanceService.update(.leaveBy, now: now) { $0.leave = leave }
        if let leave { await WatchNotifications.leaveBy(leave, enabled: context.settings.leaveBy, now: now) }
    }

    func wipe() {
        task?.cancel()
        task = nil
        leave = nil
        nextRefresh = .distantPast
    }

    #if DEBUG
    private func useFixture(_ context: WatchContext, now: Date) {
        guard let home = context.frequents.first(where: { $0.kind == .home }) else { return }
        let destination = LeaveByDestination(id: home.id, kind: .home, name: home.name, coordinates: home.coordinates, path: home.path)
        let plan = WatchFixture.route(to: WatchDestination(name: home.name, coordinates: home.coordinates), mode: "transit", now: now).plan
        leave = WatchGlances.Leave(destination: destination, plan: plan)
        GlanceService.update(.leaveBy, now: now) { $0.leave = self.leave }
    }
    #endif
}
