import Foundation
import Observation

/// The navigation state: which route is open, and in which container.
@Observable
final class Router {
    static var shared: Router { WindowRegistry.shared.active.router }
    /// The Mac's Settings window's router: map windows hand it their settings pages, and it hands them everything else.
    static let settingsWindow = Router(isSettingsWindow: true)

    /// What sits under the sheets: the map, or a full-screen route.
    private(set) var base: AppRoute = .map
    /// The content sheet's views, its root first. Empty when the sheet is closed.
    var contentStack: [AppRoute] = []
    /// Settings' pages past its root, while Settings is open.
    var settingsPath: [AppRoute] = []
    /// The signed-in user's permissions, which gate the admin settings pages.
    var permissions: () -> Set<String> = { AuthStore.shared.permissions }
    private(set) var isSettingsOpen = false
    /// The Mac opens Settings in its own window (24g), so the main window keeps its page under it.
    var settingsHasOwnWindow = AppPlatform.isMac
    /// Settings shown in the main window, over the map.
    var isSettingsInline: Bool { isSettingsOpen && !settingsHasOwnWindow }
    /// Guidance or the route preview, over whatever was open, which going back returns to.
    private(set) var immersive: AppRoute?
    /// Street view, over everything else, which closing returns to.
    private(set) var street: AppRoute?

    var route: AppRoute {
        if isSettingsInline { return settingsPath.last ?? .settings }
        return street ?? immersive ?? contentStack.last ?? base
    }

    var isContentOpen: Bool { !contentStack.isEmpty }

    /// Whether going back lands on another content view, rather than closing the sheet.
    var canGoBack: Bool { contentStack.count > 1 }

    let isSettingsWindow: Bool

    init(isSettingsWindow: Bool = false) {
        self.isSettingsWindow = isSettingsWindow
        #if DEBUG
        guard !isSettingsWindow, !Self.launchRouteOpened else { return }
        Self.launchRouteOpened = true
        if let url = LaunchOptions.url {
            open(url)
        } else if let path = LaunchOptions.route.flatMap({ Self.debugRoutes[$0] }) {
            open(path)
        }
        #endif
    }

    func open(_ path: String) {
        push(RouteParser.route(from: path))
    }

    /// Like the web's `router.push`: a content view opened from another stacks on it.
    func push(_ next: AppRoute) {
        if let other = forwardee(for: next) { return other.push(next) }
        if case .street = next {
            closeInlineSettings()
            street = next
            return
        }
        street = nil
        if next.container == .immersive {
            closeInlineSettings()
            immersive = next
            return
        }
        immersive = nil
        switch next.container {
        case .contentSheet:
            closeInlineSettings()
            base = .map
            if contentStack.last != next { contentStack.append(next) }
        case .settingsDialog:
            guard AdminAccess.allows(next, granted: permissions()) else {
                return push(.notFound(path: RouteParser.path(for: next)))
            }
            if !settingsHasOwnWindow {
                contentStack = []
                base = .map
            }
            settingsPath = next.settingsPath
            isSettingsOpen = true
        case .dashboard, .hiddenUI, .page, .immersive:
            contentStack = []
            closeInlineSettings()
            base = next == .signin ? .map : next
        }
    }

    /// Swaps the current content view, as switching a tab does.
    func replace(with next: AppRoute) {
        guard immersive == nil, isContentOpen else { return push(next) }
        contentStack[contentStack.count - 1] = next
    }

    /// Swaps one content view for another where it sits, so going back skips it; pushes when it's gone.
    func replace(_ route: AppRoute, with next: AppRoute) {
        guard immersive == nil, let index = contentStack.lastIndex(of: route) else { return push(next) }
        contentStack[index] = next
        contentStack.removeSubrange((index + 1)...)
    }

    /// Rewrites a place view's query in place, as the web's `router.replace` of the query: no history entry and no
    /// reload, since a query never changes which place a route names.
    func setQuery(_ query: PlaceQuery, for route: AppRoute) {
        guard let index = contentStack.lastIndex(of: route) else { return }
        contentStack[index] = contentStack[index].with(query)
    }

    /// Rewrites Directions' or a trip page's query in place, as `writeUrlState` replaces it: no history entry.
    func setQuery(_ query: DirectionsQuery, for route: AppRoute) {
        guard let index = contentStack.lastIndex(of: route) else { return }
        switch contentStack[index] {
        case .directions: contentStack[index] = .directions(query)
        case .trip(let id, _): contentStack[index] = .trip(id: id, query: query)
        default: break
        }
    }

    /// Rewrites a line page's direction or followed run in place, as the web replaces its query.
    func setQuery(_ query: TransitRouteQuery, for route: AppRoute) {
        guard let index = contentStack.lastIndex(of: route), case .transitRoute(let feedId, let routeId, _) = contentStack[index]
        else { return }
        contentStack[index] = .transitRoute(feedId: feedId, routeId: routeId, query: query)
    }

    /// Rewrites a search view's filter params in place, as `syncFiltersToUrl` replaces the query.
    func setFilterParams(_ params: [String: String], for route: AppRoute) {
        guard let index = contentStack.lastIndex(of: route), case .searchResults(var query) = contentStack[index] else { return }
        query.filterParams = params
        contentStack[index] = .searchResults(query)
    }

    func back() {
        if street != nil {
            street = nil
            return
        }
        if immersive != nil {
            immersive = nil
            return
        }
        guard canGoBack else { return home() }
        contentStack.removeLast()
    }

    func home() {
        push(.map)
    }

    private func forwardee(for next: AppRoute) -> Router? {
        guard settingsHasOwnWindow else { return nil }
        let isSettings = next.container == .settingsDialog
        if isSettings, !isSettingsWindow { return Self.settingsWindow }
        if !isSettings, isSettingsWindow { return Self.shared }
        return nil
    }

    /// Closing the Mac's Settings window.
    func dismissSettings() { closeSettings() }

    private func closeInlineSettings() {
        if !settingsHasOwnWindow { closeSettings() }
    }

    private func closeSettings() {
        isSettingsOpen = false
        settingsPath = []
    }
}

#if DEBUG
private extension Router {
    static var launchRouteOpened = false

    /// `--route` names from the shell and auth specs.
    static let debugRoutes = [
        "settings": "/settings",
        "appearance": "/settings/appearance",
        "account": "/settings/account",
        "passkeys": "/settings/account#passkeys",
        "identity-setup": "/settings/account",
        "identity-restore": "/settings/account",
        "identity-words": "/settings/account",
    ]
}
#endif
