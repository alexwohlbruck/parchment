import CoreLocation
import CoreMotion
import ParchmentKit
import UIKit

/// `useE2eeLocationBroadcast`'s device half: the sharing `CLLocationManager`, its background tiers, and the broadcast
/// rules. Each send encrypts the latest fix once per recipient; no fix or key is ever logged.
@MainActor
final class LocationBroadcaster: NSObject, @preconcurrency CLLocationManagerDelegate {
    struct Recipient {
        var handle: String
        var encryptionKey: Data
    }

    struct Sender {
        var handle: String
        var signingPrivateKey: Data
    }

    /// Who to send to right now, with their trusted keys.
    var recipients: () async -> [Recipient] = { [] }
    var sender: () -> Sender? = { nil }
    var send: ([LocationShareService.Outgoing]) async throws -> [LocationShareService.BroadcastResult] = { _ in [] }
    /// Authorization fell below Always while running in the background.
    var onAuthorizationChange: () -> Void = {}
    /// The server refused because another device is the primary.
    var onNotPrimary: () -> Void = {}
    /// A broadcast went out; the device's own report rides on it.
    var onSent: (LocationData, _ still: Bool) -> Void = { _, _ in }
    /// The device can be woken for a fix, so a still phone refreshes less (20h *Relaxed cadence*).
    var pushRoute: () -> Bool = { false }
    /// Share arrival (31o): the trip a friend was chosen to hear about.
    var arrival: (String) -> SharedArrival? = { _ in nil }

    private let manager = CLLocationManager()
    private let activity = CMMotionActivityManager()
    private var serviceSession: CLServiceSession?
    private var always = false
    private var isRunning = false
    private var fix: LocationData?
    private var lastTime: Date?
    private var lastPosition: Coordinates?
    private var failures = 0
    private var retryAt: Date?
    private var inFlight = false
    private var heartbeat: Timer?
    private var stillSince: Date?
    private var stillAnchor: Coordinates?
    private var isStill = false
    private var observers: [NSObjectProtocol] = []

    private static let stillAfter: TimeInterval = 3 * 60
    private static let stillRadius = 10.0

    override init() {
        super.init()
        manager.delegate = self
    }

    var running: Bool { isRunning }

