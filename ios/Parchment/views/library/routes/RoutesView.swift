import SwiftUI

/// `RouteList.vue`: the unarchived routes with search and sort. Drawing and importing wait for the Route builder.
struct RoutesView: View {
    @State private var query = ""
    @State private var sort = LibrarySort.State()
    @State private var actions = RouteActions()
    @Environment(\.scenePhase) private var scenePhase

    private let store = RoutesStore.shared
    private let router = Router.shared

    var body: some View {
        List {
            ForEach(rows) { route in
                Button { router.push(.routeDetail(id: route.id)) } label: {
                    RouteRow(route: route, actions: actions)
                }
                .buttonStyle(.plain)
            }
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("library.search.routes"))
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                LibrarySortMenu(sort: $sort, fields: [.name, .updatedAt, .distance])
            }
            SheetCloseRoom()
        }
        .routeActions(actions)
        .task { await store.refresh() }
        .refreshable { await store.refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
    }

    private var rows: [SavedRoute] {
        RouteEnvelope.sorted(store.unarchived.filter { LibrarySearch.matches(query, fields: [$0.name, $0.description]) }, by: sort)
    }

    @ViewBuilder
    private var emptyState: some View {
        if rows.isEmpty {
            if store.unarchived.isEmpty {
                if store.isFetching && !store.hasFetched {
                    ProgressView()
                } else if store.isOffline {
                    OfflineListState(retry: { Task { await store.refresh() } })
                } else {
                    ContentUnavailableView(String(localized: "library.empty.noRoutes"), systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                }
            } else if !query.isEmpty {
                LibraryEmptyState(kind: .noMatch { query = "" }, singular: String(localized: "library.entities.routes.title.singular"),
                                  plural: String(localized: "library.entities.routes.title.plural"))
            }
        }
    }
}
