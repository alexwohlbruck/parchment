import CoreLocation
import Foundation
import Observation
import ParchmentKit
import UIKit

/// `devices.store.ts` plus this device's own half: registering, choosing the primary and sending its sealed reports
/// (20h-a). The list is opened with the seed; nothing here is logged.
@Observable
final class DevicesStore: AccountScoped {
    static let shared = DevicesStore()

    private(set) var devices: [DeviceView] = []
    private(set) var push = DevicesService.Listing.Push(ios: false, android: false)
    private(set) var loaded = false
    /// Devices with a locate in flight, until their report lands or 20 s pass.
    private(set) var locating: [String: RequestAnswer] = [:]
    /// From registration or the list; nil until the server has said.
    private(set) var primaryDeviceId: String?
    private(set) var primaryKnown = false
    /// This device holds the `locate` capability with a working push route.
    private(set) var hasPushRoute = false
    private(set) var isSwitching = false
    /// The Devices tab is open, so every device is on the map.
    var listOpen = false
    /// The device whose page is open, drawn even with the Friends layer off.
    var openDeviceId: String?

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private var lastReportAt: Date?
    @ObservationIgnored private var lastNonce: String?
    @ObservationIgnored private var registeredWithInfo = false
    @ObservationIgnored private let service: DevicesService
    @ObservationIgnored private let identity: IdentityStore
    @ObservationIgnored private let scope: AccountScope
    @ObservationIgnored let currentId: String

    init(service: DevicesService = DevicesService(), identity: IdentityStore = .shared, scope: AccountScope = .shared,
         currentId: String = DeviceId.get()) {
        self.service = service
        self.identity = identity
        self.scope = scope
        self.currentId = currentId
    }

    var sorted: [DeviceView] { Devices.sorted(devices) }
    var current: DeviceView? { devices.first(where: \.isCurrent) }
    var primary: DeviceView? { devices.first(where: \.isPrimary) }
    /// Unknown counts as primary, so a cold start broadcasts until the server says otherwise.
    var isThisPrimary: Bool { !primaryKnown || primaryDeviceId == currentId }

    func device(_ id: String) -> DeviceView? { devices.first { $0.id == id } }

    // MARK: Lifecycle

    func open(_ account: AccountSession) async {
        self.account = account
        #if DEBUG
        if LaunchOptions.friendsFixture { return installFixture() }
        #endif
        await register()
        await identity.initialized()
        guard scope.isCurrent(account) else { return }
        if identity.readableSeed != nil, !registeredWithInfo { await register() }
        await load()
        await PushRegistration.shared.refresh()
    }

    func close() {
        account = nil
        devices = []
        push = .init(ios: false, android: false)
        loaded = false
        locating = [:]
        listOpen = false
        openDeviceId = nil
        primaryDeviceId = nil
        primaryKnown = false
        hasPushRoute = false
        lastReportAt = nil
        lastNonce = nil
        registeredWithInfo = false
        #if DEBUG
        if LaunchOptions.friendsFixture { installFixture() }
        #endif
    }

    /// `POST /devices`: on launch, and again once the identity is set up or restored so the name can be sealed.
    func register() async {
        guard let account else { return }
        let info = Self.localInfo()
        let sealed = identity.readableSeed.flatMap {
            try? DeviceEncryption.sealInfo(info, seed: $0, userId: account.userId, deviceId: currentId)
        }
        let registration = DevicesService.Registration(
            deviceId: currentId, platform: .ios, formFactor: Self.formFactor, appVersion: AppInfo.version,
            osVersion: UIDevice.current.systemVersion, encryptedInfo: sealed)
        guard let registered = try? await service.register(registration, server: account.server), scope.isCurrent(account) else { return }
        registeredWithInfo = sealed != nil
        setPrimary(registered.primaryDeviceId)
        upsert(registered.device)
    }

    func identityReady() {
        guard account != nil, !registeredWithInfo else { return }
        Task {
            await register()
            reportNow()
        }
    }

    func load() async {
        #if DEBUG
        if LaunchOptions.friendsFixture { return }
        #endif
        guard let account, let listing = try? await service.list(), scope.isCurrent(account) else { return }
        devices = listing.devices.map(open)
        push = listing.push
        setPrimary(listing.primaryDeviceId)
        loaded = true
    }

    /// Before sign-out: the row and its push tokens go, so friends stop being sent this device.
    func signOut(server: URL) async {
        try? await service.removeCurrent(server: server)
    }

    // MARK: Actions

    /// "Use this iPhone as my location", offered only on the device itself.
    func makePrimary() async {
        isSwitching = true
        defer { isSwitching = false }
        do {
            try await service.makePrimary()
            setPrimary(currentId)
            await LocationSharingStore.shared.becamePrimary()
        } catch {
            BannerStore.shared.error(ErrorMessage.describe(error))
        }
    }

    func remove(_ id: String) async {
        do {
            try await service.remove(id)
            forget(id)
        } catch {
            BannerStore.shared.error(ErrorMessage.describe(error))
        }
    }

    func locate(_ id: String) async {
        if id == currentId { return reportNow() }
        guard let answer = try? await service.locate(id), LocationRequest.isWaiting(answer.status) else { return }
        locating[id] = answer
        Task {
            try? await Task.sleep(for: .seconds(LocationRequest.timeout))
            if locating[id] == answer { locating[id] = nil }
        }
    }

    func isUpdating(_ id: String, now: Date = .now) -> Bool {
        LocationRequest.isUpdating(locating[id], lastFixAt: device(id)?.locationUpdatedAt, now: now)
    }

    func setPushRoute(_ on: Bool) { hasPushRoute = on }

    /// The server refused a friend update as `not-primary`: another device took over and this one missed the event.
    func refusedNotPrimary() {
        if primaryDeviceId == currentId || !primaryKnown { setPrimary(nil) }
        Task { await load() }
    }

