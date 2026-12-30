/// A route and its typed params. `name` is its web route name.
enum AppRoute: Hashable {
    case offline(from: String? = nil)
    case signin
    case oauthConsent(query: [String: String] = [:])
    case linkWatch(code: String? = nil)
    case privacy
    case terms
    case deleteAccount
    case map
    case place(type: String, id: String, query: PlaceQuery = PlaceQuery())
    case placeProvider(provider: String, placeId: String, query: PlaceQuery = PlaceQuery())
    case placeLocation(name: String, lat: Double, lng: Double, query: PlaceQuery = PlaceQuery())
    case placeCoords(lat: Double, lng: Double, query: PlaceQuery = PlaceQuery())
    /// A place's related group in full, pushed from its section's See all (the web's `?tab=related:<strategy>`).
    indirect case placeRelated(of: AppRoute, tab: String)
    /// A place's visits in full, pushed from its Overview row (the web's `?tab=visits`).
    indirect case placeVisits(of: AppRoute)
    case myLocation
    case street(id: String)
    case directions(DirectionsQuery = DirectionsQuery())
    case trip(id: String, query: DirectionsQuery = DirectionsQuery())
    case guidance
    case routePreview
    case searchResults(SearchQuery = SearchQuery())
    case ask(AskQuery = AskQuery())
    case connectOpenrouter
    /// `/library` itself redirects to its first tab, so every library route is a tab.
    case library(tab: LibraryKind)
    case libraryArchive(kind: LibraryKind)
    /// `canvas` writes the layer into that canvas instead of the library (`?canvas=`); `imagery` starts a satellite
    /// imagery source (`?imagery=1`).
    case layerEditorNew(canvas: String? = nil, imagery: Bool = false)
    case layerEditor(id: String, canvas: String? = nil)
    case canvasEditor(id: String)
    case canvasPublic(token: String)
    case routePublic(token: String)
    case collectionPublic(token: String)
    case collection(id: String)
    case routeBuilder
    case routeBuilderEdit(id: String)
    case routeDetail(id: String)
    case settings
    /// `section` is the page's scroll target, the web's `#hash`.
    case account(section: String? = nil)
    /// The account page's passkeys section, a page of its own here.
    case passkeys
    /// The account page's sessions section, a page of its own here.
    case sessions
    case behavior(section: String? = nil)
    case appearance(section: String? = nil)
    /// The appearance page's satellite imagery stack, a page of its own here.
    case satelliteImagery
    case users
    case userDetail(id: String)
    case roles
    case roleDetail(id: String)
    case permissionsPage
    case permissionDetail(id: String)
    case reports
    /// `section` is the page's scroll target, e.g. `vehicles` from the old `/settings/vehicles`.
    case navigationSettings(section: String? = nil)
    case askSettings(section: String? = nil)
    case connections(section: String? = nil)
    /// `capability` preselects a capability filter; `focus` seeds the search with one integration (`?integration=`).
    case integrations(capability: String? = nil, focus: String? = nil)
    case systemIntegrations
    #if DEBUG
    case developer
    #endif
    case note(id: String)
    case noteCreate(NoteCreateQuery = NoteCreateQuery())
    case quickEditNew(QuickEditQuery = QuickEditQuery())
    /// `place` is the place found on the web this edit is about (`?place=`).
    case quickEditElement(type: OsmElementType, id: Int, place: String? = nil)
    case lookout
    case friendDetail(handle: String)
    case deviceDetail(id: String)
    case trackerDetail(id: String)
    case transitRoute(feedId: String, routeId: String, query: TransitRouteQuery = TransitRouteQuery())
    case dashboard
    /// `day` is `?day=YYYY-MM-DD`, which Timeline opens on and then drops.
    case timeline(day: String? = nil)
    case offlineMaps
    case offlineMapsNew
    case offlineMapsEdit(id: String)
    case notFound(path: String)

