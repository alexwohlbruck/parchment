package app.parchment.components.directions.trip

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.directions.CURRENT_LOCATION_ID
import app.parchment.lib.directions.TimelineWaypoint
import app.parchment.lib.directions.WaypointRole
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.PlaceDisplay
import app.parchment.lib.place.placeToDisplay
import app.parchment.lib.search.getSearchResultName
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Place
import app.parchment.types.PlannedWaypoint
import java.time.Instant

// The web's composables/directions/useTripWaypoints.ts and `waypointToDisplay`.

/** A requested stop as the timeline and the strip draw it. [ownIcon] says the icon is the stop's own, not a bare pin. */
data class TripStop(
    val id: String,
    override val role: WaypointRole,
    val title: String,
    val time: Instant?,
    val icon: String,
    val iconPack: String,
    val customColor: String?,
    val ownIcon: Boolean,
    /** The second line of the stop's row. */
    val detail: String?,
) : TimelineWaypoint

private val POINT_PLACE_TYPES = setOf("area", "address", "coordinates", "shared_location", "current_location")

/** A stop's icon and title: the locate mark for Current location, a neutral pin for a bare point, else the place's own. */
fun tripStop(
    id: String,
    role: WaypointRole,
    place: Place?,
    fallbackTitle: String,
    time: Instant?,
    t: Translate,
    categoryColor: (String) -> String,
): TripStop {
    if (place?.id == CURRENT_LOCATION_ID) {
        return TripStop(id, role, place.name?.value?.ifEmpty { null } ?: t("directions.currentLocation"), time, "Locate", "lucide", null, true, null)
    }
    val type = place?.placeType?.value?.lowercase()?.trim()
    if (place?.id.isNullOrEmpty() || type in POINT_PLACE_TYPES) {
        val title = place?.let(::getSearchResultName)?.ifEmpty { null } ?: fallbackTitle
        return TripStop(id, role, title, time, "MapPin", "lucide", categoryColor("default"), false, null)
    }
    val display: PlaceDisplay = placeToDisplay(place!!, t, categoryColor)
    return TripStop(
        id, role, display.title.ifEmpty { fallbackTitle }, time, display.icon, display.iconPack, display.customColor, true,
        display.placeType ?: display.address,
    )
}

/** The trip's requested stops, the origin at [start] and the destination at [end]; vias carry no time. */
@Composable
fun rememberTripWaypoints(waypoints: List<PlannedWaypoint>?, start: Instant?, end: Instant?): List<TripStop> {
    val t = rememberTranslate()
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current
    return remember(waypoints, start, end, palette, dark) {
        var vias = 0
        waypoints.orEmpty().mapIndexed { i, wp ->
            val role = when (i) {
                0 -> WaypointRole.Origin
                waypoints!!.size - 1 -> WaypointRole.Destination
                else -> WaypointRole.Via
            }
            val fallback = when (role) {
                WaypointRole.Origin -> t("directions.waypointName.origin")
                WaypointRole.Destination -> t("directions.waypointName.destination")
                WaypointRole.Via -> t("directions.waypointName.numbered", mapOf("n" to (++vias).toString()))
            }
            val time = when (role) {
                WaypointRole.Origin -> start
                WaypointRole.Destination -> end
                WaypointRole.Via -> null
            }
            tripStop(wp.id, role, wp.place, wp.name.trim().ifEmpty { fallback }, time, t) { palette.colorFor(it, dark) }
        }
    }
}
