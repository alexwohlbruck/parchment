import Foundation
import Observation
import ParchmentKit
import WatchKit

/// The areas kept on the watch for use with no connection (31l), saved here or sent by the phone. Their packs are
/// pinned in Application Support, read before the map's cache, and wiped on sign-out.
@Observable
final class OfflineAreasStore {
    static let shared = OfflineAreasStore()

    private(set) var areas: [OfflineArea] = []
    /// Packs whose download has received bytes, so the rest are waiting on Wi-Fi or the charger.
    private(set) var started: Set<String> = []
    private(set) var charging = false

    @ObservationIgnored let tiles: OfflineTileSource
    @ObservationIgnored private var touched: [String: Date] = [:]

    private static let file = "offline-areas.json"
    /// A pack's area counts as used at most this often, so drawing doesn't write the list every frame.
    static let touchGap: TimeInterval = 60

    nonisolated static var directory: URL {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return support.appending(path: "offline", directoryHint: .isDirectory)
    }

    nonisolated static func packFile(_ packId: String) -> URL {
        directory.appending(path: "packs/\(packId).pmtiles")
    }

    init() {
        tiles = OfflineTileSource(corridor: Self.directory.appending(path: "corridor", directoryHint: .isDirectory))
        areas = AppGroup.read(Self.file).flatMap { try? Self.decoder.decode([OfflineArea].self, from: $0) } ?? []
        openPacks()
        WKInterfaceDevice.current().isBatteryMonitoringEnabled = true
        updateCharging()
    }

    var usedBytes: Int64 {
        areas.reduce(0) { $0 + ($1.hasPack ? $1.bytes ?? 0 : 0) }
    }

    func status(_ area: OfflineArea) -> String {
        OfflineAreaText.status(area, downloadStarted: area.packId.map(started.contains) ?? false, charging: charging)
    }

    /// The saved area the screen sits inside, if any.
    func area(enclosing bounds: GeoBounds) -> OfflineArea? {
        areas.first { $0.bounds.encloses(bounds) }
    }

    func add(_ area: OfflineArea) {
        areas.append(area)
        persist()
        OfflineDownloads.shared.run()
    }

    func delete(_ id: String) {
        guard let area = areas.first(where: { $0.id == id }) else { return }
        areas.removeAll { $0.id == id }
        if let pack = area.packId, !areas.contains(where: { $0.packId == pack }) {
            OfflineDownloads.shared.cancel(pack)
            try? FileManager.default.removeItem(at: Self.packFile(pack))
        }
        persist()
        openPacks()
    }

    /// The phone's list arrived: follow it, fetching what's new.
    func sync(phone: [WatchOfflineArea]) {
        let (next, removed) = OfflineAreaSync.merge(areas, phone: phone)
        guard next != areas else { return }
        areas = next
        for area in removed { if let pack = area.packId { try? FileManager.default.removeItem(at: Self.packFile(pack)) } }
        persist()
        openPacks()
        OfflineDownloads.shared.run()
    }

    func update(_ id: String, _ change: (inout OfflineArea) -> Void) {
        guard let index = areas.firstIndex(where: { $0.id == id }) else { return }
        var area = areas[index]
        change(&area)
        guard area != areas[index] else { return }
        areas[index] = area
        persist()
    }

    func downloadStarted(_ packId: String) {
        started.insert(packId)
    }

    /// A tile from this pack was drawn: its area is the last to go when space runs out.
    func touch(pack: String, now: Date = .now) {
        guard now.timeIntervalSince(touched[pack] ?? .distantPast) > Self.touchGap else { return }
        touched[pack] = now
        for area in areas where area.packId == pack { update(area.id) { $0.usedAt = now } }
    }

    func updateCharging() {
        charging = [.charging, .full].contains(WKInterfaceDevice.current().batteryState)
    }

    /// Reopens the packs to draw from after any change.
    func openPacks() {
        guard let loader = MapTileStore.shared.loader else {
            return tiles.use(areas.compactMap { pack($0, variant: nil, scale: nil) })
        }
        tiles.use(areas.compactMap { pack($0, variant: loader.variant, scale: loader.scale) })
    }

    func wipe() {
        OfflineDownloads.shared.cancelAll()
        areas = []
        started = []
        tiles.use([])
        AppGroup.remove(Self.file)
        try? FileManager.default.removeItem(at: Self.directory)
    }

    private func pack(_ area: OfflineArea, variant: String?, scale: Int?) -> OfflineTileSource.Pack? {
        guard area.hasPack, let id = area.packId else { return nil }
        let kept = Self.packTarget
        return OfflineTileSource.Pack(id: id, bounds: area.bounds, variant: variant ?? kept.variant, scale: scale ?? kept.scale,
                                      version: area.version, file: Self.packFile(id))
    }

    /// The variant and scale packs are asked for in: the map's, remembered for opening packs before it loads.
    static var packTarget: (variant: String, scale: Int) {
        get {
            let defaults = UserDefaults.standard
            return (defaults.string(forKey: "offline.variant") ?? "watch-dark", defaults.object(forKey: "offline.scale") as? Int ?? 2)
        }
        set {
            UserDefaults.standard.set(newValue.variant, forKey: "offline.variant")
            UserDefaults.standard.set(newValue.scale, forKey: "offline.scale")
        }
    }

    private func persist() {
        try? AppGroup.write(Self.encoder.encode(areas), to: Self.file)
    }

    private static let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        return encoder
    }()

    private static let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return decoder
    }()
}
