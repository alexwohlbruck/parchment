package app.parchment.lib.mapstyle

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

const val TILES_PLACEHOLDER = "{{tiles}}"
const val ASSETS_PLACEHOLDER = "{{assets}}"

/** The map's projection setting, as MapLibre names it. */
enum class MapProjection(val id: String) { Globe("globe"), Mercator("mercator") }

/** An exported style with its origins filled in: tiles from [server]'s proxy, assets from [webOrigin]. */
fun resolvePlaceholders(style: String, server: String, webOrigin: String): String =
    style.replace(TILES_PLACEHOLDER, "${server.trimEnd('/')}/proxy/barrelman")
        .replace(ASSETS_PLACEHOLDER, webOrigin.trimEnd('/'))

/** The export leaves the projection out, so it is set on the style as the web does before loading it. */
fun withProjection(style: String, projection: MapProjection): String {
    val root = Json.parseToJsonElement(style).jsonObject
    val projected = JsonObject(root + ("projection" to buildJsonObject { put("type", JsonPrimitive(projection.id)) }))
    return projected.toString()
}
