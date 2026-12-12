import CoreLocation
import ParchmentKit

/// One fix when a screen needs it (travel times, a route), never a running session. The system asks for permission
/// the first time.
final class WatchLocation: NSObject, CLLocationManagerDelegate {
    static let shared = WatchLocation()

    /// A fix this recent is reused.
    static let maxAge: TimeInterval = 120

    private let manager = CLLocationManager()
    private var waiters: [CheckedContinuation<Coordinates?, Never>] = []

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    /// The watch's own fix, else the phone's last, else nil.
    func here(fallback: Coordinates?) async -> Coordinates? {
        #if DEBUG
        // `-watch-no-location YES`: the simulator's watch can't be granted location, so paired runs use the phone's fix.
        if UserDefaults.standard.bool(forKey: "watch-no-location") { return fallback }
        #endif
        if let location = manager.location, -location.timestamp.timeIntervalSinceNow < Self.maxAge { return Self.coordinates(location) }
        switch manager.authorizationStatus {
        case .denied, .restricted: return fallback
        case .notDetermined: manager.requestWhenInUseAuthorization()
        default: manager.requestLocation()
        }
        return await withCheckedContinuation { waiters.append($0) } ?? fallback
    }

    private func resume(_ coordinates: Coordinates?) {
        let waiting = waiters
        waiters = []
        waiting.forEach { $0.resume(returning: coordinates) }
    }

    private nonisolated static func coordinates(_ location: CLLocation) -> Coordinates {
        Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let coordinates = locations.last.map(Self.coordinates)
        Task { @MainActor in self.resume(coordinates) }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in self.resume(nil) }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor in
            switch status {
            case .authorizedWhenInUse, .authorizedAlways: if !self.waiters.isEmpty { self.manager.requestLocation() }
            case .denied, .restricted: self.resume(nil)
            default: break
            }
        }
    }
}
