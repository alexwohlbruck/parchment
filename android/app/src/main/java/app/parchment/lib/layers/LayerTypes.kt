package app.parchment.lib.layers

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** What the membership rules read off a default template. */
interface DefaultTemplateLike {
    val templateId: String
    val installedByDefault: Boolean?
}

interface GroupTemplateLike : DefaultTemplateLike {
    val parentGroupId: String?
}

interface LayerTemplateLike : DefaultTemplateLike {
    val groupId: String?
}

/** A default layer template, as `GET /library/layers/defaults` sends it. */
@Serializable
data class LayerTemplate(
    override val templateId: String,
    val name: String,
    val type: String = LayerType.CUSTOM,
    val engine: List<String>? = null,
    val showInLayerSelector: Boolean = true,
    val visible: Boolean = false,
    val icon: String? = null,
    val order: Double = 0.0,
    override val groupId: String? = null,
    val configuration: JsonObject? = null,
    val isSubLayer: Boolean = false,
    val integrationId: String? = null,
    override val installedByDefault: Boolean? = null,
) : LayerTemplateLike

@Serializable
data class LayerGroupTemplate(
    override val templateId: String,
    val name: String,
    val showInLayerSelector: Boolean = true,
    val visible: Boolean = false,
    val basemapGroup: String? = null,
    val icon: String? = null,
    val order: Double = 0.0,
    override val parentGroupId: String? = null,
    val integrationId: String? = null,
    override val installedByDefault: Boolean? = null,
) : GroupTemplateLike

@Serializable
data class DefaultTemplates(
    val layers: List<LayerTemplate> = emptyList(),
    val groups: List<LayerGroupTemplate> = emptyList(),
)

/** The user's sidecar row for a default template (`GET /library/layers/default-state`). */
@Serializable
data class DefaultStateRow(
    val templateId: String,
    val type: String,
    val hidden: Boolean? = null,
    val visible: Boolean? = null,
    val order: Double? = null,
    val enabled: Boolean? = null,
    val showInLayerSelector: Boolean? = null,
    val groupId: String? = null,
    val parentGroupId: String? = null,
    val archivedAt: String? = null,
)

/** An integration configured on the server (or the user's own), from `GET /integrations/configured`. */
@Serializable
data class ConfiguredIntegration(val integrationId: String)

object LayerType {
    const val CUSTOM = "custom"
    const val IMAGERY = "imagery"

    /** Drawn by their own services, never as a style layer (`NON_OVERLAY_LAYER_TYPES`). */
    val NON_OVERLAY = setOf("friends", "trackers", "notes", IMAGERY)
}

/** A top-level entry of the library: a group or an ungrouped layer. */
sealed interface LibraryItem {
    val id: String
    val order: Double
}

/** A layer with the user's state and visibility applied. */
data class Layer(
    override val id: String,
    val name: String,
    val type: String,
    val icon: String?,
    override val order: Double,
    val groupId: String?,
    val showInLayerSelector: Boolean,
    val visible: Boolean,
    val isSubLayer: Boolean,
    val integrationId: String?,
    val archivedAt: String?,
    val engine: List<String>? = null,
    val configuration: JsonObject? = null,
) : LibraryItem

data class LayerGroup(
    override val id: String,
    val name: String,
    val icon: String?,
    override val order: Double,
    val parentGroupId: String?,
    val showInLayerSelector: Boolean,
    val visible: Boolean,
    val integrationId: String?,
    val archivedAt: String?,
    val basemapGroup: String? = null,
) : LibraryItem
