import SwiftUI

/// `Archive.vue`: a kind's archived items, each with Unarchive in place of Archive.
struct ArchiveView: View {
    let kind: LibraryKind
    let route: AppRoute

    @State private var actions = CollectionActions()
    @State private var routeActions = RouteActions()
    @State private var tripActions = TripActions()
    @State private var layerActions = LayerActions()
    @State private var canvasActions = CanvasActions()

    private let collections = CollectionsStore.shared
    private let routes = RoutesStore.shared
    private let trips = SavedTripsStore.shared
    private let layers = LayersStore.shared
    private let canvases = CanvasesStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        Group {
            switch kind {
            case .collections:
                List {
                    ForEach(collections.archived) { collection in
                        Button { router.push(.collection(id: collection.id)) } label: {
                            CollectionRow(collection: collection, actions: actions)
                        }
                        .buttonStyle(.plain)
                    }
                    .bareRows()
                }
                .listStyle(.plain)
                .overlay { if collections.archived.isEmpty { empty } }
                .collectionActions(actions)
            case .routes:
                List {
                    ForEach(routes.archived) { route in
                        Button { router.push(.routeDetail(id: route.id)) } label: { RouteRow(route: route, actions: routeActions) }
                            .buttonStyle(.plain)
                    }
                    .bareRows()
                }
                .listStyle(.plain)
                .overlay { if routes.archived.isEmpty { empty } }
                .routeActions(routeActions)
            case .trips:
                List {
                    ForEach(trips.archived) { trip in
                        SavedTripRow(trip: trip, actions: tripActions)
                    }
                    .bareRows()
                }
                .listStyle(.plain)
                .overlay { if trips.archived.isEmpty { empty } }
                .tripActions(tripActions)
            case .layers:
                List {
                    ForEach(layers.library.archived, id: \.id) { item in
                        ArchivedLayerRow(item: item, actions: layerActions)
                    }
                    .bareRows()
                }
                .listStyle(.plain)
                .overlay { if layers.library.archived.isEmpty { empty } }
                .layerActions(layerActions)
            case .canvases:
                List {
                    ForEach(canvases.archived) { canvas in
                        Button { router.push(.canvasEditor(id: canvas.id)) } label: { CanvasRow(canvas: canvas, actions: canvasActions) }
                            .buttonStyle(.plain)
                    }
                    .bareRows()
                }
                .listStyle(.plain)
                .overlay { if canvases.archived.isEmpty { empty } }
                .canvasActions(canvasActions)
            }
        }
        .pageBar(title: Text(title))
        .navigationBarTitleDisplayMode(.inline)
    }

    private var empty: some View {
        ContentUnavailableView(String(localized: "library.archive.empty"), systemImage: "archivebox")
    }

    private var title: LocalizedStringKey {
        switch kind {
        case .collections: "library.archive.title.collections"
        case .routes: "library.archive.title.routes"
        case .trips: "library.archive.title.trips"
        case .layers: "library.archive.title.layers"
        case .canvases: "library.archive.title.canvases"
        }
    }
}

/// `ArchivedLayerRow.vue`: the icon and name, with Unarchive and Delete.
private struct ArchivedLayerRow: View {
    let item: LayerItem
    let actions: LayerActions

    var body: some View {
        HStack(spacing: 10) {
            ItemIcon(item.icon ?? LucideIcon.fallback, iconPack: .lucide, color: .cobalt, size: .sm, variant: .ghost)
            Text(verbatim: item.name).lineLimit(1)
            Spacer(minLength: 0)
            Menu { items } label: {
                Image(systemName: "ellipsis").frame(width: 32, height: 32).contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .frame(minHeight: 44)
        .contextMenu { items }
    }

    @ViewBuilder
    private var items: some View {
        Button("general.unarchive", systemImage: "tray.and.arrow.up") { actions.run { await $0.setArchived(item, false) } }
        if actions.canDelete(item) {
            Divider()
            Button(item.isLayer ? "layers.actions.deleteLayer" : "layers.actions.deleteGroup", systemImage: "trash", role: .destructive) {
                actions.deleting = item
            }
        }
    }
}
