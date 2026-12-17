import Foundation
import ParchmentKit

/// Opens places: seeds the first paint, fetches the details through a cache, and keeps the map's pin,
/// outline and camera in step, as `place.service.ts` and `views/place/Place.vue` do.
final class PlaceService {
    static var shared: PlaceService { WindowRegistry.shared.active.places }

    private let api: ApiClient
    private let store: PlaceStore
    private let map: MapStore
    private let search: SearchStore
    private let router: Router
    let cache: PlaceCache
    private var inFlight: [String: Task<Place, Error>] = [:]

    /// One cache for every window's places.
    private static let sharedCache = PlaceCache()

    init(api: ApiClient = .shared, store: PlaceStore, map: MapStore, search: SearchStore, router: Router,
         cache: PlaceCache = PlaceService.sharedCache) {
        self.api = api
        self.store = store
        self.map = map
        self.search = search
        self.router = router
        self.cache = cache
        reconnected = ConnectivityService.shared.onReconnected { [weak self] in self?.reloadAfterReconnect() }
    }

    private var reconnected: Subscription?

    /// The place at a point (`reverseGeocode`): a dropped pin's or a dragged stop's.
    func reverseGeocode(_ point: Coordinates) async throws -> Place? {
        let response: GeocodeResponse = try await api.get("/geocoding/reverse", query: [
            "lat": String(format: "%.6f", point.lat), "lng": String(format: "%.6f", point.lng), "limit": "1",
        ])
        return response.results.first
    }

    /// Addresses matching `query`, nearest `near` first (`forwardGeocode`).
    func forwardGeocode(_ query: String, near: Coordinates?, limit: Int) async throws -> [Place] {
        var params = ["query": query, "limit": String(limit)]
        if let near {
            params["lat"] = String(format: "%.6f", near.lat)
            params["lng"] = String(format: "%.6f", near.lng)
        }
        let response: GeocodeResponse = try await api.get("/geocoding/forward", query: params)
        return response.results
    }

    /// A tap on a basemap POI: show what the tile knows, then open its route. Tapping the open place does nothing.
    func openPoi(_ poi: TappedPoi, at point: Coordinates) {
        let route = AppRoute.place(type: poi.type.rawValue, id: poi.osmId)
        guard router.route != route else { return }
        if store.currentPlace?.id != "osm/\(poi.type.rawValue)/\(poi.osmId)" {
            store.route = nil
            store.currentPlace = PoiPlace.partial(poi, at: point, timestamp: ISO8601DateFormatter().string(from: .now))
        }
        router.push(route)
    }

    /// A place row: open its route, seeded with the record in hand (`setPartialPlace`).
    func open(_ place: Place, route: AppRoute) {
        guard router.route != route else { return }
        store.route = nil
        store.currentPlace = place
        router.push(route)
    }

    /// Loads the place a route names. Cancelling the calling task supersedes it.
    func load(_ route: AppRoute) async {
        map.selectedPlace = nil
        let seed = seed(for: route)
        store.route = route
        store.failure = nil
        store.shownOffline = false
        store.currentPlace = seed
        if let seed { show(seed, owner: route) }
        guard let params = Self.requestParams(route) else { return }

        // A fetch with no connection answers only from the cache, which may hold less than the device knows.
        if ConnectivityService.shared.status.isOffline {
            var offline: Place?
            if let id = Self.seedId(route) { offline = await seedFromOffline(id, known: seed) }
            guard !Task.isCancelled, store.route == route else { return }
            if let shown = offline ?? seed {
                store.currentPlace = shown
                store.shownOffline = true
                if shown != seed { show(shown, owner: route) }
                RecentsStore.shared.recordPlace(shown)
                return
            }
        }

        let place = await fetch(params, route: route, hasSeed: seed != nil)
        guard !Task.isCancelled, store.route == route else { return }
        if place == nil, let seed { store.currentPlace = seed }
        if let current = store.currentPlace, current != seed { show(current, owner: route) }
        // Fallbacks included, unless the user has moved on (`showPlace`).
        if let current = store.currentPlace { RecentsStore.shared.recordPlace(current) }
    }

    /// Frames the open place again exactly as opening it did, for the off-screen pin hint.
    func returnToPlace() {
        guard let geometry = store.currentPlace?.geometry?.value else { return }
        map.frame(PlaceCamera.framing(geometry))
    }

