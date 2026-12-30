import Foundation
import Observation
import ParchmentKit

/// 31k's one owner at a time, from the watch's side: where Start guides, taking over from a phone that went out of
/// reach, claiming the trip when it comes back, and answering the phone's *Continue here* and End.
@Observable
final class WatchGuide {
    static let shared = WatchGuide()

    /// The phone's guided leg with its geometry, kept for a take-over.
    @ObservationIgnored private(set) var phoneRoute: WatchGuideRoute?
    @ObservationIgnored private var takeOver: Task<Void, Never>?

    private var session: WatchGuidanceSession { .shared }
    private var mirror: GuidanceMirrorStore { .shared }
    private var link: PhoneLink { .shared }

    var current: WatchGuidanceState? {
        WatchGuidanceDisplay.current(local: session.state, mirrored: mirror.state)
    }

    /// Start guides here when no phone is in reach, or when *Guide on* says this watch for the mode.
    func guidesHere(_ mode: String) -> Bool {
        !link.isReachable || WatchGuidanceSettings.shared.guideOn(mode) == .watch
    }

    func start(_ trip: WatchGuidanceSession.Trip, muted: Bool = false, at along: Double? = nil) {
        mirror.clear()
        session.start(trip, muted: muted, at: along)
        BacktrackStore.shared.guidanceStarted(mode: session.mode, retrace: trip.retrace, trailWalk: session.isTrailWalk)
        if link.isReachable { syncOwnership() }
    }

    /// A trip cut short by a relaunch carries on where the watch is now, as the phone resumes its own.
    @discardableResult
    func restore() -> Bool {
        guard !session.isActive, let snapshot = WatchGuidanceSession.resumable() else { return false }
        start(.init(segments: snapshot.segments, destination: snapshot.destination, planId: snapshot.planId, startedAt: snapshot.startedAt),
              muted: snapshot.muted, at: snapshot.distanceAlong)
        return true
    }

    /// End on the watch ends on both.
    func end() {
        let wasGuiding = session.isActive
        session.stop()
        if wasGuiding, link.isReachable { Task { _ = await link.send(.ownership(WatchOwnership(owner: .none))) } }
    }

    func received(_ route: WatchGuideRoute) {
        phoneRoute = route
    }

    func reachabilityChanged(_ reachable: Bool) {
        takeOver?.cancel()
        takeOver = nil
        if reachable {
            syncOwnership()
        } else if mirror.isGuiding {
            takeOver = Task {
                try? await Task.sleep(for: .seconds(WatchGuidancePolicy.takeOverAfter))
                guard !Task.isCancelled else { return }
                takeOverFromPhone()
            }
        }
    }

    private func syncOwnership() {
        guard let trip = session.trip else { return }
        switch WatchGuidancePolicy.ownerWhenLinked(battery: session.battery, retrace: trip.retrace) {
        case .watch: claim()
        case .phone: batteryCritical()
        case .none: break
        }
    }

    /// Below 10 % with the phone in reach, the trip goes to the phone.
    func batteryCritical() {
        guard link.isReachable, session.isActive, session.trip?.retrace != true else { return }
        Task { await handToPhone() }
    }

    /// The phone's side: *Continue here* (`owner: phone`), End on its banner (`owner: none`), or a trip handed over.
    func handle(_ message: WatchMessage) -> WatchReply {
        switch message {
        case .ownership(let ownership):
            switch ownership.owner {
            case .phone:
                Task { await handToPhone() }
            case .none:
                session.stop()
                mirror.clear()
            case .watch:
                break
            }
            return .ok
        case .handoff(let handoff):
            guard let segments = WatchGuideRoutes.segments(handoff.route) else { return .error(.refused) }
            let destination = mirror.destination?.name ?? mirror.state?.destination ?? ""
            mirror.clear()
            session.start(.init(segments: segments, destination: destination, planId: handoff.planId,
                                startedAt: Date(timeIntervalSince1970: Double(handoff.startedAt) / 1000)), muted: handoff.muted)
            return .ok
        default:
            return .error(.failed)
        }
    }

    /// The phone has been gone 30 s while guiding: carry on here on the route it sent, if allowed for the mode.
    private func takeOverFromPhone() {
        guard !link.isReachable, let state = mirror.state, state.active, !state.arrived,
              WatchGuidanceSettings.shared.continuesOnWatch(state.mode),
              let route = phoneRoute, let segments = WatchGuideRoutes.segments(route) else { return }
        mirror.clear()
        session.start(.init(segments: segments, destination: state.destination, planId: route.planId, startedAt: .now), tookOver: true,
                      muted: state.muted)
        WatchDevice.play(.navigationGenericManeuver)
    }

    /// The phone is back, or guidance started here with it in reach. Refused, the watch goes back to mirroring.
    private func claim() {
        Task {
            let reply = await link.send(.ownership(WatchOwnership(owner: .watch, progress: session.progress)))
            if reply == .error(.refused) { session.stop() }
        }
    }

    /// Guidance to the phone; once it accepts, the watch stops and mirrors.
    @discardableResult
    private func handToPhone() async -> Bool {
        guard let handoff = session.handoff, await link.send(.handoff(handoff), timeout: .seconds(15)) == .ok else { return false }
        session.stop()
        return true
    }
}
