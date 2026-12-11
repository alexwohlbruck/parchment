package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate

// The web's lib/transit/route-type.ts and lib/transit/portolan/portolan-class.ts.

/** A route's type as the GTFS number, or as the trip planner names it (`subway`, `cable_tram`, …). */
sealed interface RouteTypeValue {
    data class Gtfs(val type: Int) : RouteTypeValue
    data class Planner(val name: String) : RouteTypeValue
}

private val KEY_BY_PLANNER_TYPE = mapOf(
    "tram" to "tram", "subway" to "subway", "rail" to "rail", "bus" to "bus", "ferry" to "ferry",
    "cable_tram" to "tram", "aerial_lift" to "tram", "funicular" to "tram", "trolleybus" to "bus", "monorail" to "rail",
)

/** A GTFS `route_type`, basic or extended, as the trip planner names it. */
fun gtfsRouteType(type: Int): String = when {
    type == 0 || type in 900..999 -> "tram"
    type == 1 || type in 400..499 -> "subway"
    type == 2 || type in 100..199 -> "rail"
    type == 4 || type == 1000 || type == 1200 -> "ferry"
    type == 5 -> "cable_tram"
    type == 6 || type in 1300..1399 -> "aerial_lift"
    type == 7 || type == 1400 -> "funicular"
    type == 11 || type == 800 -> "trolleybus"
    type == 12 || type == 405 -> "monorail"
    else -> "bus"
}

/** A route type as a segment carries it, a GTFS number or a planner name, in text. */
fun routeTypeValue(type: String?): RouteTypeValue? = type?.ifEmpty { null }?.let { it.toIntOrNull()?.let(RouteTypeValue::Gtfs) ?: RouteTypeValue.Planner(it) }

/** The `place.transit.vehicleType.*` key naming a route's mode. */
fun getRouteTypeKey(type: RouteTypeValue?): String = when (type) {
    null -> "vehicle"
    is RouteTypeValue.Planner -> KEY_BY_PLANNER_TYPE[type.name] ?: "vehicle"
    is RouteTypeValue.Gtfs -> type.type.let {
        when {
            it == 0 || it == 900 -> "tram"
            it == 1 || it in 400..405 -> "subway"
            it == 2 || it == 12 || it in 100..117 -> "rail"
            it == 4 || it == 1000 || it == 1200 -> "ferry"
            it == 3 || it == 11 || it in 700..800 -> "bus"
            it == 5 || it == 6 || it == 7 -> "tram"
            else -> "vehicle"
        }
    }
}

/** Longest a route name can be before it stops working as a bullet. */
private const val MAX_BULLET_LABEL = 6

/** What a bullet prints: the short name, else a bullet-sized long name, else the capitalised singular mode. */
fun getRouteBulletLabel(shortName: String?, longName: String?, type: Int?, t: Translate): String {
    shortName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    longName?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_BULLET_LABEL }?.let { return it }
    val mode = t.plural("place.transit.vehicleType.${getRouteTypeKey(type?.let(RouteTypeValue::Gtfs))}", 1)
    return mode.replaceFirstChar { it.uppercase() }
}

private val PLANNER_CLASSES = mapOf(
    "tram" to "tram", "subway" to "metro", "rail" to "regional", "bus" to "bus", "trolleybus" to "bus", "ferry" to "ferry",
    "cable_tram" to "cable", "aerial_lift" to "aerial", "funicular" to "funicular", "monorail" to "monorail",
)

/** The class Portolan files a route type under (`mode.Of`), or null where Portolan calls it unknown. */
fun portolanClassOf(type: RouteTypeValue?): String? = when (type) {
    null -> null
    is RouteTypeValue.Planner -> PLANNER_CLASSES[type.name]
    is RouteTypeValue.Gtfs -> type.type.let {
        when (it) {
            0 -> "tram"
            1 -> "metro"
            2 -> "regional"
            3, 11 -> "bus"
            4 -> "ferry"
            5 -> "cable"
            6 -> "aerial"
            7 -> "funicular"
            12 -> "monorail"
            in 100..299 -> "regional"
            405 -> "monorail"
            in 400..499 -> "metro"
            in 700..899 -> "bus"
            in 900..999 -> "tram"
            in 1000..1299 -> "ferry"
            in 1300..1399 -> "aerial"
            in 1400..1499 -> "funicular"
            in 1700..1799 -> "cable"
            else -> null
        }
    }
}
