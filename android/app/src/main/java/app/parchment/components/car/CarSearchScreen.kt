package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.lib.car.CarCollection
import app.parchment.lib.car.CarSearchResults
import app.parchment.lib.car.carRecents
import app.parchment.lib.recents.RecentItem
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.lib.recents.mergeRecentItems
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import app.parchment.lib.car.carPlace
import app.parchment.lib.car.carSearchNotices
import app.parchment.lib.place.CommonCategory
import app.parchment.types.Coordinates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Car search (14h-a): the app's search biased to the car map, with recent searches while nothing is typed. */
class CarSearchScreen(carContext: CarContext, private val session: CarMainSession, private val initial: String?) : Screen(carContext) {
    private val container = session.container
    private val driveTimes = CarDriveTimes(this, container.carPlanner)
    private var query = initial.orEmpty()
    private var results = CarSearchResults()
    private var loading = false
    private var searching: Job? = null

    init {
        lifecycleScope.launch {
            combine(container.recentsStore.places.entries, container.recentsStore.searches.entries) { _, _ -> Unit }
                .collect { invalidate() }
        }
        if (query.isNotBlank()) search(query, submitted = true)
    }

    override fun onGetTemplate(): Template {
        val items = ItemList.Builder()
        val store = container.recentsStore
        val term = query.trim()
        val recent = mergeRecentItems(store.places.entries.value, store.searches.entries.value) {
            term.isBlank() || it.contains(term, ignoreCase = true)
        }
        val rows = mutableListOf<Row>()
        val ids = mutableSetOf<String>()
        val recentLimit = if (term.isEmpty()) limit else minOf(3, limit / 2)
        for (item in recent) {
            if (rows.size >= recentLimit) break
            when (item) {
                is RecentItem.PlaceItem -> carRecents(listOf(item.entry)).firstOrNull()?.let { place ->
                    if (ids.add(place.id)) rows += placeRow(carContext, session, place, driveTimes.detail(place))
                }
                is RecentItem.SearchItem -> {
                    val entry = item.entry
                    if (entry.kind == RecentSearchKind.ASK || entry.query.equals(term, true)) continue
                    rows += Row.Builder().setTitle(carTitle(entry.query)).setImage(carIcon(carContext, R.drawable.ic_history))
                        .setOnClickListener {
                            val category = app.parchment.lib.place.COMMON_CATEGORIES.firstOrNull { it.id == entry.categoryId }
                            if (category != null) screenManager.push(CarCategoryScreen(carContext, session, category))
                            else search(entry.query, submitted = true)
                        }.build()
                }
            }
        }
        if (term.isNotEmpty() && !loading) {
            if (rows.isEmpty() || results.places.isNotEmpty()) {
                carSearchNotices(results, container.strings).forEach { rows += Row.Builder().setTitle(it).build() }
            }
            results.places.filter { ids.add(it.id) }.take((limit - rows.size).coerceAtLeast(0)).forEach {
                rows += placeRow(carContext, session, it, driveTimes.detail(it))
            }
        }
        rows.take(limit).forEach { items.addItem(it) }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = search(searchText, submitted = false)
            override fun onSearchSubmitted(searchText: String) = search(searchText, submitted = true)
        })
            .setHeaderAction(Action.BACK)
            .setInitialSearchText(query)
            .setSearchHint(container.strings.t("general.search"))
            .setShowKeyboardByDefault(false)
            .apply { if (loading && rows.isEmpty()) setLoading(true) else setItemList(items.build()) }
            .build()
    }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)

    /** Typing waits for a pause and autocompletes; submitting runs the full search and opens the place it clearly means. */
    private fun search(text: String, submitted: Boolean) {
        if (!submitted && text == query) return
        query = text
        searching?.cancel()
        results = CarSearchResults()
        loading = text.isNotBlank()
        invalidate()
        if (!loading) return
        if (submitted) container.recentsStore.recordCommitted(RecentSearchEntry(text.trim(), System.currentTimeMillis()))
        searching = lifecycleScope.launch {
            if (!submitted) delay(DEBOUNCE_MS)
            val found = try {
                container.carPlanner.search(text, searchCenter(session), submitted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CarSearchResults(failed = true)
            }
            ensureActive()
            loading = false
            results = found
            if (submitted) {
                found.match?.let { return@launch screenManager.push(CarPreviewScreen(carContext, session, it)) }
                driveTimes.fetch(found.places.take(limit))
            }
            invalidate()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
    }
}

/** Places of one category around the car, nearest first, each with its drive time. */
class CarCategoryScreen(carContext: CarContext, private val session: CarMainSession, private val category: CommonCategory) : Screen(carContext) {
    private val container = session.container
    private val driveTimes = CarDriveTimes(this, container.carPlanner)
    private var results: CarSearchResults? = null

    init {
        lifecycleScope.launch {
            container.recentsStore.recordSearch(RecentSearchEntry(container.strings.t(category.labelKey),
                System.currentTimeMillis(), kind = RecentSearchKind.CATEGORY, categoryId = category.id))
            val found = container.carPlanner.nearby(category.id, searchCenter(session))
            results = found
            driveTimes.fetch(found.places.take(limit))
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val list = ListTemplate.Builder().setHeader(Header.Builder().setTitle(carTitle(container.strings.t(category.labelKey))).setStartHeaderAction(Action.BACK).build())
        val found = results
        if (found == null) {
            list.setLoading(true)
        } else {
            list.setSingleList(ItemList.Builder().apply {
                carSearchNotices(found, container.strings).forEach { addItem(Row.Builder().setTitle(it).build()) }
                found.places.take(limit).forEach { addItem(placeRow(carContext, session, it, driveTimes.detail(it))) }
            }.build())
        }
        return MapWithContentTemplate.Builder().setContentTemplate(list.build())
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
}

private fun searchCenter(session: CarMainSession): Coordinates =
    session.container.carPlanner.here ?: session.container.carPlanner.lastPlace ?: Coordinates(0.0, 0.0)

/** One collection's places, the deepest list (root, Places, collection, places). */
class CarCollectionScreen(carContext: CarContext, private val session: CarMainSession, private val collection: CarCollection) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val container = session.container
        val t = container.strings
        val limit = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        val places = container.bookmarksStore.bookmarks.value.filter { collection.id in it.collectionIds.orEmpty() }.map { carPlace(it, t) }
        val items = ItemList.Builder().apply {
            if (places.isEmpty()) addItem(Row.Builder().setTitle(t.t("guidance.car.browse.empty")).build())
            places.take(limit).forEach { addItem(placeRow(carContext, session, it)) }
        }.build()
        val list = ListTemplate.Builder().setHeader(Header.Builder().setTitle(carTitle(collection.name)).setStartHeaderAction(Action.BACK).build())
            .setSingleList(items).build()
        return MapWithContentTemplate.Builder().setContentTemplate(list)
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }
}
