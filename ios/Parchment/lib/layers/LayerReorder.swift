import ParchmentKit
/// What a drop changes (`layer-reorder.ts`): an item's index among its new siblings becomes its order.
nonisolated enum LayerReorder {
    /// One owned row in `PUT /library/layers/reorder`'s `items`.
    struct OwnedUpdate: Equatable, Sendable {
        var id: String
        var isLayer: Bool
        var order: Int
        /// Layers only: the group they now sit in (nil at the top level).
        var groupId: String?

        var json: JSONValue {
            var fields: [String: JSONValue] = ["id": .string(id), "order": .number(Double(order))]
            if isLayer { fields["groupId"] = groupId.map(JSONValue.string) ?? .null }
            return .object(fields)
        }
    }

    /// A default template's position, written to its sidecar row.
    struct StateUpdate: Equatable, Sendable {
        var templateId: String
        var type: DefaultStateRow.Kind
        var patch: [String: JSONValue]
    }

    struct Plan: Equatable, Sendable {
        var owned: [OwnedUpdate] = []
        var state: [StateUpdate] = []
    }

    static func plan(_ items: [LayerItem], parentId: String?) -> Plan {
        var plan = Plan()
        let parent = parentId.map(JSONValue.string) ?? .null
        for (index, item) in items.enumerated() where !item.isVirtual {
            if item.isTemplate {
                plan.state.append(StateUpdate(templateId: item.id, type: item.isLayer ? .layer : .group,
                                              patch: ["order": .number(Double(index)), item.isLayer ? "groupId" : "parentGroupId": parent]))
            } else {
                plan.owned.append(OwnedUpdate(id: item.id, isLayer: item.isLayer, order: index, groupId: item.isLayer ? parentId : nil))
            }
        }
        return plan
    }

    /// A group's children as the web mixes them: its layers and subgroups by order. Sub-layers stay with their parent.
    static func children(of node: GroupTreeNode) -> [LayerItem] {
        LayerTree.byOrder(node.layers.filter { !$0.isSubLayer }.map(LayerItem.layer) + node.children.map { .group($0.group) }, \.order)
    }
}