    /// Clears the map when the place view that drew it closes.
    func close(_ route: AppRoute) {
        if map.selectedPlace?.owner == route { map.selectedPlace = nil }
    }

    /// Places carry the user's bookmarks and the server's photo URLs.
    func clearCache() {
        cache.clear()
        inFlight.values.forEach { $0.cancel() }
        inFlight = [:]
    }

    static func requestParams(_ route: AppRoute) -> [String: String]? {
        switch route {
        case .place(let type, let id, _): ["source": "osm", "id": "\(type)/\(id)"]
        case .placeProvider(let provider, let placeId, _): ["source": provider, "id": placeId]
        case .placeLocation(let name, let lat, let lng, _): ["name": name, "lat": String(lat), "lng": String(lng)]
        case .placeCoords(let lat, let lng, _): ["lat": String(lat), "lng": String(lng)]
        default: nil
        }
    }

    /// The id the device may already hold a copy under.
    static func seedId(_ route: AppRoute) -> String? {
        switch route {
        case .place(let type, let id, _): "osm/\(type)/\(id)"
        case .placeProvider(let provider, let placeId, _): "\(provider)/\(placeId)"
        case .placeCoords(let lat, let lng, _): "coords/\(RouteParser.format(lat))/\(RouteParser.format(lng))"
        default: nil
        }
    }

    // MARK: - Seeding

    /// Lookups in order; Library adds its own here.
    private var seedLookups: [(String) -> Place?] {
        [currentPlaceSeed, search.place(id:), Self.bookmarkSeed, Self.recentSeed, Self.coordinateSeed]
    }

    private func seed(for route: AppRoute) -> Place? {
        if case .placeProvider("pelias", let placeId, _) = route {
            return store.currentPlace?.id == "pelias/\(placeId)" ? store.currentPlace : nil
        }
        guard let id = Self.seedId(route) else { return nil }
        return seedLookups.lazy.compactMap { $0(id) }.first
    }

    private func currentPlaceSeed(_ id: String) -> Place? {
        guard let current = store.currentPlace, current.id == id, current.geometry != nil else { return nil }
        return current
    }

    /// A saved place whose external ids give this place id.
    static func bookmarkSeed(_ id: String) -> Place? {
        BookmarksStore.shared.bookmarks.lazy.compactMap(BookmarkSeed.place).first { $0.0.id == id }?.0
    }

