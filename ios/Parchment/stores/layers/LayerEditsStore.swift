import Foundation
import OSLog
import Observation
import ParchmentKit

/// What the Layers tab writes (`layers.store.ts`): template rows through their sidecar state, own rows through their
/// endpoints, each applied locally first. A failed write reloads the library from the server.
@Observable
final class LayerEditsStore {
    static let shared = LayerEditsStore()

    /// Store bundles being added, so a second tap does nothing.
    private(set) var adding: Set<String> = []

    @ObservationIgnored private let layers: LayersStore
    @ObservationIgnored private let service: LayersService
    @ObservationIgnored private let banners: BannerStore
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "layer-edits")
    /// Past the end of any group, so an ungrouped layer lands last at the top level.
    private static let lastIndex = 999

    init(layers: LayersStore = .shared, service: LayersService = .shared, banners: BannerStore = .shared) {
        self.layers = layers
        self.service = service
        self.banners = banners
    }

    var storeItems: [LayerStoreItems.Item] {
        LayerStoreItems.build(templates: layers.templates, layerState: { self.layers.stateRow($0, .layer) },
                              groupState: { self.layers.stateRow($0, .group) }, isAvailable: layers.isIntegrationAvailable)
    }

    // MARK: switches and archive

    /// Whether the row shows in the layers sheet, not whether it draws.
    func setShowInSelector(_ item: LayerItem, _ show: Bool) async {
        await write { server in
            try await self.update(item, ["showInLayerSelector": .bool(show)], server: server)
        }
    }

    func setArchived(_ item: LayerItem, _ archived: Bool) async {
        let done = await write { server in try await self.update(item, ["archived": .bool(archived)], server: server) }
        guard done else { return banners.error(String(localized: "services.archive.error")) }
        banners.archived(archived) { [self] value in
            guard let server = layers.accountServer else { return }
            try await update(item, ["archived": .bool(value)], server: server)
        }
    }

    // MARK: delete

    /// A template is hidden; an own layer is deleted, and Undo makes it again from its fields.
    func delete(_ item: LayerItem) async {
        let name = item.name
        let undone = t("history.restored", ["name": name])
        if item.isTemplate {
            let type: DefaultStateRow.Kind = item.isLayer ? .layer : .group
            let done = await write { server in
                if !item.isLayer { try await self.ungroupOwnedChildren(of: item.id, server: server) }
                try await self.patchState(item.id, type, ["hidden": .bool(true)], server: server)
            }
            guard done else { return }
            return banners.undoable(t("history.deleted", ["name": name]), undone: undone) { [self] in
                guard let server = layers.accountServer else { return }
                try await patchState(item.id, type, ["hidden": .bool(false)], server: server)
            } redo: { [self] in
                guard let server = layers.accountServer else { return }
                try await patchState(item.id, type, ["hidden": .bool(true)], server: server)
            }
        }
        if item.isLayer {
            guard let owned = layers.userLayers.first(where: { $0.id == item.id }) else { return }
            let done = await write { server in
                try await self.service.deleteLayer(item.id, server: server)
                self.layers.setUserLayers(self.layers.userLayers.filter { $0.id != item.id })
            }
            guard done else { return }
            var current = owned.id
            banners.undoable(t("history.deleted", ["name": name]), undone: undone) { [self] in
                guard let server = layers.accountServer else { return }
                let created = try await service.createLayer(owned.fields, server: server)
                current = created.id
                layers.setUserLayers(layers.userLayers + [created])
            } redo: { [self] in
                guard let server = layers.accountServer else { return }
                try await service.deleteLayer(current, server: server)
                layers.setUserLayers(layers.userLayers.filter { $0.id != current })
            }
        } else {
            let done = await write { server in
                try await self.service.deleteGroup(item.id, server: server)
                let removed = self.descendants(of: item.id).union([item.id])
                self.layers.setUserGroups(self.layers.userGroups.filter { !removed.contains($0.id) })
                // The server ungroups the layers rather than deleting them.
                self.layers.setUserLayers(self.layers.userLayers.map { layer in
                    guard let groupId = layer.row["groupId"]?.stringValue, removed.contains(groupId) else { return layer }
                    var moved = layer
                    moved.row["groupId"] = .null
                    return moved
                })
            }
            if done { banners.show(t("history.deleted", ["name": name])) }
        }
    }

    // MARK: groups

    struct GroupDraft: Equatable {
        var name = ""
        var icon: String?
        var visible = true
    }

    /// A new group goes after everything at the top level.
    /// The layer editor's Save: a new layer goes last in the library, and new imagery first in the imagery stack.
    func save(_ fields: [String: JSONValue], editing existing: UserLayer?) async -> Bool {
        await write { server in
            if let existing {
                let updated = try await self.service.updateLayer(existing.id, fields, server: server)
                self.replace(updated)
                return
            }
            var create = fields
            create["order"] = .number(Double(self.layers.library.layers.count))
            create["groupId"] = .null
            let created = try await self.service.createLayer(create, server: server)
            self.layers.setUserLayers(self.layers.userLayers + [created])
            if fields["type"]?.stringValue == LayerDraft.imagery {
                MapSettingsStore.shared.satelliteImagery = [created.id] + MapSettingsStore.shared.satelliteImagery
            }
        }
    }

    func createGroup(_ draft: GroupDraft) async -> Bool {
        let order = (layers.library.mainItems.map(\.order).max() ?? -1) + 1
        return await write { server in
            let created = try await self.service.createGroup([
                "name": .string(draft.name), "icon": draft.icon.map(JSONValue.string) ?? .null,
                "showInLayerSelector": .bool(draft.visible), "order": .number(order),
            ], server: server)
            self.layers.setUserGroups(self.layers.userGroups + [created])
        }
    }

    func updateGroup(_ group: LayerGroup, _ draft: GroupDraft) async -> Bool {
        await write { server in
            if group.isCustom {
                let updated = try await self.service.updateGroup(group.id, [
                    "name": .string(draft.name), "icon": draft.icon.map(JSONValue.string) ?? .null, "showInLayerSelector": .bool(draft.visible),
                ], server: server)
                self.replace(updated)
            } else {
                try await self.patchState(group.id, .group, ["showInLayerSelector": .bool(draft.visible)], server: server)
            }
        }
    }

    // MARK: the store

    /// A single template is unhidden; a bundle is, then every member the user had deleted on its own.
    func add(_ item: LayerStoreItems.Item) async {
        guard adding.insert(item.templateId).inserted else { return }
        defer { adding.remove(item.templateId) }
        let done = await write { [self] server in
            guard item.kind == .group else {
                return try await patchState(item.templateId, .layer, ["hidden": .bool(false)], server: server)
            }
            let groupState: LayerTemplates.StateLookup = { self.layers.stateRow($0, .group) }
            let layerState: LayerTemplates.StateLookup = { self.layers.stateRow($0, .layer) }
            let groupIds = LayerStoreItems.groupSubtree(item.templateId, groups: layers.templates.groups, groupState: groupState)
            let layerIds = LayerStoreItems.groupLayerIds(groupIds, layers: layers.templates.layers, layerState: layerState)
            try await patchState(item.templateId, .group, ["hidden": .bool(false)], server: server)
            for id in groupIds where id != item.templateId && groupState(id)?.hidden == true {
                try await patchState(id, .group, ["hidden": .null], server: server)
            }
            for id in layerIds where layerState(id)?.hidden == true {
                try await patchState(id, .layer, ["hidden": .null], server: server)
            }
        }
        if done { banners.show(t("layers.store.added", ["name": item.name])) }
    }

    // MARK: order

    /// Siblings in their new order under `parentId` (`handleMixedGroupReorder`).
    func reorder(_ items: [LayerItem], parentId: String?) async {
        let plan = LayerReorder.plan(items, parentId: parentId)
        let byId = Dictionary(plan.owned.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        layers.setUserLayers(layers.userLayers.map { layer in
            guard let update = byId[layer.id], update.isLayer else { return layer }
            var moved = layer
            moved.row["order"] = .number(Double(update.order))
            moved.row["groupId"] = parentId.map(JSONValue.string) ?? .null
            return moved
        })
        layers.setUserGroups(layers.userGroups.map { group in
            guard let update = byId[group.id], !update.isLayer else { return group }
            var moved = group
            moved.row["order"] = .number(Double(update.order))
            moved.row["parentGroupId"] = parentId.map(JSONValue.string) ?? .null
            return moved
        })
        for update in plan.state { layers.upsertState(update.templateId, update.type, update.patch) }
        await write { server in
            if !plan.owned.isEmpty { try await self.service.reorder(plan.owned, server: server) }
            for update in plan.state {
                try await self.service.patchDefaultState(update.templateId, type: update.type, update.patch, server: server)
            }
        }
    }

    /// A row changing group (`handleLayerMove` / `handleGroupMove`); `index` is its order there.
    func move(_ item: LayerItem, to parentId: String?, index: Int = LayerEditsStore.lastIndex) async {
        let parent = parentId.map(JSONValue.string) ?? .null
        await write { [self] server in
            if item.isTemplate {
                return try await patchState(item.id, item.isLayer ? .layer : .group,
                                            [item.isLayer ? "groupId" : "parentGroupId": parent, "order": .number(Double(index))], server: server)
            }
            if item.isLayer {
                layers.setUserLayers(layers.userLayers.map { layer in
                    guard layer.id == item.id else { return layer }
                    var moved = layer
                    moved.row["groupId"] = parent
                    moved.row["order"] = .number(Double(index))
                    return moved
                })
                try await service.moveLayer(item.id, to: parentId, order: index, server: server)
            } else {
                layers.setUserGroups(layers.userGroups.map { group in
                    guard group.id == item.id else { return group }
                    var moved = group
                    moved.row["parentGroupId"] = parent
                    moved.row["order"] = .number(Double(index))
                    return moved
                })
                try await service.moveGroup(item.id, to: parentId, order: index, server: server)
            }
        }
    }

    // MARK: helpers

    private func update(_ item: LayerItem, _ fields: [String: JSONValue], server: URL) async throws {
        if item.isTemplate { return try await patchState(item.id, item.isLayer ? .layer : .group, fields, server: server) }
        if item.isLayer {
            replace(try await service.updateLayer(item.id, fields, server: server))
        } else {
            replace(try await service.updateGroup(item.id, fields, server: server))
        }
    }

    private func patchState(_ templateId: String, _ type: DefaultStateRow.Kind, _ patch: [String: JSONValue], server: URL) async throws {
        layers.upsertState(templateId, type, patch)
        try await service.patchDefaultState(templateId, type: type, patch, server: server)
    }

    /// Hiding a template group takes its default members with it; the user's own rows move out to the top level.
    private func ungroupOwnedChildren(of groupId: String, server: URL) async throws {
        for layer in layers.userLayers where layer.row["groupId"]?.stringValue == groupId {
            replace(try await service.updateLayer(layer.id, ["groupId": .null], server: server))
        }
        for group in layers.userGroups where group.row["parentGroupId"]?.stringValue == groupId {
            replace(try await service.updateGroup(group.id, ["parentGroupId": .null], server: server))
        }
    }

    private func replace(_ layer: UserLayer) {
        layers.setUserLayers(layers.userLayers.map { $0.id == layer.id ? layer : $0 })
    }

    private func replace(_ group: UserLayerGroup) {
        layers.setUserGroups(layers.userGroups.map { $0.id == group.id ? group : $0 })
    }

    private func descendants(of id: String) -> Set<String> {
        let children = layers.userGroups.filter { $0.row["parentGroupId"]?.stringValue == id }.map(\.id)
        return children.reduce(into: Set(children)) { $0.formUnion(descendants(of: $1)) }
    }

    @discardableResult
    private func write(_ block: @escaping (URL) async throws -> Void) async -> Bool {
        guard let server = layers.accountServer else { return false }
        do {
            try await block(server)
            return true
        } catch {
            log.error("layer write failed: \(error.localizedDescription, privacy: .public)")
            await layers.reload()
            return false
        }
    }
}
