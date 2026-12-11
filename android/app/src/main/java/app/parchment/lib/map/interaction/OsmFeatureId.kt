package app.parchment.lib.map.interaction

/** An OSM element from a vector-tile feature id. */
data class OsmFeature(val type: String, val osmId: Long)

/** Planetiler encodes `osm_id × 10 + code`, code 1 = node, 2 = way, 3 = relation. Anything else is null. */
fun parsePlanetilerOsmId(featureId: Any?): OsmFeature? {
    val id = when (featureId) {
        is Double, is Float -> (featureId as Number).toDouble().takeIf { it % 1.0 == 0.0 }?.toLong()
        is Number -> featureId.toLong()
        is String -> featureId.trim().toLongOrNull()
        else -> null
    } ?: return null
    if (id <= 0) return null
    val type = when (id % 10) {
        1L -> "node"
        2L -> "way"
        3L -> "relation"
        else -> return null
    }
    return OsmFeature(type, id / 10)
}
