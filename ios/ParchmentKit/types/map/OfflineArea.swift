import Foundation

/// An area kept on the watch for use with no connection (31l): saved on the watch, or sent by the phone.
public nonisolated struct OfflineArea: Codable, Equatable, Sendable, Identifiable {
    public enum Source: String, Codable, Sendable { case watch, phone }

    public enum Stage: Codable, Equatable, Sendable {
        /// Asking the server for the pack.
        case requesting
        /// The server is drawing it.
        case rendering(Double)
        /// Handed to the system's download, which runs on Wi-Fi and the charger.
        case downloading(Double)
        case ready
        case failed
    }

    public var id: String
    public var name: String
    public var bounds: GeoBounds
    public var source: Source
    public var stage: Stage
    public var packId: String?
    /// The map version the downloaded pack was drawn from.
    public var version: String?
    public var bytes: Int64?
    public var downloadedAt: Date?
    public var usedAt: Date
    /// A newer pack downloading while this one stays in use.
    public var refresh: Refresh?

    public struct Refresh: Codable, Equatable, Sendable {
        public var packId: String
        public var version: String

        public init(packId: String, version: String) {
            self.packId = packId
            self.version = version
        }
    }

    public init(id: String, name: String, bounds: GeoBounds, source: Source, stage: Stage = .requesting, packId: String? = nil,
                version: String? = nil, bytes: Int64? = nil, downloadedAt: Date? = nil, usedAt: Date = .now) {
        self.id = id
        self.name = name
        self.bounds = bounds
        self.source = source
        self.stage = stage
        self.packId = packId
        self.version = version
        self.bytes = bytes
        self.downloadedAt = downloadedAt
        self.usedAt = usedAt
    }

    /// A pack on disk to draw from: ready, or kept while its refresh downloads.
    public var hasPack: Bool { downloadedAt != nil }
}

/// An offline area as the phone sends it in the context (`offlineAreas`).
public nonisolated struct WatchOfflineArea: Codable, Equatable, Sendable {
    public var id: String
    public var name: String
    public var bounds: GeoBounds

    public init(id: String, name: String, bounds: GeoBounds) {
        self.id = id
        self.name = name
        self.bounds = bounds
    }
}

/// The words the Offline maps page shows for an area and the storage.
public nonisolated enum OfflineAreaText {
    /// Rendering is the first half of the percentage, downloading the second.
    public static func percent(_ stage: OfflineArea.Stage) -> Double? {
        switch stage {
        case .rendering(let progress): progress / 2
        case .downloading(let progress): 0.5 + progress / 2
        default: nil
        }
    }

    /// *Ready · 9 MB*, *Downloading 40 %*, *Waiting for Wi-Fi*, *Waiting to charge*, *Couldn't save*. A download that
    /// hasn't started is waiting on the charger first, then on Wi-Fi.
    public static func status(_ area: OfflineArea, downloadStarted: Bool, charging: Bool, locale: Locale = .current) -> String {
        switch area.stage {
        case .ready:
            return [t("watch.offline.ready"), area.bytes.map { FormatBytes.format(Double($0), locale: locale) }].compactMap { $0 }.joined(separator: " · ")
        case .failed:
            return t("watch.offline.failed")
        case .downloading where !downloadStarted:
            return charging ? t("watch.offline.waitingWifi") : t("watch.offline.waitingCharge")
        case .requesting, .rendering, .downloading:
            let value = percent(area.stage) ?? 0
            return t("watch.offline.downloading", ["percent": value.formatted(.percent.precision(.fractionLength(0)).locale(locale))])
        }
    }

    /// *9 MB of 1 GB used*.
    public static func storage(_ used: Int64, cap: Int64 = OfflinePacks.storageCap, locale: Locale = .current) -> String {
        t("watch.offline.storage", ["used": FormatBytes.format(Double(used), locale: locale), "total": FormatBytes.format(Double(cap), locale: locale)])
    }
}

/// Following the phone's list (31l *Where packs come from*): new areas are added, moved ones fetched again, renamed ones
/// renamed, and those the phone dropped (or stopped sending) removed. The watch's own areas are left alone.
public nonisolated enum OfflineAreaSync {
    static let phonePrefix = "phone-"

    public static func merge(_ current: [OfflineArea], phone: [WatchOfflineArea], now: Date = .now) -> (areas: [OfflineArea], removed: [OfflineArea]) {
        let wanted = Dictionary(phone.map { (phonePrefix + $0.id, $0) }, uniquingKeysWith: { a, _ in a })
        let removed = current.filter { $0.source == .phone && wanted[$0.id] == nil }
        let kept = current.filter { area in !removed.contains { $0.id == area.id } }.map { area -> OfflineArea in
            guard let from = wanted[area.id] else { return area }
            var next = area
            next.name = from.name
            if from.bounds != area.bounds {
                next.bounds = from.bounds
                next.stage = .requesting
                next.packId = nil
            }
            return next
        }
        let added = phone.filter { area in !kept.contains { $0.id == phonePrefix + area.id } }.map {
            OfflineArea(id: phonePrefix + $0.id, name: $0.name, bounds: $0.bounds, source: .phone, usedAt: now)
        }
        return (kept + added, removed)
    }
}
