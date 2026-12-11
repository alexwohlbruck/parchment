package app.parchment.lib.mapstyle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `layer-groups.json`: the layer ids each map toggle switches, as `lib/map-style/layer-groups.ts` derives them. */
@Serializable
data class LayerGroups(
    val labels: Map<String, List<String>>,
    val basemap: Map<String, List<String>>,
    val indoor: List<String>,
    /** Layers a tap opens something from: `poi` holds the basemap's places. */
    val clickable: Map<String, List<String>> = emptyMap(),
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
 * Whether each grouped layer shows, as the web's `setLayerGroupVisibility` decides: a layer in several
 * groups stays hidden while any of them is off. [basemapGroups] switches the `basemap` groups a library group
 * draws with; the rest keep the style's own visibility.
 */
fun groupedLayerVisibility(
    groups: LayerGroups,
    labels: LabelSettings,
    indoorMaps: Boolean,
    basemapGroups: Map<String, Boolean> = emptyMap(),
): Map<String, Boolean> {
    val visible = mutableMapOf<String, Boolean>()
    fun apply(ids: List<String>, on: Boolean) {
        for (id in ids) visible[id] = (visible[id] ?: true) && on
    }
    for ((group, ids) in groups.labels) apply(ids, labels.isOn(group))
    for ((group, on) in basemapGroups) apply(groups.basemap[group].orEmpty(), on)
    for (id in groups.indoor) visible[id] = indoorMaps
    return visible
}
