package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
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
import app.parchment.lib.recents.recentPlaceIdentity
import app.parchment.lib.recents.recentSearchIdentity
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
                    if (entry.kind == RecentSearchKind.ASK || entry.query.isBlank() || entry.query.equals(term, true)) continue
                    rows += Row.Builder().setTitle(carTitle(entry.query)).setImage(carIcon(carContext, R.drawable.ic_history))
                        .setOnClickListener {
                            search(entry.query, submitted = true, recent = entry)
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
    private fun search(text: String, submitted: Boolean, recent: RecentSearchEntry? = null) {
        if (!submitted && text == query) return
        query = text
        searching?.cancel()
        results = CarSearchResults()
        loading = text.isNotBlank()
        invalidate()
        if (!loading) return
        if (submitted) container.recentsStore.recordCommitted(
            recent?.copy(at = System.currentTimeMillis()) ?: RecentSearchEntry(text.trim(), System.currentTimeMillis())
        )
        searching = lifecycleScope.launch {
            if (!submitted) delay(DEBOUNCE_MS)
            val found = try {
                val center = searchCenter(session)
                val category = recent?.takeIf { it.kind == RecentSearchKind.CATEGORY }?.categoryId
                val brand = recent?.takeIf { it.kind == RecentSearchKind.BRAND }?.brandKey
                when {
                    !category.isNullOrBlank() -> container.carPlanner.nearby(category, center)
                    !brand.isNullOrBlank() -> container.carPlanner.brand(brand, recent?.brandName, center)
                    else -> container.carPlanner.search(text, center, submitted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CarSearchResults(failed = true)
            }
            ensureActive()
            loading = false
            results = found
            invalidate()
            // A recent place is tappable while the submitted search is in flight.
            // Its preview must stay on top when the server returns a direct match.
            if (submitted && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                found.match?.let { return@launch screenManager.push(CarPreviewScreen(carContext, session, it)) }
                driveTimes.fetch(found.places.take(limit))
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
    }
}

/** Manage the same places and queries shown in Search, leaving private conversations alone. */
class CarHistoryScreen(carContext: CarContext, session: CarMainSession) : Screen(carContext) {
    private val store = session.container.recentsStore
    private val t = session.container.strings

    init {
        lifecycleScope.launch {
            combine(store.places.entries, store.searches.entries) { _, _ -> Unit }.collect { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val recent = mergeRecentItems(store.places.entries.value, store.searches.entries.value).filter {
            when (it) {
                is RecentItem.SearchItem -> it.entry.kind != RecentSearchKind.ASK && it.entry.query.isNotBlank()
                is RecentItem.PlaceItem -> carRecents(listOf(it.entry)).isNotEmpty()
            }
        }
        val header = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(t.t("general.recents"))
        if (recent.isNotEmpty()) {
            header.addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_delete))
                .setOnClickListener { confirm(t.t("recents.clear"), recent.mapTo(mutableSetOf()) { it.identity }) }.build())
        }
        val list = ItemList.Builder().setNoItemsMessage(t.t("recents.empty"))
        for (item in recent.take(carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST))) {
            val title = when (item) {
                is RecentItem.SearchItem -> item.entry.query
                is RecentItem.PlaceItem -> item.entry.title.ifBlank { t.t("recents.untitledPlace") }
            }
            list.addItem(Row.Builder().setTitle(carTitle(title)).addText(t.t("recents.remove"))
                .setOnClickListener { confirm(title, setOf(item.identity)) }.build())
        }
        return ListTemplate.Builder().setHeader(header.build()).setSingleList(list.build()).build()
    }

    private fun confirm(title: String, ids: Set<String>) {
        screenManager.push(object : Screen(carContext) {
            override fun onGetTemplate(): Template = MessageTemplate.Builder(title)
                .setHeader(Header.Builder().setStartHeaderAction(Action.BACK).build())
                .addAction(Action.Builder().setTitle(t.t(if (ids.size == 1) "recents.remove" else "recents.clear"))
                    .setOnClickListener {
                        // One encrypted write per list, preserving items outside the car history.
                        store.places.retain { recentPlaceIdentity(it) !in ids }
                        store.searches.retain { recentSearchIdentity(it) !in ids }
                        screenManager.pop()
                    }.build()).build()
        })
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
