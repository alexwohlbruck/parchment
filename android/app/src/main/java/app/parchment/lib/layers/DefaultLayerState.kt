package app.parchment.lib.layers

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A default layer template with the user's state applied; visibility is override, then state, then template. */
fun projectTemplateLayer(template: LayerTemplate, state: DefaultStateRow?, visibilityOverride: Boolean?) = Layer(
    id = template.templateId,
    name = template.name,
    type = template.type,
    icon = template.icon,
    order = state?.order ?: template.order,
    groupId = state?.groupId ?: template.groupId,
    showInLayerSelector = state?.showInLayerSelector ?: template.showInLayerSelector,
    visible = visibilityOverride ?: state?.visible ?: template.visible,
    isSubLayer = template.isSubLayer,
    integrationId = template.integrationId,
    archivedAt = state?.archivedAt,
    engine = template.engine,
    configuration = template.configuration,
)

fun projectTemplateGroup(template: LayerGroupTemplate, state: DefaultStateRow?, visibilityOverride: Boolean?) = LayerGroup(
    id = template.templateId,
    name = template.name,
    icon = template.icon,
    order = state?.order ?: template.order,
    parentGroupId = state?.parentGroupId ?: template.parentGroupId,
    showInLayerSelector = state?.showInLayerSelector ?: template.showInLayerSelector,
    visible = visibilityOverride ?: state?.visible ?: template.visible,
    integrationId = template.integrationId,
    archivedAt = state?.archivedAt,
    basemapGroup = template.basemapGroup,
)

/** The user's own layer, with this device's visibility override. */
fun projectUserLayer(layer: UserLayer, visibilityOverride: Boolean?) = Layer(
    id = layer.id,
    name = layer.name,
    type = layer.type,
    icon = layer.icon,
    order = layer.order,
    groupId = layer.groupId,
    showInLayerSelector = layer.showInLayerSelector,
    visible = visibilityOverride ?: layer.visible,
    isSubLayer = layer.isSubLayer,
    integrationId = layer.integrationId,
    archivedAt = layer.archivedAt,
    engine = layer.engine,
    configuration = layer.configuration,
    custom = true,
)

fun projectUserGroup(group: UserLayerGroup, visibilityOverride: Boolean?) = LayerGroup(
    id = group.id,
    name = group.name,
    icon = group.icon,
    order = group.order,
    parentGroupId = group.parentGroupId,
    showInLayerSelector = group.showInLayerSelector,
    visible = visibilityOverride ?: group.visible,
    integrationId = group.integrationId,
    archivedAt = group.archivedAt,
    custom = true,
)

/** [row] with a `default-state` [patch] applied as the server applies it; a null clears a field. */
fun applyStatePatch(row: DefaultStateRow, patch: JsonObject): DefaultStateRow {
    fun text(key: String) = (patch[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    var next = row
    if ("hidden" in patch) next = next.copy(hidden = text("hidden")?.toBooleanStrictOrNull())
    if ("showInLayerSelector" in patch) next = next.copy(showInLayerSelector = text("showInLayerSelector")?.toBooleanStrictOrNull())
    if ("order" in patch) next = next.copy(order = text("order")?.toDoubleOrNull())
    if ("groupId" in patch) next = next.copy(groupId = text("groupId"))
    if ("parentGroupId" in patch) next = next.copy(parentGroupId = text("parentGroupId"))
    return next
}
