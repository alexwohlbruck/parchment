import CoreLocation
import Observation
import ParchmentKit

/// Guidance's own location updates, apart from the map's puck (`position-source.ts`): every fix at the mode's accuracy,
/// no distance filter, and background updates only while guidance runs.
@Observable
final class GuidanceLocationSource: NSObject, CLLocationManagerDelegate {
    private(set) var authorization: CLAuthorizationStatus
    private(set) var accuracy: CLAccuracyAuthorization
    private(set) var lastFix: CLLocation?
    /// The compass: true heading and its accuracy, degrees.
    @ObservationIgnored private(set) var heading: (degrees: Double, accuracy: Double)?

    @ObservationIgnored var onFix: ((CLLocation) -> Void)?
    @ObservationIgnored var onAuthorizationChange: ((CLAuthorizationStatus) -> Void)?
    @ObservationIgnored private let manager = CLLocationManager()
    @ObservationIgnored private var authorizationWaiters: [CheckedContinuation<CLAuthorizationStatus, Never>] = []

    override init() {
        authorization = manager.authorizationStatus
        accuracy = manager.accuracyAuthorization
        super.init()
        manager.delegate = self
        manager.distanceFilter = kCLDistanceFilterNone
    }

    /// Asks for When In Use and waits for the answer.
    func requestWhenInUse() async -> CLAuthorizationStatus {
        guard manager.authorizationStatus == .notDetermined else { return manager.authorizationStatus }
        return await withCheckedContinuation { continuation in
            authorizationWaiters.append(continuation)
            manager.requestWhenInUseAuthorization()
        }
    }

    /// Asks for precise location for this session when the grant is approximate.
    func requestPrecise() async -> CLAccuracyAuthorization {
        guard manager.accuracyAuthorization == .reducedAccuracy else { return .fullAccuracy }
        _ = try? await manager.requestTemporaryFullAccuracyAuthorization(withPurposeKey: GuidanceBackgroundSession.purposeKey)
        accuracy = manager.accuracyAuthorization
        return accuracy
    }

    /// Starts updates for a travel mode: best-for-navigation and automotive when driving, best and fitness otherwise.
    func start(mode: String) {
        let driving = TravelMode.canonical(mode) == "driving"
        manager.desiredAccuracy = driving ? kCLLocationAccuracyBestForNavigation : kCLLocationAccuracyBest
        manager.activityType = driving ? .automotiveNavigation : .fitness
        manager.pausesLocationUpdatesAutomatically = false
        manager.allowsBackgroundLocationUpdates = true
        manager.showsBackgroundLocationIndicator = true
        manager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() {
            manager.headingFilter = 1
            manager.startUpdatingHeading()
        }
    }

    /// Core Location takes no update interval, so a longer one becomes the distance covered in it.
    func setInterval(ms: Int, speed: Double) {
        let filter = ms > GpsCadence.preciseIntervalMs ? max(10, speed * Double(ms) / 1000) : kCLDistanceFilterNone
        if abs(manager.distanceFilter - filter) > 5 || (filter == kCLDistanceFilterNone) != (manager.distanceFilter == kCLDistanceFilterNone) {
            manager.distanceFilter = filter
        }
    }

    func stop() {
        manager.distanceFilter = kCLDistanceFilterNone
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
        heading = nil
        manager.allowsBackgroundLocationUpdates = false
        manager.pausesLocationUpdatesAutomatically = true
        lastFix = nil
    }

    var allowsBackgroundUpdates: Bool { manager.allowsBackgroundLocationUpdates }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus, accuracy = manager.accuracyAuthorization
        Task { @MainActor in
            self.authorization = status
            self.accuracy = accuracy
            if status != .notDetermined {
                let waiters = self.authorizationWaiters
                self.authorizationWaiters = []
                waiters.forEach { $0.resume(returning: status) }
            }
            self.onAuthorizationChange?(status)
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        Task { @MainActor in
            for location in locations where location.horizontalAccuracy >= 0 {
                self.lastFix = location
                self.onFix?(location)
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        let reading = (degrees: newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading, accuracy: newHeading.headingAccuracy)
        Task { @MainActor in self.heading = reading }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
