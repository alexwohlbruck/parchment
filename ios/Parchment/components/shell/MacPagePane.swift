import SwiftUI
import UIKit

/// The open page on the Mac, as Maps' place and directions cards: a Liquid Glass pane floating over the map beside the
/// sidebar, with back, the page's title, search and actions, and close in its own header (`PaneBar`).
///
/// The page is hosted in a controller of its own so its environment and safe area are the pane's, not the window's.
struct MacPagePane: View {
    @Environment(Router.self) private var router
    @Environment(WindowScope.self) private var scope
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow

    var body: some View {
        PaneHost(root: PaneStack(), columns: PaneEnvironment(scope: scope, layout: layout, narrow: narrow))
            .frame(width: MacSidebarMetrics.paneWidth)
            .clipShape(.rect(cornerRadius: MacSidebarMetrics.paneRadius))
            .glassEffect(.regular, in: .rect(cornerRadius: MacSidebarMetrics.paneRadius))
            .padding(MacSidebarMetrics.paneInset)
            .accessibilityAction(.escape) { router.canGoBack ? router.back() : router.home() }
    }
}

/// The router's current page. The stack never pushes: on Catalyst a push joins the window's navigation controller and
/// covers the map, so a `NavigationLink` hands its route to the router and the pane swaps the page in place.
private struct PaneStack: View {
    @Environment(Router.self) private var router

    var body: some View {
        if let route = router.contentStack.last {
            NavigationStack(path: links) {
                MapRouteView(route: route)
                    .modifier(PaneHeader(fallbackTitle: SidebarItem(route: route)?.title))
                    .containerBackground(.clear, for: .navigation)
                    // The pane draws its own header; Catalyst's empty navigation bar would sit over it and take its clicks.
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { _ in EmptyView() }
            }
            .id(route)
            .transition(.push(from: .trailing))
            .animation(.smooth(duration: 0.25), value: router.contentStack.count)
        }
    }

    private var links: Binding<[AppRoute]> {
        Binding(get: { [] }, set: { pushed in pushed.last.map(router.push) })
    }
}

/// Room at the top of the page for the card's header, which draws what the page declared with `pageBar`.
private struct PaneHeader: ViewModifier {
    let fallbackTitle: LocalizedStringKey?
    @State private var hasSearch = false
    @State private var ownsHeader = false

    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .safeAreaBar(edge: .top, spacing: 0) {
                if !ownsHeader { Color.clear.frame(height: PaneBar.rowHeight + (hasSearch ? PaneBar.searchHeight : 0)) }
            }
            .overlayPreferenceValue(PaneBarKey.self, alignment: .top) {
                if !ownsHeader { PaneBar(content: $0, fallbackTitle: fallbackTitle) }
            }
            .onPreferenceChange(PaneBarHasSearchKey.self) { hasSearch = $0 }
            .onPreferenceChange(PaneOwnsHeaderKey.self) { ownsHeader = $0 }
    }
}

/// What the pane's hosted pages need from the window, which a separate hosting controller doesn't inherit.
private struct PaneEnvironment: ViewModifier {
    let scope: WindowScope
    let layout: LayoutMode
    let narrow: Bool

    func body(content: Content) -> some View {
        content
            .windowScope(scope)
            .environment(\.layoutMode, layout)
            .environment(\.isNarrowWindow, narrow)
            .surface(.glass)
            .environment(\.isOnGlass, true)
            .environment(\.isInPagePane, true)
            .scrollContentBackground(.hidden)
            .tint(Theme.primary)
            .scrollIndicators(.never, axes: .horizontal)
            .menuStyle(.button)
            .menuIndicator(.hidden)
            .toggleStyle(.switch)
    }
}

private struct PaneHost<Root: View, Columns: ViewModifier>: UIViewControllerRepresentable {
    var root: Root
    var columns: Columns

    func makeUIViewController(context: Context) -> UIHostingController<ModifiedContent<Root, Columns>> {
        let host = UIHostingController(rootView: root.modifier(columns))
        host.view.backgroundColor = .clear
        // The pane starts under the window's titlebar; its header, not the titlebar's inset, clears the top.
        host.safeAreaRegions = []
        return host
    }

    func updateUIViewController(_ host: UIHostingController<ModifiedContent<Root, Columns>>, context: Context) {
        host.rootView = root.modifier(columns)
    }
}
