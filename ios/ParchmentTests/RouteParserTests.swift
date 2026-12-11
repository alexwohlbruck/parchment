import Foundation
import Testing
@testable import Parchment

struct RouteParserTests {
    /// The web's router source, read from the repo so a new web route fails here until the app handles it.
    private static let webRouter = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .appending(path: "web/src/router")

    private static func source(_ file: String) throws -> String {
        try String(contentsOf: webRouter.appending(path: file), encoding: .utf8)
    }

    /// `AppRoute.MAP` → `map`, from `app-route.ts`.
    private static func webNames() throws -> [String: String] {
        let regex = /(\w+) = '([\w-]+)'/
        return try Dictionary(uniqueKeysWithValues: source("app-route.ts").matches(of: regex).map {
            (String($0.output.1), String($0.output.2))
        })
    }

    /// Every `path` in the route files with the route name it declares, or nil for a redirect. `/library` redirects to its first tab.
    private static func webPaths() throws -> [(path: String, name: String?)] {
        let names = try webNames()
        let regex = /path: '([^']+)',\s*(?:name: AppRoute\.(\w+)|redirect)/
        return try ["routes/map-routes.ts", "routes/settings-routes.ts", "index.ts"].flatMap { file in
            try source(file).matches(of: regex).map { match in
                let path = String(match.output.1)
                let name = match.output.2.map { names[String($0)]! }.flatMap { $0 == "library" ? nil : $0 }
                return (path.hasPrefix("/") ? path : "/library/\(path)", name)
            }
        }
    }

    /// A concrete path for a web pattern, with each param filled with a value its constraint accepts.
    private static func sample(_ pattern: String) -> String {
        pattern.split(separator: "/", omittingEmptySubsequences: false).map { segment in
            guard segment.hasPrefix(":") else { return String(segment) }
            if segment.hasPrefix(":pathMatch") { return "nope" }
            if let options = segment.firstMatch(of: /\((\w+)\|/) { return String(options.output.1) }
            if segment.contains("\\d+") || segment.hasPrefix(":lat") || segment.hasPrefix(":lng") { return "35" }
            return "x"
        }.joined(separator: "/")
    }

    @Test func routeNamesMirrorTheWeb() throws {
        let web = Set(try Self.webNames().values)
        let app = Set(AppRoute.Name.allCases.map(\.rawValue))
        #expect(app == web)
    }

    @Test func everyWebPathOpensItsRoute() throws {
        let paths = try Self.webPaths()
        #expect(paths.count > 60)
        for (pattern, name) in paths {
            guard let name else { continue }
            let path = Self.sample(pattern)
            let route = RouteParser.route(from: path)
            #expect(route.name.rawValue == name, "\(path)")
        }
    }

    @Test func everyRedirectIsFollowed() throws {
        let redirects = try Self.webPaths().filter { $0.name == nil }.map { Self.sample($0.path) }
        let expected: [String: AppRoute] = [
            "/library": .library(tab: .collections),
            "/friends": .lookout,
            "/friends/x": .friendDetail(handle: "x"),
            "/trackers": .lookout,
            "/trackers/x": .trackerDetail(id: "x"),
            "/settings/map": .appearance(),
            "/settings/vehicles": .navigationSettings(section: "vehicles"),
        ]
        #expect(Set(redirects) == Set(expected.keys))
        for (path, route) in expected {
            #expect(RouteParser.route(from: path) == route, "\(path)")
        }
    }

    @Test(arguments: [
        ("/", AppRoute.map),
        ("/place/node/1", .place(type: "node", id: "1")),
        ("/place/provider/google/abc", .placeProvider(provider: "google", placeId: "abc")),
        ("/place/location/Caf%C3%A9%20Luna/35.22/-80.84", .placeLocation(name: "Café Luna", lat: 35.22, lng: -80.84)),
        ("/place/coords/35.22/-80.84", .placeCoords(lat: 35.22, lng: -80.84)),
        ("/transit/route/f-dnq-ridetransit/501", .transitRoute(feedId: "f-dnq-ridetransit", routeId: "501")),
        ("/edit/way/42", .quickEditElement(type: .way, id: 42)),
        ("/library/archive/trips", .libraryArchive(kind: .trips)),
        ("/library/collections/abc", .collection(id: "abc")),
        ("/library/trips", .library(tab: .trips)),
        ("/note/create", .noteCreate()),
        ("/note/create?lat=35.2&lng=-80.8&text=Hi&place=web%2F1", .noteCreate(NoteCreateQuery(lat: 35.2, lng: -80.8, text: "Hi", place: "web/1"))),
        ("/edit/new?lat=35.2&lng=-80.8", .quickEditNew(QuickEditQuery(lat: 35.2, lng: -80.8))),
        ("/edit/node/7?place=web%2F1", .quickEditElement(type: .node, id: 7, place: "web/1")),
        ("/note/7", .note(id: "7")),
        ("/routes/new", .routeBuilder),
        ("/routes/r1", .routeDetail(id: "r1")),
        ("/routes/r1/edit", .routeBuilderEdit(id: "r1")),
        ("/search?q=coffee&categoryId=cafe", .searchResults(SearchQuery(query: "coffee", categoryId: "cafe"))),
        ("/search?categoryId=amenity%2Fcafe&categoryName=Cafe&categoryIconCategory=food_and_drink",
         .searchResults(SearchQuery(categoryId: "amenity/cafe", categoryName: "Cafe", categoryIconCategory: "food_and_drink"))),
        ("/ask?q=Where%3F&place=p1&lat=1&lng=2", .ask(AskQuery(question: "Where?", placeId: "p1", lat: "1", lng: "2"))),
        ("/offline?from=/directions", .offline(from: "/directions")),
        ("/link", .linkWatch()),
        ("/link?code=abc-def", .linkWatch(code: "abc-def")),
        ("/settings/users/5", .userDetail(id: "5")),
        ("/settings/account#passkeys", .passkeys),
        ("/settings/account#sessions", .sessions),
        ("/settings/appearance#satellite-imagery", .satelliteImagery),
        ("/settings/account#user", .account(section: "user")),
        ("/settings/appearance#configuration", .appearance(section: "configuration")),
        ("/settings/behavior#units", .behavior(section: "units")),
        ("/settings/behavior", .behavior()),
        ("/settings/navigation#vehicles", .navigationSettings(section: "vehicles")),
        ("/Directions/", .directions()),
        ("https://map.parchment.app/lookout/friend/magellan", .friendDetail(handle: "magellan")),
        ("/place/provider/pelias/openaddresses:address:us/ny/city_of_new_york:0a3fe1b92ed7d1fa",
         .placeProvider(provider: "pelias", placeId: "openaddresses:address:us/ny/city_of_new_york:0a3fe1b92ed7d1fa")),
    ])
    func parsesParams(path: String, route: AppRoute) {
        #expect(RouteParser.route(from: path) == route)
    }

    @Test(arguments: [
        "/nope", "/place/node", "/place/coords/north/west", "/edit/area/1", "/edit/node/abc",
        "/library/archive/places", "/library/archive", "/settings/nope", "/navigate/preview/extra",
    ])
    func unknownPathsAreNotFound(path: String) {
        #expect(RouteParser.route(from: path) == .notFound(path: path))
    }

    @Test(arguments: [
        AppRoute.map, .signin, .oauthConsent(query: ["client_id": "app"]), .linkWatch(), .linkWatch(code: "ABCDEF"), .offline(from: "/timeline"),
        .place(type: "node", id: "1"), .placeProvider(provider: "google", placeId: "a b"), .placeProvider(provider: "pelias", placeId: "oa:address:us/ny:1"),
        .placeLocation(name: "Café / Bar", lat: 35.5, lng: -80), .placeCoords(lat: 1.25, lng: 2),
        .myLocation, .street(id: "s1"), .directions(), .trip(id: "t1"), .guidance, .routePreview,
        .searchResults(SearchQuery(query: "tacos & more", overpassQuery: "node[amenity]")),
        .searchResults(SearchQuery(categoryId: "amenity/cafe", categoryName: "Cafe", categoryIconCategory: "food_and_drink")),
        .ask(AskQuery(question: "Is it open?", skill: "hours", thread: "th")), .connectOpenrouter,
        .library(tab: .collections), .library(tab: .routes), .library(tab: .layers), .library(tab: .canvases), .library(tab: .trips),
        .libraryArchive(kind: .layers), .layerEditorNew(), .layerEditor(id: "l1"), .layerEditorNew(canvas: "c1"), .layerEditorNew(imagery: true), .layerEditor(id: "cl1", canvas: "c1"), .canvasEditor(id: "c1"),
        .canvasPublic(token: "tok"), .routePublic(token: "tok"), .collectionPublic(token: "tok"), .collection(id: "c1"),
        .routeBuilder, .routeBuilderEdit(id: "r1"), .routeDetail(id: "r1"),
        .settings, .account(), .account(section: "user"), .passkeys, .sessions, .behavior(),
        .behavior(section: "units"), .appearance(), .appearance(section: "style"), .satelliteImagery, .users, .userDetail(id: "u1"), .roles,
        .roleDetail(id: "r1"), .permissionsPage, .permissionDetail(id: "p1"), .navigationSettings(),
        .navigationSettings(section: "vehicles"), .askSettings(), .askSettings(section: "ask-data"), .connections(),
        .connections(section: "access-tokens"), .integrations(), .integrations(capability: "locationHistory"),
        .integrations(focus: "dawarich"), .systemIntegrations, .developer, .note(id: "1"), .noteCreate(), .quickEditNew(),
        .noteCreate(NoteCreateQuery(lat: 1.5, lng: 2, text: "a & b", place: "w/1")), .quickEditNew(QuickEditQuery(lat: 1, lng: 2.5, place: "w/1")),
        .quickEditElement(type: .node, id: 3, place: "w/1"),
        .quickEditElement(type: .relation, id: 9), .lookout, .friendDetail(handle: "magellan"),
        .trackerDetail(id: "v1"), .transitRoute(feedId: "f", routeId: "r"), .dashboard, .timeline(), .timeline(day: "2026-11-02"),
        .offlineMaps, .offlineMapsNew, .offlineMapsEdit(id: "o1"), .notFound(path: "/nope"),
    ])
    func pathsRoundTrip(route: AppRoute) {
        #expect(RouteParser.route(from: RouteParser.path(for: route)) == route)
    }

    @Test func directionsKeepsRepeatedStopsInOrder() throws {
        let path = "/directions?wp=35.2271,-80.8431,Uptown&wp=35.2258,-80.8528,Bank,%20Stadium&wpid=&wpid=osm/way/1&mode=walking&sort=cheapest"
        let query = try #require(RouteParser.route(from: path).directionsQuery)
        #expect(query.url.wp == ["35.2271,-80.8431,Uptown", "35.2258,-80.8528,Bank, Stadium"])
        #expect(query.url.wpid == ["", "osm/way/1"])
        #expect(query.url.mode == "walking")
        #expect(query.url.sort == "cheapest")
    }

    @Test func directionsQueryWritesBackInOrder() throws {
        let url = DirectionsUrlQuery(wp: ["2,2,B", "1,1,A"], wpid: ["osm/node/2", ""], mode: "transit")
        let path = RouteParser.path(for: .trip(id: "t1", query: DirectionsQuery(url: url, sig: "s", pt: "0123")))
        #expect(path == "/directions/trip/t1?mode=transit&pt=0123&sig=s&wp=2,2,B&wp=1,1,A&wpid=osm/node/2&wpid=")
        let back = try #require(RouteParser.route(from: path).directionsQuery)
        #expect(back.url == url)
        #expect(back.sig == "s")
        #expect(back.pt == "0123")
    }
}