    /// The route names, matching the web's `AppRoute` enum case for case.
    enum Name: String, CaseIterable {
        case offline
        case signin
        case oauthConsent = "oauth-consent"
        case linkWatch = "link-watch"
        case privacy
        case terms
        case deleteAccount = "delete-account"
        case map
        case place
        case placeProvider = "place-provider"
        case placeLocation = "place-location"
        case placeCoords = "place-coords"
        case myLocation = "my-location"
        case street
        case directions
        case trip
        case guidance
        case routePreview = "route-preview"
        case searchResults = "search-results"
        case ask
        case connectOpenrouter = "connect-openrouter"
        case library
        case libraryCollections = "library-collections"
        case libraryRoutes = "library-routes"
        case libraryLayers = "library-layers"
        case libraryCanvases = "library-canvases"
        case libraryTrips = "library-trips"
        case libraryArchive = "library-archive"
        case layerEditorNew = "layer-editor-new"
        case layerEditor = "layer-editor"
        case canvasEditor = "canvas-editor"
        case canvasPublic = "canvas-public"
        case routePublic = "route-public"
        case collectionPublic = "collection-public"
        case collection
        case routeBuilder = "route-builder"
        case routeBuilderEdit = "route-builder-edit"
        case routeDetail = "route-detail"
        case settings
        case account
        case behavior
        case appearance
        case users
        case userDetail = "user-detail"
        case roles
        case roleDetail = "role-detail"
        case permissionsPage = "permissions"
        case permissionDetail = "permission-detail"
        case reports
        case navigationSettings = "navigation"
        case askSettings = "ask-settings"
        case connections
        case integrations
        case systemIntegrations = "system-integrations"
        #if DEBUG
        case developer
        #endif
        case note
        case noteCreate = "note-create"
        case quickEditNew = "quick-edit-new"
        case quickEditElement = "quick-edit-element"
        case lookout
        case friendDetail = "friend-detail"
        case deviceDetail = "device-detail"
        case trackerDetail = "tracker-detail"
        case transitRoute = "transit-route"
        case dashboard
        case timeline
        case offlineMaps = "offline-maps"
        case offlineMapsNew = "offline-maps-new"
        case offlineMapsEdit = "offline-maps-edit"
        case notFound = "not-found"
    }

    var name: Name {
        switch self {
        case .offline: .offline
        case .signin: .signin
        case .oauthConsent: .oauthConsent
        case .linkWatch: .linkWatch
        case .privacy: .privacy
        case .terms: .terms
        case .deleteAccount: .deleteAccount
        case .map: .map
        case .place: .place
        case .placeProvider: .placeProvider
        case .placeLocation: .placeLocation
        case .placeCoords: .placeCoords
        case .placeRelated(let place, _): place.name
        case .placeVisits(let place): place.name
        case .myLocation: .myLocation
        case .street: .street
        case .directions: .directions
        case .trip: .trip
        case .guidance: .guidance
        case .routePreview: .routePreview
        case .searchResults: .searchResults
        case .ask: .ask
        case .connectOpenrouter: .connectOpenrouter
        case .library(let tab): tab.tabName
        case .libraryArchive: .libraryArchive
        case .layerEditorNew: .layerEditorNew
        case .layerEditor: .layerEditor
        case .canvasEditor: .canvasEditor
        case .canvasPublic: .canvasPublic
        case .routePublic: .routePublic
        case .collectionPublic: .collectionPublic
        case .collection: .collection
        case .routeBuilder: .routeBuilder
        case .routeBuilderEdit: .routeBuilderEdit
        case .routeDetail: .routeDetail
        case .settings: .settings
        case .account, .passkeys, .sessions: .account
        case .behavior: .behavior
        case .appearance, .satelliteImagery: .appearance
        case .users: .users
        case .userDetail: .userDetail
        case .roles: .roles
        case .roleDetail: .roleDetail
        case .permissionsPage: .permissionsPage
        case .permissionDetail: .permissionDetail
        case .reports: .reports
        case .navigationSettings: .navigationSettings
        case .askSettings: .askSettings
        case .connections: .connections
        case .integrations: .integrations
        case .systemIntegrations: .systemIntegrations
        #if DEBUG
        case .developer: .developer
        #endif
        case .note: .note
        case .noteCreate: .noteCreate
        case .quickEditNew: .quickEditNew
        case .quickEditElement: .quickEditElement
        case .lookout: .lookout
        case .friendDetail: .friendDetail
        case .deviceDetail: .deviceDetail
        case .trackerDetail: .trackerDetail
        case .transitRoute: .transitRoute
        case .dashboard: .dashboard
        case .timeline: .timeline
        case .offlineMaps: .offlineMaps
        case .offlineMapsNew: .offlineMapsNew
        case .offlineMapsEdit: .offlineMapsEdit
        case .notFound: .notFound
        }
    }
}

