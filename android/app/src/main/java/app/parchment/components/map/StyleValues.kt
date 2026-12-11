package app.parchment.components.map

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PaintPropertyValue
import org.maplibre.android.style.layers.PropertyValue

/** Style-spec paint properties, as exported JSON, in the engine's form. */
internal fun paintValues(paint: JsonObject): Array<PropertyValue<*>> =
    paint.mapNotNull { (name, value) -> engineValue(value)?.let { PaintPropertyValue(name, it) } }.toTypedArray()

private fun engineValue(value: JsonElement): Any? = when (value) {
    is JsonArray -> Expression.raw(value.toString())
    is JsonPrimitive -> when {
        value.isString -> value.content
        else -> value.booleanOrNull ?: value.doubleOrNull?.toFloat()
    }
    else -> null
}

/** The halo behind the app's own map labels, by style flavour. */
internal val LABEL_HALO = mapOf("light" to "#FFFFFF", "dark" to "#0D0D0D")
