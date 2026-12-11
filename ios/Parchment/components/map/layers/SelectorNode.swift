import Foundation

/// A row in the layer selector, with its switch already bound (`layer-selector.types.ts`).
struct SelectorNode: Identifiable {
    var id: String
    var name: String
    var icon: String?
    var visible: Bool
    var onToggle: (Bool) -> Void
    /// Built-in layers: the looks it can take, one showing at a time.
    var appearances: [LayerAppearance] = []
    var appearance: LayerAppearance?
    var onAppearance: (String) -> Void = { _ in }
    /// Toggles that narrow every appearance, drawn as chips.
    var filters: [SelectorNode] = []
    /// A custom group's layers and groups, each with its own switch.
    var children: [SelectorNode] = []

    var hasOptions: Bool { appearances.count > 1 || !filters.isEmpty || !children.isEmpty }
}

/// The Map tab's overlay rows, in `mapLayerNodes` order.
@MainActor
enum SelectorNodes {
    static func overlays(
        settings: MapSettingsStore,
        layers: LayersStore,
        appearances: LayerAppearanceStore,
        showsAll: Bool,
        expand: @escaping (String) -> Void,
        isExpanded: @escaping (String) -> Bool
    ) -> [SelectorNode] {
        var nodes = [
            SelectorNode(
                id: "basemap-pois",
                name: String(localized: "layers.selector.pois"),
                icon: "MapPin",
                visible: settings.poiLabels,
                onToggle: { settings.poiLabels = $0 }
            ),
            SelectorNode(
                id: "basemap-labels",
                name: String(localized: "layers.selector.labels"),
                icon: "Type",
                visible: settings.labels,
                onToggle: { settings.labels = $0 }
            ),
        ]
        if AuthStore.shared.isSignedIn {
            nodes.append(SelectorNode(
                id: RecentsStore.layerId,
                name: String(localized: "layers.selector.recentPlaces"),
                icon: "History",
                visible: layers.overrideVisibility(RecentsStore.layerId) ?? true,
                onToggle: { layers.setOverrideVisibility(RecentsStore.layerId, $0) }
            ))
        }

        let library = layers.library
        let tree = library.groupTree
        let counts = library.groupLayerCounts
        let drawable = { (id: String) in showsAll || OverlayLayers.selectableTemplates.contains(id) }

        for item in library.mainItems {
            switch item {
            case .group(let group):
                guard let node = LayerTree.findGroupNode(group.id, in: tree), node.group.showInLayerSelector,
                      (counts[group.id] ?? 0) > 0, group.isCustom || drawable(group.id)
                else { continue }
                nodes.append(group.isCustom ? custom(node, layers: layers)
                                            : builtIn(node.group, layers: layers, appearances: appearances, expand: expand, isExpanded: isExpanded))
            case .layer(let layer):
                guard layer.groupId == nil, layer.showInLayerSelector, layer.isCustom || drawable(layer.id) else { continue }
                nodes.append(leaf(layer, layers: layers))
            }
        }
        return nodes
    }

    private static func leaf(_ layer: Layer, layers: LayersStore) -> SelectorNode {
        SelectorNode(id: layer.id, name: layer.name, icon: layer.icon, visible: layer.visible,
                     onToggle: { layers.setOverrideVisibility(layer.id, $0) })
    }

    /// The user's own group (`groupNode`): its layers and groups as rows, by order, then name.
    private static func custom(_ node: GroupTreeNode, layers: LayersStore) -> SelectorNode {
        typealias Ranked = (order: Double, node: SelectorNode)
        let leaves: [Ranked] = node.layers.filter(\.showInLayerSelector).map { ($0.order, leaf($0, layers: layers)) }
        let groups: [Ranked] = node.children.map { ($0.group.order, custom($0, layers: layers)) }
        let children = (leaves + groups).sorted { a, b in
            a.order != b.order ? a.order < b.order : a.node.name.localizedCompare(b.node.name) == .orderedAscending
        }.map(\.node)
        return SelectorNode(id: node.id, name: node.group.name, icon: node.group.icon, visible: node.group.visible,
                            onToggle: { layers.setGroupVisible(node.id, $0) }, children: children)
    }

    /// A built-in group is one switch: its children become appearances and filters, not rows.
    private static func builtIn(
        _ group: LayerGroup,
        layers: LayersStore,
        appearances: LayerAppearanceStore,
        expand: @escaping (String) -> Void,
        isExpanded: @escaping (String) -> Bool
    ) -> SelectorNode {
        var node = SelectorNode(
            id: group.id,
            name: group.name,
            icon: group.icon,
            visible: group.visible,
            onToggle: { _ in },
            appearances: appearances.appearances(of: group.id),
            appearance: appearances.appearance(of: group.id),
            onAppearance: { appearances.setAppearance($0, of: group.id) },
            filters: group.id == TransitClassGroup.groupId ? transitFilters(layers) : []
        )
        let hasOptions = node.hasOptions
        node.onToggle = { visible in
            if visible && hasOptions && !isExpanded(group.id) { expand(group.id) }
            appearances.setLayerVisible(group.id, visible)
        }
        return node
    }

    private static func transitFilters(_ layers: LayersStore) -> [SelectorNode] {
        TransitClassGroup.allCases.map { group in
            let key = "layers.transit." + group.rawValue
            return SelectorNode(
                id: group.rowId,
                name: String(localized: String.LocalizationValue(key)),
                visible: layers.overrideVisibility(group.rowId) ?? true,
                onToggle: { layers.setOverrideVisibility(group.rowId, $0) }
            )
        }
    }
}
