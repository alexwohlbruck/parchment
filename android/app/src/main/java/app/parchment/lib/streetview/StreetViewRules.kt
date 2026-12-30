package app.parchment.lib.streetview

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round

// The rules of the web's street view (`Map.vue`, `map.service.ts`, `StreetViewControl.vue`) that aren't drawing:
// opening, the coverage layer's auto-enable, the control's visibility, the preview cache and tap-to-move.

/** An image to open: its id and point, and what to face on a panorama (the place, from the peek). */
data class StreetOpenRequest(val imageId: String, val position: Coordinates, val target: Coordinates? = null)

/** Moving between photo dots replaces the open street view, so Close always leaves it in one step. */
fun replacesRoute(streetViewOpen: Boolean) = streetViewOpen

/** Whether opening street view turns the coverage on, remembered so leaving turns it back off (`autoEnabledStreetView`). */
fun autoEnablesCoverage(coverageVisible: Boolean) = !coverageVisible

/** `controlSettings.streetView`: when the Street view control shows. */
enum class ControlVisibility(val id: String) {
    Always("always"), WhileActive("while-active"), Never("never");

    companion object {
        /** `getDefaultControlSettings`: phones only show it while the coverage is on, tablets always. */
        fun from(id: String?, tablet: Boolean) = entries.find { it.id == id } ?: if (tablet) Always else WhileActive
    }
}

/** The control shows only where Mapillary is configured, then as its setting says. */
fun streetViewControlShown(visibility: ControlVisibility, hasLayer: Boolean, coverageVisible: Boolean) = hasLayer && when (visibility) {
    ControlVisibility.Always -> true
    ControlVisibility.Never -> false
    ControlVisibility.WhileActive -> coverageVisible
}

/** Look Around's and Street View's inset map: the block around the viewer. */
const val STREET_LEVEL_ZOOM = 17.0

/** The map's zoom on an image: street level when street view opens, unless already closer; stepping keeps it. */
fun streetMapZoom(current: Double, opening: Boolean) = if (opening) max(current, STREET_LEVEL_ZOOM) else current

/** The preview cache's key: the point rounded to 5 decimals, about a metre. */
fun previewKey(at: Coordinates): String = "${round(at.lat * 1e5) / 1e5},${round(at.lng * 1e5) / 1e5}"

/** A least-recently-used map of at most [capacity] entries. */
class Lru<K, V>(private val capacity: Int) {
    private val map = object : LinkedHashMap<K, V>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>) = size > capacity
    }

    @Synchronized operator fun get(key: K): V? = map[key]
    @Synchronized operator fun set(key: K, value: V) { map[key] = value }
    @Synchronized fun containsKey(key: K) = map.containsKey(key)
    @Synchronized fun clear() = map.clear()
    val size @Synchronized get() = map.size
}

/** A tap below the horizon by at least this much moves; above it is the sky. */
const val TAP_MIN_DOWN = 5.0
/** A candidate must lie within this many degrees of the tap's heading. */
const val TAP_SECTOR = 25.0
private const val TAP_MIN_METRES = 1.0

/** An image street view could move to. */
data class StreetNeighbour(val id: String, val position: Coordinates)

/** Tap to move: the nearest candidate in the tap's sector, at least a metre away; null for a sky tap or none there. */
fun tapTarget(from: Coordinates, tapHeading: Double, tapPitch: Double, candidates: List<StreetNeighbour>, currentId: String): StreetNeighbour? {
    if (tapPitch > -TAP_MIN_DOWN) return null
    return candidates.asSequence()
        .filter { it.id != currentId }
        .map { it to distanceMeters(from, it.position) }
        .filter { (n, d) -> d >= TAP_MIN_METRES && abs(angleDelta(tapHeading, bearingDeg(from, n.position))) <= TAP_SECTOR }
        .minByOrNull { it.second }?.first
}

/** The headings with somewhere to move to, one per 45° sector, for the accessibility actions. */
fun moveSectors(from: Coordinates, candidates: List<StreetNeighbour>, currentId: String): List<Pair<Double, StreetNeighbour>> =
    (0 until 8).mapNotNull { i ->
        val heading = i * 45.0
        candidates.filter { it.id != currentId }
            .map { it to distanceMeters(from, it.position) }
            .filter { (n, d) -> d >= TAP_MIN_METRES && abs(angleDelta(heading, bearingDeg(from, n.position))) <= 22.5 }
            .minByOrNull { it.second }?.let { heading to it.first }
    }

/** The integration street view's imagery and coverage come from. */
const val MAPILLARY = "mapillary"

/** The Street imagery layers' type (`LayerType.STREET_VIEW`). */
const val STREET_VIEW_LAYER = "street-view"
