package app.parchment.lib.preferences

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

// The web's `setting-validators.ts`: each synced section's fields, and what each will accept.

typealias Validator = (JsonElement?) -> Boolean
typealias Validators = Map<String, Validator>

fun oneOf(values: Collection<String>): Validator = { it is JsonPrimitive && it.isString && it.content in values }

val isBoolean: Validator = { it is JsonPrimitive && !it.isString && it.booleanOrNull != null }

val isStringArray: Validator = { it is JsonArray && it.all { item -> item is JsonPrimitive && item.isString } }

/** The settings in [stored] this app knows and can use; anything else is left out. */
fun pickValid(validators: Validators, stored: JsonElement?): JsonObject {
    val raw = stored as? JsonObject ?: return JsonObject(emptyMap())
    return JsonObject(raw.filter { (key, value) -> validators[key]?.invoke(value) == true })
}

/** [source] narrowed to the settings that have a validator. */
fun pickKnown(validators: Validators, source: JsonObject): JsonObject = JsonObject(source.filterKeys { it in validators })
