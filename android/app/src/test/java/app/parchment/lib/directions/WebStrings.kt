package app.parchment.lib.directions

import app.parchment.lib.i18n.MessageFormat
import app.parchment.lib.i18n.Translate
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `t()` over the web's own i18n JSON, so ported tests read the strings users see. */
fun webTranslate(locale: String = "en-US"): Translate {
    val root = Json.parseToJsonElement(File("../../web/src/lib/i18n/$locale.json").readText()) as JsonObject
    fun lookup(key: String): String? {
        var node: Any? = root
        for (part in key.split('.')) node = (node as? JsonObject)?.get(part)
        return (node as? JsonPrimitive)?.content
    }
    return Translate { key, args, count ->
        val message = lookup(key) ?: error("Missing $key in $locale")
        MessageFormat.format(message, named = args, count = count, resolve = ::lookup)
    }
}
