package app.parchment.lib.mapstyle

import app.parchment.lib.color.parseCssColor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The style's `sky.fog-color`, the colour the web's terrain hazes into at the horizon, as an ARGB colour int. */
fun skyFogColor(styleJson: String): Int? {
    val style = runCatching { Json.parseToJsonElement(styleJson) }.getOrNull() as? JsonObject ?: return null
    val fog = (style["sky"] as? JsonObject)?.get("fog-color") as? JsonPrimitive ?: return null
    return if (fog.isString) parseCssColor(fog.content) else null
}
