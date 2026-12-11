import SwiftUI

/// `Layers.vue` / `LayerList.vue`: the user's layers and groups by order, with search, the selector switches, reorder
/// in Edit mode, groups, the store, archive and delete. Saved places and canvases have their own tabs.
struct LayersView: View {
    @Environment(Router.self) private var router
    @State private var query = ""
    @State private var actions = LayerActions()
    @State private var expanded: Set<String> = []

    private let layers = LayersStore.shared

    var body: some View {
        List {
            LayerTreeRows(items: topItems, parentId: nil, context: context)
        }
        .listStyle(.plain)
        .overlay { emptyState }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("layers.search.placeholder"))
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if !topItems.isEmpty && query.isEmpty { EditButton() }
                Button("layers.store.title", systemImage: "storefront") { actions.isStoreOpen = true }
                Menu {
                    Button("layers.actions.newLayer", systemImage: "square.3.layers.3d") { router.push(.layerEditorNew()) }
                    Button("layers.actions.newGroup", systemImage: "folder.badge.plus") { actions.groupForm = .create }
                } label: {
                    Label("layers.actions.new", systemImage: "plus")
                }
            }
            SheetCloseRoom()
        }
        .layerActions(actions)
        .refreshable { await layers.reload() }
    }

    private var searching: Bool { !query.trimmingCharacters(in: .whitespaces).isEmpty }

    private var context: LayerTreeRows.Context {
        LayerTreeRows.Context(library: layers.library, query: query, expanded: $expanded, actions: actions)
    }

    private var topItems: [LayerItem] {
        layers.library.mainItems.filter { !$0.isVirtual && context.matches($0) }
    }

    @ViewBuilder
    private var emptyState: some View {
        if topItems.isEmpty {
            if layers.isLoading && layers.library.layers.isEmpty {
                ProgressView()
            } else if searching {
                ContentUnavailableView(String(localized: "layers.search.noResults"), systemImage: "magnifyingglass")
            } else if layers.library.layers.isEmpty && layers.library.groups.allSatisfy({ LayerItem.group($0).isVirtual }) {
                ContentUnavailableView {
                    Label("layers.empty.title", systemImage: "square.3.layers.3d")
                } description: {
                    Text("layers.empty.description")
                } actions: {
                    Button("layers.store.title", systemImage: "storefront") { actions.isStoreOpen = true }
                        .buttonStyle(.bordered)
                }
            } else {
                ContentUnavailableView(String(localized: "layers.empty.message"), systemImage: "folder")
            }
        }
    }
}

/// One level of the tree: its rows, groups as disclosure groups holding the next level, reorderable among siblings.
private struct LayerTreeRows: View {
    @Environment(Router.self) private var router
    struct Context {
        var library: LayerLibrary
        var query: String
        @Binding var expanded: Set<String>
        var actions: LayerActions

        var searching: Bool { !query.trimmingCharacters(in: .whitespaces).isEmpty }

        /// Searching shows matching rows, and groups with a match anywhere inside.
        func matches(_ item: LayerItem) -> Bool {
            guard searching else { return true }
            if LibrarySearch.matches(query, fields: [item.name]) { return true }
            guard case .group(let group) = item, let node = LayerTree.findGroupNode(group.id, in: library.groupTree) else { return false }
            return LayerReorder.children(of: node).contains(where: matches)
        }

        func children(_ id: String) -> [LayerItem] {
            LayerTree.findGroupNode(id, in: library.groupTree).map { LayerReorder.children(of: $0).filter(matches) } ?? []
        }

        /// Groups an item can move into: not itself, not inside itself, not where it already is.
        func moveTargets(_ item: LayerItem, parentId: String?) -> [LayerGroup] {
            let excluded: Set<String> = if case .group(let group) = item { library.groupCascade(group.id).groups } else { [] }
            return library.groups.filter { !LayerItem.group($0).isVirtual && !excluded.contains($0.id) && $0.id != parentId }
        }
    }

    let items: [LayerItem]
    let parentId: String?
    let context: Context

    var body: some View {
        ForEach(items, id: \.id) { item in
            row(item)
        }
        .onMove { source, destination in
            var reordered = items
            reordered.move(fromOffsets: source, toOffset: destination)
            context.actions.run { await $0.reorder(reordered, parentId: parentId) }
        }
        .moveDisabled(context.searching)
    }

    @ViewBuilder
    private func row(_ item: LayerItem) -> some View {
        let menu = LayerMenuItems(item: item, parentId: parentId, actions: context.actions, moveTargets: context.moveTargets(item, parentId: parentId))
        switch item {
        case .layer where item.isCustom:
            Button { router.push(.layerEditor(id: item.id)) } label: {
                LayerRow(item: item, showsSwitch: parentId == nil, menu: menu)
            }
            .buttonStyle(.plain)
        case .layer:
            LayerRow(item: item, showsSwitch: parentId == nil, menu: menu)
        case .group(let group):
            DisclosureGroup(isExpanded: Binding(
                get: { context.searching || context.expanded.contains(group.id) },
                set: { open in if open { context.expanded.insert(group.id) } else { context.expanded.remove(group.id) } }
            )) {
                LayerTreeRows(items: context.children(group.id), parentId: group.id, context: context)
            } label: {
                LayerRow(item: item, count: context.library.groupLayerCounts[group.id] ?? 0, menu: menu)
            }
        }
    }
}
