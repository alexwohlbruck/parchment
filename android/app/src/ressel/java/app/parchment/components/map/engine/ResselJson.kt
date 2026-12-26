package app.parchment.components.map.engine

import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.map.MapCamera
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What the library says happened, as far as the app listens. Points are in dp. */
internal sealed interface ResselEvent {
    data class CameraStart(val byPerson: Boolean) : ResselEvent
    data class CameraEnd(val byPerson: Boolean) : ResselEvent
    data class Press(val at: Coordinates, val x: Float, val y: Float) : ResselEvent

    /** [poi] is the map's own place under the tap and [poiAt] where it is; [overlays] the app's own things, nearest first, as overlay and id. */
    data class Tap(
        val at: Coordinates,
        val x: Float,
        val y: Float,
        val poi: TappedPoi? = null,
        val poiAt: Coordinates? = null,
        val overlays: List<Pair<String, String>> = emptyList(),
        val onOwnPlace: Boolean = false,
        /** The transit network's station or bullet on top, by the names its tiles use, unless a place of the map covers it. */
        val transit: Map<String, String>? = null,
        val transitAt: Coordinates? = null,
    ) : ResselEvent {
        /** The id of the thing tapped in [overlay]. */
        fun hit(overlay: String): String? = overlays.firstOrNull { it.first == overlay }?.second
    }
}

private fun parse(text: String?): JsonElement? = text?.takeIf { it.isNotEmpty() }?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() }

private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun readResselCamera(text: String?): MapCamera? {
    val camera = parse(text) as? JsonObject ?: return null
    return MapCamera(
        camera.number("lat") ?: return null, camera.number("lon") ?: return null, camera.number("zoom") ?: return null,
        camera.number("bearing") ?: 0.0, camera.number("pitch") ?: 0.0,
    )
}

private fun position(value: JsonElement?): Coordinates? =
    (value as? JsonObject)?.let { Coordinates(it.number("lat") ?: return null, it.number("lon") ?: return null) }

internal fun readResselPosition(text: String?): Coordinates? = position(parse(text))

private fun pair(value: JsonElement?): Pair<Double, Double>? {
    val numbers = (value as? JsonArray)?.map { (it as? JsonPrimitive)?.doubleOrNull ?: return null } ?: return null
    return if (numbers.size == 2) numbers[0] to numbers[1] else null
}

internal fun readResselPair(text: String?): Pair<Double, Double>? = pair(parse(text))

/** One for each place asked about, null where the map can't show it. */
internal fun readResselPairs(text: String?): List<Pair<Double, Double>?> = (parse(text) as? JsonArray).orEmpty().map(::pair)

internal fun readResselOutline(text: String?): List<Coordinates> =
    (parse(text) as? JsonArray).orEmpty().mapNotNull { corner -> pair(corner)?.let { (lon, lat) -> Coordinates(lat, lon) } }

internal fun readResselEvents(text: String): List<ResselEvent> =
    (parse(text) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::event) }

/** What the engine calls the user's own position in a tap. */
private const val OWN_PLACE = "own"

