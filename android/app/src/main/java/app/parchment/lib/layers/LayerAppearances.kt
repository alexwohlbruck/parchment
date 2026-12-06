package app.parchment.lib.layers

import kotlinx.serialization.Serializable

/** One way a built-in layer can draw; a layer shows exactly one at a time. [name] is a web i18n key. */
@Serializable
data class LayerAppearance(
    val id: String,
    val name: String,
    val groupIds: List<String> = emptyList(),
    val swatch: List<Swatch> = emptyList(),
    val legend: AppearanceLegend? = null,
)

/** A preview stroke; [dash] is an SVG dash array such as `5 3`. */
@Serializable
data class Swatch(val color: String, val dash: String? = null)

/** A colour ramp under the picker, between two i18n keys. */
@Serializable
data class AppearanceLegend(val from: String, val to: String, val colors: List<String>)

/** A street a preview tile (100 × 42) draws its swatch along, as SVG path data. */
@Serializable
data class PreviewPath(val d: String, val width: Float)

/** `controls.json` → `layerAppearances`: each built-in group's appearances, and the preview paths. */
@Serializable
data class LayerAppearanceCatalog(
    val paths: List<PreviewPath> = emptyList(),
    val groups: Map<String, List<LayerAppearance>> = emptyMap(),
) {
    fun of(groupId: String): List<LayerAppearance> = groups[groupId].orEmpty()

    /** The appearance a layer shows: the stored choice while it still exists, else its first. */
    fun resolve(groupId: String, stored: String?): LayerAppearance? {
        val options = of(groupId)
        return options.find { it.id == stored } ?: options.firstOrNull()
    }

    /** Whether each child group an appearance owns should show: only the chosen one's, and only while the layer is on. */
    fun groupVisibility(groupId: String, layerVisible: Boolean, appearance: LayerAppearance): Map<String, Boolean> =
        buildMap {
            for (option in of(groupId)) {
                for (child in option.groupIds) put(child, layerVisible && option.id == appearance.id)
            }
        }
}
