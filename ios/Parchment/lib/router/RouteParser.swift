import Foundation

/// Turns a web path into a route and back, covering every path in the web's route files.
enum RouteParser {
    static func route(from url: String) -> AppRoute {
        let components = URLComponents(string: url)
        let rawPath = components?.percentEncodedPath ?? url
        let items = components?.queryItems ?? []
        let path = Path(
            segments: rawPath.split(separator: "/").map { $0.removingPercentEncoding ?? String($0) },
            query: items.reduce(into: [:]) { query, item in
                if query[item.name] == nil, let value = item.value { query[item.name] = value }
            },
            lists: items.reduce(into: [:]) { lists, item in lists[item.name, default: []].append(item.value ?? "") },
            fragment: components?.fragment
        )
        return route(at: path) ?? .notFound(path: rawPath.isEmpty ? "/" : rawPath)
    }

    static func path(for route: AppRoute) -> String {
        switch route {
        case .offline(let from): build("offline", query: ["from": from])
        case .signin: build("signin")
        case .oauthConsent(let query): build("oauth", "authorize", query: query)
        case .linkWatch(let code): build("link", query: ["code": code])
        case .privacy: build("privacy")
        case .terms: build("terms")
        case .deleteAccount: build("delete-account")
        case .map: "/"
        case .place(let type, let id, let q): build("place", type, id, query: q.items)
        case .placeProvider(let provider, let placeId, let q): build("place", "provider", provider, placeId, query: q.items)
        case .placeLocation(let name, let lat, let lng, let q): build("place", "location", name, format(lat), format(lng), query: q.items)
        case .placeCoords(let lat, let lng, let q): build("place", "coords", format(lat), format(lng), query: q.items)
        case .placeRelated(let place, let tab): path(for: place.with(PlaceQuery(tab: tab, complex: place.placeQuery?.complex ?? false)))
        case .placeVisits(let place): path(for: place.with(PlaceQuery(tab: "visits", complex: place.placeQuery?.complex ?? false)))
        case .myLocation: build("location")
        case .street(let id): build("street", id)
        case .directions(let q): build("directions", query: q.items, lists: q.lists)
        case .trip(let id, let q): build("directions", "trip", id, query: q.items, lists: q.lists)
        case .guidance: build("navigate")
        case .routePreview: build("navigate", "preview")
        case .searchResults(let search):
            build("search", query: [
                "q": search.query, "categoryId": search.categoryId,
                "categoryName": search.categoryName, "categoryIconCategory": search.categoryIconCategory,
                "overpassQuery": search.overpassQuery, "brandKey": search.brandKey, "brandName": search.brandName,
                "lat": search.lat, "lng": search.lng,
            ].merging(search.filterParams.mapValues { $0 }) { current, _ in current })
        case .ask(let ask):
            build("ask", query: [
                "q": ask.question, "skill": ask.skill, "place": ask.placeId, "name": ask.placeName,
                "lat": ask.lat, "lng": ask.lng, "thread": ask.thread,
            ])
        case .connectOpenrouter: build("connect", "openrouter")
        case .library(let tab): build("library", tab.rawValue)
        case .libraryArchive(let kind): build("library", "archive", kind.rawValue)
        case .layerEditorNew(let canvas, let imagery): build("layers", "new", query: ["canvas": canvas, "imagery": imagery ? "1" : nil])
        case .layerEditor(let id, let canvas): build("layers", id, "edit", query: ["canvas": canvas])
        case .canvasEditor(let id): build("canvases", id)
        case .canvasPublic(let token): build("c", token)
        case .routePublic(let token): build("r", token)
        case .collectionPublic(let token): build("shared", token)
        case .collection(let id): build("library", "collections", id)
        case .routeBuilder: build("routes", "new")
        case .routeBuilderEdit(let id): build("routes", id, "edit")
        case .routeDetail(let id): build("routes", id)
        case .settings: build("settings")
        case .account(let section): build("settings", "account", fragment: section)
        case .passkeys: build("settings", "account", fragment: "passkeys")
        case .sessions: build("settings", "account", fragment: "sessions")
        case .behavior(let section): build("settings", "behavior", fragment: section)
        case .appearance(let section): build("settings", "appearance", fragment: section)
        case .satelliteImagery: build("settings", "appearance", fragment: "satellite-imagery")
        case .users: build("settings", "users")
        case .userDetail(let id): build("settings", "users", id)
        case .roles: build("settings", "roles")
        case .roleDetail(let id): build("settings", "roles", id)
        case .permissionsPage: build("settings", "permissions")
        case .permissionDetail(let id): build("settings", "permissions", id)
        case .reports: build("settings", "reports")
        case .navigationSettings(let section): build("settings", "navigation", fragment: section)
        case .askSettings(let section): build("settings", "ask", fragment: section)
        case .connections(let section): build("settings", "connections", fragment: section)
        case .integrations(let capability, let focus):
            build("settings", "integrations", query: ["capability": capability, "integration": focus])
        case .systemIntegrations: build("settings", "system-integrations")
        #if DEBUG
        case .developer: build("settings", "developer")
        #endif
        case .note(let id): build("note", id)
        case .noteCreate(let q): build("note", "create", query: ["lat": q.lat.map(format), "lng": q.lng.map(format), "text": q.text, "place": q.place])
        case .quickEditNew(let q): build("edit", "new", query: ["lat": q.lat.map(format), "lng": q.lng.map(format), "place": q.place])
        case .quickEditElement(let type, let id, let place): build("edit", type.rawValue, String(id), query: ["place": place])
        case .lookout: build("lookout")
        case .friendDetail(let handle): build("lookout", "friend", handle)
        case .deviceDetail(let id): build("lookout", "device", id)
        case .trackerDetail(let id): build("lookout", "tracker", id)
        case .transitRoute(let feedId, let routeId, let q):
            build("transit", "route", feedId, routeId, query: ["direction": q.direction, "vehicle": q.vehicle, "trip": q.vehicle == nil ? q.trip : nil])
        case .dashboard: build("dashboard")
        case .timeline(let day): build("timeline", query: ["day": day])
        case .offlineMaps: build("offline-maps")
        case .offlineMapsNew: build("offline-maps", "new")
        case .offlineMapsEdit(let id): build("offline-maps", id, "edit")
        case .notFound(let path): path
        }
    }

