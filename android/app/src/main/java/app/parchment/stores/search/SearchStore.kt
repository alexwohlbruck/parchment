package app.parchment.stores.search

import app.parchment.lib.api.ApiException
import app.parchment.lib.geo.boundsAround
import app.parchment.lib.geo.boundsContain
import app.parchment.lib.i18n.Translate
import app.parchment.lib.search.DEFAULT_SORT
import app.parchment.lib.search.FilterDef
import app.parchment.lib.search.FilterValues
import app.parchment.lib.search.SortContext
import app.parchment.lib.search.SortDef
import app.parchment.lib.search.filterDefinitions
import app.parchment.lib.search.generateFiltersFromFields
import app.parchment.lib.search.parseFilterParam
import app.parchment.lib.search.serverFilterParams
import app.parchment.lib.search.sortDefinitions
import app.parchment.lib.geo.boundsOfPoints
import app.parchment.lib.geo.newViewFraction
import app.parchment.lib.search.isPlaceSearchResult
import app.parchment.lib.search.searchMatchRoute
import app.parchment.router.Route
import app.parchment.services.search.BrandSearchBody
import app.parchment.services.search.CategorySearchBody
import app.parchment.services.search.SearchService
import app.parchment.types.BrandHeader
import app.parchment.types.CategoryFieldDefinition
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds
import app.parchment.types.Place
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a search reads from the map and asks of it. */
interface SearchMap {
    /** The area the sheet and controls leave visible, else the whole map. */
    fun visibleBounds(): MapBounds?
    fun center(): Coordinates?
    fun fitBounds(bounds: GeometryBounds, maxZoom: Double)
}

enum class SearchKind { Text, Category, Brand }

val Route.SearchResults.kind: SearchKind
    get() = when {
        categoryId != null -> SearchKind.Category
        brandKey != null -> SearchKind.Brand
        else -> SearchKind.Text
    }

/**
 * The results view's state, like the web's `search.store` with `Search.vue`'s loading. [searching] covers a fresh
 * run and [refreshing] a map refresh; [finished] is set once a run has come back.
 */
data class SearchState(
    val route: Route.SearchResults? = null,
    val results: List<Place> = emptyList(),
    val searching: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val finished: Boolean = false,
    /** Set when a run failed; [errorMessage] is the server's own message when it sent one. */
    val failed: Boolean = false,
    val errorMessage: String? = null,
    val offline: Boolean = false,
    val brand: BrandHeader? = null,
    val fields: List<CategoryFieldDefinition> = emptyList(),
    val pendingAreaSearch: Boolean = false,
    val lastBounds: MapBounds? = null,
    val lastMaxResults: Int? = null,
    val lastResultCount: Int = 0,
    val filters: FilterValues = emptyMap(),
    val sortBy: String = DEFAULT_SORT,
    /** Counts the user's filter and sort changes, which the route follows. */
    val filterEdits: Int = 0,
) {
    val hasResults: Boolean get() = results.isNotEmpty()
    val loading: Boolean get() = searching || refreshing

    /** The last search returned as many results as it asked for, so the view may hold more. */
    val hitMaxResults: Boolean get() = lastMaxResults != null && lastResultCount >= lastMaxResults
}

const val TEXT_MAX_RESULTS = 100
const val CATEGORY_PAGE_SIZE = 30
const val BRAND_MAX_RESULTS = 100
const val BRAND_FIT_COUNT = 12
const val CATEGORY_MIN_RESULTS = 6
const val CATEGORY_FIT_COUNT = 12
const val FIT_MAX_ZOOM = 15.0
private const val SIGNIFICANT_MOVEMENT = 0.3
private const val REFRESH_DEBOUNCE_MS = 800L
private const val PROGRAMMATIC_MOVE_MS = 2_000L

/** Appends [page] to [results], dropping ids already listed. */
fun appendDistinct(results: List<Place>, page: List<Place>): List<Place> {
    val seen = results.mapTo(mutableSetOf()) { it.id }
    return results + page.filter { seen.add(it.id) }
}

/** Whether a camera move should refresh the results: there is a baseline, and the last search was full or the view is mostly new. */
fun shouldRefresh(baseline: MapBounds?, current: MapBounds?, hitMaxResults: Boolean): Boolean {
    if (baseline == null || current == null) return false
    return hitMaxResults || newViewFraction(baseline, current) > SIGNIFICANT_MOVEMENT
}

/**
 * Which results a fresh search frames, nearest first: a brand's nearest dozen always; a category's nearest dozen only when
 * fewer than [CATEGORY_MIN_RESULTS] lie inside the bounds it searched (the server widened past the view); text never.
 */
fun framedResults(kind: SearchKind, results: List<Place>, searched: MapBounds?): List<Place> = when (kind) {
    SearchKind.Brand -> results.take(BRAND_FIT_COUNT)
    SearchKind.Category -> {
        val inView = searched?.let { bounds -> results.count { p -> p.geometry?.value?.center?.let { boundsContain(bounds, it) } == true } }
        if (inView != null && inView < CATEGORY_MIN_RESULTS) results.take(CATEGORY_FIT_COUNT) else emptyList()
    }
    SearchKind.Text -> emptyList()
}

