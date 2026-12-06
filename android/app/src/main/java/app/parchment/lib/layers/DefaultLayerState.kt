package app.parchment.lib.layers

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
