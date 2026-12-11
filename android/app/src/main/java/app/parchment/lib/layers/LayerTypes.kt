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
    val description: String? = null,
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
    val description: String? = null,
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

/** A layer the user owns (`GET /library/layers`), as the server stores it. */
@Serializable
data class UserLayer(
    val id: String,
    val name: String,
    val type: String = LayerType.CUSTOM,
    val engine: List<String>? = null,
    val showInLayerSelector: Boolean = true,
    val visible: Boolean = true,
    val fadeBasemap: Boolean = false,
    val icon: String? = null,
    val order: Double = 0.0,
    val groupId: String? = null,
    val configuration: JsonObject? = null,
    val isSubLayer: Boolean = false,
    val enabled: Boolean = true,
    val integrationId: String? = null,
    val userId: String = "",
    val archivedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** A group the user owns (`GET /library/layers/groups`). */
@Serializable
data class UserLayerGroup(
    val id: String,
    val name: String,
    val showInLayerSelector: Boolean = true,
    val visible: Boolean = true,
    val fadeBasemap: Boolean = false,
    val icon: String? = null,
    val order: Double = 0.0,
    val parentGroupId: String? = null,
    val integrationId: String? = null,
    val userId: String = "",
    val archivedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

/** An integration configured on the server (or the user's own), from `GET /integrations/configured`. */
@Serializable
data class ConfiguredIntegration(
    val integrationId: String,
    val config: JsonObject? = null,
    val scheme: String? = null,
    val capabilities: List<IntegrationCapability>? = null,
    /** A `user-e2ee` record's config, sealed under the personal key as the blob `integration-config:<id>`. */
    val encryptedConfig: String? = null,
    val id: String? = null,
    /** Set on a user's own record; null at the system scope. */
    val userId: String? = null,
    val updatedAt: String? = null,
) {
    fun isActive(capability: String) = capabilities?.firstOrNull { it.id == capability }?.active == true
}

@Serializable
data class IntegrationCapability(val id: String, val active: Boolean? = null)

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
    val name: String
    val icon: String?
    val showInLayerSelector: Boolean
    val archivedAt: String?
    val custom: Boolean
}

/** Template ids start `default:`; anything else is the user's own row (`isTemplateId`). */
fun isTemplateId(id: String) = id.startsWith("default:")

/** A layer with the user's state and visibility applied. */
data class Layer(
    override val id: String,
    override val name: String,
    val type: String,
    override val icon: String?,
    override val order: Double,
    val groupId: String?,
    override val showInLayerSelector: Boolean,
    val visible: Boolean,
    val isSubLayer: Boolean,
    val integrationId: String?,
    override val archivedAt: String?,
    val engine: List<String>? = null,
    val configuration: JsonObject? = null,
    /** The user's own layer (`origin === 'custom'`), not a template. */
    override val custom: Boolean = false,
) : LibraryItem

data class LayerGroup(
    override val id: String,
    override val name: String,
    override val icon: String?,
    override val order: Double,
    val parentGroupId: String?,
    override val showInLayerSelector: Boolean,
    val visible: Boolean,
    val integrationId: String?,
    override val archivedAt: String?,
    val basemapGroup: String? = null,
    override val custom: Boolean = false,
) : LibraryItem
