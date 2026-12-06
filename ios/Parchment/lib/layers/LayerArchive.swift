/// Splits off everything archived, including whatever sits inside an archived group (`layer-archive.ts`).
nonisolated enum LayerArchive {
    struct Partition: Equatable {
        var layers: [Layer]
        var groups: [LayerGroup]
        /// Outermost only: a group stands for its contents.
        var archived: [String]
    }

    static func partition(layers: [Layer], groups: [LayerGroup]) -> Partition {
        let byId = Dictionary(groups.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var memo: [String: Bool] = [:]

        func groupArchived(_ id: String?, seen: Set<String> = []) -> Bool {
            guard let id else { return false }
            if let cached = memo[id] { return cached }
            guard let group = byId[id], !seen.contains(id) else { return false }
            let result = group.archivedAt != nil || groupArchived(group.parentGroupId, seen: seen.union([id]))
            memo[id] = result
            return result
        }

        var archived: [String] = []
        let keptGroups = groups.filter { group in
            guard groupArchived(group.id) else { return true }
            if group.archivedAt != nil && !groupArchived(group.parentGroupId) { archived.append(group.id) }
            return false
        }
        let keptLayers = layers.filter { layer in
            let inArchivedGroup = groupArchived(layer.groupId)
            if layer.archivedAt == nil && !inArchivedGroup { return true }
            if !inArchivedGroup { archived.append(layer.id) }
            return false
        }
        return Partition(layers: keptLayers, groups: keptGroups, archived: archived)
    }
}
