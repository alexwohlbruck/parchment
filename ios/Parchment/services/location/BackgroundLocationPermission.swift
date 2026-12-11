import CoreLocation
import CoreMotion
import UIKit

/// 18d's one background location flow, shared by recording and friends' sharing (20e). It runs only when the user
/// turns one of them on, goes straight to the system's prompt, and reports what's still missing for the caller to
/// show inline.
@MainActor
final class BackgroundLocationPermission: NSObject, @preconcurrency CLLocationManagerDelegate {
    static let shared = BackgroundLocationPermission()

    enum Outcome: Equatable {
        case granted
        /// Always is refused or was decided before; only Settings can change it.
        case needsAlways
        case needsPrecise
        case denied
    }

    private static let alwaysAskedKey = "background-location-always-asked"

    private let manager = CLLocationManager()
    private let defaults: UserDefaults
    private var waiting: CheckedContinuation<Void, Never>?

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        super.init()
        manager.delegate = self
    }

    var authorization: BackgroundLocationSteps.Authorization {
        switch manager.authorizationStatus {
        case .notDetermined: .notDetermined
        case .authorizedAlways: .always
        case .authorizedWhenInUse: .whenInUse
        default: .denied
        }
    }

    var isPrecise: Bool { manager.accuracyAuthorization == .fullAccuracy }

    private var motion: BackgroundLocationSteps.Motion {
        switch CMMotionActivityManager.authorizationStatus() {
        case .notDetermined: .notDetermined
        case .authorized: .allowed
        default: .denied
        }
    }

    func request(_ reason: BackgroundLocationSteps.Reason) async -> Outcome {
        while true {
            let step = BackgroundLocationSteps.next(authorization, alwaysAsked: defaults.bool(forKey: Self.alwaysAskedKey),
                                                    precise: isPrecise, motion: motion, reason: reason)
            switch step {
            case .requestAlways:
                defaults.set(true, forKey: Self.alwaysAskedKey)
                await askAlways()
                // "Keep Only While Using" leaves the status as it was; the loop then lands on `.settings`.
            case .settings: return authorization == .denied ? .denied : .needsAlways
            case .precise: return .needsPrecise
            case .motion:
                await askMotion()
                return .granted
            case .done: return .granted
            }
        }
    }

    func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }

    private func askAlways() async {
        let before = manager.authorizationStatus
        await withCheckedContinuation { continuation in
            waiting = continuation
            manager.requestAlwaysAuthorization()
            // The prompt may not change the status at all; coming back to the app ends the wait too.
            Task {
                for await _ in NotificationCenter.default.notifications(named: UIApplication.didBecomeActiveNotification) {
                    try? await Task.sleep(for: .milliseconds(300))
                    if manager.authorizationStatus == before { finishWaiting() }
                    break
                }
            }
        }
    }

    private func askMotion() async {
        let activity = CMMotionActivityManager()
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            activity.queryActivityStarting(from: .now.addingTimeInterval(-60), to: .now, to: .main) { _, _ in continuation.resume() }
        }
    }

    private func finishWaiting() {
        waiting?.resume()
        waiting = nil
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard manager.authorizationStatus != .notDetermined else { return }
        finishWaiting()
    }
}
