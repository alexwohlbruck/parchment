package app.parchment.lib.platform

import app.parchment.lib.library.FREQUENT_TYPES
import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.place.getPlaceRouteFromExternalIds
import app.parchment.lib.router.RoutePath
import app.parchment.types.Bookmark
import app.parchment.types.FrequentType
import kotlinx.serialization.Serializable

/** A saved place as the home screen sees it: [label] is the frequent's type ("Home") or the place's name. */
@Serializable
data class SnapshotPlace(
    val id: String,
    val label: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val frequentType: String? = null,
    /** The place page's path, or null for a place without one. */
    val path: String? = null,
    /** A saved station or stop, by the icon its category stamps. */
    val stop: Boolean = false,
)

/**
 * What widgets, shortcuts and the Quick Settings tile know of the Library (23d, 23e), decrypted by the app and kept in
 * its private storage. Empty when signed out.
 */
@Serializable
data class PlatformSnapshot(val signedIn: Boolean = false, val places: List<SnapshotPlace> = emptyList()) {
    /** Home, Work and School in that order, then custom frequents. */
    val frequents: List<SnapshotPlace>
        get() = places.filter { it.frequentType != null }.sortedBy { FREQUENT_ORDER.indexOf(it.frequentType).let { i -> if (i < 0) FREQUENT_ORDER.size else i } }

    /** Home, or the first frequent without one: what *Directions home* goes to. */
    val home: SnapshotPlace? get() = frequents.firstOrNull()

    fun place(id: String?): SnapshotPlace? = places.firstOrNull { it.id == id }

    val stops: List<SnapshotPlace> get() = places.filter { it.stop }
}

private val FREQUENT_ORDER = FREQUENT_TYPES + FrequentType.CUSTOM

/** The icons a saved station or stop wears, stamped from its category (`place-icon.ts`). */
private val STOP_ICONS = setOf("bus", "rail", "rail-light", "rail-metro", "ferry", "Bus", "TrainFront", "TramFront", "Ship")

/** The snapshot of [bookmarks]; [label] translates a frequent type's label key. */
fun platformSnapshot(signedIn: Boolean, bookmarks: List<Bookmark>, label: (String) -> String): PlatformSnapshot {
    if (!signedIn) return PlatformSnapshot()
    val places = bookmarks.map { bookmark ->
        val chip = frequentChipMeta(bookmark)
        SnapshotPlace(
            id = bookmark.id,
            label = chip.labelKey?.let(label) ?: bookmark.name,
            name = bookmark.name,
            lat = bookmark.lat,
            lng = bookmark.lng,
            frequentType = bookmark.frequentType?.ifEmpty { null },
            path = getPlaceRouteFromExternalIds(bookmark.externalIds)?.let(RoutePath::format),
            stop = bookmark.icon in STOP_ICONS,
        )
    }
    return PlatformSnapshot(true, places)
}
