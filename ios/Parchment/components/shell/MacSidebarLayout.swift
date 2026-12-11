import SwiftUI

/// The Mac window (24g), as Maps on Mac: the system sidebar floating over a full-window map. A page a row, search or
/// the map opens replaces the sidebar's list, with back to return. Whether the sidebar shows and how wide it is are
/// kept per window.
///
/// Pages live in the sidebar column rather than a panel beside it: SwiftUI hands a navigation stack to the nearest
/// split view column, so one floating over the detail would push its pages across the whole map.
struct MacSidebarLayout<Map: View>: View {
    @ViewBuilder var map: Map

    @Environment(Router.self) private var router
    @Environment(CommandStore.self) private var commands
    @Environment(MapStore.self) private var mapStore
    @SceneStorage("sidebarVisible") private var sidebarVisible = true
    @SceneStorage("sidebarWidth") private var sidebarWidth = Double(MacSidebarMetrics.idealWidth)
    @State private var mapSafeLeading: CGFloat = 0

    var body: some View {
        NavigationSplitView(columnVisibility: visibility) {
            NavigationStack(path: path) {
                MacSidebar()
                    .navigationDestination(for: AppRoute.self) { route in
                        MapRouteView(route: route)
                            .toolbarTitleDisplayMode(.inlineLarge)
                            .containerBackground(Color(uiColor: .systemBackground), for: .navigation)
                            .toolbar {
                                ToolbarItem(placement: .topBarTrailing) {
                                    Button(role: .close) { router.home() }.help(Text("general.close"))
                                }
                            }
                    }
            }
            .navigationSplitViewColumnWidth(min: MacSidebarMetrics.minWidth, ideal: sidebarWidth, max: MacSidebarMetrics.maxWidth)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width in
                if width >= MacSidebarMetrics.minWidth { sidebarWidth = Double(width) }
            }
        } detail: {
            map
                .ignoresSafeArea()
                .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.leading } action: { mapSafeLeading = $0 }
        }
        .onChange(of: commands.cardToggleRequest) { withAnimation { sidebarVisible.toggle() } }
        .onChange(of: sidebarVisible, initial: true) { _, visible in commands.isCardRaised = visible }
        // A page opened from the map, a menu or a link needs the sidebar it shows in.
        .onChange(of: router.isContentOpen) { _, open in if open, !sidebarVisible { withAnimation { sidebarVisible = true } } }
        .onChange(of: mapSafeLeading, initial: true) { _, cover in
            mapStore.leadingCover = cover
            mapStore.floatingCardTrailing = cover
        }
    }

    private var visibility: Binding<NavigationSplitViewVisibility> {
        Binding(get: { sidebarVisible ? .all : .detailOnly }, set: { sidebarVisible = $0 != .detailOnly })
    }

    private var path: Binding<[AppRoute]> {
        Binding(get: { router.contentStack }, set: { stack in
            if stack.isEmpty { router.home() } else { router.contentStack = stack }
        })
    }
}

nonisolated enum MacSidebarMetrics {
    static let minWidth: CGFloat = 280
    static let idealWidth: CGFloat = 340
    static let maxWidth: CGFloat = 480
}