private fun event(event: JsonObject): ResselEvent? {
    val byPerson = event.text("cause") == "person"
    when (event.text("type")) {
        "camerastart" -> return ResselEvent.CameraStart(byPerson)
        "cameraend" -> return ResselEvent.CameraEnd(byPerson)
        "tap", "press" -> Unit
        else -> return null
    }
    // A tap on the sky is at no place.
    val at = position(event["at"]) ?: return null
    val screen = event["screen"] as? JsonObject ?: return null
    val x = screen.number("x")?.toFloat() ?: return null
    val y = screen.number("y")?.toFloat() ?: return null
    if (event.text("type") == "press") return ResselEvent.Press(at, x, y)
    val hits = (event["hits"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    val place = hits.firstOrNull { it.text("kind") == "place" && it["osm"] is JsonObject }
    val osm = place?.get("osm") as? JsonObject
    val transit = transitHit(hits)
    val id = osm?.text("id")?.toLongOrNull()
    return ResselEvent.Tap(
        at, x, y,
        poi = id?.let { TappedPoi(osm.text("type") ?: return@let null, it, place.text("name")) },
        poiAt = position(place?.get("at")),
        overlays = hits.filter { it.text("kind") == "overlay" }.mapNotNull { hit -> hit.text("source")?.let { source -> hit.text("key")?.let { source to it } } },
        onOwnPlace = hits.any { it.text("key") == OWN_PLACE },
        transit = transit?.let(::transitProperties),
        transitAt = position(transit?.get("at")),
    )
}

/** A tap on a line itself is not one on its bullet. */
private fun transitHit(hits: List<JsonObject>): JsonObject? = hits.firstOrNull { hit ->
    when (hit.text("kind")) {
        "place", "station" -> true
        "line" -> "along" !in hit
        else -> false
    }
}?.takeIf { it.text("kind") != "place" }

private fun transitProperties(hit: JsonObject): Map<String, String> {
    if (hit.text("kind") == "station") {
        val osm = hit["osm"] as? JsonObject ?: return mapOf("gtfs_ids" to hit.text("key").orEmpty())
        return mapOf("osm" to "${osm.text("type")}/${osm.text("id")}")
    }
    val about = hit["properties"] as? JsonObject
    return listOf("route" to "token", "mode" to "mode", "_feed" to "feed").mapNotNull { (to, from) -> about?.text(from)?.let { to to it } }.toMap()
}

/** A step of the engine's start, `STEP MS`, and its milliseconds since the map was opened; null for anything else. */
internal fun readResselStart(about: String): Pair<String, Long>? {
    val (step, ms) = about.split(' ').takeIf { it.size == 2 } ?: return null
    return ms.toLongOrNull()?.takeIf { step.isNotEmpty() }?.let { step to it }
}

/** An ARGB colour as the library's `0xRRGGBBAA`. */
internal fun Int.rgba(): Long = (this.toLong() and 0xFFFFFF shl 8) or (this ushr 24).toLong()

internal const val WHITE = 0xFFFFFFFFL

/** The satellite basemaps' pictures, top first, or the map's own ground without any. 3D tiles are left out. */
internal fun groundJson(imagery: List<ImagerySource>): String {
    val pictures = imagery.filter { it.kind == ImagerySource.Kind.Raster && it.source["tiles"] is JsonArray }
    if (pictures.isEmpty()) return "map"
    return buildJsonObject {
        putJsonArray("imagery") {
            pictures.forEach { picture ->
                add(
                    buildJsonObject {
                        put("tiles", picture.source.getValue("tiles"))
                        mapOf("tileSize" to "tileSize", "minzoom" to "minZoom", "maxzoom" to "maxZoom", "scheme" to "scheme", "attribution" to "credit")
                            .forEach { (from, to) -> picture.source[from]?.let { put(to, it) } }
                        (picture.source["bounds"] as? JsonArray)?.takeIf { it.size == 4 }?.let { (west, south, east, north) ->
                            putJsonObject("bounds") {
                                put("west", west)
                                put("south", south)
                                put("east", east)
                                put("north", north)
                            }
                        }
                    },
                )
            }
        }
    }.toString()
}

private val PLACE_NAMES = listOf("places", "nature")
private val ROAD_NAMES = listOf("roads", "routes")
private val POI_NAMES = listOf("food", "shops", "culture", "health", "outdoors", "education", "lodging", "civic", "other")

/** What of the map shows, in the groups the web's `ressel-strategy.ts` switches. */
internal fun partsJson(labels: LabelSettings, buildings: Boolean, objects: Boolean, roads: Boolean, network: Boolean): String = buildJsonObject {
    put("buildings", buildings)
    put("facades", buildings)
    put("landmarks", buildings)
    put("trees", objects)
    put("roads", roads)
    putJsonObject("names") {
        PLACE_NAMES.forEach { put(it, labels.placeLabels) }
        ROAD_NAMES.forEach { put(it, labels.roadLabels) }
        POI_NAMES.forEach { put(it, labels.poi) }
        put("airports", labels.transit)
        put("transport", labels.transit && !network)
    }
}.toString()

/** The app turns the map to north or the street grid itself, by the settings. */
internal const val NO_SNAPPING = """{"snapNorth":0}"""

/** What fingers may do while the app draws on the map. */
internal fun gesturesJson(scroll: Boolean, doubleTap: Boolean): String = buildJsonObject {
    put("pan", scroll)
    put("doubleTapZoom", doubleTap)
    put("doubleTapDrag", doubleTap)
}.toString()
