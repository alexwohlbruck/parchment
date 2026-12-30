import ParchmentKit
import SwiftUI

/// `Collection.vue`: a collection's header, its archived banner or locked notice, and its places with a search,
/// sort and type filter. The map draws its markers while it's open and fits them once.
struct CollectionView: View {
    @Environment(MapStore.self) private var map
    @Environment(SheetZoom.self) private var zoom
    @Environment(WindowScope.self) private var scope
    let id: String

    @State private var query = ""
    @State private var sort = LibrarySort.State()
    @State private var actions = CollectionActions()
    @State private var loaded = false
    @State private var restoring = false
    @State private var fitted = false
    @State private var editing: Bookmark?
    @State private var filing: Bookmark?

    private let store = CollectionsStore.shared
    private let bookmarks = BookmarksStore.shared
    private let points = PrivatePointsStore.shared
    private let categories = CategoryStore.shared
    @Environment(Router.self) private var router
    private let banners = BannerStore.shared

    var body: some View {
        List {
            Group {
                if let collection {
                    if collection.isArchived { archivedBanner(collection).listRowSeparator(.hidden) }
                    if collection.locked {
                        CollectionLockedNotice(sharerName: sharerName(collection)) { restoring = true }
                            .listRowSeparator(.hidden)
                    } else {
                        if facets.count >= 2 {
                            PlaceTypeFilterBar(facets: facets, selected: typeFilter)
                                .listRowInsets(EdgeInsets())
                                .listRowSeparator(.hidden)
                        }
                        ForEach(rows) { bookmark in
                            BookmarkRow(bookmark: bookmark, badges: badges(bookmark), onOpen: { open(bookmark) }) {
                                if !collection.isPrivate {
                                    Button("general.edit", systemImage: "pencil") { editing = bookmark }
                                    Button("library.actions.addToCollection", systemImage: "folder.badge.plus") { filing = bookmark }
                                }
                                if collection.canWrite { removeButton(bookmark, collection) }
                            }
                            .pushZoomSource(Self.zoomID(bookmark))
                        }
                    }
                } else if !loaded {
                    HStack { Spacer(); ProgressView("library.loading.collection"); Spacer() }
                        .listRowSeparator(.hidden)
                }
            }
            .bareRows()
        }
        .listStyle(.plain)
        .animation(.smooth, value: rows.map(\.id))
        .overlay { emptyState }
        .pageBar(title: Text(verbatim: title), search: $query, prompt: "library.search.bookmarks") {
            if let collection, !collection.locked { LibrarySortMenu(sort: $sort) }
        } overflow: {
            if let collection { CollectionMenuItems(collection: collection, actions: actions) }
        }
        .toolbarTitleDisplayMode(.large)
        .toolbar {
            if let collection {
                ToolbarItem(placement: .largeTitle) { largeTitle(collection) }
                if let description = collection.locked ? nil : collection.description?.nilIfEmpty {
                    ToolbarItem(placement: .largeSubtitle) {
                        Text(verbatim: description).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
        }
        .collectionActions(actions)
        .sheet(isPresented: $restoring) { RecoveryWordsSheet(mode: .restore) }
        .sheet(item: $editing) { BookmarkForm(bookmark: $0) }
        .sheet(item: $filing) { CollectionPicker(target: SavedPlaceActions.Target(bookmark: $0), showsFrequents: false) }
        .task(id: "\(id)|\(AccountScope.shared.current?.accountId ?? "")") { await load() }
        .onChange(of: collection?.locked) { _, locked in
            if locked == false, let collection { Task { await points.load(collection) } }
        }
        .onChange(of: rows.map(\.id)) { _, _ in fitOnce() }
        .onAppear {
            actions.onDeleted = { _ in router.replace(with: .library(tab: .collections)) }
        }
        .onDisappear {
            if store.openCollectionId == id {
                store.openCollectionId = nil
                store.openTypeFilter = []
            }
        }
    }

    private var collection: Collection? { store.collection(id) }

    private var title: String {
        collection.map(CollectionDisplay.title) ?? String(localized: "library.entities.collections.title.singular").capitalizedFirst
    }

    private func sharerName(_ collection: Collection) -> String? {
        guard !collection.isMine, let handle = collection["senderHandle"]?.stringValue else { return nil }
        return FriendsStore.shared.friend(handle: handle)?.displayName ?? Handle.alias(of: handle)
    }

    private var typeFilter: Binding<Set<String>> {
        Binding(get: { store.openTypeFilter }, set: { store.openTypeFilter = $0 })
    }

    /// Shareable places from the bookmark list; a private collection's from its opened points.
    private var places: [Bookmark] {
        guard let collection else { return [] }
        if collection.isPrivate {
            return (points.points[id] ?? []).map { $0.asBookmark(ownerUserId: collection.userId ?? "") }
        }
        return bookmarks.inCollection(id)
    }

    private var facets: [PlaceTypeFilter.Facet] {
        PlaceTypeFilter.facets(places, labels: categories.placeTypeLabels)
    }

    private var rows: [Bookmark] {
        let filtered = PlaceTypeFilter.filter(places, selected: store.openTypeFilter).filter { bookmark in
            let type = bookmark.frequentType.map { String(localized: String.LocalizationValue(Frequents.meta($0).labelKey)) }
            return LibrarySearch.matches(query, fields: [bookmark.name, type, bookmark.address])
        }
        return LibrarySort.sorted(filtered, by: sort) { ($0.name, $0.createdAt, $0.updatedAt) }
    }

    private func badges(_ bookmark: Bookmark) -> [IconLook] {
        CollectionDisplay.savedPlaceBadges(collectionIds: bookmark.collectionIds, frequentType: bookmark.frequentType,
                                           collections: store.byId, except: id)
    }

    @ViewBuilder
    private var emptyState: some View {
        if let collection, !collection.locked, rows.isEmpty, loaded {
            if !query.isEmpty {
                LibraryEmptyState(kind: .noMatch { query = "" }, singular: "", plural: String(localized: "library.entities.bookmarks.title.plural"))
            } else if places.isEmpty {
                ContentUnavailableView(String(localized: "library.empty.collectionBookmarks"), systemImage: "bookmark")
            }
        }
    }

    private func largeTitle(_ collection: Collection) -> some View {
        HStack(spacing: 8) {
            ItemIcon(look: CollectionDisplay.icon(collection), size: .sm)
            Text(verbatim: title)
                .font(.title2.bold())
                .lineLimit(2)
                .accessibilityAddTraits(.isHeader)
            if collection.isPrivate && !collection.locked {
                Image(systemName: "lock.fill").font(.subheadline).foregroundStyle(.secondary)
                    .accessibilityLabel(Text("library.privacy.schemes.user-e2ee.title"))
            }
        }
        .padding(.top, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func archivedBanner(_ collection: Collection) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "archivebox").foregroundStyle(.secondary)
            Text("library.collections.archivedNotice").font(.subheadline)
            Spacer(minLength: 0)
            Button("general.unarchive") { actions.setArchived(collection, false) }
                .buttonStyle(.borderless)
                .font(.subheadline.weight(.medium))
        }
        .padding(12)
        .insetCard()
    }

    private func removeButton(_ bookmark: Bookmark, _ collection: Collection) -> some View {
        Button("library.actions.removeFromCollection", systemImage: "folder.badge.minus", role: .destructive) {
            remove(bookmark, from: collection)
        }
    }

    private func remove(_ bookmark: Bookmark, from collection: Collection) {
        let name = bookmark.name
        let collectionName = CollectionDisplay.title(collection)
        Task {
            do {
                if collection.isPrivate {
                    guard let point = points.points[collection.id]?.first(where: { $0.id == bookmark.id }) else { return }
                    try await points.remove(point)
                    var current = point
                    banners.undoable(t("history.removedFrom", ["name": name, "collection": collectionName]),
                                     undone: t("history.putBackIn", ["name": name, "collection": collectionName])) {
                        current = try await points.add(point.point, to: collection)
                    } redo: {
                        try await points.remove(current)
                    }
                } else {
                    try await bookmarks.remove(bookmark, from: collection.id)
                    var currentId = bookmark.id
                    banners.undoable(t("history.removedFrom", ["name": name, "collection": collectionName]),
                                     undone: t("history.putBackIn", ["name": name, "collection": collectionName])) {
                        let restored = try await bookmarks.restore(SavedState(bookmark: bookmark, collectionIds: bookmark.collectionIds),
                                                                   currentId: bookmarks.bookmark(currentId)?.id)
                        if let restored { currentId = restored.id }
                    } redo: {
                        guard let current = bookmarks.bookmark(currentId) else { return }
                        try await bookmarks.remove(current, from: collection.id)
                    }
                }
            } catch {
                banners.error(String(localized: "services.bookmarks.removeFromCollectionError"))
            }
        }
    }

    private static func zoomID(_ bookmark: Bookmark) -> String { "bookmark:\(bookmark.id)" }

    private func open(_ bookmark: Bookmark) {
        guard let (place, route) = BookmarkSeed.place(bookmark) else { return }
        zoom.push(route, from: Self.zoomID(bookmark))
        scope.places.open(place, route: route)
    }

    /// Unlike the web, the page reloads when its id changes.
    private func load() async {
        loaded = false
        fitted = false
        store.openCollectionId = id
        store.openTypeFilter = []
        Task { await categories.loadPlaceTypes() }
        switch await store.fetch(id) {
        case .found(let collection, let places):
            loaded = true
            for place in places { bookmarks.applyFetched(place, in: collection.id) }
            await points.load(collection)
            fitOnce()
        case .notFound:
            loaded = true
            router.replace(with: .library(tab: .collections))
            banners.error(String(localized: "services.collections.fetchOneError"))
        case .unavailable:
            loaded = store.collection(id) != nil
            if let collection = store.collection(id) { await points.load(collection) }
            fitOnce()
        }
    }

    /// Fits every place once, as soon as any are known, unless they already fill the view.
    private func fitOnce() {
        guard !fitted, let bounds = PlaceGeometry.Bounds(places.compactMap(\.coordinates)) else { return }
        fitted = true
        map.frame(bounds, maxZoom: 15, fill: 0.25)
    }
}
