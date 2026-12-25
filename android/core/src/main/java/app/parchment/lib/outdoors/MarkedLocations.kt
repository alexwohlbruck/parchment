package app.parchment.lib.outdoors

import app.parchment.types.Coordinates
import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.abs

/**
 * A place marked on the watch map by touch and hold (31n). It crosses to the phone as `addMarkedLocation` and is only
 * ever saved into the private *Marked locations* collection.
 */
@Serializable
data class MarkedLocation(
    val id: String,
    val lat: Double,
    val lng: Double,
    /** Metres, from the barometer when it had a reading. */
    val elevation: Double? = null,
    /** Milliseconds since 1970. */
    val createdAt: Long,
) {
    val coordinates: Coordinates get() = Coordinates(lat, lng)
}

const val MARKED_LOCATIONS_LIMIT = 50

/** Newest first; past the limit the oldest go. */
fun addingMarked(location: MarkedLocation, list: List<MarkedLocation>): List<MarkedLocation> =
    (listOf(location) + list.filter { it.id != location.id }).take(MARKED_LOCATIONS_LIMIT)

/** *40.7128° N, 74.0060° W*. */
fun coordinateText(point: Coordinates): String {
    val lat = String.format(Locale.ROOT, "%.4f° %s", abs(point.lat), if (point.lat >= 0) "N" else "S")
    val lng = String.format(Locale.ROOT, "%.4f° %s", abs(point.lng), if (point.lng >= 0) "E" else "W")
    return "$lat, $lng"
}
