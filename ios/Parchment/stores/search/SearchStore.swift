import Foundation
import Observation
import ParchmentKit

/// The open results view's state, as `stores/search.store.ts`: the results, their paging and refresh baseline, and
/// the filters, sort and Near me choice applied to them.
@Observable
final class SearchStore {
    static var shared: SearchStore { WindowRegistry.shared.active.search }

    /// Which search the results belong to.
    private(set) var route: AppRoute?
    private(set) var results: [Place] = [] { didSet { refilter() } }
    private(set) var filteredResults: [Place] = []
    var isSearching = false
    var isRefreshing = false
    var isLoadingMore = false
    /// A search ran to completion, so an empty list means nothing was found.
    var hasFinished = false
    var error: String?
    /// The last search failed for want of a connection.
    var isOffline = false
    /// The results came from this device with no connection (21c).
    var shownOffline = false
    var hasMore = false
    var brand: BrandHeader?
    var fields: [CategoryFieldDefinition] = [] { didSet { refilter() } }
    var lastSearchBounds: MapBounds?
    var lastMaxResults: Int?
    private(set) var lastResultCount = 0
    var pendingAreaSearch = false
    /// Another view is pushed over the results, so the map shows that view instead.
    var isCovered = false

    var filterValues: [String: FilterValue] = [:] { didSet { refilter() } }
    var sort: SearchSort = .relevance { didSet { refilter() } }
    /// Lasts for the session across searches, as on the web.
    var context: SearchContext = .map
    /// Where Distance measures from: the map centre, or the user in Near me.
    @ObservationIgnored var distanceOrigin: () -> Coordinates = { Coordinates(lat: 0, lng: 0) }

    var hasResults: Bool { !results.isEmpty }
    var isLoading: Bool { isSearching || isRefreshing }
    var hitMaxResults: Bool { SearchPaging.hitMaxResults(count: lastResultCount, maxResults: lastMaxResults) }
    var filters: [SearchFilter] { SearchFilters.all(fields: fields) }
    var availableSorts: [SearchSort] { SearchSort.available(in: results) }

    /// `effectivePoiLabels`: the results replace the basemap's POIs while they show.
    var showsOnMap: Bool { !isCovered && !filteredResults.isEmpty }

    var unlistedHoursStart: Int? { SearchFilters.unlistedHoursStart(filteredResults, values: filterValues) }

    func begin(_ route: AppRoute) {
        guard route != self.route else { return }
        clear()
        self.route = route
    }

    func setResults(_ places: [Place]) {
        results = places
        lastResultCount = places.count
        error = nil
    }

    func appendResults(_ page: [Place]) {
        results = SearchPaging.append(page, to: results)
        lastResultCount = results.count
    }

    func resetFilters() {
        filterValues = [:]
        sort = .relevance
    }

    func clear() {
        route = nil
        results = []
        lastResultCount = 0
        lastMaxResults = nil
        lastSearchBounds = nil
        error = nil
        isOffline = false
        shownOffline = false
        brand = nil
        fields = []
        hasMore = false
        hasFinished = false
        pendingAreaSearch = false
        isCovered = false
        isSearching = false
        isRefreshing = false
        isLoadingMore = false
        resetFilters()
    }

    func previewHours(_ value: String) -> HoursPreview {
        SearchFilters.previewHours(value, places: results, filters: filters, values: filterValues)
    }

    /// The listed place with this id, for seeding the place view (`findCachedPlace`).
    func place(id: String) -> Place? {
        results.first { $0.id == id }
    }

    func refilter() {
        filteredResults = SearchFilters.filtered(results, filters: filters, values: filterValues, sort: sort,
                                                 origin: sort == .distance ? distanceOrigin() : Coordinates(lat: 0, lng: 0))
    }
}
