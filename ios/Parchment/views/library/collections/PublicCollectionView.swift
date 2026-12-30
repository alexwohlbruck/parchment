import ParchmentKit
import SwiftUI

/// `PublicCollection.vue`: a collection someone shared by link, read-only and open without an account. The map draws
/// its places and fits them once.
struct PublicCollectionView: View {
    @Environment(MapStore.self) private var map
    @Environment(WindowScope.self) private var scope
    let route: AppRoute

    private enum Phase { case loading, loaded(PublicLinksService.SharedCollection), gone }

    @State private var phase = Phase.loading
    @State private var fitted = false

    private let links = PublicLinkStore.shared

    var body: some View {
        List {
            Group {
                switch phase {
                case .loading:
                    HStack { Spacer(); ProgressView(); Spacer() }
                        .listRowSeparator(.hidden)
                case .gone:
                    ContentUnavailableView {
                        Label("library.entities.collections.public.gone.title", systemImage: "link")
                    } description: {
                        Text("library.entities.collections.public.gone.description")
                    }
                    .listRowSeparator(.hidden)
                case .loaded(let shared):
                    Section { header(shared.collection) }
                        .listSectionSeparator(.hidden)
                    ForEach(places(shared)) { place in
                        BookmarkRow(bookmark: place, badges: [], onOpen: { open(place) }) { EmptyView() }
                    }
                }
            }
            .bareRows()
        }
        .listStyle(.plain)
        .pageBar(title: Text(verbatim: String(localized: "library.entities.collections.title.singular").capitalizedFirst))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: token) { await load() }
        .onDisappear { links.collectionMarkers = [] }
    }

    private var token: String {
        if case .collectionPublic(let token) = route { return token }
        return ""
    }

    private func header(_ collection: Collection) -> some View {
        HStack(alignment: .top, spacing: 12) {
            ItemIcon(look: CollectionDisplay.icon(collection), size: .sm)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: collection.name?.nilIfEmpty ?? String(localized: "library.entities.collections.untitled"))
                    .font(.headline)
                Text(verbatim: collection.description?.nilIfEmpty ?? String(localized: "library.entities.collections.public.subtitle"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// `publicPlaceAsBookmark`: no frequent labels on someone else's places.
    private func places(_ shared: PublicLinksService.SharedCollection) -> [Bookmark] {
        shared.bookmarks.map { bookmark in
            var place = bookmark
            place["frequentType"] = nil
            return place
        }
    }

    private func open(_ bookmark: Bookmark) {
        guard let (place, route) = BookmarkSeed.place(bookmark) else { return }
        scope.places.open(place, route: route)
    }

    /// Fits the places once, unless they already fill the view.
    private func fitOnce() {
        guard !fitted, let bounds = PlaceGeometry.Bounds(links.collectionMarkers.compactMap(\.coordinates)) else { return }
        fitted = true
        map.frame(bounds, maxZoom: 15, fill: 0.25)
    }

    private func load() async {
        phase = .loading
        links.collectionMarkers = []
        guard let server = links.server else { return phase = .gone }
        switch await PublicLinksService().collection(token: token, server: server) {
        case .found(let shared):
            phase = .loaded(shared)
            let markers = places(shared).filter { $0.coordinates != nil }
            links.collectionMarkers = markers
            fitted = false
            fitOnce()
        case .gone, .failed:
            phase = .gone
        }
    }
}
