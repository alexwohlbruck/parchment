/// The layer store's catalogue, from the web's `layer-templates.ts` (`buildLayerStoreItems`).
nonisolated enum LayerStoreItems {
    struct Member: Equatable, Hashable, Sendable {
        var templateId: String
        var name: String
        var icon: String?
        /// The subgroup it sits in, when that isn't the bundle itself.
        var groupName: String?
    }

    /// A bundle: a template group with everything below it, or a loose template.
    struct Item: Identifiable, Equatable, Hashable, Sendable {
        enum Kind: String, Sendable { case layer, group }

        var templateId: String
        var kind: Kind
        var name: String
        var description: String?
        var icon: String?
        var layers: [Member]
        var added: Bool

        var id: String { templateId }
    }

    /// Every default group nested under `rootId`, itself included. A group can end up its own ancestor, so the walk
    /// remembers where it has been.
    static func groupSubtree(_ rootId: String, groups: [LayerGroupTemplate], groupState: LayerTemplates.StateLookup) -> [String] {
        var seen = Set<String>()
        func walk(_ id: String) -> [String] {
            guard seen.insert(id).inserted else { return [] }
            return [id] + groups.filter { parentId($0, groupState) == id }.flatMap { walk($0.templateId) }
        }
        return walk(rootId)
    }

    /// Layer templates inside any of `groupIds`.
    static func groupLayerIds(_ groupIds: [String], layers: [LayerTemplate], layerState: LayerTemplates.StateLookup) -> [String] {
        let set = Set(groupIds)
        return layers.filter { groupId($0, layerState).map(set.contains) ?? false }.map(\.templateId)
    }

    /// Every bundle root, added or not, leaving out what needs an integration this server lacks. Not-yet-added
    /// bundles first, then by order, then by name.
    static func build(templates: DefaultTemplates, layerState: LayerTemplates.StateLookup, groupState: LayerTemplates.StateLookup,
                      isAvailable: (String?) -> Bool) -> [Item] {
        let addedGroups = LayerTemplates.addedGroupIds(templates.groups, groupState: groupState)
        let groupIds = Set(templates.groups.map(\.templateId))
        let layersById = Dictionary(templates.layers.map { ($0.templateId, $0) }, uniquingKeysWith: { first, _ in first })
        let groupsById = Dictionary(templates.groups.map { ($0.templateId, $0) }, uniquingKeysWith: { first, _ in first })
        var items: [(item: Item, order: Double)] = []

        for template in templates.groups where parentId(template, groupState) == nil && isAvailable(template.integrationId) {
            let subtree = groupSubtree(template.templateId, groups: templates.groups, groupState: groupState)
            let members = groupLayerIds(subtree, layers: templates.layers, layerState: layerState)
                .compactMap { layersById[$0] }
                .filter { isAvailable($0.integrationId) }
                .map { layer -> Member in
                    let group = groupId(layer, layerState).flatMap { $0 == template.templateId ? nil : groupsById[$0] }
                    return Member(templateId: layer.templateId, name: layer.name, icon: layer.icon, groupName: group?.name)
                }
            items.append((Item(templateId: template.templateId, kind: .group, name: template.name, description: template.description,
                               icon: template.icon, layers: members, added: addedGroups.contains(template.templateId)),
                          groupState(template.templateId)?.order ?? template.order ?? 0))
        }
        for template in templates.layers where groupId(template, layerState) == nil && !(template.isSubLayer ?? false)
            && isAvailable(template.integrationId) {
            let added = LayerTemplates.isLayerAdded(template, layerState: layerState, addedGroupIds: addedGroups, groupTemplateIds: groupIds)
            items.append((Item(templateId: template.templateId, kind: .layer, name: template.name, description: template.description,
                               icon: template.icon, layers: [Member(templateId: template.templateId, name: template.name, icon: template.icon)],
                               added: added),
                          layerState(template.templateId)?.order ?? template.order ?? 0))
        }
        return items.enumerated().sorted { lhs, rhs in
            let a = lhs.element, b = rhs.element
            if a.item.added != b.item.added { return !a.item.added }
            if a.order != b.order { return a.order < b.order }
            let byName = a.item.name.localizedCompare(b.item.name)
            return byName == .orderedSame ? lhs.offset < rhs.offset : byName == .orderedAscending
        }.map(\.element.item)
    }

    private static func parentId(_ template: LayerGroupTemplate, _ state: LayerTemplates.StateLookup) -> String? {
        state(template.templateId)?.parentGroupId ?? template.parentGroupId
    }

    private static func groupId(_ template: LayerTemplate, _ state: LayerTemplates.StateLookup) -> String? {
        state(template.templateId)?.groupId ?? template.groupId
    }
}
