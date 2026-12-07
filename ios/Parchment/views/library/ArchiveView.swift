import SwiftUI

/// `Archive.vue`: a kind's archived items, each with Unarchive in place of Archive. Routes, trips, layers and
/// canvases fill theirs in 13e and 13f.
struct ArchiveView: View {
    let kind: LibraryKind
    let route: AppRoute

    @State private var actions = CollectionActions()

    private let collections = CollectionsStore.shared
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
                .overlay {
                    if collections.archived.isEmpty {
                        ContentUnavailableView(String(localized: "library.archive.empty"), systemImage: "archivebox")
                    }
                }
                .collectionActions(actions)
            case .routes, .trips, .layers, .canvases:
                PlaceholderPage(route: route)
            }
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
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
