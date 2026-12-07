package app.parchment.lib.search

import app.parchment.types.QueryIntent

// The web's lib/search/filter-query.ts and query-intent.ts.

/** The `sort` and `f.<id>` route params for the current filters: only what differs from the defaults. */
fun filtersToQuery(defs: List<FilterDef>, filters: FilterValues, sortBy: String): Map<String, String> = buildMap {
    if (sortBy != DEFAULT_SORT) put("sort", sortBy)
    for (def in defs) {
        val value = filters[def.id].orEmpty()
        if (value.isEmpty()) continue
        put("f.${def.id}", if (def.type == FilterType.Toggle) FILTER_ON else value.joinToString(","))
    }
}

/** The filter one route param sets, or null when it isn't a filter [defs] know. `f.openNow` is an old link's Open now. */
fun parseFilterParam(key: String, raw: String, defs: List<FilterDef>): Pair<String, List<String>>? {
    if (!key.startsWith("f.")) return null
    if (key == "f.openNow") return HOURS_FILTER_ID to listOf("now")
    val id = key.removePrefix("f.")
    val def = defs.firstOrNull { it.id == id } ?: return null
    return id to when (def.type) {
        FilterType.Toggle -> if (raw == "1" || raw == "yes") listOf(FILTER_ON) else emptyList()
        FilterType.MultiSelect -> raw.split(',').filter { it.isNotEmpty() }
        else -> listOf(raw).filter { it.isNotEmpty() }
    }
}

/** The results filters, keyed like the route's `f.` params, that a browse intent asks for. */
fun intentFilters(intent: QueryIntent): Map<String, String> = buildMap {
    when {
        intent.openUntil != null -> put(HOURS_FILTER_ID, "until@${intent.openUntil}")
        intent.openAt != null -> put(HOURS_FILTER_ID, "at@${intent.openAt}")
        intent.openNow == true -> put(HOURS_FILTER_ID, "now")
    }
    intent.tags.orEmpty().forEach { (key, value) -> put("tag:$key", value) }
}