    /// A recent with this place id: its title, icon and point.
    static func recentSeed(_ id: String) -> Place? {
        guard let entry = RecentsStore.shared.places.entries.last(where: { $0.id == id }) else { return nil }
        var place = Place(id: id)
        place.externalIds = RecentEntries.externalIds(placeId: id)
        place.name = AttributedValue(value: entry.title, sourceId: "recents", timestamp: nil)
        if let point = entry.coordinates {
            place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: point), sourceId: "recents", timestamp: nil)
        }
        if let icon = entry.icon {
            place.icon = PlaceIcon(category: entry.category ?? "default", icon: icon, iconPack: entry.iconPack?.rawValue ?? "lucide")
        }
        return place
    }

    static func coordinateSeed(_ id: String) -> Place? {
        guard id.hasPrefix("coords/") else { return nil }
        let parts = id.dropFirst("coords/".count).split(separator: "/")
        guard parts.count == 2, let lat = Double(parts[0]), let lng = Double(parts[1]), lat.isFinite, lng.isFinite else { return nil }
        var place = Place(id: id)
        place.externalIds = ["coords": "\(parts[0])/\(parts[1])"]
        place.name = AttributedValue(value: "\(parts[0]), \(parts[1])", sourceId: "local")
        place.placeType = AttributedValue(value: "Coordinates", sourceId: "local")
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: lat, lng: lng)), sourceId: "local")
        return place
    }

    /// `seedPlaceFromOffline`: the saved area's row for this place, else the seed with the departures of the stop it
    /// stands on.
    private func seedFromOffline(_ placeId: String, known: Place?) async -> Place? {
        guard OfflineEngine.hasRegions else { return nil }
        if let id = PackagePlaceMapping.rowId(placeId: placeId), let row = await OfflineEngine.shared.place(id) {
            return PackagePlaceMapping.place(row)
        }
        guard var known, let name = known.name?.value, let center = known.geometry?.value.center else { return nil }
        let nearby = await OfflineEngine.shared.search(name, near: center, limit: 5)
        guard let stop = nearby.first(where: { $0.transit != nil && GeoLine.haversineMeters(center.lat, center.lng, $0.lat, $0.lng) < Self.sameStopMetres })
        else { return nil }
        known.widgets = PackagePlaceMapping.place(stop).widgets
        return known
    }

    static let sameStopMetres = 150.0

    /// A page shown from device data, or left empty for want of a connection, loads again once the network is back.
    private func reloadAfterReconnect() {
        guard let route = store.route, store.shownOffline || store.failure == .offline else { return }
        Task { await load(route) }
    }

    // MARK: - Fetching

    /// Stale-while-revalidate: a cached copy shows at once and refreshes in the background when stale.
    private func fetch(_ params: [String: String], route: AppRoute, hasSeed: Bool) async -> Place? {
        let key = PlaceCache.key(params)
        if let cached = cache.get(key) {
            store.currentPlace = cached.place
            store.loading = false
            if cache.isStale(cached) {
                Task { [weak self] in
                    guard let self, let fresh = try? await self.request(key, params), self.store.route == route else { return }
                    self.store.currentPlace = fresh
                    self.show(fresh, owner: route)
                }
            }
            return cached.place
        }

        store.loading = true
        defer { if store.route == route { store.loading = false } }
        do {
            let place = try await request(key, params)
            guard store.route == route else { return nil }
            store.currentPlace = place
            return place
        } catch {
            guard !Task.isCancelled, store.route == route else { return nil }
            store.currentPlace = nil
            if !hasSeed { store.failure = Self.isOffline(error) ? .offline : .unavailable }
            return nil
        }
    }

    /// Fetches the open place again past the cache, after a change to what the server knows about it.
    func refresh(_ route: AppRoute) async {
        guard let params = Self.requestParams(route), let fresh = try? await api.get("/places/details", query: params) as Place,
              store.route == route else { return }
        cache.set(PlaceCache.key(params), fresh)
        store.currentPlace = fresh
    }

    /// One request per key: a second caller joins the first.
    /// A place's full record by its route, without opening it: Directions fills in a stop restored from a link.
    func details(for route: AppRoute) async throws -> Place {
        guard let params = Self.requestParams(route) else { throw ApiError.emptyResponse }
        return try await request(PlaceCache.key(params), params)
    }

    /// Where the user stands: the place whose area holds [position], else its address, never a statue beside it.
    func details(inside position: Coordinates) async throws -> Place {
        let params = ["lat": String(position.lat), "lng": String(position.lng), "inside": "true"]
        return try await request(PlaceCache.key(params), params)
    }

    private func request(_ key: String, _ params: [String: String]) async throws -> Place {
        if let pending = inFlight[key] { return try await withTaskCancellationHandler {
            try await pending.value
        } onCancel: {} }
        let task = Task { [api] in try await api.get("/places/details", query: params) as Place }
        inFlight[key] = task
        defer { inFlight[key] = nil }
        let place = try await withTaskCancellationHandler {
            try await task.value
        } onCancel: {
            task.cancel()
        }
        cache.set(key, place)
        return place
    }

    static func isOffline(_ error: Error) -> Bool {
        if error.networkErrorKind == .offline { return true }
        guard case .network(_, let code?) = error as? ApiError ?? .emptyResponse else { return false }
        return [.notConnectedToInternet, .networkConnectionLost, .dataNotAllowed, .internationalRoamingOff].contains(code)
    }

    // MARK: - Map

    private func show(_ place: Place, owner: AppRoute) {
        guard let geometry = place.geometry?.value else { return }
        map.selectedPlace = SelectedPlace(owner: owner, center: geometry.center, outline: PlaceGeometryGeoJSON.feature(place),
                                          icon: place.icon)
        map.frame(PlaceCamera.framing(geometry))
    }
}

extension PlaceService: AccountScoped {
    func open(_ account: AccountSession) async {}

    /// Places carry the user's bookmarks, so the cache belongs to the account.
    func close() {
        clearCache()
    }
}

private nonisolated struct GeocodeResponse: Decodable {
    var results: [Place] = []
}
