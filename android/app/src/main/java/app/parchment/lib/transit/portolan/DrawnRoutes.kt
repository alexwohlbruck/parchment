package app.parchment.lib.transit.portolan

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/transit/portolan/drawn-routes.ts, and `routeLineLayer` / `widthExpr` of ribbon-layers.ts and
// expressions.ts: lines no pyramid draws, drawn in Portolan's own style.

/** A point as `[lng, lat]`, the order the tiles and GeoJSON use. */
typealias LngLat = Pair<Double, Double>

data class DrawnBullet(val label: String, val color: String? = null, val shape: String? = null)

data class DrawnStop(val name: String, val lng: Double, val lat: Double, val bullets: List<DrawnBullet>)

/** A line no pyramid draws: its colour (`#rrggbb` or bare hex), its own line or null when the caller draws one, and its stops. */
data class DrawnRoute(val color: String?, val coordinates: List<LngLat>?, val stops: List<DrawnStop>)

private const val DRAWN_DEFAULT_HEX = "007CBF"
/** A bullet label longer than this is a name, not a bullet. */
private const val MAX_BULLET_LABEL = 8
private val HEX = Regex("^[0-9A-F]{6}$")

/** A colour as bare upper-case hex, or the default line colour when it isn't one. */
fun drawnHex(color: String?): String = color.orEmpty().removePrefix("#").uppercase().takeIf { HEX.matches(it) } ?: DRAWN_DEFAULT_HEX

/** The routes with something to draw: stops, or a line of at least two points. */
fun drawableRoutes(routes: List<DrawnRoute>?): List<DrawnRoute> =
    routes.orEmpty().filter { it.stops.isNotEmpty() || (it.coordinates?.size ?: 0) >= 2 }

/** The lines to draw, for the routes that bring their own geometry, each with its `#HEX` colour. */
fun drawnLines(routes: List<DrawnRoute>?): List<Pair<List<LngLat>, String>> =
    routes.orEmpty().mapNotNull { r -> r.coordinates?.takeIf { it.size >= 2 }?.let { it to "#${drawnHex(r.color)}" } }

/** The drawn routes' stops as tile-shaped symbols: a dot in the line's colour and a labelled station each. */
fun drawnStationSymbols(routes: List<DrawnRoute>?, rows: (String) -> Int): List<Pair<LngLat, SymbolProps>> = routes.orEmpty().flatMap { route ->
    val hex = drawnHex(route.color)
    route.stops.flatMapIndexed { i, stop ->
        val at = stop.lng to stop.lat
        val terminus = i == 0 || i == route.stops.lastIndex
        val ids = stop.bullets.filter { it.label.isNotEmpty() && it.label.length <= MAX_BULLET_LABEL }
            .map { bulletId(it.label, drawnHex(it.color), it.shape.orEmpty()) }.distinct()
        val station = buildMap<String, Any?> {
            put("ftype", "station")
            put("name", stop.name)
            put("nmarkers", 1L)
            put("rank", 0L)
            put("imp", if (terminus) 1L else 0L)
            if (ids.isNotEmpty()) put("brow", "row-" + ids.joinToString("|"))
            put("nrows", rows(stop.name))
        }
        listOf(at to mapOf("ftype" to "marker", "icon" to "dots-$hex@0", "bearing" to 0L, "nmarkers" to 1L), at to station)
    }
}

/** `widthExpr`: the ribbons' width curve at class width [w]. */
fun widthExpr(w: JsonElement): JsonElement = arr("interpolate", arr("linear"), arr("zoom"), 10, arr("*", 1.0, w), 13, arr("*", 2.0, w), 15, arr("*", 3.0, w), 16, arr("*", 3.6, w))

/** `routeLineLayer`: a line drawn outside the tiles, styled as an isolated ribbon of class width [w] and opacity [o]. */
fun routeLineLayer(id: String, source: String, w: JsonElement, o: JsonElement, ghost: Boolean, occluded: Double): JsonObject = JsonObject(
    mapOf(
        "id" to JsonPrimitive(id),
        "type" to JsonPrimitive("line"),
        "source" to JsonPrimitive(source),
        "layout" to JsonObject(mapOf("line-cap" to JsonPrimitive("round"), "line-join" to JsonPrimitive("round"))),
        "paint" to JsonObject(
            mapOf(
                "line-color" to arr("get", "color"),
                "line-width" to widthExpr(arr("*", w, ISOLATION_WIDTH)),
                "line-opacity" to if (ghost) arr("*", o, occluded) else o,
            ),
        ),
    ),
)
