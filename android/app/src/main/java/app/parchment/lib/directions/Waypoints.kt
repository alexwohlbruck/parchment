package app.parchment.lib.directions

import app.parchment.lib.search.getSearchResultName
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.Waypoint
import java.util.Locale

// The web's current-location.ts, shared-link-waypoints.ts and waypoint-label.ts.

const val CURRENT_LOCATION_ID = "current-location"

private fun local(value: String) = AttributedValue(value, "local")

private fun pointGeometry(lat: Double, lng: Double) = AttributedValue(PlaceGeometry("point", Coordinates(lat, lng)), "local")

/** The "Current location" stop at a position already known. [name] is the localised label. */
fun currentLocationWaypoint(lat: Double, lng: Double, name: String = "Current location"): Waypoint = Waypoint(
    Coordinates(lat, lng),
    Place(
        id = CURRENT_LOCATION_ID,
        name = AttributedValue<String?>(name, "local"),
        placeType = local("current_location"),
        geometry = pointGeometry(lat, lng),
    ),
)

val Waypoint.isCurrentLocation: Boolean get() = place?.id == CURRENT_LOCATION_ID

/** Stops for a shared link: a stub place with the label (and id, when the link had one) that renders at once. */
fun sharedLinkWaypoints(shared: List<DirectionsUrlWaypoint>): List<Waypoint> = shared.mapIndexed { i, w ->
    Waypoint(
        Coordinates(w.lat, w.lng),
        if (w.label != null || w.id != null) Place(
            id = w.id ?: "$SHARED_WAYPOINT_PREFIX$i",
            name = AttributedValue<String?>(w.label.orEmpty(), "local"),
            placeType = local("shared_location"),
            geometry = pointGeometry(w.lat, w.lng),
        ) else null,
    )
}

/** The text a stop's field shows: its place's name, else its coordinates; empty for Current location, which shows a chip. */
fun waypointLabel(waypoint: Waypoint): String {
    if (waypoint.isCurrentLocation) return ""
    waypoint.place?.let { place -> getSearchResultName(place).takeIf { it.isNotEmpty() }?.let { return it } }
    val point = waypoint.point ?: return ""
    return String.format(Locale.ROOT, "%.5f, %.5f", point.lat, point.lng)
}

private val COORDINATE_LABEL = Regex("^-?\\d+\\.\\d+,\\s*-?\\d+\\.\\d+$")

fun isCoordinateLabel(text: String) = COORDINATE_LABEL.matches(text)

/** The stop a point from the map fills (`fillWaypoint`): the first empty one, else a new one after the last. */
fun stopToFill(stops: List<Waypoint>): Int = stops.indexOfFirst { it.point == null }.takeIf { it >= 0 } ?: stops.size

/** More than two stops, or two of them filled (`useMultistopDirections`). */
fun isMultistop(stops: List<Waypoint>): Boolean = stops.size > 2 || stops.count { it.point != null } >= 2
