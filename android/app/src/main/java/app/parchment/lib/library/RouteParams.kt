package app.parchment.lib.library

import app.parchment.types.SavedRoute
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * A route save as the queue holds it (`CreateRouteParams`): plain fields, sealed only when it replays, since the
 * envelopes name the id the server mints.
 */
data class RouteParams(val mode: String, val scheme: String, val metadata: JsonObject, val body: JsonObject) {
    fun json(): JsonObject = JsonObject(
        metadata + mapOf("mode" to JsonPrimitive(mode), "scheme" to JsonPrimitive(scheme), "isPublic" to JsonPrimitive(false), "body" to body),
    )

    /** The row shown until the create replays: the body and stat columns, with the name held in memory. */
    fun local(id: String, now: String): SavedRoute {
        val stats = body["stats"] as? JsonObject
        fun stat(key: String) = (stats?.get(key) as? JsonPrimitive)?.doubleOrNull
        val shareable = scheme != "user-e2ee"
        return SavedRoute(
            id = id, mode = mode, scheme = scheme, body = body, createdAt = now, updatedAt = now,
            distance = stat("distance").takeIf { shareable }, duration = stat("duration").takeIf { shareable },
            elevationGain = stat("elevationGain").takeIf { shareable }, elevationLoss = stat("elevationLoss").takeIf { shareable },
            name = text("name"), description = text("description"), icon = text("icon"), iconColor = text("iconColor"),
        )
    }

    private fun text(key: String) = (metadata[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        private val METADATA = listOf("name", "description", "icon", "iconPack", "iconColor")

        fun from(json: JsonObject?): RouteParams? {
            val mode = json?.get("mode")?.jsonPrimitive?.content ?: return null
            val body = json["body"] as? JsonObject ?: return null
            return RouteParams(mode, json["scheme"]?.jsonPrimitive?.content ?: "server-key",
                JsonObject(json.filterKeys { it in METADATA }), body)
        }
    }
}
