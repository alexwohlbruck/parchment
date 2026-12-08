package app.parchment.lib.canvas

import kotlin.random.Random
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/canvas-body.ts. Every edit returns a new body; nothing is changed in place.

/** `newCanvasId`: `cl` a layer, `cg` a group, `an` a mark, then 8 base-36 characters. */
fun newCanvasId(kind: String, random: Random = Random.Default): String {
    val alphabet = "0123456789abcdefghijklmnopqrstuvwxyz"
    return "$kind-" + (1..8).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
}

/** `cloneCanvasBody`: an older body gains its `annotations` bucket. */
fun openCanvasBody(json: JsonObject?): CanvasBody {
    val body = json ?: JsonObject(mapOf("layers" to JsonArray(emptyList())))
    return CanvasBody(if (body["annotations"] is JsonArray) body else body.with("annotations", JsonArray(emptyList())))
}

private fun CanvasBody.mapObjects(key: String, id: String, change: (JsonObject) -> JsonObject): CanvasBody =
    with(key, JsonArray(json.objects(key).map { if (it.str("id") == id) change(it) else it }))

fun patchAnnotation(body: CanvasBody, id: String, patch: Map<String, JsonElement>): CanvasBody =
    body.mapObjects("annotations", id) { it.patched(patch) }

fun replaceAnnotation(body: CanvasBody, annotation: CanvasAnnotation): CanvasBody =
    body.mapObjects("annotations", annotation.id) { annotation.json }

fun removeAnnotation(body: CanvasBody, id: String): CanvasBody =
    removeFromStack(body.with("annotations", JsonArray(body.json.objects("annotations").filter { it.str("id") != id })), id)

fun patchLayer(body: CanvasBody, id: String, patch: Map<String, JsonElement>): CanvasBody =
    body.mapObjects("layers", id) { it.patched(patch) }

fun removeLayer(body: CanvasBody, id: String): CanvasBody =
    removeFromStack(body.with("layers", JsonArray(body.json.objects("layers").filter { it.str("id") != id })), id)

fun patchGroup(body: CanvasBody, id: String, patch: Map<String, JsonElement>): CanvasBody =
    body.mapObjects("groups", id) { it.patched(patch) }

/** Files [id] in [destination], opening a folded destination on the way. */
fun fileInDestination(next: CanvasBody, id: String, destination: String?): CanvasBody {
    val filed = addToStack(next, id, destination)
    if (destination == null) return filed
    return patchGroup(filed, destination, mapOf("collapsed" to JsonPrimitive(false)))
}

fun addLayer(body: CanvasBody, layer: JsonObject, destination: String?): CanvasBody =
    fileInDestination(body.with("layers", JsonArray(body.json.objects("layers") + layer)), layer.str("id").orEmpty(), destination)

fun addAnnotation(body: CanvasBody, annotation: JsonObject, destination: String?): CanvasBody =
    fileInDestination(body.with("annotations", JsonArray(body.json.objects("annotations") + annotation)), annotation.str("id").orEmpty(), destination)

fun addGroup(body: CanvasBody, group: JsonObject, destination: String?): CanvasBody =
    fileInDestination(body.with("groups", JsonArray(body.json.objects("groups") + group)), group.str("id").orEmpty(), destination)

fun newGroup(name: String, random: Random = Random.Default): JsonObject = JsonObject(
    mapOf("id" to JsonPrimitive(newCanvasId("cg", random)), "name" to JsonPrimitive(name), "visible" to JsonPrimitive(true), "children" to JsonArray(emptyList())),
)

fun setMapSettings(body: CanvasBody, settings: JsonObject?): CanvasBody = body.with("mapSettings", settings)

fun setCamera(body: CanvasBody, camera: CanvasCamera?): CanvasBody = body.with("camera", camera?.toJson())
