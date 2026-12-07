package app.parchment.lib.directions

import app.parchment.types.AutocompleteResult
import app.parchment.types.Waypoint
import java.math.BigDecimal
import java.math.RoundingMode

// The web's lib/directions/arrival-points.ts, with `offersArrivalPointsIn` from the server's lib/place/arrival-points.ts.

/** Rows a place's arrival points take before the rest fold behind "N more". */
const val SHOWN_BEFORE_MORE = 6

private sealed interface ArrivalRule {
    val presets: List<String>

    /** Named features of a few kinds inside the outline: an airport's terminals among its taxiways. */
    data class Categories(override val presets: List<String>, val categories: List<String>, val drivingCategories: List<String>) : ArrivalRule

    /** What the place page lists as "Inside": a campus's buildings and lots. */
    data class Children(override val presets: List<String>) : ArrivalRule
}

private val ARRIVAL_RULES = listOf(
    ArrivalRule.Categories(listOf("aeroway/aerodrome"), listOf("aeroway/terminal"), listOf("amenity/parking")),
    ArrivalRule.Children(
        listOf(
            "amenity/university", "amenity/college", "education/university", "education/college", "amenity/hospital",
            "leisure/stadium", "shop/mall", "tourism/theme_park", "tourism/zoo",
        ),
    ),
)

private val DRIVING_MODES = setOf("driving", "multi")

private fun arrivalRule(presetId: String?): ArrivalRule? =
    presetId?.takeIf { it.isNotEmpty() }?.let { id -> ARRIVAL_RULES.firstOrNull { rule -> rule.presets.any(id::startsWith) } }

/** For a `categories` place, the kinds of feature to search for, in display order. */
fun arrivalCategories(presetId: String?, mode: String?): List<String> {
    val rule = arrivalRule(presetId) as? ArrivalRule.Categories ?: return emptyList()
    return if (mode in DRIVING_MODES) rule.categories + rule.drivingCategories else rule.categories
}

/** Whether a place has precise destinations worth listing in this mode. */
fun offersArrivalPointsIn(presetId: String?, mode: String?): Boolean = when (arrivalRule(presetId)) {
    null -> false
    is ArrivalRule.Children -> true
    is ArrivalRule.Categories -> arrivalCategories(presetId, mode).isNotEmpty()
}

fun offersArrivalPoints(result: AutocompleteResult, mode: String): Boolean = offersArrivalPointsIn(result.arrivalPresetId, mode)

/** What to ask about a stop: its OSM id when it has one, and always its point to 5 decimals. */
data class ArrivalTarget(val id: String?, val lat: Double, val lng: Double)

private fun fiveDecimals(value: Double) = BigDecimal(value).setScale(5, RoundingMode.HALF_UP).toDouble()

fun arrivalTarget(waypoint: Waypoint?): ArrivalTarget? {
    val point = waypoint?.point ?: return null
    if (waypoint.isCurrentLocation) return null
    return ArrivalTarget(waypoint.place?.id?.takeIf { it.startsWith("osm/") }, fiveDecimals(point.lat), fiveDecimals(point.lng))
}

data class VisibleArrivalPoints<T>(val shown: List<T>, val hidden: Int)

/** The points to list under their place; folding a single row away saves nothing. */
fun <T> visibleArrivalPoints(points: List<T>, expanded: Boolean): VisibleArrivalPoints<T> {
    if (expanded || points.size <= SHOWN_BEFORE_MORE + 1) return VisibleArrivalPoints(points, 0)
    return VisibleArrivalPoints(points.take(SHOWN_BEFORE_MORE), points.size - SHOWN_BEFORE_MORE)
}