    // Static segments are tried before dynamic ones in the same place, as vue-router ranks them.
    private static func route(at p: Path) -> AppRoute? {
        if p.match() != nil { return .map }
        if p.match("signin") != nil { return .signin }
        if p.match("oauth", "authorize") != nil { return .oauthConsent(query: p.query) }
        if p.match("link") != nil { return .linkWatch(code: p.query["code"]) }
        if p.match("privacy") != nil { return .privacy }
        if p.match("terms") != nil { return .terms }
        if p.match("delete-account") != nil { return .deleteAccount }
        if p.match("offline") != nil { return .offline(from: p.query["from"]) }
        if p.match("dashboard") != nil { return .dashboard }
        if p.match("directions") != nil { return .directions(p.directionsQuery) }
        if let m = p.match("directions", "trip", ":") { return .trip(id: m[0], query: p.directionsQuery) }
        if p.match("search") != nil {
            return .searchResults(SearchQuery(
                query: p.query["q"], categoryId: p.query["categoryId"],
                categoryName: p.query["categoryName"], categoryIconCategory: p.query["categoryIconCategory"],
                overpassQuery: p.query["overpassQuery"], brandKey: p.query["brandKey"], brandName: p.query["brandName"],
                lat: p.query["lat"], lng: p.query["lng"], filterParams: FilterQuery.params(in: p.query)
            ))
        }
        if p.match("connect", "openrouter") != nil { return .connectOpenrouter }
        if p.match("ask") != nil {
            return .ask(AskQuery(
                question: p.query["q"], skill: p.query["skill"], placeId: p.query["place"],
                placeName: p.query["name"], lat: p.query["lat"], lng: p.query["lng"], thread: p.query["thread"]
            ))
        }
        if p.match("navigate") != nil { return .guidance }
        if p.match("navigate", "preview") != nil { return .routePreview }
        let place = PlaceQuery(tab: p.query["tab"], complex: p.query["complex"] != nil)
        if let m = p.match("place", "provider", ":", ":") { return .placeProvider(provider: m[0], placeId: m[1], query: place) }
        // A Pelias id holds slashes (`openaddresses:address:us/ny/…`), which a link may leave unencoded.
        if p.segments.count > 4, p.segments[0].lowercased() == "place", p.segments[1].lowercased() == "provider" {
            return .placeProvider(provider: p.segments[2], placeId: p.segments.dropFirst(3).joined(separator: "/"), query: place)
        }
        if let m = p.match("place", "location", ":", ":", ":") {
            guard let lat = Double(m[1]), let lng = Double(m[2]) else { return nil }
            return .placeLocation(name: m[0], lat: lat, lng: lng, query: place)
        }
        if let m = p.match("place", "coords", ":", ":") {
            guard let lat = Double(m[0]), let lng = Double(m[1]) else { return nil }
            return .placeCoords(lat: lat, lng: lng, query: place)
        }
        if let m = p.match("place", ":", ":") { return .place(type: m[0], id: m[1], query: place) }
        if p.match("location") != nil { return .myLocation }
        if let m = p.match("transit", "route", ":", ":") {
            let query = TransitRouteQuery(direction: p.query["direction"], trip: p.query["trip"], vehicle: p.query["vehicle"])
            return .transitRoute(feedId: m[0], routeId: m[1], query: query)
        }
        if p.match("note", "create") != nil {
            return .noteCreate(NoteCreateQuery(lat: p.query["lat"].flatMap(Double.init), lng: p.query["lng"].flatMap(Double.init),
                                               text: p.query["text"], place: p.query["place"]))
        }
        if let m = p.match("note", ":") { return .note(id: m[0]) }
        if p.match("edit", "new") != nil {
            return .quickEditNew(QuickEditQuery(lat: p.query["lat"].flatMap(Double.init), lng: p.query["lng"].flatMap(Double.init), place: p.query["place"]))
        }
        if let m = p.match("edit", ":", ":") {
            guard let type = OsmElementType(rawValue: m[0]), m[1].allSatisfy(\.isASCIIDigit), let id = Int(m[1])
            else { return nil }
            return .quickEditElement(type: type, id: id, place: p.query["place"])
        }
        if p.match("library") != nil { return .library(tab: .collections) }
        if let m = p.match("library", ":"), let tab = LibraryKind(rawValue: m[0]) { return .library(tab: tab) }
        if let m = p.match("library", "archive", ":") {
            guard let kind = LibraryKind(rawValue: m[0]) else { return nil }
            return .libraryArchive(kind: kind)
        }
        if let m = p.match("library", "collections", ":") { return .collection(id: m[0]) }
        if p.match("layers", "new") != nil { return .layerEditorNew(canvas: p.query["canvas"], imagery: p.query["imagery"] != nil) }
        if let m = p.match("layers", ":", "edit") { return .layerEditor(id: m[0], canvas: p.query["canvas"]) }
        if let m = p.match("canvases", ":") { return .canvasEditor(id: m[0]) }
        if let m = p.match("c", ":") { return .canvasPublic(token: m[0]) }
        if let m = p.match("r", ":") { return .routePublic(token: m[0]) }
        if let m = p.match("shared", ":") { return .collectionPublic(token: m[0]) }
        if p.match("routes", "new") != nil { return .routeBuilder }
        if let m = p.match("routes", ":", "edit") { return .routeBuilderEdit(id: m[0]) }
        if let m = p.match("routes", ":") { return .routeDetail(id: m[0]) }
        if p.match("lookout") != nil || p.match("friends") != nil || p.match("trackers") != nil { return .lookout }
        if let m = p.match("lookout", "friend", ":") ?? p.match("friends", ":") { return .friendDetail(handle: m[0]) }
        if let m = p.match("lookout", "device", ":") { return .deviceDetail(id: m[0]) }
        if let m = p.match("lookout", "tracker", ":") ?? p.match("trackers", ":") { return .trackerDetail(id: m[0]) }
        if p.match("timeline") != nil { return .timeline(day: p.query["day"]) }
        if p.match("offline-maps") != nil { return .offlineMaps }
        if p.match("offline-maps", "new") != nil { return .offlineMapsNew }
        if let m = p.match("offline-maps", ":", "edit") { return .offlineMapsEdit(id: m[0]) }
        if let m = p.match("street", ":") { return .street(id: m[0]) }
        return settingsRoute(at: p)
    }

