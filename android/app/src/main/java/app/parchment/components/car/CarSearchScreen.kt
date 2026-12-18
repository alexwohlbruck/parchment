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
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.carPlace
import app.parchment.types.Coordinates
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Car search (14h-a): the app's search biased to the car map, with recent searches while nothing is typed. */
class CarSearchScreen(carContext: CarContext, private val session: CarMainSession, private val initial: String?) : Screen(carContext) {
    private val container = session.container
    private var query = initial.orEmpty()
    private var results: List<CarPlace> = emptyList()
    private var offline = false
    private var loading = false
    private var searching: Job? = null

    init {
        if (query.isNotBlank()) search(query, debounce = false)
    }

    override fun onGetTemplate(): Template {
        val t = container.strings
        val items = ItemList.Builder()
        if (query.isBlank()) {
            container.recentsStore.searches.entries.value.sortedByDescending { it.at }.take(limit).forEach { recent ->
                items.addItem(Row.Builder().setTitle(carTitle(recent.query)).setImage(carIcon(carContext, R.drawable.ic_history, tinted = true)).setOnClickListener { search(recent.query, debounce = false, pickFirst = true) }.build())
            }
        } else if (!loading) {
            if (offline) items.addItem(Row.Builder().setTitle(t.t("guidance.car.offlineResults")).build())
            if (results.isEmpty()) items.addItem(Row.Builder().setTitle(t.t("palette.commands.search.noResults")).build())
            results.take(limit).forEach { items.addItem(placeRow(carContext, session, it)) }
        }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = search(searchText, debounce = true)
            override fun onSearchSubmitted(searchText: String) = search(searchText, debounce = false, pickFirst = true)
        })
            .setHeaderAction(Action.BACK)
            .setInitialSearchText(query)
            .setSearchHint(t.t("general.search"))
            .setShowKeyboardByDefault(false)
            .apply { if (loading) setLoading(true) else setItemList(items.build()) }
            .build()
    }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)

    private fun search(text: String, debounce: Boolean, pickFirst: Boolean = false) {
        query = text
        searching?.cancel()
        if (text.isBlank()) {
            results = emptyList()
            return invalidate()
        }
        searching = lifecycleScope.launch {
            if (debounce) delay(DEBOUNCE_MS)
            loading = true
            invalidate()
            val center = container.carPlanner.here ?: container.carPlanner.lastPlace ?: Coordinates(0.0, 0.0)
            val (found, fromSavedAreas) = container.carPlanner.places(text, center)
            results = found
            offline = fromSavedAreas
            loading = false
            if (pickFirst) found.firstOrNull()?.let { return@launch screenManager.push(CarPreviewScreen(carContext, session, it)) }
            invalidate()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}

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
