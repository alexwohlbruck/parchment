package app.parchment.lib.map

import app.parchment.lib.place.plusCode
import app.parchment.router.Route
import app.parchment.types.Coordinates
import app.parchment.types.Place
import java.util.Locale

// The items of the web's components/map/ContextMenu.vue that have a native destination today.

/** The pressed spot and what reverse geocoding and what3words have found for it so far. */
data class ContextSpot(
    val point: Coordinates,
    val geocoding: Boolean = false,
    val name: String? = null,
    val address: String? = null,
    val place: Place? = null,
    val route: Route? = null,
    val words: String? = null,
)

/** A value Copy location offers: shown as [label], [value] put on the clipboard, confirmed with the [message] key. */
data class CopyValue(val label: String, val value: String, val message: String)

sealed interface ContextMenuItem {
    data class OpenPlace(val label: String, val place: Place?, val route: Route) : ContextMenuItem
    data object Loading : ContextMenuItem
    data class OpenCoords(val label: String, val route: Route) : ContextMenuItem
    data object DirectionsFrom : ContextMenuItem
    data object DirectionsTo : ContextMenuItem
    data object AddStop : ContextMenuItem

    /** A note for mappers at the spot (26). */
    data object AddNote : ContextMenuItem
    data class CopyLocation(val values: List<CopyValue>) : ContextMenuItem
    data class ViewIn(val services: List<ExternalMapService>) : ContextMenuItem
    data class EditMap(val editors: List<MapEditor>) : ContextMenuItem
    /** The map tools; [measuring] makes its first row Add measurement. */
    data class Measure(val measuring: Boolean) : ContextMenuItem
}

/** The Measure submenu's rows, in order. */
enum class MeasureMenuRow { Distance, Circle, TravelTime }

/** The editors a phone can open; JOSM's remote control would target the device itself. */
private val MOBILE_EDITORS = listOf(MapEditor.Id, MapEditor.Rapid)

fun coordinatesLabel(point: Coordinates): String = String.format(Locale.ROOT, "%.5f, %.5f", point.lat, point.lng)

/** The menu as its separated sections: the spot, what to do with it, and where else to use it. */
fun contextMenuSections(spot: ContextSpot, multistop: Boolean, measuring: Boolean = false): List<List<ContextMenuItem>> {
    val point = spot.point
    val coords = coordinatesLabel(point)
    val label = spot.name?.ifEmpty { null } ?: spot.address?.ifEmpty { null }
    val head = when {
        label != null -> ContextMenuItem.OpenPlace(label, spot.place, placeRoute(spot))
        spot.geocoding -> ContextMenuItem.Loading
        else -> null
    }
    val directions = if (multistop) listOf(ContextMenuItem.AddStop) else listOf(ContextMenuItem.DirectionsFrom, ContextMenuItem.DirectionsTo)
    val act = directions + ContextMenuItem.AddNote + ContextMenuItem.Measure(measuring)
    return listOf(
        listOfNotNull(head, ContextMenuItem.OpenCoords(coords, Route.PlaceCoords(point.lat, point.lng))),
        act,
        listOf(
            ContextMenuItem.CopyLocation(copyValues(spot, coords)),
            ContextMenuItem.ViewIn(ExternalMapService.entries),
            ContextMenuItem.EditMap(MOBILE_EDITORS),
        ),
    )
}

/** Where the place row goes (`openPlaceAtLocation`): the geocoded place, else a named location, else the coordinates. */
private fun placeRoute(spot: ContextSpot): Route {
    val (lat, lng) = spot.point
    spot.route?.let { return it }
    return spot.name?.ifEmpty { null }?.let { Route.PlaceLocation(it, lat, lng) } ?: Route.PlaceCoords(lat, lng)
}

private fun copyValues(spot: ContextSpot, coords: String): List<CopyValue> {
    val name = spot.name?.ifEmpty { null }
    val address = spot.address?.ifEmpty { null }?.takeIf { it != name }
    val (lat, lng) = spot.point
    val code = plusCode(lat, lng)
    return listOfNotNull(
        name?.let { CopyValue(it, it, "messages.placeNameCopied") },
        address?.let { CopyValue(it, it, "messages.addressCopied") },
        CopyValue(coords, "${jsNumber(lat)}, ${jsNumber(lng)}", "messages.coordinatesCopied"),
        CopyValue(code, code, "messages.plusCodeCopied"),
        spot.words?.let { "///$it" }?.let { CopyValue(it, it, "messages.what3wordsCopied") },
    )
}
