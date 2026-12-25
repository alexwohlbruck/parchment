import CoreLocation
import Observation
import ParchmentKit

/// A fix a second and the heading at 5°, only while a bearing arrow or Mark location is on screen (31n).
@Observable
final class LiveLocationService: NSObject, CLLocationManagerDelegate {
    static let shared = LiveLocationService()

    struct Fix: Equatable {
        var coordinates: Coordinates
        /// Metres.
        var accuracy: Double
    }

    private(set) var fix: Fix?
    /// Degrees from true north.
    private(set) var heading: Double?

    @ObservationIgnored private let manager = CLLocationManager()
    @ObservationIgnored private var users = 0

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        manager.headingFilter = 5
    }

    /// Each screen calls `start` when it appears and `stop` when it leaves.
    func start() {
        users += 1
        guard users == 1 else { return }
        #if DEBUG
        if LaunchFixture.name != nil { return useFixture() }
        #endif
        if manager.authorizationStatus == .notDetermined { manager.requestWhenInUseAuthorization() }
        manager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() { manager.startUpdatingHeading() }
    }

    func stop() {
        users = max(users - 1, 0)
        guard users == 0 else { return }
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
    }

    #if DEBUG
    private func useFixture() {
        fix = Fix(coordinates: WatchFixture.here, accuracy: 35)
        heading = 210
    }
    #endif

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last, location.horizontalAccuracy >= 0 else { return }
        let fix = Fix(coordinates: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude), accuracy: location.horizontalAccuracy)
        let course = location.course >= 0 ? location.course : nil
        Task { @MainActor in
            self.fix = fix
            if !CLLocationManager.headingAvailable() { self.heading = course }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        guard newHeading.headingAccuracy >= 0 else { return }
        let heading = newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading
        Task { @MainActor in self.heading = heading }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
