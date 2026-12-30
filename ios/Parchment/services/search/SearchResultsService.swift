import Foundation
import ParchmentKit

/// Runs the results view's searches, as `views/search/Search.vue` does: the first search and its match, paging,
/// framing, refreshing as the map moves, and keeping the filters in the route.
final class SearchResultsService {
    static var shared: SearchResultsService { WindowRegistry.shared.active.searchResults }

    static let nearbyRadiusKm = 5.0
    static let fitCount = 12
    static let categoryMinInView = 6
    static let refreshDelay: Duration = .milliseconds(800)
    static let programmaticWindow: TimeInterval = 2

    private let search: SearchService
    private let store: SearchStore
    private let map: MapStore
    private let router: Router
    private let places: PlaceService
    private let categories: CategoryStore

    private var searchTask: Task<Void, Never>?
    private var pageTask: Task<Void, Never>?
    private var refreshTask: Task<Void, Never>?
    private var generation = 0
    /// The visible area the last search or refresh covered.
    private var baseline: MapBounds?
    private var programmaticUntil = Date.distantPast
    private var filtersRestored = false

    init(search: SearchService = .shared, store: SearchStore, map: MapStore, router: Router, places: PlaceService,
         categories: CategoryStore = .shared) {
        self.places = places
        self.search = search
        self.store = store
        self.map = map
        self.router = router
        self.categories = categories
    }

    enum Kind: Equatable {
        case text(String)
        case category(id: String)
        case brand(key: String, name: String?)

        init(_ query: SearchQuery) {
            if let id = query.categoryId, !id.isEmpty { self = .category(id: id) }
            else if let key = query.brandKey, !key.isEmpty { self = .brand(key: key, name: query.brandName) }
            else { self = .text(query.query ?? "") }
        }
    }

    // MARK: Lifecycle

    /// The results view appeared for this route: a new search runs, coming back to the same one doesn't.
    func open(_ route: AppRoute) async {
        guard case .searchResults(let query) = route else { return }
        store.isCovered = false
        guard store.route != route else { return }
        store.begin(route)
        store.distanceOrigin = { [map, store] in
            store.context == .nearby ? map.engine?.userLocation ?? map.engine?.center ?? Coordinates(lat: 0, lng: 0)
                : map.engine?.center ?? Coordinates(lat: 0, lng: 0)
        }
        map.onCameraIdle = { [weak self] byUser in self?.cameraDidIdle(byUser: byUser) }
        map.onSearchResultTap = { [weak self] id in self?.openResult(id: id) }
        filtersRestored = false
        baseline = nil
        if case .category = Kind(query) { Task { await categories.load() } }
        while map.engine?.center == nil, !Task.isCancelled { try? await Task.sleep(for: .milliseconds(100)) }
        run(refit: true, followMatch: true)
    }

    /// Another view was pushed over the results, or the results view closed.
    func disappeared(_ route: AppRoute) {
        guard store.route == route else { return }
        if router.contentStack.contains(route) {
            store.isCovered = true
        } else {
            close()
        }
    }

    func close() {
        searchTask?.cancel()
        pageTask?.cancel()
        refreshTask?.cancel()
        store.clear()
        map.onCameraIdle = nil
        map.onSearchResultTap = nil
    }

    // MARK: Searching

    func retry() { run(refit: true, followMatch: false) }

    func searchThisArea() { run(refit: false, followMatch: false) }

    /// Every committed search lands here, so this is where it's recorded; a repeat just moves it to the top.
    private func record(_ kind: Kind, query: SearchQuery) {
        let recents = RecentsStore.shared
        switch kind {
        case .category(let id):
            let category = CategoryStore.shared.category(id: id)
            recents.recordCategorySearch(id: id, name: query.categoryName ?? category?.name ?? id, iconName: category?.iconName,
                                         iconPack: category?.iconPack, iconCategory: query.categoryIconCategory ?? category?.iconCategory)
        case .brand(let key, let name):
            recents.recordBrandSearch(key: key, name: name ?? key)
        case .text(let text):
            recents.recordSearch(text)
        }
    }

