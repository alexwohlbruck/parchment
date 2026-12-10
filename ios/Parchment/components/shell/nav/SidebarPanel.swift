import SwiftUI

/// The wide layout's floating leading panel (24b), in place of the dashboard and content sheets: one navigation
/// stack with the dashboard at its root and every content view pushed onto it, as Maps on iPad.
struct SidebarPanel: View {
    @Binding var height: SidebarPanelMetrics.Height
    @Binding var hidden: Bool
    var width: CGFloat

    @Namespace private var pushZoom
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    private let router = Router.shared
    private static let corner: CGFloat = 24
    private static let collapsedTitleHeight: CGFloat = 64

    var body: some View {
        let collapsed = height == .collapsed
        VStack(spacing: 0) {
            NavigationStack(path: path) {
                DashboardHome(isCollapsed: collapsed, isHalf: false, onSearchFocus: { height = .expanded },
                              onLibraryBottom: { _ in }, onHidePanel: hide)
                    .toolbar(.hidden, for: .navigationBar)
                    .containerBackground(.clear, for: .navigation)
                    .navigationDestination(for: AppRoute.self) { route in
                        MapRouteView(route: route)
                            .toolbarTitleDisplayMode(.inline)
                            .containerBackground(.clear, for: .navigation)
                            .pushZoomTransition(for: route, in: pushZoom)
                    }
            }
            .environment(\.pushZoomNamespace, pushZoom)
            .overlay(alignment: .topTrailing) {
                if router.isContentOpen { SheetCloseButton() }
            }
            .frame(height: collapsed ? (router.isContentOpen ? Self.collapsedTitleHeight : MobileNavigation.peekHeight) : nil, alignment: .top)
            .frame(maxHeight: collapsed ? nil : .infinity, alignment: .top)
            .clipped()
            grabber
        }
        .frame(width: width)
        .background { background }
        .clipShape(.rect(cornerRadius: Self.corner, style: .continuous))
        .shadow(color: .black.opacity(reduceTransparency ? 0.18 : 0.08), radius: 12, y: 2)
        .accessibilityElement(children: .contain)
        .accessibilityAction(.escape) { router.isContentOpen ? (router.canGoBack ? router.back() : router.home()) : hide() }
        .animation(.smooth, value: height)
    }

    @ViewBuilder
    private var background: some View {
        if reduceTransparency {
            Color(uiColor: .systemBackground)
        } else {
            Color.clear.glassEffect(.regular, in: .rect(cornerRadius: Self.corner, style: .continuous))
        }
    }

    /// Drag it, or tap it, to move between the two heights.
    private var grabber: some View {
        Button { height = height.toggled } label: {
            Capsule()
                .fill(.tertiary)
                .frame(width: 36, height: 5)
                .frame(maxWidth: .infinity, minHeight: 24)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .simultaneousGesture(DragGesture(minimumDistance: 8).onEnded { value in
            if value.translation.height < -20 { height = .collapsed }
            if value.translation.height > 20 { height = .expanded }
        })
        .accessibilityLabel(Text(height == .collapsed ? "general.expand" : "general.collapse"))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: height = .expanded
            case .decrement: height = .collapsed
            @unknown default: break
            }
        }
    }

    private func hide() {
        withAnimation(.smooth) { hidden = true }
    }

    /// The content views pushed above the dashboard, so back and the edge swipe pop the router too.
    private var path: Binding<[AppRoute]> {
        Binding(get: { router.contentStack }, set: { router.contentStack = $0 })
    }
}

/// Brings the hidden panel back, from the top leading corner.
struct ShowPanelButton: View {
    @Binding var hidden: Bool

    var body: some View {
        Button { withAnimation(.smooth) { hidden = false } } label: {
            Image(systemName: "sidebar.leading")
                .scaledFont(17, weight: .medium, relativeTo: .body, cap: .xxxLarge)
                .frame(minWidth: 28, minHeight: 28)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .controlSize(.large)
        .accessibilityLabel(Text("navigation.showPanel"))
        .accessibilityShowsLargeContentViewer()
    }
}