/// The library's entity kinds, which name both its tabs and its archives.
enum LibraryKind: String, CaseIterable, Hashable {
    case collections, routes, trips, layers, canvases

    var tabName: AppRoute.Name {
        switch self {
        case .collections: .libraryCollections
        case .routes: .libraryRoutes
        case .trips: .libraryTrips
        case .layers: .libraryLayers
        case .canvases: .libraryCanvases
        }
    }
}

/// `/note/create`'s query: the point, text to start from, and the place found on the web it's about.
struct NoteCreateQuery: Hashable {
    var lat: Double?
    var lng: Double?
    var text: String?
    var place: String?
}

/// `/edit/new`'s query.
struct QuickEditQuery: Hashable {
    var lat: Double?
    var lng: Double?
    var place: String?
}

nonisolated enum OsmElementType: String, Hashable, Sendable {
    case node, way, relation
}

/// The search view's query params. The filter params (`sort`, `f.<id>`) ride along without changing which search
/// the route names, as the web replaces them in place.
struct SearchQuery: Hashable {
    var query: String?
    var categoryId: String?
    var categoryName: String?
    var categoryIconCategory: String?
    var overpassQuery: String?
    var brandKey: String?
    var brandName: String?
    var lat: String?
    var lng: String?
    var filterParams: [String: String] = [:]

    static func == (a: SearchQuery, b: SearchQuery) -> Bool {
        a.query == b.query && a.categoryId == b.categoryId && a.categoryName == b.categoryName
            && a.categoryIconCategory == b.categoryIconCategory && a.overpassQuery == b.overpassQuery
            && a.brandKey == b.brandKey && a.brandName == b.brandName && a.lat == b.lat && a.lng == b.lng
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(query)
        hasher.combine(categoryId)
        hasher.combine(brandKey)
    }
}

/// A place route's query: the open tab, and `complex` from a tapped station label. It rides along the route
/// without changing which place it names, as the web keeps the place view mounted across query changes.
struct PlaceQuery: Hashable {
    var tab: String?
    var complex = false

    static func == (_: PlaceQuery, _: PlaceQuery) -> Bool { true }
    func hash(into _: inout Hasher) {}
}

extension AppRoute {
    var placeQuery: PlaceQuery? {
        switch self {
        case .place(_, _, let query), .placeProvider(_, _, let query), .placeLocation(_, _, _, let query),
             .placeCoords(_, _, let query): query
        default: nil
        }
    }

    /// The same place with another query.
    func with(_ query: PlaceQuery) -> AppRoute {
        switch self {
        case .place(let type, let id, _): .place(type: type, id: id, query: query)
        case .placeProvider(let provider, let placeId, _): .placeProvider(provider: provider, placeId: placeId, query: query)
        case .placeLocation(let name, let lat, let lng, _): .placeLocation(name: name, lat: lat, lng: lng, query: query)
        case .placeCoords(let lat, let lng, _): .placeCoords(lat: lat, lng: lng, query: query)
        default: self
        }
    }
}

/// Directions' link state, with `sig` and `pt` on a trip page. Like `PlaceQuery`, it rides along without changing
/// which view the route names, so writing the query back never reloads Directions.
struct DirectionsQuery: Hashable {
    var url = DirectionsUrlQuery()
    var sig: String?
    var pt: String?
    /// The saved trip this page opened from.
    var st: String?

    static func == (_: DirectionsQuery, _: DirectionsQuery) -> Bool { true }
    func hash(into _: inout Hasher) {}
}

extension AppRoute {
    var directionsQuery: DirectionsQuery? {
        switch self {
        case .directions(let query), .trip(_, let query): query
        default: nil
        }
    }
}

/// A line page's query: the direction shown and the run followed (`?vehicle=` is 15d's). Like `PlaceQuery`, it rides
/// along without changing which line the route names, so writing it back never reloads the page.
struct TransitRouteQuery: Hashable {
    var direction: String?
    var trip: String?
    var vehicle: String?

    static func == (_: TransitRouteQuery, _: TransitRouteQuery) -> Bool { true }
    func hash(into _: inout Hasher) {}
}

extension AppRoute {
    var transitRouteQuery: TransitRouteQuery? {
        if case .transitRoute(_, _, let query) = self { query } else { nil }
    }
}

/// The Ask view's query params.
struct AskQuery: Hashable {
    var question: String?
    var skill: String?
    var placeId: String?
    var placeName: String?
    var lat: String?
    var lng: String?
    var thread: String?
}
