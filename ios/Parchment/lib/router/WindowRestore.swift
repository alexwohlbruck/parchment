/// What a Mac window brings back on relaunch (24g): the card's page. Settings has its own window, and guidance,
/// street view and full-screen pages start over.
enum WindowRestore {
    static func path(for route: AppRoute) -> String? {
        route.container == .contentSheet ? RouteParser.path(for: route) : nil
    }
}
