package app.parchment.lib.library

// The web's lib/library/external-ids.ts.

typealias ExternalIds = Map<String, String>

/** Two records name the same place when any provider gives them the same id. */
fun isSamePlace(a: ExternalIds, b: ExternalIds): Boolean = a.any { (provider, id) -> b[provider] == id }
