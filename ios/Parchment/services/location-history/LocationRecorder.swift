import CoreLocation
import CoreMotion
import ParchmentKit
import UIKit

/// 18d's recorder: stays from `CLVisit`, large moves from significant-change monitoring, and in Places and routes the
/// track between stays from GPS. Everything it keeps goes out through `onPoints`; nothing is logged.
@MainActor
final class LocationRecorder: NSObject, @preconcurrency CLLocationManagerDelegate {
    struct Config: Equatable {
        var mode: RecordingMode
        /// Low Power Mode, Battery saver or a low battery: Places only until it clears.
        var savingBattery: Bool
        var paused: Bool

        var effectiveMode: RecordingMode { savingBattery ? .places : mode }
    }

    /// Kept points, as Overland features with the time they were recorded.
    var onPoints: ([(recordedAt: Date, feature: JSONValue)]) -> Void = { _ in }
    /// A stay began, so the route before it should reach the tracker soon.
    var onStay: () -> Void = {}
    /// Authorization fell short of Always while recording.
    var onLostAlways: () -> Void = {}

    private let manager = CLLocationManager()
    private let activity = CMMotionActivityManager()
    private let deviceId = OverlandFeature.deviceId(DeviceId.get())
    private var config: Config?
    private var serviceSession: CLServiceSession?
    private var backgroundSession: CLBackgroundActivitySession?
    private var lastKept: RecordingFix?
    private var stayCenter: Coordinates?
    private var currentActivity: RecordingActivity = .unknown
    private var stillSince: Date?
    private var fallback = StayDetector()
    private var isRouting = false

    private static let stillAfter: TimeInterval = 3 * 60
    private static let routeStartDistance = 200.0
    private static let stationaryRadius = 50.0

    override init() {
        super.init()
        manager.delegate = self
    }

    var isRunning: Bool { config != nil }

    /// Starts, or applies a new mode, pause or battery state. Call on every launch, background ones included.
    func apply(_ next: Config?) {
        guard next != config else { return }
        stopAll()
        config = next
        guard let next else { return }
        serviceSession = CLServiceSession(authorization: .always)
        manager.allowsBackgroundLocationUpdates = true
        manager.pausesLocationUpdatesAutomatically = false
        manager.showsBackgroundLocationIndicator = false
        manager.startMonitoringSignificantLocationChanges()
        guard !next.paused else { return }
        manager.startMonitoringVisits()
        if CMMotionActivityManager.isActivityAvailable() {
            activity.startActivityUpdates(to: .main) { [weak self] motion in
                guard let self, let motion else { return }
                self.activityChanged(Self.activity(motion))
            }
        }
    }

    private func stopAll() {
        endRoute()
        manager.stopMonitoringVisits()
        manager.stopMonitoringSignificantLocationChanges()
        activity.stopActivityUpdates()
        serviceSession?.invalidate()
        serviceSession = nil
        lastKept = nil
        fallback = StayDetector()
    }

    // MARK: Routes

    private func startRoute() {
        guard let config, !config.paused, config.effectiveMode == .routes, !isRouting else { return }
        isRouting = true
        stillSince = nil
        backgroundSession = CLBackgroundActivitySession()
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.distanceFilter = 5
        manager.activityType = currentActivity == .driving ? .automotiveNavigation : (currentActivity == .unknown ? .other : .fitness)
        manager.startUpdatingLocation()
    }

    private func endRoute() {
        guard isRouting else { return }
        isRouting = false
        manager.stopUpdatingLocation()
        backgroundSession?.invalidate()
        backgroundSession = nil
    }

    private func activityChanged(_ next: RecordingActivity) {
        currentActivity = next
        if isRouting { manager.activityType = next == .driving ? .automotiveNavigation : .fitness }
        if next != .stationary, next != .unknown, stayCenter != nil { startRoute() }
    }

    // MARK: Stays

    private func arrived(_ center: Coordinates, at time: Date) {
        endRoute()
        stayCenter = center
        record(RecordingFix(time: time, lat: center.lat, lng: center.lng, accuracy: 0), motion: .stationary, force: true)
        onStay()
    }

    private func departed(at time: Date) {
        guard let center = stayCenter else { return startRoute() }
        stayCenter = nil
        record(RecordingFix(time: time, lat: center.lat, lng: center.lng, accuracy: 0), motion: .stationary, force: true)
        startRoute()
    }

    // MARK: Points

    private func record(_ fix: RecordingFix, motion: RecordingActivity, force: Bool = false) {
        guard let config, !config.paused else { return }
        if !force {
            guard Thinning.keep(fix, after: lastKept, activity: motion, mode: config.effectiveMode) else { return }
            lastKept = fix
        }
        onPoints([(fix.time, OverlandFeature.encode(fix, motion: motion, battery: Self.battery, deviceId: deviceId))])
    }

    private func handle(_ location: CLLocation) {
        let fix = Self.fix(location)
        guard !Thinning.isStale(fix, now: .now) else { return }
        if !CMMotionActivityManager.isActivityAvailable() || CMMotionActivityManager.authorizationStatus() != .authorized {
            switch fallback.add(fix) {
            case .arrived(let center, let at): return arrived(center, at: at)
            case .departed(_, let at): departed(at: at)
            case nil: break
            }
        }
        record(fix, motion: currentActivity)
        guard isRouting else {
            if let stayCenter, Geodesy.distanceMeters(stayCenter, fix.coordinates) > Self.routeStartDistance { departed(at: fix.time) }
            return
        }
        if location.speed >= 0, location.speed < 0.5 || currentActivity == .stationary {
            let since = stillSince ?? fix.time
            stillSince = since
            if fix.time.timeIntervalSince(since) >= Self.stillAfter { arrived(fix.coordinates, at: since) }
        } else {
            stillSince = nil
        }
    }

    // MARK: CLLocationManagerDelegate

    func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) {
        let center = Coordinates(lat: visit.coordinate.latitude, lng: visit.coordinate.longitude)
        if visit.departureDate != .distantFuture {
            if stayCenter == nil { stayCenter = center }
            departed(at: visit.departureDate)
        } else if visit.arrivalDate != .distantPast {
            arrived(center, at: visit.arrivalDate)
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        for location in locations { handle(location) }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard config != nil, manager.authorizationStatus != .authorizedAlways else { return }
        apply(nil)
        onLostAlways()
    }

    // MARK: Helpers

    private static func fix(_ location: CLLocation) -> RecordingFix {
        RecordingFix(time: location.timestamp, lat: location.coordinate.latitude, lng: location.coordinate.longitude,
                     accuracy: location.horizontalAccuracy,
                     altitude: location.verticalAccuracy >= 0 ? location.altitude : nil,
                     verticalAccuracy: location.verticalAccuracy >= 0 ? location.verticalAccuracy : nil,
                     speed: location.speed >= 0 ? location.speed : nil, course: location.course >= 0 ? location.course : nil)
    }

    private static func activity(_ motion: CMMotionActivity) -> RecordingActivity {
        if motion.automotive { return .driving }
        if motion.cycling { return .cycling }
        if motion.running { return .running }
        if motion.walking { return .walking }
        if motion.stationary { return .stationary }
        return .unknown
    }

    private static var battery: RecordingBattery {
        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        let state: RecordingBattery.State = switch device.batteryState {
        case .charging: .charging
        case .full: .full
        case .unplugged: .unplugged
        default: .unknown
        }
        return RecordingBattery(state: state, level: device.batteryLevel >= 0 ? Double(device.batteryLevel) : nil)
    }
}