    private static func settingsRoute(at p: Path) -> AppRoute? {
        guard p.segments.first?.lowercased() == "settings" else { return nil }
        if p.match("settings") != nil { return .settings }
        if p.match("settings", "account") != nil {
            switch p.fragment {
            case "passkeys": return .passkeys
            case "sessions": return .sessions
            default: return .account(section: p.fragment)
            }
        }
        if p.match("settings", "behavior") != nil { return .behavior(section: p.fragment) }
        if p.match("settings", "appearance") != nil || p.match("settings", "map") != nil {
            return p.fragment == "satellite-imagery" ? .satelliteImagery : .appearance(section: p.fragment)
        }
        if p.match("settings", "navigation") != nil { return .navigationSettings(section: p.fragment) }
        if p.match("settings", "vehicles") != nil { return .navigationSettings(section: "vehicles") }
        if p.match("settings", "ask") != nil { return .askSettings(section: p.fragment) }
        if p.match("settings", "connections") != nil { return .connections(section: p.fragment) }
        if p.match("settings", "users") != nil {
            switch p.fragment {
            case "roles": return .roles
            case "permissions": return .permissionsPage
            default: return .users
            }
        }
        if let m = p.match("settings", "users", ":") { return .userDetail(id: m[0]) }
        if p.match("settings", "roles") != nil { return .roles }
        if let m = p.match("settings", "roles", ":") { return .roleDetail(id: m[0]) }
        if p.match("settings", "permissions") != nil { return .permissionsPage }
        if let m = p.match("settings", "permissions", ":") { return .permissionDetail(id: m[0]) }
        if p.match("settings", "reports") != nil { return .reports }
        if p.match("settings", "integrations") != nil {
            return .integrations(capability: p.query["capability"], focus: p.query["integration"])
        }
        if p.match("settings", "system-integrations") != nil { return .systemIntegrations }
        #if DEBUG
        if p.match("settings", "developer") != nil { return .developer }
        #endif
        return nil
    }

