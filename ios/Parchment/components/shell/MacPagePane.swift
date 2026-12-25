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

    func makeUIViewController(context: Context) -> PaneHostController<ModifiedContent<Root, Columns>> {
        let host = PaneHostController(rootView: root.modifier(columns))
        host.view.backgroundColor = .clear
        // The pane places itself clear of the titlebar; the window's insets would pad its header twice.
        host.safeAreaRegions = []
        return host
    }

    func updateUIViewController(_ host: PaneHostController<ModifiedContent<Root, Columns>>, context: Context) {
        host.rootView = root.modifier(columns)
    }

    static func dismantleUIViewController(_ host: PaneHostController<ModifiedContent<Root, Columns>>, coordinator: ()) {
        host.clearWindowTitle()
    }
}

/// Puts the page's title on the window, for the Window menu and Mission Control, as a SwiftUI-managed toolbar would. The
/// window owns its toolbar (`MacMapToolbar`), so the page's navigation title is read from its hidden navigation item.
private final class PaneHostController<Content: View>: UIHostingController<Content> {
    private weak var watched: UINavigationItem?
    private var observation: NSKeyValueObservation?

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        guard let root = view.window?.rootViewController, let item = navigationStacks(in: root).last?.topViewController?.navigationItem,
              item !== watched else { return }
        watched = item
        observation = item.observe(\.title, options: [.initial, .new]) { [weak self] item, _ in
            let title = item.title ?? ""
            MainActor.assumeIsolated { self?.view.window?.windowScene?.title = title }
        }
    }

    func clearWindowTitle() {
        observation = nil
        view.window?.windowScene?.title = ""
    }

    /// SwiftUI attaches the pane's `NavigationStack` to the window's split view rather than to this controller; it is
    /// the last stack there, after the sidebar's and the map's.
    private func navigationStacks(in controller: UIViewController) -> [UINavigationController] {
        let own = (controller as? UINavigationController).map { [$0] } ?? []
        return own + controller.children.flatMap(navigationStacks)
    }
}
