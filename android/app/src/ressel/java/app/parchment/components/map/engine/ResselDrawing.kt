package app.parchment.components.map.engine

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.createBitmap
import app.parchment.components.map.DirectionsDrawing
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.directions.getSegmentCaseColor
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.directions.getTravelModeCaseColor
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.replacedTransferWalks
import app.parchment.types.Coordinates
import dev.ressel.ResselMap
import java.nio.ByteBuffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val PIN = "app-pin"
private const val CONNECTOR_CASE = "#654f2c"
private const val CONNECTOR = "#a18559"
private const val PIN_DP = 40f

/** What the views put on the map, as the library's overlays: the open place, search results, trips and saved routes. */
@Composable
internal fun ResselDrawingEffects(map: ResselMap, state: MapCanvasState, dark: Boolean) {
    val accent = MaterialTheme.colorScheme.primary.toArgb()
    val density = LocalContext.current.resources.displayMetrics.density
    val halo = if (dark) "#1a1a1a" else "#ffffff"
    val ink = if (dark) "#f5f5f5" else "#1a1a1a"

    LaunchedEffect(map, accent) { map.putPin(accent, density) }

    Overlay(map, "outline", listOf(state.selection?.outline, accent), outlineLook(accent.hex())) { state.selection?.outline?.let(::outlineThings) }
    Overlay(map, "trip-gaps", listOf(state.directions?.trip), gapLook()) { state.directions?.let(::gapThings) }
    Overlay(map, "trip", listOf(state.directions?.trip), lineLook(order = 2)) { state.directions?.let(::tripThings) }
    Overlay(map, "saved-route", listOf(state.routeLine), lineLook(order = 2)) {
        state.routeLine?.takeIf { it.geometry.size > 1 }?.let { route ->
            val line = route.geometry.map { Coordinates(it[1], it[0]) }
            JsonArray(listOf(lineThing("route", line, getTravelModeColor(route.mode), getTravelModeCaseColor(route.mode))))
        }
    }
    Overlay(map, "stops", listOf(state.directions?.stops, ink, halo), dotLook(order = 3, "#ffffff", ink, ink, halo)) {
        state.directions?.stops?.let { stops -> JsonArray(stops.map { pointThing(it.index.toString(), it.point, it.label) }) }
    }
    Overlay(map, SEARCH_OVERLAY, listOf(state.searchResults, accent, ink, halo), dotLook(order = 4, accent.hex(), "#ffffff", ink, halo)) {
        state.searchResults?.let { places ->
            JsonArray(places.mapNotNull { place -> place.geometry?.value?.center?.let { pointThing(place.id, it, place.name?.value) } })
        }
    }
    Overlay(map, "pin", listOf(state.selection?.center, state.contextPin), pinLook()) {
        JsonArray(
            listOfNotNull(
                state.selection?.center?.let { pointThing("place", it, null) },
                state.contextPin?.let { pointThing("dropped", it.point, null) },
            ),
        )
    }
}

/** Keeps one overlay as [things] says, open only while there are any. */
@Composable
private fun Overlay(map: ResselMap, name: String, keys: List<Any?>, look: JsonObject, things: () -> JsonArray?) {
    LaunchedEffect(map, name, keys, look) {
        val list = things().orEmpty()
        if (list.isEmpty()) return@LaunchedEffect map.closeOverlay(name)
        map.openOverlay(name, look.toString())
        map.setOverlay(name, JsonArray(list).toString())
    }
    DisposableEffect(map, name) { onDispose { map.closeOverlay(name) } }
}

private fun Int.hex() = "#%06x".format(this and 0xFFFFFF)

