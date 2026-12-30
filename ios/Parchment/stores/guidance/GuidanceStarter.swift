import CoreLocation
import Observation
import ParchmentKit

/// Start / Go to: asks the system for what's still undecided, then starts guidance. A denial leaves a small notice
/// where Start was, never a sheet. Never asks for Always; that is 18d's flow.
@Observable
final class GuidanceStarter {
    static let shared = GuidanceStarter()

    enum Blocker: Equatable {
        case denied, precise
    }

    /// Why the last Start couldn't begin, until the next one.
    private(set) var blocker: Blocker?

    /// A Start in one window while guidance runs in another, which asks whether to move it.
    struct Handoff: Identifiable {
        let id = UUID()
        let requester: WindowScope
        let owner: WindowScope
        fileprivate let begin: () -> Void
    }

    private(set) var handoff: Handoff?

    /// The blocker, while it still holds: turning location back on in Settings clears it.
    var activeBlocker: Blocker? {
        switch blocker {
        case .denied: grant == .denied ? .denied : nil
        case .precise: guidance.location.accuracy == .fullAccuracy ? nil : .precise
        case nil: nil
        }
    }

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let windows: WindowRegistry

    init(guidance: GuidanceStore = .shared, windows: WindowRegistry = .shared) {
        self.guidance = guidance
        self.windows = windows
    }

    private var grant: LocationGrant {
        switch guidance.location.authorization {
        case .notDetermined: .undecided
        case .authorizedWhenInUse: .whenInUse
        case .authorizedAlways: .always
        default: .denied
        }
    }

    /// True when guidance started.
    @discardableResult
    func start(trip: TripOption, legIndex: Int) async -> Bool {
        await start { [guidance] in guidance.start(trip: trip, legIndex: legIndex) }
    }

    /// Free roam from Directions, through the same prompts.
    @discardableResult
    func roam(_ mode: FreeMode) async -> Bool {
        await start { [guidance] in guidance.startRoam(mode) }
    }

    private func start(_ begin: @escaping () -> Void) async -> Bool {
        let requester = windows.active
        if windows.guidanceRunsElsewhere(than: requester, isGuiding: guidance.isActive), let owner = windows.guidanceOwner {
            handoff = Handoff(requester: requester, owner: owner, begin: begin)
            return false
        }
        let location = guidance.location
        for step in GuidancePermissionPlan.steps(grant: grant, precise: location.accuracy == .fullAccuracy) {
            switch step {
            case .requestLocation:
                _ = await location.requestWhenInUse()
            case .requestPrecise:
                guard grant != .denied && grant != .undecided else { continue }
                _ = await location.requestPrecise()
            }
        }
        switch GuidancePermissionPlan.outcome(grant: grant, precise: location.accuracy == .fullAccuracy) {
        case .denied:
            blocker = .denied
            return false
        case .approximate:
            blocker = .precise
            return false
        case .start:
            blocker = nil
            windows.claimGuidance(for: requester)
            begin()
            return true
        }
    }

    /// Ends guidance in the window running it and starts this one here.
    func moveHandoff() {
        guard let handoff else { return }
        self.handoff = nil
        if handoff.owner.router.immersive == .guidance { handoff.owner.router.back() }
        windows.claimGuidance(for: handoff.requester)
        handoff.begin()
        handoff.requester.router.push(.guidance)
    }

    /// Leaves guidance where it runs and brings that window forward.
    func showRunning() {
        guard let handoff else { return }
        self.handoff = nil
        if handoff.owner.router.immersive != .guidance { handoff.owner.router.push(.guidance) }
        windows.focus(handoff.owner)
    }

    func dismissHandoff() {
        handoff = nil
    }
}
