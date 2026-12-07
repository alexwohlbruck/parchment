import CoreLocation
import Observation

/// Start / Go to: runs the one permission flow for the steps still undecided, then starts guidance. Never asks for
/// Always; that is 18d's flow.
@Observable
final class GuidanceStarter {
    static let shared = GuidanceStarter()

    enum Prompt: String, Identifiable {
        case explainer, denied, precise
        var id: String { rawValue }
    }

    /// The sheet the flow is showing.
    var prompt: Prompt?

    @ObservationIgnored private let guidance: GuidanceStore
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var explainerAnswer: CheckedContinuation<Bool, Never>?
    private static let explainerSeenKey = "guidance-permission-explainer-seen"

    init(guidance: GuidanceStore = .shared, defaults: UserDefaults = .standard) {
        self.guidance = guidance
        self.defaults = defaults
    }

    var isLocationDenied: Bool { grant == .denied }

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

    /// Free roam from Directions, through the same permission flow.
    @discardableResult
    func roam(_ mode: FreeMode) async -> Bool {
        await start { guidance.startRoam(mode) }
    }

    private func start(_ begin: () -> Void) async -> Bool {
        let location = guidance.location
        for step in GuidancePermissionPlan.steps(grant: grant, precise: location.accuracy == .fullAccuracy,
                                                 explainerSeen: defaults.bool(forKey: Self.explainerSeenKey)) {
            switch step {
            case .explainer:
                defaults.set(true, forKey: Self.explainerSeenKey)
                guard await askExplainer(), grant != .denied else { return false }
            case .requestLocation:
                _ = await location.requestWhenInUse()
            case .requestPrecise:
                guard grant != .denied && grant != .undecided else { continue }
                _ = await location.requestPrecise()
            }
        }
        switch GuidancePermissionPlan.outcome(grant: grant, precise: location.accuracy == .fullAccuracy) {
        case .denied:
            prompt = .denied
            return false
        case .approximate:
            prompt = .precise
            return false
        case .start:
            begin()
            return true
        }
    }

    private func askExplainer() async -> Bool {
        await withCheckedContinuation { continuation in
            explainerAnswer = continuation
            prompt = .explainer
        }
    }

    /// The explainer's Continue, or its dismissal or Open Settings, which cancel Start.
    func answerExplainer(_ proceed: Bool) {
        let answer = explainerAnswer
        explainerAnswer = nil
        if prompt == .explainer { prompt = nil }
        answer?.resume(returning: proceed)
    }
}
