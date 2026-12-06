package app.parchment.lib.mapstyle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `layer-groups.json`: the layer ids each map toggle switches, as `lib/map-style/layer-groups.ts` derives them. */
@Serializable
data class LayerGroups(
    val labels: Map<String, List<String>>,
    val basemap: Map<String, List<String>>,
    val indoor: List<String>,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): LayerGroups = json.decodeFromString(text)
    }
}

/** The label toggles, by the group names in [LayerGroups.labels]. */
data class LabelSettings(
    val poi: Boolean = true,
    val roadLabels: Boolean = true,
    val transit: Boolean = true,
    val placeLabels: Boolean = true,
) {
    fun isOn(group: String) = when (group) {
        "poi" -> poi
        "roadLabels" -> roadLabels
        "transit" -> transit
        "placeLabels" -> placeLabels
        else -> true
    }
}

/**
 * Whether each grouped layer shows, as the web's `setLayerGroupVisibility` decides after a style
 * load: a layer in several groups stays hidden while any of them is off.
 */
fun groupedLayerVisibility(groups: LayerGroups, labels: LabelSettings, indoorMaps: Boolean): Map<String, Boolean> {
    val visible = mutableMapOf<String, Boolean>()
    for ((group, ids) in groups.labels) {
        for (id in ids) visible[id] = (visible[id] ?: true) && labels.isOn(group)
    }
    for (id in groups.indoor) visible[id] = indoorMaps
    return visible
}
