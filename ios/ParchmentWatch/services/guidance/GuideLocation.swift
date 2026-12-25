import CoreLocation
import ParchmentKit

/// Fixes for guidance on the watch (31k): a background location session for the trip, so they keep coming with the
/// wrist down, at the accuracy each mode needs.
final class GuideLocation: NSObject, CLLocationManagerDelegate {
    var onFix: ((Fix) -> Void)?
    var onHeading: ((Double) -> Void)?
    /// The whole reading, height included, for Backtrack (31n).
    var onLocation: ((CLLocation) -> Void)?

    private let manager = CLLocationManager()
    private var session: CLBackgroundActivitySession?

    override init() {
        super.init()
        manager.delegate = self
    }

    var isDenied: Bool { [.denied, .restricted].contains(manager.authorizationStatus) }

    func start(mode: String) {
        if manager.authorizationStatus == .notDetermined { manager.requestWhenInUseAuthorization() }
        configure(mode: mode)
        manager.distanceFilter = kCLDistanceFilterNone
        manager.allowsBackgroundLocationUpdates = true
        session = CLBackgroundActivitySession()
        manager.startUpdatingLocation()
        if CLLocationManager.headingAvailable() { manager.startUpdatingHeading() }
    }

    /// Walking takes 10 m accuracy; by bike, car or transit, the best the watch has.
    func configure(mode: String) {
        manager.desiredAccuracy = TravelMode.canonical(mode) == "walking" ? kCLLocationAccuracyNearestTenMeters : kCLLocationAccuracyBest
        manager.activityType = switch TravelMode.canonical(mode) {
        case "walking", "cycling": .fitness
        case "driving": .automotiveNavigation
        default: .otherNavigation
        }
    }

    /// Core Location takes no update interval, so a longer one becomes the distance covered in it, as on the phone.
    func setInterval(ms: Int, speed: Double) {
        let filter = ms > GpsCadence.preciseIntervalMs ? max(10, speed * Double(ms) / 1000) : kCLDistanceFilterNone
        if abs(manager.distanceFilter - filter) > 5 || (filter == kCLDistanceFilterNone) != (manager.distanceFilter == kCLDistanceFilterNone) {
            manager.distanceFilter = filter
        }
    }

    func stop() {
        manager.stopUpdatingLocation()
        manager.stopUpdatingHeading()
        manager.allowsBackgroundLocationUpdates = false
        session?.invalidate()
        session = nil
    }

    private func receive(_ location: CLLocation) {
        onLocation?(location)
        onFix?(Fix(t: location.timestamp.timeIntervalSince1970, position: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude),
                   accuracy: location.horizontalAccuracy, speed: location.speed >= 0 ? location.speed : nil,
                   heading: location.course >= 0 ? location.course : nil))
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let fixes = locations.filter { $0.horizontalAccuracy >= 0 }
        Task { @MainActor in fixes.forEach(self.receive) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        guard newHeading.headingAccuracy >= 0 else { return }
        let degrees = newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading
        Task { @MainActor in self.onHeading?(degrees) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {}
}
