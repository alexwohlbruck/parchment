package app.parchment.lib.offline

import app.parchment.lib.color.ThemeColor
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflinePackageKind
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Port of `offline-packages.ts`: the data saved beside the tiles so search and directions work offline. */
object OfflinePackages {
    /** The server builds a timetable for this many days from the day it is fetched. */
    const val TIMETABLE_DAYS = 14L

    /** A timetable older than this is fetched again when online, so it never runs out. */
    const val TIMETABLE_REFRESH_MS = 5 * 86_400_000L

    /** Building a large area's timetable takes the server a while. */
    const val TIMEOUT_MS = 240_000L

    fun path(kind: OfflinePackageKind, bounds: OfflineBounds): String {
        val bbox = listOf(bounds.west, bounds.south, bounds.east, bounds.north).joinToString(",") { String.format(Locale.ROOT, "%.5f", it) }
        return "/offline/${kind.id}?bbox=$bbox"
    }

    fun url(server: String, kind: OfflinePackageKind, bounds: OfflineBounds) = server.trimEnd('/') + path(kind, bounds)

    /** Bytes per square kilometre, measured on a 10 km square of Manhattan. */
    private fun bytesPerKm2(kind: OfflinePackageKind) = when (kind) {
        OfflinePackageKind.Places -> 71_000.0
        OfflinePackageKind.Timetable -> 216_000.0
        OfflinePackageKind.Streets -> 42_000.0
    }

    fun estimateBytes(kinds: List<OfflinePackageKind>, bounds: OfflineBounds): Double {
        val area = TileMath.boundsWidthKm(bounds) * (bounds.north - bounds.south) * 111.32
        return kinds.sumOf { bytesPerKm2(it) * area }
    }

    /** What the Use offline switches save. */
    enum class Feature(val packages: List<OfflinePackageKind>, val color: ThemeColor) {
        Search(listOf(OfflinePackageKind.Places), ThemeColor.Coral),
        Directions(listOf(OfflinePackageKind.Streets, OfflinePackageKind.Timetable), ThemeColor.Teal),
        ;

        val key: String get() = "offlineMaps.features.${name.lowercase()}"
    }

    /** The kinds the switches ask for, in the order they download. */
    fun kinds(features: Set<Feature>): List<OfflinePackageKind> {
        val wanted = features.flatMap { it.packages }.toSet()
        return OfflinePackageKind.entries.filter { it in wanted }
    }

    /** `timetableDates`: saved now, through the local day 13 days on. */
    fun timetableDates(savedAt: Instant, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> =
        savedAt.toString() to KeepUntil.localDay(savedAt.atZone(zone).toLocalDate().plusDays(TIMETABLE_DAYS - 1))
}
