/// Route names, matching the web's `AppRoute` values.
enum AppRoute: String, Hashable {
    case signin
    case map
    case place
    case placeCoords = "place-coords"
    case myLocation = "my-location"
    case searchResults = "search-results"
    case directions
    case trip
    case guidance
    case ask
    case library
    case libraryCollections = "library-collections"
    case libraryRoutes = "library-routes"
    case libraryLayers = "library-layers"
    case libraryCanvases = "library-canvases"
    case collection
    case timeline
    case offlineMaps = "offline-maps"
    case settings
    case account
    case passkeys
    case behavior
    case navigationSettings = "navigation"
    case appearance
    case server
    case connections
    case integrations
    case developer

    /// Pages that open inside Settings.
    var isSettingsPage: Bool {
        switch self {
        case .account, .passkeys, .behavior, .navigationSettings, .appearance,
             .connections, .integrations, .developer:
            true
        default:
            false
        }
    }
}
