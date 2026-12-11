import SwiftUI

/// `CollectionList.vue`: the unarchived collections with search, the ownership filter, sort and New collection.
struct CollectionsView: View {
    enum Ownership: String, CaseIterable { case all, mine, shared }

    @State private var query = ""
    @State private var sort = LibrarySort.State()
    @State private var ownership = Ownership.all
    @State private var actions = CollectionActions()
    @Environment(\.scenePhase) private var scenePhase

    private let store = CollectionsStore.shared
    private let router = Router.shared

    var body: some View {
        List {
            if query.isEmpty {
                FrequentPlacesRow()
                    .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
                    .listRowSeparator(.hidden)
            }
            ForEach(rows) { collection in
                Button { router.push(.collection(id: collection.id)) } label: {
                    CollectionRow(collection: collection, isLastSaved: collection.id == store.lastSavedId, actions: actions)
                }
                .buttonStyle(.plain)
            }
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: Text("library.search.collections"))
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if store.hasShared { filterMenu }
                LibrarySortMenu(sort: $sort)
                Button("library.actions.newCollection", systemImage: "plus") { actions.create() }
            }
            SheetCloseRoom()
        }
        .collectionActions(actions)
        .task { await store.refresh() }
        .refreshable { await store.refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { Task { await store.refresh() } }
        }
    }

    private var rows: [Collection] {
        let filtered = store.unarchived.filter { collection in
            switch ownership {
            case .all: true
            case .mine: collection.isMine
            case .shared: !collection.isMine
            }
        }
        .filter { LibrarySearch.matches(query, fields: [CollectionDisplay.title($0), $0.description]) }
        return LibrarySort.sorted(filtered, by: sort) { ($0.locked ? nil : $0.name, $0.createdAt, $0.updatedAt) }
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
                    LibraryEmptyState(kind: .nothing(systemImage: "folder", action: actions.create), singular: singular, plural: plural)
                }
            } else if !query.isEmpty {
                LibraryEmptyState(kind: .noMatch { query = "" }, singular: singular, plural: plural)
            } else {
                LibraryEmptyState(kind: .message(systemImage: "folder", title: String(localized: "library.empty.noCollectionsFound")),
                                  singular: singular, plural: plural)
            }
        }
    }

    private var filterMenu: some View {
        Menu {
            Picker("library.collections.filter.label", selection: $ownership) {
                Text("library.collections.filter.all").tag(Ownership.all)
                Text("library.collections.filter.mine").tag(Ownership.mine)
                Text("library.collections.filter.shared").tag(Ownership.shared)
            }
        } label: {
            Label("library.collections.filter.label",
                  systemImage: ownership == .all ? "line.3.horizontal.decrease.circle" : "line.3.horizontal.decrease.circle.fill")
        }
    }

    private var singular: String { String(localized: "library.entities.collections.title.singular") }
    private var plural: String { String(localized: "library.entities.collections.title.plural") }
}

/// A list with nothing cached and no connection (`offline.emptyState.*`). A list whose items can be made offline
/// passes [create] in place of Retry, and says they'll sync (`offline-actions`).
struct OfflineListState<Create: View>: View {
    var retry: () -> Void
    @ViewBuilder var create: Create

    var body: some View {
        ContentUnavailableView {
            Label("offline.emptyState.title", systemImage: "wifi.slash")
        } description: {
            Text(Create.self == EmptyView.self ? "offline.emptyState.description" : "offline.emptyState.descriptionCreatable")
        } actions: {
            if Create.self == EmptyView.self {
                Button("offline.retry", action: retry)
                    .buttonStyle(.bordered)
                    .controlSize(.small)
            } else {
                create
            }
        }
    }
}

extension OfflineListState where Create == EmptyView {
    init(retry: @escaping () -> Void) {
        self.init(retry: retry) { EmptyView() }
    }
}
