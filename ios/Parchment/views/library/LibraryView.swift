import SwiftUI

/// The library's tabs. Switching tab swaps the route rather than stacking it, as tabs do.
struct LibraryView: View {
    let tab: LibraryKind
    let route: AppRoute

    private let router = Router.shared

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                tabs
                content
                    .padding(.horizontal, 20)
            }
            .padding(.vertical, 8)
        }
        .navigationTitle("library.title")
    }

    /// Five tabs don't fit a segmented control on a phone, so they scroll like the web's tab strip.
    private var tabs: some View {
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(LibraryKind.allCases, id: \.self) { kind in
                    tabButton(kind)
                }
            }
            .padding(.horizontal, 20)
        }
        .scrollIndicators(.hidden)
    }

    @ViewBuilder
    private func tabButton(_ kind: LibraryKind) -> some View {
        let button = Button(kind.tabTitle) { router.replace(with: .library(tab: kind)) }
            .buttonBorderShape(.capsule)
        if kind == tab {
            button.buttonStyle(.borderedProminent).accessibilityAddTraits(.isSelected)
        } else {
            button.buttonStyle(.bordered).tint(.secondary)
        }
    }

    @ViewBuilder
    private var content: some View {
        switch tab {
        case .collections: CollectionsView(route: route)
        case .routes: RoutesView(route: route)
        case .trips: TripsView(route: route)
        case .layers: LayersView(route: route)
        case .canvases: CanvasesView(route: route)
        }
    }
}

private extension LibraryKind {
    var tabTitle: LocalizedStringKey {
        switch self {
        case .collections: "palette.commands.goto.pages.collections"
        case .routes: "palette.commands.goto.pages.routes"
        case .trips: "palette.commands.goto.pages.trips"
        case .layers: "palette.commands.goto.pages.layers"
        case .canvases: "palette.commands.goto.pages.canvases"
        }
    }
}
