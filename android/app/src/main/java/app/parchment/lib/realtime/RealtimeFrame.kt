package app.parchment.lib.realtime

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** An inbound text frame. `transit:vehicles` carries no [id] or [timestamp]. */
data class RealtimeFrame(val event: String, val payload: JsonElement, val id: String? = null, val timestamp: String? = null) {
    companion object {
        /** Null for unparseable JSON, a non-object, or a frame without `event`. */
        fun parse(text: String): RealtimeFrame? {
            val root = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            } ?: return null
            val event = root.string("event")?.takeIf { it.isNotEmpty() } ?: return null
            return RealtimeFrame(event, root["payload"] ?: JsonNull, root.string("id"), root.string("timestamp"))
        }

        private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
