import Foundation

/// `canvas-stack.ts`: the one stack a canvas is arranged in, bottom first. Groups nest; `placed` stops a cycle.
nonisolated enum CanvasStack {
    enum Item: Equatable, Sendable {
        case layer(CanvasLayer)
        case annotation(CanvasAnnotation)

        var id: String {
            switch self {
            case .layer(let layer): layer.id
            case .annotation(let annotation): annotation.id
            }
        }
    }

    indirect enum Entry: Equatable, Sendable, Identifiable {
        case item(Item)
        case group(CanvasGroup, children: [Entry])

        var id: String {
            switch self {
            case .item(let item): item.id
            case .group(let group, _): group.id
            }
        }
    }

    static func entries(_ body: CanvasBody) -> [Entry] {
        let layers = Dictionary(body.layers.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let annotations = Dictionary(body.annotations.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let groups = Dictionary(body.groups.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var placed = Set<String>()
        var parentOf: [String: String] = [:]
        for group in body.groups {
            for child in group.children where parentOf[child] == nil { parentOf[child] = group.id }
        }

        func item(_ id: String) -> Entry? {
            guard !placed.contains(id) else { return nil }
            if let layer = layers[id] {
                placed.insert(id)
                return .item(.layer(layer))
            }
            if let annotation = annotations[id] {
                placed.insert(id)
                return .item(.annotation(annotation))
            }
            return nil
        }

        func group(_ id: String) -> Entry? {
            guard let group = groups[id], !placed.contains(id) else { return nil }
            placed.insert(id)
            return .group(group, children: list(group.children))
        }

        func list(_ ids: [String]) -> [Entry] {
            ids.compactMap { group($0) ?? item($0) }
        }

        var stack = list(body.order ?? [])
        for candidate in body.groups {
            if let parent = parentOf[candidate.id], groups[parent] != nil { continue }
            if let entry = group(candidate.id) { stack.append(entry) }
        }
        for candidate in body.groups {
            if let entry = group(candidate.id) { stack.append(entry) }
        }
        for layer in body.layers {
            if let entry = item(layer.id) { stack.append(entry) }
        }
        for annotation in body.annotations {
            if let entry = item(annotation.id) { stack.append(entry) }
        }
        return stack
    }

    /// Everything that draws, in draw order, with whether it shows: a hidden group hides all it holds.
    static func drawOrder(_ entries: [Entry], inherited: Bool = true) -> [(item: Item, visible: Bool)] {
        entries.flatMap { entry -> [(item: Item, visible: Bool)] in
            switch entry {
            case .group(let group, let children): drawOrder(children, inherited: inherited && group.visible)
            case .item(let item): [(item, inherited && shown(item))]
            }
        }
    }

    private static func shown(_ item: Item) -> Bool {
        if case .layer(let layer) = item { layer.visible } else { true }
    }

    /// Every group, flattened with its depth, for the destination picker.
    static func groupOptions(_ entries: [Entry], depth: Int = 0) -> [(id: String, name: String, depth: Int)] {
        entries.flatMap { entry -> [(id: String, name: String, depth: Int)] in
            guard case .group(let group, let children) = entry else { return [] }
            return [(group.id, group.name, depth)] + groupOptions(children, depth: depth + 1)
        }
    }

    private static func descendantGroups(_ body: CanvasBody, _ id: String) -> Set<String> {
        let groups = Dictionary(body.groups.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var found = Set<String>()
        func walk(_ groupId: String) {
            for child in groups[groupId]?.children ?? [] where groups[child] != nil && !found.contains(child) {
                found.insert(child)
                walk(child)
            }
        }
        walk(id)
        return found
    }

    /// `moveInStack`: one item moved to one place. Never adds or drops anything.
    static func move(_ body: CanvasBody, _ id: String, to groupId: String?, index: Int) -> CanvasBody {
        if let groupId, groupId == id || descendantGroups(body, id).contains(groupId) { return body }
        var order = entries(body).map(\.id).filter { $0 != id }
        var groups = body.groups.map { group in
            var group = group
            group.children = group.children.filter { $0 != id }
            return group
        }
        func into(_ list: inout [String], _ index: Int) {
            list.insert(id, at: max(0, min(index, list.count)))
        }
        var next = body
        if let groupId, let position = groups.firstIndex(where: { $0.id == groupId }) {
            into(&groups[position].children, index)
        } else if groupId != nil {
            into(&order, order.count)
        } else {
            into(&order, index)
        }
        next.order = order
        next.groups = groups
        return next
    }

    /// `appendToStack`: something new goes on top.
    static func appended(_ body: CanvasBody, _ id: String) -> [String] {
        let order = entries(body).map(\.id)
        return order.contains(id) ? order : order + [id]
    }

    /// `addToStack`: on top of the stack, or of a group's contents when one is the destination.
    static func add(_ body: CanvasBody, _ id: String, to groupId: String?) -> CanvasBody {
        var next = body
        guard let groupId, body.groups.contains(where: { $0.id == groupId }) else {
            next.order = appended(body, id)
            return next
        }
        return next.patchingGroup(groupId) { $0.children.append(id) }
    }

    /// `removeFromStack`: a group lets go of the child too.
    static func remove(_ body: CanvasBody, _ id: String) -> CanvasBody {
        var next = body
        if let order = body.order { next.order = order.filter { $0 != id } } else { next.order = [] }
        next.groups = body.groups.map { group in
            guard group.children.contains(id) else { return group }
            var group = group
            group.children = group.children.filter { $0 != id }
            return group
        }
        return next
    }

    static func parentGroupId(_ body: CanvasBody, _ id: String) -> String? {
        body.groups.first { $0.children.contains(id) }?.id
    }

    /// `dissolveGroup`: the folder goes, its contents stay where it was.
    static func dissolve(_ body: CanvasBody, _ id: String) -> CanvasBody {
        let contents = body.groups.first { $0.id == id }?.children ?? []
        func splice(_ list: [String]) -> [String] { list.flatMap { $0 == id ? contents : [$0] } }
        var next = body
        next.order = splice(body.order ?? entries(body).map(\.id))
        next.groups = body.groups.filter { $0.id != id }.map { group in
            var group = group
            group.children = splice(group.children)
            return group
        }
        return next
    }
}