private fun look(order: Int, slot: String = "label", part: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject {
    put("slot", slot)
    put("order", order)
    part()
}

private fun lineLook(order: Int) = look(order) {
    putJsonObject("lines") {
        put("color", get("color"))
        put("casing", get("case"))
        put("width", 6)
        put("casingWidth", 1)
        put("cap", "round")
    }
}

private fun gapLook() = look(order = 1) {
    putJsonObject("lines") {
        put("color", CONNECTOR)
        put("casing", CONNECTOR_CASE)
        put("width", 4)
        put("casingWidth", 1)
        putJsonArray("dash") {
            add(JsonPrimitive(1.5))
            add(JsonPrimitive(1))
        }
    }
}

private fun outlineLook(accent: String) = look(order = 0, slot = "road") {
    putJsonObject("areas") {
        put("color", accent)
        put("opacity", 0.08)
        put("edge", accent)
        put("edgeWidth", 2)
    }
    putJsonObject("lines") {
        put("color", accent)
        put("opacity", 0.75)
        put("width", 3)
        put("cap", "round")
    }
}

private fun dotLook(order: Int, fill: String, edge: String, ink: String, halo: String) = look(order) {
    putJsonObject("circles") {
        put("radius", 7)
        put("color", fill)
        put("edge", edge)
        put("edgeWidth", 2)
    }
    putJsonObject("points") { put("label", get("label")) }
    putJsonObject("text") {
        put("size", 13)
        put("color", ink)
        put("halo", halo)
        put("haloWidth", 1.5)
        put("gap", 8)
    }
}

private fun pinLook() = look(order = 5) {
    putJsonObject("points") {
        putJsonArray("icon") {
            add(JsonPrimitive("literal"))
            add(JsonPrimitive(PIN))
        }
        put("whenCrowded", "show")
    }
}

private fun get(property: String) = JsonArray(listOf(JsonPrimitive("get"), JsonPrimitive(property)))

private fun position(at: Coordinates) = JsonArray(listOf(JsonPrimitive(at.lng), JsonPrimitive(at.lat)))

private fun thing(id: String, type: String, coordinates: JsonElement, properties: Map<String, String>) = buildJsonObject {
    put("type", "Feature")
    put("id", id)
    putJsonObject("geometry") {
        put("type", type)
        put("coordinates", coordinates)
    }
    putJsonObject("properties") { properties.forEach { (name, value) -> put(name, value) } }
}

private fun pointThing(id: String, at: Coordinates, label: String?) = thing(id, "Point", position(at), mapOf("label" to label.orEmpty()))

private fun lineThing(id: String, line: List<Coordinates>, color: String, case: String) =
    thing(id, "LineString", JsonArray(line.map(::position)), mapOf("color" to color, "case" to case))

/** The selection's GeoJSON, a feature or a bare geometry, as one thing. */
internal fun outlineThings(geoJson: String): JsonArray? {
    val shape = runCatching { Json.parseToJsonElement(geoJson) }.getOrNull() as? JsonObject ?: return null
    fun feature(geometry: JsonElement?) = (geometry as? JsonObject)?.let {
        buildJsonObject {
            put("type", "Feature")
            put("id", "outline")
            put("geometry", it)
            putJsonObject("properties") {}
        }
    }
    val type = (shape["type"] as? JsonPrimitive)?.content
    val feature = if (type == "Feature") feature(shape["geometry"]) else feature(shape)
    return feature?.let { JsonArray(listOf(it)) }
}

private fun tripThings(drawing: DirectionsDrawing): JsonArray? {
    val trip = drawing.trip ?: return null
    val replaced = replacedTransferWalks(trip.segments.map(GuidanceSegment::of))
    return buildJsonArray {
        trip.segments.forEachIndexed { i, segment ->
            if (segment.geometry.size < 2 || i in replaced) return@forEachIndexed
            val line = segment.geometry.map { Coordinates(it.lat, it.lng) }
            add(lineThing("$i", line, getSegmentColor(segment.mode, segment.lineColor), getSegmentCaseColor(segment.mode, segment.lineColor)))
        }
    }
}

private fun gapThings(drawing: DirectionsDrawing): JsonArray? {
    val trip = drawing.trip ?: return null
    return buildJsonArray {
        trip.segments.zipWithNext().forEachIndexed { i, (a, b) ->
            val from = a.geometry.lastOrNull() ?: return@forEachIndexed
            val to = b.geometry.firstOrNull() ?: return@forEachIndexed
            if (from != to) add(lineThing("$i", listOf(Coordinates(from.lat, from.lng), Coordinates(to.lat, to.lng)), CONNECTOR, CONNECTOR_CASE))
        }
    }
}

/** A plain map pin. The picture's middle is what stands on the place, so its lower half is empty. */
private fun ResselMap.putPin(color: Int, density: Float) {
    val size = PIN_DP * density
    val bitmap = createBitmap(size.toInt(), (size * 2).toInt())
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val middle = size / 2
    val radius = size * 0.34f
    val head = size * 0.38f
    fun drop(grown: Float) = Path().apply {
        addCircle(middle, head, radius + grown, Path.Direction.CW)
        op(
            Path().apply {
                moveTo(middle - (radius + grown) * 0.86f, head + radius * 0.5f)
                lineTo(middle, size - density + grown * 0.5f)
                lineTo(middle + (radius + grown) * 0.86f, head + radius * 0.5f)
                close()
            },
            Path.Op.UNION,
        )
    }
    paint.color = android.graphics.Color.WHITE
    canvas.drawPath(drop(1.5f * density), paint)
    paint.color = color
    canvas.drawPath(drop(0f), paint)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(middle, head, radius * 0.38f, paint)
    val pixels = ByteBuffer.allocate(bitmap.byteCount)
    // A bitmap keeps its colours multiplied by their opacity, as the library wants them.
    bitmap.copyPixelsToBuffer(pixels)
    putPicture(PIN, bitmap.width.toLong(), bitmap.height.toLong(), density.toDouble(), pixels.array(), false)
    bitmap.recycle()
}