    private struct Path {
        let segments: [String]
        let query: [String: String]
        /// Every value of each name, in order, for the params that repeat (`wp`, `wpid`).
        let lists: [String: [String]]
        let fragment: String?

        var directionsQuery: DirectionsQuery {
            DirectionsQuery(
                url: DirectionsUrlQuery(wp: lists["wp"] ?? [], wpid: lists["wpid"] ?? [], mode: query["mode"],
                                        sort: query["sort"], depart: query["depart"]),
                sig: query["sig"], pt: query["pt"], st: query["st"]
            )
        }

        /// The values of the `:` segments when the path has this shape. Literals match case-insensitively, as on the web.
        func match(_ pattern: String...) -> [String]? {
            guard segments.count == pattern.count else { return nil }
            var params: [String] = []
            for (segment, part) in zip(segments, pattern) {
                if part == ":" {
                    params.append(segment)
                } else if segment.lowercased() != part {
                    return nil
                }
            }
            return params
        }
    }

    private static let segmentAllowed = CharacterSet.urlPathAllowed.subtracting(CharacterSet(charactersIn: "/"))

    /// Single params sort by name; `lists` repeat in their own order after them.
    private static func build(_ segments: String..., query: [String: String?] = [:], lists: [(String, [String])] = [],
                              fragment: String? = nil) -> String {
        var components = URLComponents()
        components.percentEncodedPath = "/" + segments
            .map { $0.addingPercentEncoding(withAllowedCharacters: segmentAllowed) ?? $0 }
            .joined(separator: "/")
        let items = query.compactMap { name, value in value.map { URLQueryItem(name: name, value: $0) } }
            .sorted { $0.name < $1.name }
            + lists.flatMap { name, values in values.map { URLQueryItem(name: name, value: $0) } }
        if !items.isEmpty { components.queryItems = items }
        components.fragment = fragment
        return components.string ?? components.percentEncodedPath
    }

    static func format(_ coordinate: Double) -> String {
        coordinate == coordinate.rounded() && abs(coordinate) < 1e15 ? String(Int(coordinate)) : String(coordinate)
    }
}

private extension PlaceQuery {
    /// `overview` is the default and drops out, as the web's `setTab` does.
    var items: [String: String?] {
        ["tab": tab == "overview" ? nil : tab, "complex": complex ? "1" : nil]
    }
}

private extension DirectionsQuery {
    var items: [String: String?] {
        ["mode": url.mode, "sort": url.sort, "depart": url.depart, "sig": sig, "pt": pt, "st": st]
    }

    var lists: [(String, [String])] {
        [("wp", url.wp), ("wpid", url.wpid)]
    }
}

private extension Character {
    var isASCIIDigit: Bool { isASCII && isNumber }
}
