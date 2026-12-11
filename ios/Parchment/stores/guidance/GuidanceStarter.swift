import CoreLocation
import Observation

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

    /// The blocker, while it still holds: turning location back on in Settings clears it.
    var activeBlocker: Blocker? {
        switch blocker {
        case .denied: grant == .denied ? .denied : nil
        case .precise: guidance.location.accuracy == .fullAccuracy ? nil : .precise
        case nil: nil
        }
    }

    @ObservationIgnored private let guidance: GuidanceStore

    init(guidance: GuidanceStore = .shared) {
        self.guidance = guidance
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
        await start { guidance.start(trip: trip, legIndex: legIndex) }
    }

    /// Free roam from Directions, through the same prompts.
    @discardableResult
    func roam(_ mode: FreeMode) async -> Bool {
        await start { guidance.startRoam(mode) }
    }

    private func start(_ begin: () -> Void) async -> Bool {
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
            begin()
            return true
        }
    }
}
