package app.parchment.lib.canvas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// server/src/types/canvas.types.ts, read through the JSON it arrives as so every field the app doesn't know survives a write.

/** `[lng, lat]`, as GeoJSON orders them. */
typealias Position = List<Double>

/** The canvas document. Two bodies are the same edit only when [json] is the same object. */
@JvmInline
value class CanvasBody(val json: JsonObject) {
    val layers: List<CanvasLayer> get() = json.objects("layers").map(::CanvasLayer)
    val annotations: List<CanvasAnnotation> get() = json.objects("annotations").map(::CanvasAnnotation)
    val groups: List<CanvasGroup> get() = json.objects("groups").map(::CanvasGroup)
    val order: List<String>? get() = (json["order"] as? JsonArray)?.mapNotNull { it.str() }
    val camera: CanvasCamera? get() = (json["camera"] as? JsonObject)?.let(CanvasCamera::from)
    val mapSettings: JsonObject? get() = json["mapSettings"] as? JsonObject

    fun with(key: String, value: JsonElement?): CanvasBody = CanvasBody(json.with(key, value))
}

/** `CanvasLayer`, a union on [kind]: style, library, collection, data, route or people. */
@JvmInline
value class CanvasLayer(val json: JsonObject) {
    val id: String get() = json.str("id").orEmpty()
    val kind: String get() = json.str("kind").orEmpty()
    val visible: Boolean get() = json.bool("visible") ?: true
    val name: String? get() = json.str("name")?.takeIf { it.isNotEmpty() }
    val layerId: String? get() = json.str("layerId")
    val collectionId: String? get() = json.str("collectionId")
    val routeId: String? get() = json.str("routeId")
    val color: String? get() = json.str("color")
    val icon: String? get() = json.str("icon")
    val iconColor: String? get() = json.str("iconColor")
    val configuration: JsonObject? get() = json["configuration"] as? JsonObject
    val render: String get() = json.str("render") ?: "points"
    val data: JsonObject? get() = json["data"] as? JsonObject
    val url: String? get() = json.str("url")?.takeIf { it.isNotEmpty() }
    val style: JsonObject? get() = json["style"] as? JsonObject
    val features: List<JsonObject> get() = data?.objects("features").orEmpty()
}

@JvmInline
value class CanvasAnnotation(val json: JsonObject) {
    val id: String get() = json.str("id").orEmpty()
    val tool: String get() = json.str("tool").orEmpty()
    val positions: List<Position> get() = positionsOf(json["positions"])
    val radiusMeters: Double? get() = json.num("radiusMeters")
    val routed: JsonObject? get() = json["routed"] as? JsonObject
    val routedGeometry: List<Position>? get() = routed?.let { positionsOf(it["geometry"]) }
    val isochrone: JsonObject? get() = json["isochrone"] as? JsonObject
    val isochroneRings: List<List<Position>>? get() = (isochrone?.get("geometry") as? JsonArray)?.map(::positionsOf)
    val label: String? get() = json.str("label")
    val labelPosition: String? get() = json.str("labelPosition")
    val labelVisible: Boolean? get() = json.bool("labelVisible")
    val visible: Boolean get() = json.bool("visible") != false
    val color: String? get() = json.str("color")
    val icon: String? get() = json.str("icon")

    fun string(key: String): String? = json.str(key)
    fun number(key: String): Double? = json.num(key)
}

@JvmInline
value class CanvasGroup(val json: JsonObject) {
    val id: String get() = json.str("id").orEmpty()
    val name: String get() = json.str("name").orEmpty()
    val visible: Boolean get() = json.bool("visible") ?: true
    val collapsed: Boolean get() = json.bool("collapsed") == true
    val children: List<String> get() = (json["children"] as? JsonArray)?.mapNotNull { it.str() }.orEmpty()
}

data class CanvasCamera(val lng: Double, val lat: Double, val zoom: Double, val bearing: Double = 0.0, val pitch: Double = 0.0) {
    fun toJson(): JsonObject = JsonObject(
        buildMap {
            put("center", JsonArray(listOf(JsonPrimitive(lng), JsonPrimitive(lat))))
            put("zoom", JsonPrimitive(zoom))
            if (bearing != 0.0) put("bearing", JsonPrimitive(bearing))
            if (pitch != 0.0) put("pitch", JsonPrimitive(pitch))
        },
    )

    companion object {
        fun from(json: JsonObject): CanvasCamera? {
            val center = (json["center"] as? JsonArray)?.mapNotNull { it.num() }?.takeIf { it.size == 2 } ?: return null
            return CanvasCamera(center[0], center[1], json.num("zoom") ?: return null, json.num("bearing") ?: 0.0, json.num("pitch") ?: 0.0)
        }
    }
}

/** The eight map settings a canvas can carry, in the order its menu lists them (`CANVAS_MAP_SETTING_KEYS`). */
val CANVAS_MAP_SETTING_KEYS = listOf("objects3d", "terrain3d", "hdRoads", "indoorMaps", "poiLabels", "roadLabels", "transitLabels", "placeLabels")

internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
internal fun JsonObject.str(key: String): String? = this[key].str()
internal fun JsonObject.num(key: String): Double? = this[key].num()
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

/** A copy with [key] set, or removed for a null. */
fun JsonObject.with(key: String, value: JsonElement?): JsonObject =
    if (value == null) JsonObject(this - key) else JsonObject(this + (key to value))

/** A copy with every entry of [patch] set; a [JsonNull] value removes its key, as spreading `undefined` drops it. */
fun JsonObject.patched(patch: Map<String, JsonElement>): JsonObject {
    val next = toMutableMap()
    for ((key, value) in patch) if (value is JsonNull) next.remove(key) else next[key] = value
    return JsonObject(next)
}

fun positionsOf(element: JsonElement?): List<Position> =
    (element as? JsonArray)?.mapNotNull { point -> (point as? JsonArray)?.mapNotNull { it.num() }?.takeIf { it.size >= 2 } }.orEmpty()

fun positionsJson(positions: List<Position>): JsonArray = JsonArray(positions.map { p -> JsonArray(p.map(::JsonPrimitive)) })

internal fun strings(values: List<String>): JsonArray = JsonArray(values.map(::JsonPrimitive))
