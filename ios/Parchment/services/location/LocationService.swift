import CoreLocation
import Observation
import ParchmentKit

/// The device's position and heading for Directions: when-in-use permission, asked for in context the first time
/// a stop needs the user's location.
@Observable
final class LocationService: NSObject, CLLocationManagerDelegate {
    static let shared = LocationService()

    private(set) var measuredSpeed = MeasuredSpeed()
    private(set) var location: CLLocation?
    /// True heading and its accuracy in degrees, when the compass has one.
    private(set) var heading: (degrees: Double, accuracy: Double)?
    private(set) var authorization: CLAuthorizationStatus

    @ObservationIgnored private let manager = CLLocationManager()

    override init() {
        authorization = manager.authorizationStatus
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
    }

    var isDenied: Bool { authorization == .denied || authorization == .restricted }

    var coordinates: Coordinates? {
        location.map { Coordinates(lat: $0.coordinate.latitude, lng: $0.coordinate.longitude) }
    }

    /// Asks once for permission, then keeps the fix current while the app is open.
    func start() {
        switch manager.authorizationStatus {
        case .notDetermined: manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            manager.startUpdatingLocation()
            if CLLocationManager.headingAvailable() { manager.startUpdatingHeading() }
        default: break
        }
    }

    func stop() {
        measuredSpeed = MeasuredSpeed()
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
    }

    /// Where the traveller is facing: course when moving, else a reliable compass (`start-motion.ts`).
    var startMotion: StartMotion? {
        guard let location else { return nil }
        let sources = HeadingSources(
            course: location.course >= 0 ? location.course : nil,
            speed: location.speed >= 0 ? location.speed : nil,
            compass: heading?.degrees,
            compassAccuracy: heading?.accuracy
        )
        return StartMotion(sources)
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor in
            self.authorization = status
            if status == .authorizedWhenInUse || status == .authorizedAlways { self.start() }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let last = locations.last else { return }
        Task { @MainActor in
            let now = Date().timeIntervalSince1970
            for sample in locations {
                let fix = Fix(t: sample.timestamp.timeIntervalSince1970,
                              position: Coordinates(lat: sample.coordinate.latitude, lng: sample.coordinate.longitude),
                              accuracy: sample.horizontalAccuracy, speed: sample.speed)
                self.measuredSpeed.push(fix, uncertainty: sample.speedAccuracy, now: now)
            }
            self.location = last
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        guard newHeading.headingAccuracy >= 0 else { return }
        let reading = (degrees: newHeading.trueHeading, accuracy: newHeading.headingAccuracy)
        Task { @MainActor in self.heading = reading }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
