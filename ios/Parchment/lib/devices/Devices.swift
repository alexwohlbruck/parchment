import Foundation
import ParchmentKit

/// `GET /devices`'s row, as the server sends it.
nonisolated struct DeviceWire: Codable, Equatable, Sendable {
    enum Platform: String, Codable, Sendable { case ios, android }
    enum FormFactor: String, Codable, Sendable { case phone, tablet }

    var id: String
    var platform: Platform
    var formFactor: FormFactor
    var appVersion: String?
    var osVersion: String?
    var encryptedInfo: String?
    var encryptedLocation: String?
    var locationNonce: String?
    var locationUpdatedAt: String?
    var isPrimary: Bool
    var lastSeenAt: String?
    var isCurrent: Bool
}

/// A device with its sealed fields opened.
nonisolated struct DeviceView: Identifiable, Equatable, Sendable {
    var id: String
    var platform: DeviceWire.Platform
    var formFactor: DeviceWire.FormFactor
    var appVersion: String?
    var osVersion: String?
    var isPrimary: Bool
    var isCurrent: Bool
    var lastSeenAt: Date?
    var info: DeviceEncryption.Info?
    var location: LocationData?
    var locationUpdatedAt: Date?

    /// The `friends.devices.kind.*` key naming this kind of device.
    var kindKey: String { Devices.kindKey(platform: platform, formFactor: formFactor) }

    /// Its own name, or "Phone" / "Tablet" until the name is sealed.
    var displayName: String {
        info?.name.nilIfEmpty ?? t(formFactor == .tablet ? "friends.devices.kind.tabletTitle" : "friends.devices.kind.phoneTitle")
    }

    var systemImage: String { formFactor == .tablet ? "ipad" : "iphone" }
}

/// `lib/devices/devices.ts`: opening, ordering and freshness rules for the Devices tab.
nonisolated enum Devices {
    static let freshFor: TimeInterval = 10 * 60
    static let primaryQuietAfter: TimeInterval = 24 * 60 * 60

    /// Anything that won't open reads as "No location yet", never as an error.
    static func open(_ wire: DeviceWire, info: (DeviceWire) throws -> DeviceEncryption.Info,
                     location: (DeviceWire) throws -> LocationData?) -> DeviceView {
        let opened = wire.encryptedInfo == nil ? nil : try? info(wire)
        let report = wire.encryptedLocation == nil || wire.locationNonce == nil ? nil : (try? location(wire)) ?? nil
        return DeviceView(
            id: wire.id, platform: wire.platform, formFactor: wire.formFactor, appVersion: wire.appVersion, osVersion: wire.osVersion,
            isPrimary: wire.isPrimary, isCurrent: wire.isCurrent, lastSeenAt: wire.lastSeenAt.flatMap(ISODate.parse), info: opened,
            location: report, locationUpdatedAt: report == nil ? nil : wire.locationUpdatedAt.flatMap(ISODate.parse)
        )
    }

    /// This device first, then the primary, then the most recently seen.
    static func sorted(_ devices: [DeviceView]) -> [DeviceView] {
        func rank(_ d: DeviceView) -> Int { d.isCurrent ? 0 : d.isPrimary ? 1 : 2 }
        return devices.sorted {
            if rank($0) != rank($1) { return rank($0) < rank($1) }
            return ($0.lastSeenAt ?? .distantPast) > ($1.lastSeenAt ?? .distantPast)
        }
    }

    static func isFresh(_ device: DeviceView, now: Date) -> Bool {
        device.locationUpdatedAt.map { isFresh(reportedAt: $0, now: now) } ?? false
    }

    static func isFresh(reportedAt: Date, now: Date) -> Bool {
        now.timeIntervalSince(reportedAt) < freshFor
    }

    /// The user's other devices with a location; the one in hand is the location puck. With the Friends layer off and
    /// the Devices tab closed, only the device whose page is open.
    static func markers(_ devices: [DeviceView], showAll: Bool, openDeviceId: String?) -> [DeviceMarker] {
        devices.compactMap { device in
            guard !device.isCurrent, let location = device.location, let updatedAt = device.locationUpdatedAt,
                  showAll || device.id == openDeviceId else { return nil }
            return DeviceMarker(id: device.id, formFactor: device.formFactor, name: device.displayName,
                                coordinates: location.coordinates, updatedAt: updatedAt)
        }
    }

    static func isPrimaryQuiet(_ primary: DeviceView, now: Date) -> Bool {
        guard let seen = primary.lastSeenAt else { return true }
        return now.timeIntervalSince(seen) >= primaryQuietAfter
    }

    static func kindKey(platform: DeviceWire.Platform, formFactor: DeviceWire.FormFactor) -> String {
        if platform == .ios { return formFactor == .tablet ? "ipad" : "iphone" }
        return formFactor.rawValue
    }

    static let movingReportInterval: TimeInterval = 60

    /// Reports riding on other fixes: one a minute while moving, one per stationary refresh while still. Foreground
    /// changes and requests report regardless.
    static func isReportDue(last: Date?, now: Date, still: Bool, pushRoute: Bool) -> Bool {
        guard let last else { return true }
        let interval = still ? FriendLocation.stationaryRefresh(pushRoute: pushRoute) : movingReportInterval
        return now.timeIntervalSince(last) >= interval
    }

    enum Offer: Equatable {
        case noPrimary
        case quiet(name: String)
    }

    /// `usePrimaryNotice`'s `sharedFrom`: where the location is shared from, nil until the devices load.
    static func sharedFrom(_ devices: [DeviceView], loaded: Bool) -> String? {
        guard loaded else { return nil }
        guard let primary = devices.first(where: \.isPrimary) else { return t("friends.devices.noPrimary") }
        return t("friends.devices.usingOther", ["name": primary.displayName])
    }

    /// *When the primary goes away*: offered on any other device while a share is on, never on the primary itself.
    static func offer(devices: [DeviceView], sharing: Bool, now: Date) -> Offer? {
        guard sharing, let current = devices.first(where: \.isCurrent), !current.isPrimary else { return nil }
        guard let primary = devices.first(where: \.isPrimary) else { return .noPrimary }
        return isPrimaryQuiet(primary, now: now) ? .quiet(name: primary.displayName) : nil
    }
}

/// One of the user's devices on the map.
nonisolated struct DeviceMarker: Equatable, Sendable {
    var id: String
    var formFactor: DeviceWire.FormFactor
    var name: String
    var coordinates: Coordinates
    var updatedAt: Date
}