enum class SearchContext { Map, Nearby }

private const val NEARBY_RADIUS_KM = 5.0

/**
 * [t] labels the filters and sorts; [userLocation] is the fix the device already has, which Near me searches around.
 * [record] hears every search run, and a brand's again once its header brings the logo.
 */
class SearchStore(
    private val scope: CoroutineScope,
    private val service: SearchService,
    private val t: Translate,
    private val userLocation: () -> Coordinates?,
    private val record: (Route.SearchResults, BrandHeader?) -> Unit = { _, _ -> },
    /** A question opens Ask in place of its results (Ask offered, Press Enter to ask on). */
    private val offerAsk: () -> Boolean = { false },
) {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    /** Near me or This area; it lasts the session, across searches, as on the web. */
    private val _context = MutableStateFlow(SearchContext.Map)
    val context: StateFlow<SearchContext> = _context.asStateFlow()

    private val builtInFilters by lazy { filterDefinitions(t) }
    val sortDefs: List<SortDef> by lazy { sortDefinitions(t) }

    /** The built-in filters, then the ones the category's fields generate. */
    fun filterDefs(state: SearchState = _state.value): List<FilterDef> = builtInFilters + generateFiltersFromFields(state.fields)

    /** Where distances are measured from: the user in Near me, else the map centre. */
    fun sortContext(map: SearchMap): SortContext {
        val user = userLocation().takeIf { _context.value == SearchContext.Nearby }
        return SortContext(user ?: map.center() ?: Coordinates(0.0, 0.0))
    }

    fun setFilter(id: String, value: List<String>) =
        _state.update { it.copy(filters = it.filters + (id to value), filterEdits = it.filterEdits + 1) }

    fun setSort(id: String) = _state.update { it.copy(sortBy = id, filterEdits = it.filterEdits + 1) }

    /** Resets every filter, hours included; the sort stays. */
    fun clearFilters() = _state.update { it.copy(filters = emptyMap(), filterEdits = it.filterEdits + 1) }

    /** Whether the device has a fix, which Near me needs; the control isn't offered without one. */
    fun hasLocation(): Boolean = userLocation() != null

    fun setContext(context: SearchContext, map: SearchMap) {
        if (_context.value == context) return
        _context.value = context
        rerun(map)
    }

    private var job: Job? = null
    private var pageJob: Job? = null
    private var refreshJob: Job? = null
    private var programmaticMoveUntil = 0L
    private var baseline: MapBounds? = null

    /** Opens [route]'s results. Coming back to the open search keeps its list, pages and scroll without a request. */
    fun open(route: Route.SearchResults, map: SearchMap, navigate: (Route, Place?) -> Unit) {
        val current = _state.value.route
        if (current != null && sameSearch(current, route)) {
            _state.update { it.copy(route = route) }
            return
        }
        _state.value = SearchState(route = route)
        run(map, navigate, fresh = true)
    }

    /** Runs the open search again: Try again, Search this area, or a map refresh, none of which follow a match or frame. */
    fun rerun(map: SearchMap, refresh: Boolean = false) = run(map, navigate = null, fresh = false, refresh = refresh)

    /** Closes the results view. */
    fun clear() {
        job?.cancel()
        pageJob?.cancel()
        refreshJob?.cancel()
        baseline = null
        _state.value = SearchState()
    }

    /**
     * The camera came to rest. Inside a fit's window the new view becomes the baseline; after a user's move that shows
     * enough new map, the search refreshes itself with [canAutoRefresh], else offers Search this area.
     */
    fun onCameraIdle(map: SearchMap, byUser: Boolean, canAutoRefresh: Boolean, now: Long = System.currentTimeMillis()) {
        val state = _state.value
        if (state.route == null || state.searching || nearby() != null) return
        val bounds = map.visibleBounds()
        if (now < programmaticMoveUntil) {
            baseline = bounds
            return
        }
        if (!byUser || !shouldRefresh(baseline, bounds, state.hitMaxResults)) return
        if (canAutoRefresh) {
            refreshJob?.cancel()
            refreshJob = scope.launch {
                delay(REFRESH_DEBOUNCE_MS)
                rerun(map, refresh = true)
            }
        } else {
            _state.update { it.copy(pendingAreaSearch = true) }
        }
    }

    /** Loads the next category page against the bounds the search ran with, so the nearest-first order holds. */
    fun loadMore() {
        val state = _state.value
        val route = state.route ?: return
        if (route.kind != SearchKind.Category || !state.hasMore || state.loadingMore || state.loading || pageJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true) }
        pageJob = scope.launch {
            try {
                val page = service.searchByCategory(categoryBody(route, state, state.lastBounds, offset = state.results.size))
                _state.update {
                    val results = appendDistinct(it.results, page.results)
                    it.copy(results = results, lastResultCount = results.size, hasMore = page.hasMore, loadingMore = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                _state.update { it.copy(loadingMore = false) }
            } catch (_: SerializationException) {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    private fun run(map: SearchMap, navigate: ((Route, Place?) -> Unit)?, fresh: Boolean, refresh: Boolean = false) {
        val route = _state.value.route ?: return
        job?.cancel()
        pageJob?.cancel()
        refreshJob?.cancel()
        _state.update {
            it.copy(
                searching = !refresh, refreshing = refresh, loadingMore = false,
                failed = false, errorMessage = null, offline = false, pendingAreaSearch = false,
            )
        }
        val user = nearby()
        val bounds = user?.let { boundsAround(it, NEARBY_RADIUS_KM) } ?: map.visibleBounds()
        val center = user ?: map.center() ?: Coordinates(0.0, 0.0)
        record(route, null)
        job = scope.launch {
            try {
                val outcome = when (route.kind) {
                    SearchKind.Category -> {
                        val response = service.searchByCategory(categoryBody(route, _state.value, bounds, offset = 0))
                        Outcome(response.results, hasMore = response.hasMore, fields = response.fieldDefinitions)
                    }
                    SearchKind.Brand -> {
                        val response = service.searchByBrand(
                            BrandSearchBody(route.brandKey!!, route.brandName, bounds, center.lat, center.lng, BRAND_MAX_RESULTS),
                        )
                        if (response.brand?.logoUrl != null) record(route, response.brand)
                        Outcome(response.results, brand = response.brand)
                    }
                    SearchKind.Text -> {
                        val response = service.fullSearch(route.query.orEmpty(), center, TEXT_MAX_RESULTS)
                        val places = response.results.filter(::isPlaceSearchResult).map { it.metadata.place!! }
                        val match = if (fresh && navigate != null) searchMatchRoute(response, route.query.orEmpty(), offerAsk()) else null
                        val seed = response.results.firstOrNull { it.id == response.match }?.takeIf(::isPlaceSearchResult)?.metadata?.place
                        Outcome(places, match = match, matchSeed = seed)
                    }
                }
                baseline = bounds
                _state.update {
                    it.copy(
                        results = outcome.places, searching = false, refreshing = false, finished = true,
                        hasMore = outcome.hasMore, fields = if (route.kind == SearchKind.Category) outcome.fields else emptyList(),
                        brand = outcome.brand ?: it.brand, lastBounds = bounds, lastMaxResults = TEXT_MAX_RESULTS,
                        lastResultCount = outcome.places.size,
                    )
                }
                if (fresh) restoreFilters(route)
                if (outcome.match != null) {
                    navigate?.invoke(outcome.match, outcome.matchSeed)
                    return@launch
                }
                if (fresh) {
                    boundsOfPoints(framedResults(route.kind, outcome.places, bounds).mapNotNull { it.geometry?.value?.center })?.let {
                        programmaticMoveUntil = System.currentTimeMillis() + PROGRAMMATIC_MOVE_MS
                        map.fitBounds(it, FIT_MAX_ZOOM)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                _state.update {
                    it.copy(
                        results = emptyList(), searching = false, refreshing = false, finished = true,
                        failed = e is ApiException, errorMessage = (e as? ApiException)?.serverMessage, offline = e !is ApiException,
                        lastResultCount = 0,
                    )
                }
            } catch (_: SerializationException) {
                _state.update { it.copy(results = emptyList(), searching = false, refreshing = false, finished = true, failed = true, lastResultCount = 0) }
            }
        }
    }

    /** Near me's centre: the user's fix, or null to search the map (as without one). */
    private fun nearby(): Coordinates? = if (_context.value == SearchContext.Nearby) userLocation() else null

    private fun categoryBody(route: Route.SearchResults, state: SearchState, bounds: MapBounds?, offset: Int): CategorySearchBody {
        val (sort, filter, tags) = serverFilterParams(filterDefs(state), state.filters, sortDefs.firstOrNull { it.id == state.sortBy })
        return CategorySearchBody(route.categoryId!!, bounds, CATEGORY_PAGE_SIZE, offset = offset.takeIf { it > 0 }, sort = sort, filter = filter, tags = tags)
    }

    /** Reads the route's `sort` and `f.` params once the category's fields have arrived, so `tag:` filters exist. */
    private fun restoreFilters(route: Route.SearchResults) = _state.update { state ->
        val defs = filterDefs(state)
        val filters = route.filters.mapNotNull { (key, raw) -> parseFilterParam(key, raw, defs) }.toMap()
        state.copy(filters = filters, sortBy = route.sort ?: DEFAULT_SORT)
    }

    private class Outcome(
        val places: List<Place>,
        val hasMore: Boolean = false,
        val fields: List<CategoryFieldDefinition> = emptyList(),
        val brand: BrandHeader? = null,
        val match: Route? = null,
        val matchSeed: Place? = null,
    )
}

/** Two routes run the same search when only their other params differ. */
fun sameSearch(a: Route.SearchResults, b: Route.SearchResults): Boolean =
    a.query == b.query && a.categoryId == b.categoryId && a.brandKey == b.brandKey
