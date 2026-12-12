package app.parchment.lib.place

/** The place id a saved place opens as (`getBookmarkPlaceId`): OSM first, then coordinates, then any provider. */
fun savedPlaceId(externalIds: Map<String, String>?): String? {
    val ids = externalIds.orEmpty()
    val (key, value) = when {
        ids["osm"] != null -> "osm" to ids.getValue("osm")
        ids["coords"] != null -> "coords" to ids.getValue("coords")
        else -> ids.entries.firstOrNull()?.toPair() ?: return null
    }
    return if (key.isEmpty() || value.isEmpty()) null else "$key/$value"
}