    /// With Always, keeps going in the background and relaunches through visits and significant changes.
    func start(always: Bool) {
        guard !isRunning || always != self.always else { return }
        stop()
        isRunning = true
        self.always = always
        serviceSession = always ? CLServiceSession(authorization: .always) : CLServiceSession(authorization: .whenInUse)
        manager.allowsBackgroundLocationUpdates = true
        manager.pausesLocationUpdatesAutomatically = false
        manager.showsBackgroundLocationIndicator = !always
        manager.activityType = .other
        if always {
            manager.startMonitoringSignificantLocationChanges()
            manager.startMonitoringVisits()
        }
        if CMMotionActivityManager.isActivityAvailable(), CMMotionActivityManager.authorizationStatus() == .authorized {
            activity.startActivityUpdates(to: .main) { [weak self] motion in
                guard let self, let motion else { return }
                if motion.stationary, motion.confidence != .low { self.becameStill() } else if !motion.stationary { self.moved() }
            }
        }
        applyTier()
        manager.startUpdatingLocation()
        UIDevice.current.isBatteryMonitoringEnabled = true
        heartbeat = Timer.scheduledTimer(withTimeInterval: FriendLocation.heartbeat, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.beat() }
        }
        for name in [UIApplication.didEnterBackgroundNotification, UIApplication.willEnterForegroundNotification,
                     Notification.Name.NSProcessInfoPowerStateDidChange] {
            observers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.applyTier() }
            })
        }
    }

    func stop() {
        guard isRunning else { return }
        isRunning = false
        manager.stopUpdatingLocation()
        manager.stopMonitoringSignificantLocationChanges()
        manager.stopMonitoringVisits()
        activity.stopActivityUpdates()
        serviceSession?.invalidate()
        serviceSession = nil
        heartbeat?.invalidate()
        heartbeat = nil
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
        observers = []
        fix = nil
        lastTime = nil
        lastPosition = nil
        failures = 0
        retryAt = nil
        stillSince = nil
        isStill = false
    }

    /// After a share changes: send the latest fix to everyone now.
    func broadcastNow() {
        Task { await broadcastNowAndWait() }
    }

    func broadcastNowAndWait() async {
        lastTime = nil
        lastPosition = nil
        if fix != nil { await broadcast() }
    }

    // MARK: Tiers

    /// On screen: best and 3 m. In the background: ten metres while moving, a hundred (no GPS) once still or saving
    /// battery.
    private func applyTier() {
        guard isRunning else { return }
        let background = UIApplication.shared.applicationState == .background
        let saving = ProcessInfo.processInfo.isLowPowerModeEnabled
        if !background {
            manager.desiredAccuracy = kCLLocationAccuracyBest
            manager.distanceFilter = FriendLocation.minBroadcastDistance
        } else if isStill || saving {
            manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
            manager.distanceFilter = pushRoute() ? FriendLocation.relaxedStillDistanceFilter : FriendLocation.stillDistanceFilter
        } else {
            manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
            manager.distanceFilter = Self.stillRadius
        }
    }

    private func becameStill() {
        guard !isStill else { return }
        isStill = true
        applyTier()
    }

    private func moved() {
        stillSince = nil
        guard isStill else { return }
        isStill = false
        applyTier()
    }

    private func trackStillness(_ position: Coordinates, at time: Date) {
        if let anchor = stillAnchor, Geodesy.distanceMeters(anchor, position) < Self.stillRadius {
            if time.timeIntervalSince(stillSince ?? time) >= Self.stillAfter { becameStill() }
            if stillSince == nil { stillSince = time }
        } else {
            stillAnchor = position
            stillSince = time
            moved()
        }
    }

    // MARK: Broadcasting

    private func received(_ location: CLLocation) {
        guard location.horizontalAccuracy >= 0 else { return }
        let next = LocationData(
            lat: location.coordinate.latitude, lng: location.coordinate.longitude, accuracy: location.horizontalAccuracy,
            altitude: location.verticalAccuracy >= 0 ? location.altitude : nil,
            altitudeAccuracy: location.verticalAccuracy >= 0 ? location.verticalAccuracy : nil,
            heading: location.course >= 0 ? location.course : nil, speed: location.speed >= 0 ? location.speed : nil,
            timestamp: (location.timestamp.timeIntervalSince1970 * 1000).rounded()
        )
        fix = next
        trackStillness(next.coordinates, at: location.timestamp)
        if gate(next) { Task { await broadcast() } }
    }

    private func beat() {
        guard let fix, Date.now.timeIntervalSince1970 * 1000 - fix.timestamp <= FriendLocation.maxResendFixAge * 1000 else { return }
        if gate(fix) { Task { await broadcast() } }
    }

    private func gate(_ fix: LocationData) -> Bool {
        isRunning && !inFlight
            && FriendLocation.shouldBroadcast(fix.coordinates, now: .now, retryAt: retryAt, lastTime: lastTime, lastPosition: lastPosition,
                                              pushRoute: pushRoute())
    }

    private func broadcast() async {
        guard let location = fix, !inFlight else { return }
        inFlight = true
        defer { inFlight = false }
        let task = UIApplication.shared.beginBackgroundTask(withName: "location-share")
        defer { if task != .invalid { UIApplication.shared.endBackgroundTask(task) } }
        let targets = await recipients()
        guard !targets.isEmpty else { return mark(location) }
        do {
            try await sendOnce(location, to: targets)
            mark(location)
            failures = 0
            retryAt = nil
            onSent(location, isStill)
        } catch {
            failures += 1
            retryAt = Date.now.addingTimeInterval(FriendLocation.backoff(failures: failures))
        }
    }

    /// One fix to these friends, sealed once each. Answers to a request carry its id. A `not-primary` refusal stops
    /// the broadcaster.
    func sendOnce(_ fix: LocationData, to targets: [Recipient], requestId: String? = nil) async throws {
        guard let sender = sender() else { return }
        var location = fix
        DevicesStore.addBattery(&location)
        let rows: [LocationShareService.Outgoing] = targets.compactMap { target in
            var shared = location
            shared.arrival = arrival(target.handle)
            let plaintext = shared.jsonText
            let sentAt = ISODate.format(.now)
            let binding = FriendShare.Binding(sender: sender.handle, recipient: target.handle, timestamp: sentAt)
            guard let blob = try? FriendShare.encrypt(plaintext, signingPrivateKey: sender.signingPrivateKey,
                                                      recipientEncryptionKey: target.encryptionKey, binding: binding)
            else { return nil }
            return LocationShareService.Outgoing(forFriendHandle: target.handle, encryptedLocation: blob, nonce: sentAt, requestId: requestId)
        }
        guard !rows.isEmpty else { return }
        let results = try await send(rows)
        if results.contains(where: { $0.reason == "not-primary" }) {
            stop()
            onNotPrimary()
        }
    }

    var isStillNow: Bool { isStill }
    var latest: LocationData? { fix }

    private func mark(_ location: LocationData) {
        lastTime = .now
        lastPosition = location.coordinates
    }

    // MARK: CLLocationManagerDelegate

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        if let latest = locations.last { received(latest) }
    }

    func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) {
        moved()
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        onAuthorizationChange()
    }
}
