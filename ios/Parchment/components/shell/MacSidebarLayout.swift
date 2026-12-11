import SwiftUI

/// The Mac window (24g), as Maps on Mac: the system sidebar floating over a full-window map, and the page a row,
/// search or the map opens in a panel beside it. Whether the sidebar shows and how wide it is are kept per window.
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
            MacSidebar()
                .navigationSplitViewColumnWidth(min: MacSidebarMetrics.minWidth, ideal: sidebarWidth, max: MacSidebarMetrics.maxWidth)
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width in
                    if width >= MacSidebarMetrics.minWidth { sidebarWidth = Double(width) }
                }
        } detail: {
            map
                .ignoresSafeArea()
                .overlay(alignment: .topLeading) {
                    if router.isContentOpen { MacContentPanel() }
                }
                .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.leading } action: { mapSafeLeading = $0 }
        }
        .onChange(of: commands.cardToggleRequest) { withAnimation { sidebarVisible.toggle() } }
        .onChange(of: sidebarVisible, initial: true) { _, visible in commands.isCardRaised = visible }
        .onChange(of: cover, initial: true) { _, cover in
            mapStore.leadingCover = cover
            mapStore.floatingCardTrailing = cover
        }
    }

    /// How far the sidebar and the panel reach over the map from its leading edge.
    private var cover: CGFloat {
        mapSafeLeading + (router.isContentOpen ? MacSidebarMetrics.panelWidth + MacSidebarMetrics.panelMargin * 2 : 0)
    }

    private var visibility: Binding<NavigationSplitViewVisibility> {
        Binding(get: { sidebarVisible ? .all : .detailOnly }, set: { sidebarVisible = $0 != .detailOnly })
    }
}

/// The open page beside the sidebar, as Maps' place, search and directions panels: full height, its own back, and
/// Close at the top trailing corner.
private struct MacContentPanel: View {
    @Environment(Router.self) private var router

    var body: some View {
        NavigationStack(path: path) {
            Color.clear
                .navigationDestination(for: AppRoute.self) { route in
                    MapRouteView(route: route)
                        .toolbarTitleDisplayMode(.inlineLarge)
                        .navigationBarBackButtonHidden(route == router.contentStack.first)
                        .toolbar {
                            ToolbarItem(placement: .topBarTrailing) {
                                Button(role: .close) { router.home() }.help(Text("general.close"))
                            }
                        }
                }
        }
        .scrollContentBackground(.hidden)
        .containerBackground(Color(uiColor: .systemBackground), for: .navigation)
        .background(Color(uiColor: .systemBackground))
        .clipShape(.rect(cornerRadius: MacSidebarMetrics.panelCorner, style: .continuous))
        .shadow(color: .black.opacity(0.12), radius: 12, y: 2)
        .frame(width: MacSidebarMetrics.panelWidth)
        .frame(maxHeight: .infinity)
        .padding(MacSidebarMetrics.panelMargin)
    }

    private var path: Binding<[AppRoute]> {
        Binding(get: { router.contentStack }, set: { stack in
            if stack.isEmpty { router.home() } else { router.contentStack = stack }
        })
    }
}

nonisolated enum MacSidebarMetrics {
    static let minWidth: CGFloat = 220
    static let idealWidth: CGFloat = 260
    static let maxWidth: CGFloat = 360
    static let panelWidth: CGFloat = 360
    static let panelMargin: CGFloat = 8
    static let panelCorner: CGFloat = 20
}
