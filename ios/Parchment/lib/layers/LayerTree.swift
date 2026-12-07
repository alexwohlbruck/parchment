/// A group with its layers and child groups, for the selector.
nonisolated struct GroupTreeNode: Identifiable, Equatable, Sendable {
    var group: LayerGroup
    var layers: [Layer]
    var children: [GroupTreeNode]

    var id: String { group.id }
}

/// A top-level item: a layer outside any group, or a top-level group.
nonisolated enum LayerItem: Equatable, Sendable {
    case layer(Layer)
    case group(LayerGroup)

    var id: String {
        switch self {
        case .layer(let layer): layer.id
        case .group(let group): group.id
        }
    }

    var order: Double {
        switch self {
        case .layer(let layer): layer.order
        case .group(let group): group.order
        }
    }

    var name: String {
        switch self {
        case .layer(let layer): layer.name
        case .group(let group): group.name
        }
    }

    var icon: String? {
        switch self {
        case .layer(let layer): layer.icon
        case .group(let group): group.icon
        }
    }

    var isCustom: Bool {
        switch self {
        case .layer(let layer): layer.isCustom
        case .group(let group): group.isCustom
        }
    }

    var isLayer: Bool { if case .layer = self { true } else { false } }

    /// A default template's id (`isTemplateId`): its state lives in the user's sidecar row.
    var isTemplate: Bool { id.hasPrefix("default:") }

    /// Saved places and canvases: virtual groups with no server row (`isVirtualLayerId`).
    var isVirtual: Bool { id.hasPrefix("virtual:") }
}

/// Shapes the flat layer and group lists into trees and orderings (`layer-tree.ts`).
nonisolated enum LayerTree {
    /// By `order`, keeping the input order for ties, as JavaScript's stable sort does.
    static func byOrder<T>(_ items: [T], _ order: (T) -> Double) -> [T] {
        items.enumerated()
            .sorted { order($0.element) != order($1.element) ? order($0.element) < order($1.element) : $0.offset < $1.offset }
            .map(\.element)
    }

    static func buildGroupTree(layers: [Layer], groups: [LayerGroup]) -> [GroupTreeNode] {
        func node(_ group: LayerGroup) -> GroupTreeNode {
            GroupTreeNode(
                group: group,
                layers: byOrder(layers.filter { $0.groupId == group.id }, \.order),
                children: byOrder(groups.filter { $0.parentGroupId == group.id }, \.order).map(node)
            )
        }
        return byOrder(groups.filter { $0.parentGroupId == nil }, \.order).map(node)
    }

    static func findGroupNode(_ id: String, in tree: [GroupTreeNode]) -> GroupTreeNode? {
        for node in tree {
            if node.id == id { return node }
            if let found = findGroupNode(id, in: node.children) { return found }
        }
        return nil
    }

    /// Layers per group, descendants included. Cyclic parentage contributes nothing.
    static func buildGroupLayerCounts(layers: [Layer], groups: [LayerGroup]) -> [String: Int] {
        var direct: [String: Int] = [:]
        for layer in layers {
            if let groupId = layer.groupId { direct[groupId, default: 0] += 1 }
        }
        var childrenByParent: [String: [String]] = [:]
        for group in groups {
            if let parent = group.parentGroupId { childrenByParent[parent, default: []].append(group.id) }
        }

        var totals: [String: Int] = [:]
        var inProgress = Set<String>()

        func total(_ groupId: String) -> Int {
            if let cached = totals[groupId] { return cached }
            if inProgress.contains(groupId) { return 0 }
            inProgress.insert(groupId)
            var sum = direct[groupId] ?? 0
            for child in childrenByParent[groupId] ?? [] { sum += total(child) }
            inProgress.remove(groupId)
            totals[groupId] = sum
            return sum
        }

        for group in groups { _ = total(group.id) }
        return totals
    }

    /// Top-level layers and groups interleaved by order.
    static func mainReorderableItems(layers: [Layer], groups: [LayerGroup]) -> [LayerItem] {
        let items = layers.filter { $0.groupId == nil && !$0.isSubLayer }.map(LayerItem.layer)
            + groups.filter { $0.parentGroupId == nil }.map(LayerItem.group)
        return byOrder(items, \.order)
    }
}
