import SwiftUI

/// `Canvases.vue`: the unarchived canvases, newest first, with a search on name and description and New canvas.
/// A row opens the SavedCanvas editor's placeholder until it exists.
struct CanvasesView: View {
    @State private var query = ""
    @State private var actions = CanvasActions()
    @Environment(\.scenePhase) private var scenePhase

    private let store = CanvasesStore.shared
    private let router = Router.shared

    var body: some View {
        List {
            ForEach(rows) { canvas in
                Button { router.push(.canvasEditor(id: canvas.id)) } label: { CanvasRow(canvas: canvas, actions: actions) }
                    .buttonStyle(.plain)
            }
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("canvases.search.placeholder"))
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("canvases.actions.new", systemImage: "plus") { actions.create() }
            }
            SheetCloseRoom()
        }
        .canvasActions(actions)
        .task { await store.refresh() }
        .refreshable { await store.refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
    }

    private var rows: [SavedCanvas] {
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased()
        guard !needle.isEmpty else { return store.unarchived }
        return store.unarchived.filter {
            CanvasEnvelope.title($0).lowercased().contains(needle) || ($0.metadata.description?.lowercased().contains(needle) ?? false)
        }
    }

    @ViewBuilder
    private var emptyState: some View {
        if rows.isEmpty {
            if store.unarchived.isEmpty {
                if store.isFetching && !store.hasFetched {
                    ProgressView()
                } else if store.isOffline {
                    OfflineListState(retry: { Task { await store.refresh() } }) {
                        Button("canvases.actions.new", systemImage: "plus") { actions.create() }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                    }
                } else {
                    ContentUnavailableView {
                        Label("canvases.empty.title", systemImage: "map")
                    } description: {
                        Text("canvases.empty.description")
                    } actions: {
                        Button("canvases.actions.new", systemImage: "plus") { actions.create() }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                    }
                }
            } else if !query.isEmpty {
                ContentUnavailableView(String(localized: "canvases.search.noResults"), systemImage: "magnifyingglass")
            }
        }
    }
}
