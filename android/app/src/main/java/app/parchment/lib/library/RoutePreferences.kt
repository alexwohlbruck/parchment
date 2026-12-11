package app.parchment.lib.library

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// What a drawn route is planned for (`RoutePreferences`), and the web's lib/library/route-preferences.ts.

/** [bicycleType] is `Road` or `Mountain`; null is a hybrid. */
data class RoutePreferences(val avoidHills: Boolean = false, val preferPaved: Boolean = false, val bicycleType: String? = null) {
    /** The engine's routing preferences; driving takes none. */
    fun routing(mode: String): JsonObject = buildJsonObject {
        if (mode == "driving") return@buildJsonObject
        if (avoidHills) put("hills", 0)
        if (mode == "cycling") {
            if (preferPaved) put("surfaceQuality", 1)
            bicycleType?.let { put("bicycleType", it) }
        }
    }

    /** The preferences that change the route in [mode], so switching modes doesn't carry stale ones into a save. */
    fun saved(mode: String): JsonObject? {
        if (mode == "driving") return null
        val out = buildJsonObject {
            if (avoidHills) put("avoidHills", true)
            if (mode == "cycling") {
                if (preferPaved) put("preferPaved", true)
                bicycleType?.let { put("bicycleType", it) }
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    companion object {
        fun from(json: JsonElement?): RoutePreferences {
            val o = json as? JsonObject ?: return RoutePreferences()
            return RoutePreferences(
                avoidHills = (o["avoidHills"] as? JsonPrimitive)?.booleanOrNull ?: false,
                preferPaved = (o["preferPaved"] as? JsonPrimitive)?.booleanOrNull ?: false,
                bicycleType = (o["bicycleType"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
            )
        }
    }
}