    // MARK: Reports

    /// A report riding on another fix: throttled to one a minute while moving, one per stationary refresh while still.
    func report(_ location: LocationData, still: Bool, now: Date = .now) {
        guard Devices.isReportDue(last: lastReportAt, now: now, still: still, pushRoute: hasPushRoute) else { return }
        Task { await send(location) }
    }

    /// The app came to or left the foreground, or someone asked: the latest fix goes now.
    func reportNow() {
        guard let fix = Self.systemFix() else { return }
        Task { await send(fix) }
    }

    func send(_ location: LocationData, now: Date = .now) async {
        guard let account, let seed = identity.readableSeed else { return }
        var nonce = ISODate.format(now)
        if let lastNonce, nonce <= lastNonce { nonce = ISODate.format(now.addingTimeInterval(0.001)) }
        var report = location
        Self.addBattery(&report)
        guard let sealed = try? DeviceEncryption.sealLocation(report, seed: seed, userId: account.userId, deviceId: currentId, nonce: nonce)
        else { return }
        lastReportAt = now
        lastNonce = nonce
        try? await service.report(encryptedLocation: sealed, nonce: nonce, server: account.server)
    }

    // MARK: Store

    private func open(_ wire: DeviceWire) -> DeviceView {
        let seed = identity.readableSeed, userId = account?.userId
        return Devices.open(wire) { w in
            guard let seed, let userId, let envelope = w.encryptedInfo else { throw EnvelopeError.badKey }
            return try DeviceEncryption.openInfo(envelope, seed: seed, userId: userId, deviceId: w.id)
        } location: { w in
            guard let seed, let userId, let envelope = w.encryptedLocation, let nonce = w.locationNonce else { throw EnvelopeError.badKey }
            return try DeviceEncryption.openLocation(envelope, seed: seed, userId: userId, deviceId: w.id, nonce: nonce)
        }
    }

    func upsert(_ wire: DeviceWire) {
        let view = open(wire)
        devices = devices.filter { $0.id != view.id }.map { view.isPrimary && $0.isPrimary ? { var d = $0; d.isPrimary = false; return d }($0) : $0 }
            + [view]
        if view.isPrimary { setPrimary(view.id) }
        if view.locationUpdatedAt != nil, let pending = locating[view.id], !LocationRequest.isUpdating(pending, lastFixAt: view.locationUpdatedAt, now: .now) {
            locating[view.id] = nil
        }
    }

    func forget(_ id: String) {
        devices = devices.filter { $0.id != id }
        if id == primaryDeviceId { setPrimary(nil) }
    }

    func setPrimary(_ id: String?) {
        let was = isThisPrimary
        primaryDeviceId = id
        primaryKnown = true
        devices = devices.map { $0.isPrimary == ($0.id == id) ? $0 : { var d = $0; d.isPrimary = $0.id == id; return d }($0) }
        if was != isThisPrimary { LocationSharingStore.shared.primaryChanged() }
    }

    // MARK: This device

    static var formFactor: DeviceWire.FormFactor { UIDevice.current.userInterfaceIdiom == .pad ? .tablet : .phone }

    static func localInfo() -> DeviceEncryption.Info {
        let model = DeviceModel.name(identifier: AppInfo.modelIdentifier, tablet: formFactor == .tablet)
        return DeviceEncryption.Info(name: model, model: model)
    }

    /// The fix the system already holds; a report never starts a location session of its own.
    static func systemFix(maxAge: TimeInterval = FriendLocation.maxResendFixAge) -> LocationData? {
        guard let location = CLLocationManager().location, location.horizontalAccuracy >= 0,
              Date.now.timeIntervalSince(location.timestamp) < maxAge else { return nil }
        return LocationData(location)
    }

    static func addBattery(_ location: inout LocationData) {
        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        guard device.batteryLevel >= 0 else { return }
        location.battery = Double(device.batteryLevel)
        location.batteryCharging = device.batteryState == .charging || device.batteryState == .full
    }

    // MARK: Realtime (`devices-realtime.ts`)

    static func register(events: RealtimeEvents = .shared) {
        let store = { DevicesStore.shared }
        events.register("devices", [
            "device:updated": { payload in
                guard let wire = payload.decode(DeviceWire.self) else { return }
                store().upsert(wire)
            },
            "device:removed": { payload in
                guard let id = payload["deviceId"]?.stringValue else { return }
                store().forget(id)
            },
            "device:primary-changed": { payload in
                store().setPrimary(payload["primaryDeviceId"]?.stringValue)
            },
            "location:requested": { payload in
                guard let id = payload["requestId"]?.stringValue else { return }
                Task { await LocationRequestAnswerer.shared.answer(id) }
            },
            RealtimeEvents.reconnected: { _ in Task { await store().load() } },
        ])
    }

    #if DEBUG
    func installFixture() {
        devices = DevicesFixture.devices(now: .now, currentId: currentId)
        loaded = true
        primaryKnown = true
        primaryDeviceId = devices.first(where: \.isPrimary)?.id
        push = .init(ios: true, android: true)
    }
    #endif
}

extension LocationData {
    init(_ location: CLLocation) {
        self.init(
            lat: location.coordinate.latitude, lng: location.coordinate.longitude, accuracy: location.horizontalAccuracy,
            altitude: location.verticalAccuracy >= 0 ? location.altitude : nil,
            altitudeAccuracy: location.verticalAccuracy >= 0 ? location.verticalAccuracy : nil,
            heading: location.course >= 0 ? location.course : nil, speed: location.speed >= 0 ? location.speed : nil,
            timestamp: (location.timestamp.timeIntervalSince1970 * 1000).rounded()
        )
    }
}
