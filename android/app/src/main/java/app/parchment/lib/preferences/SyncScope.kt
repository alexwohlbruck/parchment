package app.parchment.lib.preferences

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// The web's `sync-scope.ts`. A null element is an absent value (the web's `undefined`).

private fun valueAt(source: JsonElement?, keys: List<String>): JsonElement? =
    keys.fold(source) { node, key -> (node as? JsonObject)?.get(key) }

private fun withValueAt(target: JsonElement?, keys: List<String>, value: JsonElement?): JsonObject {
    val base = target as? JsonObject ?: JsonObject(emptyMap())
    val key = keys.first()
    val next = if (keys.size > 1) withValueAt(base[key], keys.drop(1), value) else value
    return JsonObject(if (next == null) base - key else base + (key to next))
}

/** Copies [target], taking the value at each dot path from [source]; an empty path takes all of [source]. */
fun overlayPaths(target: JsonElement?, source: JsonElement?, paths: List<String>): JsonElement? =
    paths.fold(target) { result, path ->
        if (path.isEmpty()) source else withValueAt(result, path.split('.'), valueAt(source, path.split('.')))
    }

/** Paths below [prefix] named by [keys], relative to it; `""` when [prefix] itself is named. */
fun pathsUnder(keys: Collection<String>, prefix: String): List<String> = keys.mapNotNull { key ->
    when {
        key == prefix -> ""
        key.startsWith("$prefix.") -> key.removePrefix("$prefix.")
        else -> null
    }
}

/** Deep equality for JSON values, ignoring key order. */
fun sameValue(a: JsonElement?, b: JsonElement?): Boolean = when {
    a == b -> true
    a is JsonArray && b is JsonArray -> a.size == b.size && a.indices.all { sameValue(a[it], b[it]) }
    a is JsonObject && b is JsonObject -> a.keys == b.keys && a.keys.all { sameValue(a[it], b[it]) }
    else -> false
}
