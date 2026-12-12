import SwiftUI
import UIKit

/// The open page on the Mac, as Maps' place and directions cards: a Liquid Glass pane floating over the map beside the
/// sidebar, with back and close in its own bar.
///
/// The page is hosted in a controller of its own so its environment and safe area are the pane's, not the window's.
struct MacPagePane: View {
    @Environment(Router.self) private var router
    @Environment(WindowScope.self) private var scope
    @Environment(\.layoutMode) private var layout
    @Environment(\.isNarrowWindow) private var narrow

    var body: some View {
        VStack(spacing: 0) {
            bar
            PaneHost(root: PaneStack(), columns: PaneEnvironment(scope: scope, layout: layout, narrow: narrow))
        }
        .frame(width: MacSidebarMetrics.paneWidth)
            .clipShape(.rect(cornerRadius: MacSidebarMetrics.paneRadius))
            .glassEffect(.regular, in: .rect(cornerRadius: MacSidebarMetrics.paneRadius))
            .padding(MacSidebarMetrics.paneInset)
            .accessibilityAction(.escape) { router.canGoBack ? router.back() : router.home() }
    }

    private static let barHeight: CGFloat = 44

    /// Maps' card header: back, the page's title when the page doesn't draw its own, and close.
    private var bar: some View {
        HStack(spacing: 8) {
            if router.contentStack.count > 1 {
                Button("general.back", systemImage: "chevron.backward") { router.back() }
            }
            if let title = router.contentStack.last.flatMap(SidebarItem.init(route:))?.title {
                Text(title).font(.title2.bold()).lineLimit(1)
            }
            Spacer(minLength: 0)
            Button(role: .close) { router.home() }
                .help(Text("general.close"))
        }
        .labelStyle(.iconOnly)
        .buttonStyle(.bordered)
        .buttonBorderShape(.circle)
        .tint(.primary)
        .padding(.horizontal, 12)
        .frame(height: Self.barHeight)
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
                    .containerBackground(.clear, for: .navigation)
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
            .environment(\.pageSurface, AnyShapeStyle(.clear))
            .environment(\.groupedPageSurface, AnyShapeStyle(.clear))
            .scrollContentBackground(.hidden)
            .tint(Theme.primary)
            .scrollIndicators(.never, axes: .horizontal)
            .menuStyle(.button)
            .menuIndicator(.hidden)
    }
}

private struct PaneHost<Root: View, Columns: ViewModifier>: UIViewControllerRepresentable {
    var root: Root
    var columns: Columns

    func makeUIViewController(context: Context) -> UIHostingController<ModifiedContent<Root, Columns>> {
        let host = UIHostingController(rootView: root.modifier(columns))
        host.view.backgroundColor = .clear
        // The pane's own edges, not the window's title bar, bound the page.
        host.safeAreaRegions = []
        return host
    }

    func updateUIViewController(_ host: UIHostingController<ModifiedContent<Root, Columns>>, context: Context) {
        host.rootView = root.modifier(columns)
    }
}
