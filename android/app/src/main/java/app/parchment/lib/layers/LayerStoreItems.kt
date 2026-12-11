package app.parchment.lib.layers

import app.parchment.lib.library.localeCompare

// The layer store half of the web's lib/layers/layer-templates.ts.

/** A single layer a bundle puts in the library; [groupName] names its subgroup when the bundle nests. */
data class LayerStoreItemLayer(val templateId: String, val name: String, val icon: String?, val groupName: String? = null)

/** A bundle the store offers: a top-level default group with everything below it, or a standalone default layer. */
data class LayerStoreItem(
    val templateId: String,
    val type: String,
    val name: String,
    val description: String?,
    val icon: String?,
    val layers: List<LayerStoreItemLayer>,
    val added: Boolean,
)

private fun effectiveParent(template: LayerGroupTemplate, state: DefaultStateRow?) = state?.parentGroupId ?: template.parentGroupId

private fun effectiveGroup(template: LayerTemplate, state: DefaultStateRow?) = state?.groupId ?: template.groupId

/** Every default group under [rootId], itself first; [seen] stops a re-parented cycle. */
fun collectGroupSubtree(rootId: String, groups: List<LayerGroupTemplate>, groupState: StateLookup, seen: MutableSet<String> = mutableSetOf()): List<String> {
    if (!seen.add(rootId)) return emptyList()
    return listOf(rootId) + groups.filter { effectiveParent(it, groupState(it.templateId)) == rootId }
        .flatMap { collectGroupSubtree(it.templateId, groups, groupState, seen) }
}

/** Layer templates inside any of [groupIds]. */
fun collectGroupLayerTemplateIds(groupIds: List<String>, layers: List<LayerTemplate>, layerState: StateLookup): List<String> {
    val set = groupIds.toSet()
    return layers.filter { effectiveGroup(it, layerState(it.templateId))?.let(set::contains) == true }.map { it.templateId }
}

/**
 * The store catalogue: every bundle root, added or not. Bundles whose integration isn't configured are left out, and
 * those not yet added come first, then by order and name.
 */
fun buildLayerStoreItems(
    groups: List<LayerGroupTemplate>,
    layers: List<LayerTemplate>,
    groupState: StateLookup,
    layerState: StateLookup,
    isIntegrationAvailable: (String?) -> Boolean,
): List<LayerStoreItem> {
    val addedGroups = resolveAddedGroupIds(groups, groupState)
    val groupIds = groups.map { it.templateId }.toSet()
    val layersById = layers.associateBy { it.templateId }
    val groupsById = groups.associateBy { it.templateId }
    val items = mutableListOf<Pair<LayerStoreItem, Double>>()

    for (template in groups) {
        val state = groupState(template.templateId)
        if (effectiveParent(template, state) != null || !isIntegrationAvailable(template.integrationId)) continue
        val members = collectGroupLayerTemplateIds(collectGroupSubtree(template.templateId, groups, groupState), layers, layerState)
            .mapNotNull(layersById::get)
            .filter { isIntegrationAvailable(it.integrationId) }
        val item = LayerStoreItem(
            template.templateId, "group", template.name, template.description, template.icon,
            members.map { layer ->
                val groupId = effectiveGroup(layer, layerState(layer.templateId))
                LayerStoreItemLayer(layer.templateId, layer.name, layer.icon, groupId?.takeIf { it != template.templateId }?.let(groupsById::get)?.name)
            },
            added = template.templateId in addedGroups,
        )
        items += item to (state?.order ?: template.order)
    }
    for (template in layers) {
        val state = layerState(template.templateId)
        if (effectiveGroup(template, state) != null || template.isSubLayer || !isIntegrationAvailable(template.integrationId)) continue
        val item = LayerStoreItem(
            template.templateId, "layer", template.name, template.description, template.icon,
            listOf(LayerStoreItemLayer(template.templateId, template.name, template.icon)),
            added = isLayerTemplateAdded(template, layerState, addedGroups, groupIds),
        )
        items += item to (state?.order ?: template.order)
    }
    return items.sortedWith(
        compareBy<Pair<LayerStoreItem, Double>> { it.first.added }.thenBy { it.second }.thenComparator { a, b -> localeCompare(a.first.name, b.first.name) },
    ).map { it.first }
}
