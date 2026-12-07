import SwiftUI

/// `Archive.vue`: a kind's archived items, each with Unarchive in place of Archive. Layers and canvases fill theirs
/// in 13f.
struct ArchiveView: View {
    let kind: LibraryKind
    let route: AppRoute

    @State private var actions = CollectionActions()
    @State private var routeActions = RouteActions()
    @State private var tripActions = TripActions()

    private let collections = CollectionsStore.shared
    private let routes = RoutesStore.shared
    private let trips = SavedTripsStore.shared
    private let router = Router.shared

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
                }
                .listStyle(.plain)
                .overlay { if routes.archived.isEmpty { empty } }
                .routeActions(routeActions)
            case .trips:
                List {
                    ForEach(trips.archived) { trip in
                        SavedTripRow(trip: trip, actions: tripActions)
                    }
                }
                .listStyle(.plain)
                .overlay { if trips.archived.isEmpty { empty } }
                .tripActions(tripActions)
            case .layers, .canvases:
                PlaceholderPage(route: route)
            }
        }
        .navigationTitle(title)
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
