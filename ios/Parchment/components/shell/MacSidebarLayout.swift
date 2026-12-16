import SwiftUI

/// The Mac window (24g), as Maps on Mac: the system sidebar floating over a full-window map, and the open page in a
/// glass pane floating beside it (`MacPagePane`). Whether the sidebar shows and how wide it is are kept per window.
struct MacSidebarLayout<Map: View>: View {
    @ViewBuilder var map: Map

    @Environment(Router.self) private var router
    @Environment(CommandStore.self) private var commands
    @Environment(MapStore.self) private var mapStore
    @Environment(StreetViewStore.self) private var streetView
    @SceneStorage("sidebarVisible") private var sidebarVisible = true
    @SceneStorage("sidebarColumnWidth") private var sidebarWidth = Double(MacSidebarMetrics.idealWidth)
    @State private var mapSafeLeading: CGFloat = 0
    /// Saved when the window goes to the background: written back on every layout, it would become the ideal and pin
    /// the sidebar at whatever width it first drew.
    @State private var liveWidth: CGFloat = 0
    @Environment(\.scenePhase) private var scenePhase
    @State private var titlebarHovered = false
    /// Not observed: the pointer moves far more often than the titlebar changes.
    @State private var pointerY = Box(CGFloat.infinity)

    var body: some View {
        NavigationSplitView(columnVisibility: visibility) {
            MacSidebar()
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { liveWidth = $0 }
                // Outermost: a modifier after it, `onGeometryChange` included, hides the width from the split view.
                .navigationSplitViewColumnWidth(min: MacSidebarMetrics.minWidth, ideal: sidebarWidth, max: MacSidebarMetrics.maxWidth)
        } detail: {
            map
                .environment(\.sidebarCover, mapSafeLeading)
                .ignoresSafeArea()
                .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.leading } action: { mapSafeLeading = $0 }
                .onContinuousHover(perform: trackTitlebarHover)
                .toolbar { MacMapToolbar() }
                .overlay(alignment: .top) { titlebarBand }
                .overlay(alignment: .topLeading) {
                    if router.isContentOpen {
                        MacPagePane()
                            .padding(.top, MacSidebarMetrics.paneTop - MacSidebarMetrics.paneInset)
                            .ignoresSafeArea(edges: .vertical)
                            .transition(.move(edge: .leading).combined(with: .opacity))
                    }
                }
                .animation(.smooth(duration: 0.25), value: router.isContentOpen)
        }
        .onChange(of: commands.cardToggleRequest) { withAnimation { sidebarVisible.toggle() } }
        .onChange(of: sidebarVisible, initial: true) { _, visible in commands.isCardRaised = visible }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active, liveWidth >= MacSidebarMetrics.minWidth { sidebarWidth = Double(liveWidth) }
        }
        .onChange(of: cover, initial: true) { _, cover in
            mapStore.leadingCover = cover
            mapStore.floatingCardTrailing = cover
        }
    }

    /// As Maps: the titlebar is clear over the map, and turns to glass while the pointer is in it.
    private var titlebarBand: some View {
        Rectangle()
            .fill(.clear)
            .frame(height: MacSidebarMetrics.titlebarHeight)
            .glassEffect(.regular, in: .rect)
            .opacity(titlebarHovered ? 1 : 0)
            .animation(.easeOut(duration: 0.2), value: titlebarHovered)
            .ignoresSafeArea()
            .allowsHitTesting(false)
    }

    /// The titlebar swallows hover, so the pointer is followed over the map: leaving it from the top means it went
    /// into the titlebar.
    private func trackTitlebarHover(_ phase: HoverPhase) {
        let hovered: Bool
        switch phase {
        case .active(let point):
            pointerY.value = point.y
            hovered = point.y < MacSidebarMetrics.titlebarHeight
        case .ended:
            hovered = pointerY.value < MacSidebarMetrics.titlebarHeight + 16
        }
        if hovered != titlebarHovered { titlebarHovered = hovered }
    }

    /// How far the sidebar and the pane reach over the map from its leading edge.
    private var cover: CGFloat {
        // In street view's inset the map is clear of the sidebar already.
        if streetView.isOpen && !streetView.mapLarge { return 0 }
        return mapSafeLeading + (router.isContentOpen ? MacSidebarMetrics.paneWidth + MacSidebarMetrics.paneInset * 2 : 0)
    }

    private var visibility: Binding<NavigationSplitViewVisibility> {
        Binding(get: { sidebarVisible ? .all : .detailOnly }, set: { sidebarVisible = $0 != .detailOnly })
    }
}

extension EnvironmentValues {
    /// How far the Mac sidebar reaches over the full-window map from its leading edge.
    @Entry var sidebarCover: CGFloat = 0
}

nonisolated enum MacSidebarMetrics {
    /// Maps' own sidebar width, so the map keeps the window; the divider still drags wider.
    static let minWidth: CGFloat = 200
    static let idealWidth: CGFloat = 230
    static let maxWidth: CGFloat = 360
    /// Maps' place and directions card, measured beside its sidebar in a 1539 pt window: its width, corner radius and
    /// its gap to the sidebar and the window's edges.
    static let paneWidth: CGFloat = 282
    static let paneRadius: CGFloat = 18
    static let paneInset: CGFloat = 8
    /// The compact titlebar. Real clicks there drag the window, even on views drawn under it.
    static let titlebarHeight: CGFloat = 38
    static let paneTop: CGFloat = titlebarHeight + paneInset
    /// A field pinned to the pane's foot, as Ask's composer: one inset on the sides and bottom, corners concentric with the pane's.
    static let footInset: CGFloat = 8
    static let footRadius: CGFloat = paneRadius - footInset
}

private final class Box<Value> {
    var value: Value
    init(_ value: Value) { self.value = value }
}
