/// The user's layers and groups from the default templates, as the web's layers store merges them:
/// membership, projection, the integration filter, then the archive.
nonisolated struct LayerLibrary: Equatable, Sendable {
    var layers: [Layer] = []
    var groups: [LayerGroup] = []
    /// Archived layers and groups, outermost only: a group stands for what's inside it.
    var archived: [LayerItem] = []

    static let empty = LayerLibrary()

    init(layers: [Layer] = [], groups: [LayerGroup] = [], archived: [LayerItem] = []) {
        self.layers = layers
        self.groups = groups
        self.archived = archived
    }

    init(
        templates: DefaultTemplates,
        state: [DefaultStateRow],
        configuredIntegrations: [String],
        layerOverrides: [String: Bool],
        groupOverrides: [String: Bool],
        userLayers: [UserLayer] = [],
        userGroups: [UserLayerGroup] = []
    ) {
        var index: [String: DefaultStateRow] = [:]
        for row in state { index["\(row.templateId)|\(row.type.rawValue)"] = row }
        let layerState: LayerTemplates.StateLookup = { index["\($0)|layer"] }
        let groupState: LayerTemplates.StateLookup = { index["\($0)|group"] }

        let addedGroups = LayerTemplates.addedGroupIds(templates.groups, groupState: groupState)
        let groupTemplateIds = Set(templates.groups.map(\.templateId))

        let layers = templates.layers
            .filter { LayerTemplates.isLayerAdded($0, layerState: layerState, addedGroupIds: addedGroups, groupTemplateIds: groupTemplateIds) }
            .map { DefaultLayerState.project($0, state: layerState($0.templateId), visibilityOverride: layerOverrides[$0.templateId]) }
            + userLayers.map { user in
                var layer = user.layer
                layer.visible = layerOverrides[layer.id] ?? layer.visible
                return layer
            }
        let groups = templates.groups
            .filter { addedGroups.contains($0.templateId) }
            .map { DefaultLayerState.project($0, state: groupState($0.templateId), visibilityOverride: groupOverrides[$0.templateId]) }
            + userGroups.map { user in
                var group = user.group
                group.visible = groupOverrides[group.id] ?? group.visible
                return group
            }

        let available = Self.integrationFilter(configuredIntegrations)
        let availableLayers = layers.filter { available($0.integrationId) }
        let availableGroups = groups.filter { available($0.integrationId) }
        let kept = LayerArchive.partition(layers: availableLayers, groups: availableGroups)
        let archived = kept.archived.compactMap { id in
            availableGroups.first { $0.id == id }.map(LayerItem.group) ?? availableLayers.first { $0.id == id }.map(LayerItem.layer)
        }
        self.init(layers: kept.layers, groups: kept.groups, archived: archived)
    }

    /// Keeps whatever needs no integration, and what needs one configured on the server, whatever the user's role.
    /// Ids compare case-insensitively.
    static func integrationFilter(_ configured: [String]) -> (String?) -> Bool {
        let ids = Set(configured.map { $0.lowercased() })
        return { id in id.map { ids.contains($0.lowercased()) } ?? true }
    }

    var groupTree: [GroupTreeNode] { LayerTree.buildGroupTree(layers: layers, groups: groups) }
    var groupLayerCounts: [String: Int] { LayerTree.buildGroupLayerCounts(layers: layers, groups: groups) }
    var mainItems: [LayerItem] { LayerTree.mainReorderableItems(layers: layers, groups: groups) }

    func group(_ id: String) -> LayerGroup? { groups.first { $0.id == id } }

    /// What a group switch writes: the group, every descendant group, and every layer inside them
    /// (the web's `toggleLayerGroupVisibility` cascade).
    func groupCascade(_ groupId: String) -> (groups: Set<String>, layers: Set<String>) {
        var affected: Set<String> = [groupId]
        func collect(_ parent: String) {
            for group in groups where group.parentGroupId == parent && !affected.contains(group.id) {
                affected.insert(group.id)
                collect(group.id)
            }
        }
        collect(groupId)
        let layerIds = layers.filter { $0.groupId.map(affected.contains) ?? false }.map(\.id)
        return (affected, Set(layerIds))
    }

    /// The basemap groups the library's groups switch, such as Cycleways → `cycling`.
    var basemapGroups: [String: Bool] {
        groups.reduce(into: [:]) { result, group in
            guard let name = group.basemapGroup else { return }
            result[name] = (result[name] ?? false) || group.visible
        }
    }
}
