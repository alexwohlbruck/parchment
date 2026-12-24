import CoreLocation
@preconcurrency import MapLibre
import ParchmentKit

/// The map's location source: each Core Location fix passes the `FixGate` before it moves the dot, fixes lost in a
/// tunnel are dead-reckoned, and while driving the dot is snapped to the street it's on (`RoadMatcher`).
final class FilteredLocationManager: NSObject, @preconcurrency MLNLocationManager, @preconcurrency CLLocationManagerDelegate {
    private static let coastAfterSec = 1.5
    private static let rereadMeters = 120.0
    private static let rereadSec = 5.0

    weak var delegate: MLNLocationManagerDelegate?
    /// The drivable streets near a point, from the map's loaded tiles.
    var roads: ((Coordinates) -> [Road])?

    private let manager = CLLocationManager()
    private let gate: FixGate
    private let matcher: RoadMatcher
    private var nearby: [Road] = []
    private var nearbyAt: (place: Coordinates, t: Date)?
    private var lastFix: CLLocation?
    private var coaster: Timer?

    /// `snapSpeed` is the pace above which the dot locks to a street: any driving pace in the car, faster than a cyclist on
    /// the phone. `coastSec` is how long it carries on without fixes.
    init(snapSpeed: Double, coastSec: Double = 90) {
        var gateOptions = FixGateOptions()
        gateOptions.coastSec = coastSec
        gate = FixGate(options: gateOptions)
        var options = RoadMatchOptions()
        options.snapSpeed = snapSpeed
        matcher = RoadMatcher(options: options)
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
    }

    var authorizationStatus: CLAuthorizationStatus { manager.authorizationStatus }
    var headingOrientation: CLDeviceOrientation {
        get { manager.headingOrientation }
        set { manager.headingOrientation = newValue }
    }

    func requestAlwaysAuthorization() { manager.requestAlwaysAuthorization() }
    func requestWhenInUseAuthorization() { manager.requestWhenInUseAuthorization() }

    func startUpdatingLocation() {
        // Where the dot was when updates stopped says nothing about where dead reckoning would have it now.
        gate.reset()
        matcher.reset()
        lastFix = nil
        manager.startUpdatingLocation()
        coaster?.invalidate()
        coaster = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.coast() }
        }
    }

    func stopUpdatingLocation() {
        manager.stopUpdatingLocation()
        coaster?.invalidate()
        coaster = nil
    }

    func startUpdatingHeading() { manager.startUpdatingHeading() }
    func stopUpdatingHeading() { manager.stopUpdatingHeading() }
    func dismissHeadingCalibrationDisplay() { manager.dismissHeadingCalibrationDisplay() }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        for location in locations {
            let t = location.timestamp.timeIntervalSince1970
            let fix = Fix(t: t, position: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude),
                          accuracy: location.horizontalAccuracy, speed: location.speed >= 0 ? location.speed : nil,
                          heading: location.course >= 0 ? location.course : nil)
            guard location.horizontalAccuracy >= 0, gate.push(fix).moved else { continue }
            lastFix = location
            publish(at: t, altitude: location.altitude)
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        delegate?.locationManager(self, didUpdate: newHeading)
    }

    func locationManagerShouldDisplayHeadingCalibration(_ manager: CLLocationManager) -> Bool {
        delegate?.locationManagerShouldDisplayHeadingCalibration(self) ?? false
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        delegate?.locationManager(self, didFailWithError: error)
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        delegate?.locationManagerDidChangeAuthorization(self)
    }

    /// Carries the dot on at the last speed and course once fixes are overdue.
    private func coast() {
        guard let lastFix else { return }
        let now = Date().timeIntervalSince1970
        guard now - lastFix.timestamp.timeIntervalSince1970 >= Self.coastAfterSec else { return }
        publish(at: now, altitude: lastFix.altitude)
    }

    private func publish(at t: Double, altitude: CLLocationDistance) {
        guard let tracked = gate.estimate(t) else { return }
        refreshRoads(near: tracked.position)
        let snap = matcher.match(tracked, roads: nearby)
        if let snap, tracked.estimated { gate.follow(t, position: snap.position, bearing: snap.bearing) }
        let position = snap?.position ?? tracked.position
        let location = CLLocation(coordinate: CLLocationCoordinate2D(latitude: position.lat, longitude: position.lng),
                                  altitude: altitude, horizontalAccuracy: tracked.accuracy, verticalAccuracy: -1,
                                  course: snap?.bearing ?? tracked.heading ?? -1, speed: tracked.speed,
                                  timestamp: Date(timeIntervalSince1970: t))
        delegate?.locationManager(self, didUpdate: [location])
    }

    private func refreshRoads(near at: Coordinates) {
        let now = Date()
        if let last = nearbyAt, Geodesy.distanceMeters(last.place, at) < Self.rereadMeters,
           now.timeIntervalSince(last.t) < Self.rereadSec { return }
        nearbyAt = (at, now)
        nearby = roads?(at) ?? []
    }
}
