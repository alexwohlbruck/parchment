import SwiftUI

/// `RouteList.vue`: the unarchived routes with search and sort, and the add menu: draw a route or import a GPX or KML file.
struct RoutesView: View {
    @State private var query = ""
    @State private var sort = LibrarySort.State()
    @State private var actions = RouteActions()
    @State private var picking = false
    @State private var imported: ImportedTrack?

    private struct ImportedTrack: Identifiable {
        let track: RouteImport.Track
        let id = UUID()
    }
    @Environment(\.scenePhase) private var scenePhase

    private let store = RoutesStore.shared
    @Environment(Router.self) private var router

    var body: some View {
        List {
            ForEach(rows) { route in
                RouteRow(route: route, actions: actions) { router.push(.routeDetail(id: route.id)) }
                    .opensInNewWindow(.routeDetail(id: route.id))
            }
            .bareRows()
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .pageBar(search: $query, prompt: "library.search.routes") {
            LibrarySortMenu(sort: $sort, fields: [.name, .updatedAt, .distance])
            Menu {
                Button("library.routeImport.draw", systemImage: "pencil.and.scribble") { router.push(.routeBuilder) }
                Button("library.routeImport.action", systemImage: "square.and.arrow.down") { picking = true }
            } label: {
                Label("library.actions.newRoute", systemImage: "plus")
            }
        }
        .routeActions(actions)
        .fileImporter(isPresented: $picking, allowedContentTypes: RouteImportSheet.types) { result in
            guard case .success(let url) = result else { return }
            Task { await open(url) }
        }
        .sheet(item: $imported) { item in
            RouteImportSheet(track: item.track) { router.push(.routeBuilder) }
        }
        .task {
            #if DEBUG
            if let path = LaunchOptions.routeImport, !LaunchOptions.consumed("route-import") {
                await LaunchOptions.settle()
                await open(URL(fileURLWithPath: path))
            }
            #endif
            await store.refresh()
        }
        .refreshable { await store.refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
    }

    private func open(_ url: URL) async {
        switch await RouteImportSheet.read(url) {
        case .success(let track): imported = ImportedTrack(track: track)
        case .failure(let failure): BannerStore.shared.error(String(localized: failure.key))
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
                    ContentUnavailableView {
                        Label(String(localized: "library.empty.noRoutes"), systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                    } actions: {
                        Button("library.routeImport.draw") { router.push(.routeBuilder) }
                            .actionButton(.primary)
                        Button("library.routeImport.action", systemImage: "square.and.arrow.down") { picking = true }
                            .buttonStyle(.borderless)
                    }
                }
            } else if !query.isEmpty {
                LibraryEmptyState(kind: .noMatch { query = "" }, singular: String(localized: "library.entities.routes.title.singular"),
                                  plural: String(localized: "library.entities.routes.title.plural"))
            }
        }
    }
}
