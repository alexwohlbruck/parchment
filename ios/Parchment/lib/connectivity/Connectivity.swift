import Foundation

/// Port of `lib/connectivity.ts`'s pure half: the status, and the probe's backoff.
nonisolated enum ConnectivityStatus: String, Sendable {
    /// The device has no usable network path.
    case offline
    /// A path exists, but the selected server isn't answering; the probe is running.
    case reconnecting
    case online

    init(pathSatisfied: Bool, serverReachable: Bool) {
        self = !pathSatisfied ? .offline : !serverReachable ? .reconnecting : .online
    }

    var isOffline: Bool { self != .online }
}

nonisolated enum ConnectivityProbe {
    static let timeout: TimeInterval = 5

    /// `min(30 s, 5 s × 2ⁿ)`.
    static func delay(attempt: Int) -> TimeInterval {
        min(30, 5 * pow(2, Double(attempt)))
    }
}
