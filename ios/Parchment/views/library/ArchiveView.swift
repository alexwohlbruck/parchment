import SwiftUI

struct ArchiveView: View {
    let kind: LibraryKind
    let route: AppRoute

    var body: some View {
        PlaceholderPage(route: route)
            .navigationTitle(title)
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