    /// `performSearch`. A newer run cancels the older request and drops its response.
    private func run(refit: Bool, followMatch: Bool, refresh: Bool = false) {
        guard case .searchResults(let query)? = store.route else { return }
        searchTask?.cancel()
        pageTask?.cancel()
        generation += 1
        let generation = generation
        store.pendingAreaSearch = false
        store.error = nil
        store.isOffline = false
        store.shownOffline = false
        if refresh { store.isRefreshing = true } else { store.isSearching = true }

        let nearby = store.context == .nearby ? map.engine?.userLocation : nil
        // A fresh search frames against the sheet at its opening height, half the screen.
        let bounds = nearby.map { MapBoundsMath.boundsAround($0, radiusKm: Self.nearbyRadiusKm) }
            ?? map.engine?.visibleBounds(sheetCover: refit ? map.screenHeight / 2 : nil)
        let center = nearby ?? map.engine?.center ?? Coordinates(lat: 0, lng: 0)
        let kind = Kind(query)
        record(kind, query: query)
        let server = SearchFilters.serverParams(filters: store.filters, values: store.filterValues, sort: store.sort)

        searchTask = Task { [weak self] in
            guard let self else { return }
            do {
                let places: [Place]
                switch kind {
                case .category(let id):
                    let response = try await search.searchByCategory(.init(
                        presetId: id, bounds: bounds, sort: server.sort, filter: server.filter, tags: server.tags
                    ))
                    guard self.generation == generation else { return }
                    places = response.results
                    store.hasMore = response.hasMore
                    store.fields = response.fieldDefinitions
                case .brand(let key, let name):
                    let response = try await search.searchByBrand(.init(
                        brandKey: key, brandName: name, bounds: bounds, lat: center.lat, lng: center.lng
                    ))
                    guard self.generation == generation else { return }
                    places = response.results
                    store.brand = response.brand
                    store.fields = []
                    if let logo = response.brand?.logoUrl { RecentsStore.shared.recordBrandSearch(key: key, name: name ?? key, logoUrl: logo) }
                case .text(let text) where ConnectivityStore.shared.isOffline:
                    places = await localPlaces(text, near: center)
                    guard self.generation == generation else { return }
                    store.fields = []
                    store.shownOffline = !places.isEmpty
                    store.isOffline = places.isEmpty
                case .text(let text):
                    let response: SearchResponse
                    do {
                        response = try await search.search(text, near: center)
                    } catch where error.networkErrorKind.isRetriable {
                        let local = await localPlaces(text, near: center)
                        guard self.generation == generation else { return }
                        guard !local.isEmpty else { throw error }
                        store.fields = []
                        finish(local, bounds: bounds, refit: refit, kind: kind)
                        return
                    }
                    guard self.generation == generation else { return }
                    store.fields = []
                    places = response.results.compactMap(\.place)
                    if followMatch, let destination = SearchMatch.destination(results: response.results, match: response.match, intent: response.intent,
                                                                                   query: text, offerAsk: AskStore.shared.suggests) {
                        finish(places, bounds: bounds, refit: false)
                        openMatch(destination, from: query)
                        return
                    }
                }
                finish(places, bounds: bounds, refit: refit, kind: kind)
            } catch {
                guard self.generation == generation, !Task.isCancelled else { return }
                store.setResults([])
                store.error = (error as? ApiError)?.message ?? String(localized: "search.error.description")
                store.isOffline = PlaceService.isOffline(error)
                store.hasFinished = true
            }
            if self.generation == generation {
                store.isSearching = false
                store.isRefreshing = false
            }
        }
    }

    /// `fullSearch` with no server: the same local results the suggestions show, as a results list.
    private func localPlaces(_ text: String, near center: Coordinates) async -> [Place] {
        let results = await search.searchLocally(text, near: center, saved: BookmarksStore.shared.localSearchPlaces,
                                                 recents: RecentsStore.shared.places.entries)
        return results.compactMap(LocalSearch.place)
    }

    private func finish(_ places: [Place], bounds: MapBounds?, refit: Bool, kind: Kind? = nil) {
        store.lastMaxResults = SearchService.textMaxResults
        store.setResults(places)
        store.lastSearchBounds = bounds
        store.hasFinished = true
        baseline = bounds
        store.isSearching = false
        store.isRefreshing = false
        if refit, let kind { frame(places, bounds: bounds, kind: kind) }
        restoreFilters()
    }

