import ParchmentKit
import SwiftUI

/// `Library.vue`: the five tabs with their counts, the active tab's list, and the Archived footer. Without
/// `library:read` it shows the upgrade message instead.
struct LibraryView: View {
    let tab: LibraryKind
    let route: AppRoute

    @Environment(Router.self) private var router
    private let auth = AuthStore.shared
    private let collections = CollectionsStore.shared
    private let routes = RoutesStore.shared
    private let trips = SavedTripsStore.shared
    private let layers = LayersStore.shared
    private let canvases = CanvasesStore.shared

    var body: some View {
        Group {
            if canRead {
                content
            } else {
                upgrade
            }
        }
        .navigationTitle("library.title")
        .safeAreaBar(edge: .top, spacing: 0) {
            if canRead { tabs.padding(.bottom, 8) }
        }
        .scrollEdgeEffectStyle(.hard, for: .top)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if canRead, archivedCount > 0 { archivedFooter }
        }
    }

    private var canRead: Bool {
        auth.permissions.isEmpty || auth.hasPermission(.only(.libraryRead))
    }

    @ViewBuilder
    private var content: some View {
        switch tab {
        case .collections: CollectionsView()
        case .routes: RoutesView()
        case .trips: TripsView()
        case .layers: LayersView()
        case .canvases: CanvasesView()
        }
    }

    /// Five tabs don't fit a segmented control on a phone, so they scroll like the web's tab strip, the open one in view.
    private var tabs: some View {
        ScrollViewReader { proxy in
            ScrollView(.horizontal) {
                HStack(spacing: 8) {
                    ForEach(LibraryKind.allCases, id: \.self) { kind in
                        tabButton(kind).id(kind)
                    }
                }
            }
            .scrollIndicators(.never)
            .edgeToEdgeScroll()
            .onAppear { proxy.scrollTo(tab, anchor: .center) }
            .onChange(of: tab) { _, tab in withAnimation(.smooth) { proxy.scrollTo(tab, anchor: .center) } }
        }
    }

    private func tabButton(_ kind: LibraryKind) -> some View {
        let count = count(kind)
        return Button { router.replace(with: .library(tab: kind)) } label: {
            HStack(spacing: 6) {
                Text(kind.tabTitle)
                if count > 0 {
                    Text(count, format: .number).monospacedDigit().opacity(0.7)
                        .contentTransition(.numericText(value: Double(count)))
                }
            }
        }
        .chipButton(selected: kind == tab)
    }

    /// Unarchived items only.
    private func count(_ kind: LibraryKind) -> Int {
        switch kind {
        case .collections: collections.unarchived.count
        case .routes: routes.unarchived.count
        case .trips: trips.unarchived.count
        case .layers: layers.library.layers.filter { !$0.id.hasPrefix("virtual:") }.count
        case .canvases: canvases.unarchived.count
        }
    }

    private var archivedCount: Int {
        switch tab {
        case .collections: collections.archived.count
        case .routes: routes.archived.count
        case .trips: trips.archived.count
        case .layers: layers.library.archived.count
        case .canvases: canvases.archived.count
        }
    }

    private var archivedFooter: some View {
        Button { router.push(.libraryArchive(kind: tab)) } label: {
            HStack(spacing: 6) {
                Image(systemName: "archivebox")
                Text("library.archived")
                Text(verbatim: "\(archivedCount)").monospacedDigit()
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(.borderless)
        .background(.bar)
    }

    private var upgrade: some View {
        LockedFeatureView(tier: .basic, systemImage: "sparkles")
    }
}

extension LibraryKind {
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
