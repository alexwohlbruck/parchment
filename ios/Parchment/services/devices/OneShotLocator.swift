import CoreLocation
import CoreMotion
import Foundation

/// One fix for a request, at the accuracy the power rules chose, given up at the timeout with the best fix received.
/// Shared with the Location Push Service Extension.
@MainActor
final class OneShotLocator: NSObject, @preconcurrency CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    private var best: CLLocation?
    private var continuation: CheckedContinuation<CLLocation?, Never>?
    private var target: CLLocationAccuracy = kCLLocationAccuracyHundredMeters

    /// The fix the system already holds.
    static var cached: CLLocation? { CLLocationManager().location }

    func locate(_ accuracy: RequestFix.Accuracy, timeout: TimeInterval) async -> CLLocation? {
        target = accuracy == .high ? kCLLocationAccuracyNearestTenMeters : kCLLocationAccuracyHundredMeters
        manager.delegate = self
        manager.desiredAccuracy = target
        return await withCheckedContinuation { continuation in
            self.continuation = continuation
            manager.requestLocation()
            Task {
                try? await Task.sleep(for: .seconds(timeout))
                finish()
            }
        }
    }

    private func finish() {
        manager.stopUpdatingLocation()
        continuation?.resume(returning: best)
        continuation = nil
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        for location in locations where location.horizontalAccuracy >= 0 {
            if best.map({ location.horizontalAccuracy < $0.horizontalAccuracy }) ?? true { best = location }
        }
        if let best, best.horizontalAccuracy <= target { finish() }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        finish()
    }

    /// Motion over the last 5 min, when motion is authorised: still, moving, or unknown (nil).
    static func motion() async -> (still: Bool, moving: Bool)? {
        guard CMMotionActivityManager.isActivityAvailable(), CMMotionActivityManager.authorizationStatus() == .authorized else { return nil }
        let summary: (Bool, Bool)? = await withCheckedContinuation { continuation in
            CMMotionActivityManager().queryActivityStarting(from: .now.addingTimeInterval(-5 * 60), to: .now, to: .main) { activities, _ in
                guard let last = activities?.last else { return continuation.resume(returning: nil) }
                let moving = last.walking || last.running || last.cycling || last.automotive
                let still = last.stationary && Date.now.timeIntervalSince(last.startDate) >= 3 * 60
                continuation.resume(returning: (still, moving))
            }
        }
        return summary.map { (still: $0.0, moving: $0.1) }
    }
}

extension OneShotLocator {
    /// Steps 2–4 of *The device's answer*: the cache when it will do, else one fix under the budget.
    static func fix(still knownStill: Bool? = nil, ledger: RequestLedger = RequestLedger(), now: Date = .now) async -> CLLocation? {
        let cached = Self.cached.flatMap { $0.horizontalAccuracy >= 0 ? $0 : nil }
        let motion = await motion()
        let context = RequestFix.Context(
            now: now,
            cached: cached.map { .init(at: $0.timestamp, accuracy: $0.horizontalAccuracy, speed: $0.speed >= 0 ? $0.speed : nil) },
            still: knownStill ?? motion?.still ?? false, activityMoving: motion?.moving ?? false,
            saving: ProcessInfo.processInfo.isLowPowerModeEnabled, budget: ledger.budget)
        switch RequestFix.decide(context) {
        case .cached:
            return cached
        case .nothing:
            return nil
        case .locate(let accuracy, let timeout):
            ledger.record(accuracy, at: now)
            if let fresh = await OneShotLocator().locate(accuracy, timeout: timeout) { return fresh }
            return RequestFix.fallback(best: nil, cached: cached?.timestamp, now: .now) == nil ? nil : cached
        }
    }
}
