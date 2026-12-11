import CoreLocation

/// The OS side of guidance in the background: a When In Use service session with the Guidance accuracy purpose and a
/// background activity session, which shows the blue indicator while the app is away. Started only from the guidance
/// store's `start`, while the app is in use, and stopped with guidance.
final class GuidanceBackgroundSession {
    static let shared = GuidanceBackgroundSession()
    static let purposeKey = "Guidance"

    private var service: CLServiceSession?
    private var activity: CLBackgroundActivitySession?

    var isRunning: Bool { activity != nil }

    func start() {
        guard activity == nil else { return }
        service = CLServiceSession(authorization: .whenInUse, fullAccuracyPurposeKey: Self.purposeKey)
        activity = CLBackgroundActivitySession()
    }

    func stop() {
        activity?.invalidate()
        service?.invalidate()
        activity = nil
        service = nil
    }
}
