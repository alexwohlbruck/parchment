package app.parchment.lib.transit

const val TRANSIT_GROUP_ID = "default:group:transit"

/** The visibility-map key prefix for the selector's transit filters. */
const val CLASS_GROUP_ROW_ID_PREFIX = "portolan:class:"

/** Portolan's mode classes, in display order. */
val PORTOLAN_CLASSES = listOf("metro", "tram", "regional", "monorail", "funicular", "cable", "aerial", "ferry", "bus")

/** The four filters a rider thinks in. [Other] takes every class the rest don't, so a new class stays filterable. */
enum class TransitClassGroup(val id: String) {
    Rail("rail"), Bus("bus"), Ferry("ferry"), Other("other");

    val rowId get() = CLASS_GROUP_ROW_ID_PREFIX + id

    val members: List<String>
        get() = CLAIMED[this] ?: PORTOLAN_CLASSES.filter { cls -> CLAIMED.values.none { cls in it } }
}

private val CLAIMED = mapOf(
    TransitClassGroup.Rail to listOf("metro", "tram", "regional", "monorail", "funicular", "cable"),
    TransitClassGroup.Bus to listOf("bus"),
    TransitClassGroup.Ferry to listOf("ferry"),
)

/** The full per-class visibility map for the renderer, expanded from the four filters. */
fun classVisibilityFor(groups: Map<TransitClassGroup, Boolean>): Map<String, Boolean> = buildMap {
    for (group in TransitClassGroup.entries) {
        for (cls in group.members) put(cls, groups[group] ?: true)
    }
}
