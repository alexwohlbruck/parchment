package app.parchment.stores.offline

import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.offline.OfflinePackages
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflinePackageKind
import app.parchment.types.OfflinePackageRef
import app.parchment.types.OfflinePart
import app.parchment.types.OfflineRegion
import app.parchment.types.OfflineRegionStatus

/** `--offline-fixture-areas` (debug): the screenshot areas, as records with no packs, so their statuses hold still. */
object OfflineFixture {
    fun areas(server: String): List<OfflineRegion> {
        fun area(
            id: String, name: String, bounds: OfflineBounds, status: OfflineRegionStatus, saved: Int, bytes: Long, created: String,
            failed: Int = 0, timetableUntil: String? = null, keepUntil: String? = null, packages: List<OfflinePackageKind> = emptyList(),
        ) = OfflineRegion(
            id = id, server = server, name = name, bounds = bounds, layers = listOf(OfflineRegion.LayerRef(LayerOptions.BASEMAP_ID, "basemap")),
            parts = listOf(OfflinePart.Tiles), packages = packages.map { OfflinePackageRef(it, OfflinePackages.url(server, it, bounds)) },
            timetableUntil = timetableUntil, keepUntil = keepUntil, status = status, total = 1000, saved = saved, failed = failed,
            bytes = bytes, createdAt = created, updatedAt = "2026-11-30T15:00:00Z",
        )
        return listOf(
            area("fixture-uptown", "Uptown", OfflineBounds(-80.857, 35.215, -80.830, 35.237), OfflineRegionStatus.Ready, 1000, 48_300_000,
                "2026-12-01T10:00:00Z", timetableUntil = "2026-12-14", packages = OfflinePackageKind.entries),
            area("fixture-plaza", "Plaza Midwood", OfflineBounds(-80.818, 35.214, -80.797, 35.231), OfflineRegionStatus.Downloading, 420, 12_000_000, "2026-11-30T10:00:00Z"),
            area("fixture-noda", "NoDa", OfflineBounds(-80.817, 35.240, -80.797, 35.256), OfflineRegionStatus.Paused, 630, 18_000_000, "2026-11-29T10:00:00Z"),
            area("fixture-southend", "South End", OfflineBounds(-80.872, 35.197, -80.850, 35.215), OfflineRegionStatus.Failed, 900, 31_000_000,
                "2026-11-28T10:00:00Z", failed = 2),
            area("fixture-asheville", "Asheville", OfflineBounds(-82.570, 35.585, -82.540, 35.605), OfflineRegionStatus.Ready, 1000, 9_400_000,
                "2026-11-27T10:00:00Z", keepUntil = "2027-01-15"),
        )
    }
}
