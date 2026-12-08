#if DEBUG
import Foundation

/// `--offline-fixture-areas`: the screenshot areas, as records with no packs, so their statuses hold still.
enum OfflineFixture {
    static func areas(server: String) -> [OfflineRegion] {
        func area(_ id: String, _ name: String, _ bounds: OfflineBounds, _ status: OfflineRegionStatus, saved: Int, failed: Int = 0,
                  bytes: Int, created: String, timetableUntil: String? = nil, keepUntil: String? = nil,
                  packages: [OfflinePackageKind] = []) -> OfflineRegion {
            OfflineRegion(id: id, server: server, name: name, bounds: bounds, layers: [.init(id: LayerOptions.basemapId, name: "basemap")],
                          parts: [.tiles], packages: packages.map { OfflinePackageRef(kind: $0, url: OfflinePackages.url(server: server, kind: $0, bounds: bounds)) }, timetableUntil: timetableUntil, keepUntil: keepUntil, status: status, total: 1000,
                          saved: saved, failed: failed, bytes: bytes, createdAt: created, updatedAt: "2026-11-30T15:00:00Z")
        }
        return [
            area("fixture-uptown", "Uptown", OfflineBounds(west: -80.857, south: 35.215, east: -80.830, north: 35.237), .ready, saved: 1000,
                 bytes: 48_300_000, created: "2026-12-01T10:00:00Z", timetableUntil: "2026-12-14", packages: [.places, .timetable, .streets]),
            area("fixture-plaza", "Plaza Midwood", OfflineBounds(west: -80.818, south: 35.214, east: -80.797, north: 35.231), .downloading,
                 saved: 420, bytes: 12_000_000, created: "2026-11-30T10:00:00Z"),
            area("fixture-noda", "NoDa", OfflineBounds(west: -80.817, south: 35.240, east: -80.797, north: 35.256), .paused, saved: 630,
                 bytes: 18_000_000, created: "2026-11-29T10:00:00Z"),
            area("fixture-southend", "South End", OfflineBounds(west: -80.872, south: 35.197, east: -80.850, north: 35.215), .failed, saved: 900,
                 failed: 2, bytes: 31_000_000, created: "2026-11-28T10:00:00Z"),
            area("fixture-asheville", "Asheville", OfflineBounds(west: -82.570, south: 35.585, east: -82.540, north: 35.605), .ready, saved: 1000,
                 bytes: 9_400_000, created: "2026-11-27T10:00:00Z", keepUntil: "2027-01-15"),
        ]
    }
}
#endif