    /// `frameNearestResults`: brands always; a category the server widened past the view.
    private func frame(_ places: [Place], bounds: MapBounds?, kind: Kind) {
        guard !places.isEmpty else { return }
        switch kind {
        case .brand: break
        case .category:
            guard let bounds else { return }
            let inView = places.filter { place in place.geometry.map { MapBoundsMath.contains(bounds, $0.value.center) } ?? false }
            guard inView.count < Self.categoryMinInView else { return }
        case .text: return
        }
        guard let fit = MapBoundsMath.boundsOfPoints(places.prefix(Self.fitCount).compactMap { $0.geometry?.value.center }) else { return }
        programmaticUntil = .now.addingTimeInterval(Self.programmaticWindow)
        map.fitResults(fit)
    }

    /// A matched place pushes over the results, so back lands on the list; a matched category or brand takes the
    /// text search's place, since its list would only repeat the same results.
    private func openMatch(_ destination: SearchMatch.Destination, from query: SearchQuery) {
        var route = destination.route
        if let intent = destination.browse, case .searchResults(var query) = route {
            query.filterParams = FilterQuery.prefixed(QueryIntentFilters.filters(for: intent))
            route = .searchResults(query)
        }
        if let seed = destination.seed {
            places.open(seed, route: route)
        } else if destination.replacesResults {
            router.replace(.searchResults(query), with: route)
        } else {
            router.push(route)
        }
    }

    // MARK: Paging

    /// The next category page, with the bounds the search ran with so the nearest-first order holds.
    func loadMore() {
        guard case .searchResults(let query)? = store.route, case .category(let id) = Kind(query),
              store.hasMore, !store.isLoadingMore, !store.isLoading
        else { return }
        store.isLoadingMore = true
        let server = SearchFilters.serverParams(filters: store.filters, values: store.filterValues, sort: store.sort)
        let request = SearchService.CategoryRequest(presetId: id, bounds: store.lastSearchBounds, offset: store.results.count,
                                                    sort: server.sort, filter: server.filter, tags: server.tags)
        let generation = generation
        pageTask = Task { [weak self] in
            guard let self else { return }
            defer { if self.generation == generation { self.store.isLoadingMore = false } }
            guard let response = try? await search.searchByCategory(request), self.generation == generation else { return }
            store.appendResults(response.results)
            store.hasMore = response.hasMore
        }
    }

    // MARK: Refreshing

    private func cameraDidIdle(byUser: Bool) {
        guard store.route != nil, !store.isCovered else { return }
        if Date.now < programmaticUntil {
            baseline = map.engine?.visibleBounds(sheetCover: nil)
            return
        }
        guard byUser, store.context != .nearby, store.hasFinished else { return }
        guard SearchPaging.shouldRefresh(baseline: baseline, current: map.engine?.visibleBounds(sheetCover: nil),
                                         hitMaxResults: store.hitMaxResults)
        else { return }
        if AuthStore.shared.hasPermission(.only(.searchAutoRefresh)) {
            refreshTask?.cancel()
            refreshTask = Task { [weak self] in
                try? await Task.sleep(for: Self.refreshDelay)
                guard !Task.isCancelled else { return }
                self?.run(refit: false, followMatch: false, refresh: true)
            }
        } else {
            store.pendingAreaSearch = true
        }
    }

    // MARK: Opening

    /// A row or badge: seeds the place view with the listed place and opens it.
    func open(_ place: Place) {
        places.open(place, route: PlaceRoute.resultRoute(place))
    }

    func openResult(id: String) {
        guard let place = store.place(id: id) else { return }
        open(place)
    }

    // MARK: Filters

    func setFilter(_ id: String, _ value: FilterValue?) {
        store.filterValues[id] = value
        syncFilters()
    }

    func setSort(_ sort: SearchSort) {
        store.sort = sort
        syncFilters()
    }

    /// Every filter, including hours, back to its default. Sort is untouched.
    func clearFilters() {
        store.filterValues = [:]
        syncFilters()
    }

    func setContext(_ context: SearchContext) {
        guard context != store.context else { return }
        store.context = context
        run(refit: false, followMatch: false)
    }

    /// `syncFiltersToUrl`: replaces the route's filter params, keeping the rest.
    private func syncFilters() {
        guard let route = store.route else { return }
        router.setFilterParams(FilterQuery.query(filters: store.filters, values: store.filterValues, sort: store.sort), for: route)
    }

    /// The route's `sort` and `f.*`, once per search, after the category's fields have arrived.
    private func restoreFilters() {
        guard !filtersRestored, case .searchResults(let query)? = store.route else { return }
        filtersRestored = true
        let restored = FilterQuery.restore(query.filterParams, filters: store.filters)
        if let sort = restored.sort { store.sort = sort }
        store.filterValues = restored.values
    }
}
