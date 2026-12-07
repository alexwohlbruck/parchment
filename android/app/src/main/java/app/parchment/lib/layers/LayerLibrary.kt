package app.parchment.lib.layers

/** Everything the store derives from the templates, the sidecar state and the overrides, as the web's layers store does. */
data class LayerLibrary(
    val layers: List<Layer> = emptyList(),
    val groups: List<LayerGroup> = emptyList(),
    /** What the user archived, outermost only, for the archive page. */
    val archived: List<LibraryItem> = emptyList(),
) {
    val tree: List<GroupTreeNode> by lazy { buildGroupTree(layers, groups) }
    val mainItems: List<LibraryItem> by lazy { mainReorderableItems(layers, groups) }
    private val counts by lazy { buildGroupLayerCounts(layers, groups) }

    fun groupTotalLayerCount(groupId: String) = counts[groupId] ?: 0

    fun group(id: String) = groups.find { it.id == id }

    fun layer(id: String) = layers.find { it.id == id }
}

/** The inputs a [LayerLibrary] is built from. */
data class LayerSources(
    val templates: DefaultTemplates = DefaultTemplates(),
    val state: List<DefaultStateRow> = emptyList(),
    val layerOverrides: Map<String, Boolean> = emptyMap(),
    val groupOverrides: Map<String, Boolean> = emptyMap(),
    val configuredIntegrations: Set<String> = emptySet(),
    val userLayers: List<UserLayer> = emptyList(),
    val userGroups: List<UserLayerGroup> = emptyList(),
)

/** Membership, projection, the integration filter and the archive, in the web's order. */
fun buildLayerLibrary(sources: LayerSources): LayerLibrary {
    val index = sources.state.associateBy { it.templateId to it.type }
    val layerState: StateLookup = { index[it to "layer"] }
    val groupState: StateLookup = { index[it to "group"] }
    val groupTemplates = sources.templates.groups
    val addedGroups = resolveAddedGroupIds(groupTemplates, groupState)
    val groupTemplateIds = groupTemplates.map { it.templateId }.toSet()

    val layers = sources.templates.layers
        .filter { isLayerTemplateAdded(it, layerState, addedGroups, groupTemplateIds) }
        .map { projectTemplateLayer(it, layerState(it.templateId), sources.layerOverrides[it.templateId]) } +
        sources.userLayers.map { projectUserLayer(it, sources.layerOverrides[it.id]) }
    val groups = groupTemplates
        .filter { it.templateId in addedGroups }
        .map { projectTemplateGroup(it, groupState(it.templateId), sources.groupOverrides[it.templateId]) } +
        sources.userGroups.map { projectUserGroup(it, sources.groupOverrides[it.id]) }

    val available = sources.configuredIntegrations.map { it.lowercase() }.toSet()
    fun isAvailable(integrationId: String?) = integrationId == null || integrationId.lowercase() in available

    val partition = partitionArchived(
        layers.filter { isAvailable(it.integrationId) },
        groups.filter { isAvailable(it.integrationId) },
    )
    return LayerLibrary(partition.layers, partition.groups, partition.archived)
}
