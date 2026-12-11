/// A row in the Mac window's sidebar (24g), as the web's desktop navigation: the pages, then the library's tabs.
nonisolated enum SidebarItem: Hashable, CaseIterable, Sendable {
    case directions, ask, lookout, timeline, offlineMaps
    case collections, routes, trips, layers, canvases

    static let pages: [SidebarItem] = [.directions, .ask, .lookout, .timeline, .offlineMaps]
    static let library: [SidebarItem] = [.collections, .routes, .trips, .layers, .canvases]

    /// The row a page belongs to, so the row stays selected while a page opened from it shows.
    init?(route: AppRoute) {
        switch route {
        case .directions, .trip: self = .directions
        case .ask: self = .ask
        case .lookout, .friendDetail, .deviceDetail, .trackerDetail: self = .lookout
        case .timeline: self = .timeline
        case .offlineMaps, .offlineMapsNew, .offlineMapsEdit: self = .offlineMaps
        case .library(let kind), .libraryArchive(let kind): self.init(kind)
        case .collection: self = .collections
        case .routeBuilder, .routeBuilderEdit, .routeDetail: self = .routes
        case .layerEditorNew, .layerEditor: self = .layers
        case .canvasEditor: self = .canvases
        default: return nil
        }
    }

    private init(_ kind: LibraryKind) {
        switch kind {
        case .collections: self = .collections
        case .routes: self = .routes
        case .trips: self = .trips
        case .layers: self = .layers
        case .canvases: self = .canvases
        }
    }
}
