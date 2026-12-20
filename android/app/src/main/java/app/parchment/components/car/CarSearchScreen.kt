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
        if (query.isNotBlank()) search(query, submitted = true)
    }

    override fun onGetTemplate(): Template {
        val items = ItemList.Builder()
        if (query.isBlank()) {
            container.recentsStore.searches.entries.value.sortedByDescending { it.at }.take(limit).forEach { recent ->
                items.addItem(Row.Builder().setTitle(carTitle(recent.query)).setImage(carIcon(carContext, R.drawable.ic_history))
                    .setOnClickListener { search(recent.query, submitted = true) }.build())
            }
        } else if (!loading) {
            carSearchNotices(results, container.strings).forEach { items.addItem(Row.Builder().setTitle(it).build()) }
            results.places.take(limit).forEach { items.addItem(placeRow(carContext, session, it, driveTimes.detail(it))) }
        }
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) = search(searchText, submitted = false)
            override fun onSearchSubmitted(searchText: String) = search(searchText, submitted = true)
        })
            .setHeaderAction(Action.BACK)
            .setInitialSearchText(query)
            .setSearchHint(container.strings.t("general.search"))
            .setShowKeyboardByDefault(false)
            .apply { if (loading) setLoading(true) else setItemList(items.build()) }
            .build()
    }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)

    /** Typing waits for a pause and autocompletes; submitting runs the full search and opens the place it clearly means. */
    private fun search(text: String, submitted: Boolean) {
        query = text
        searching?.cancel()
        if (text.isBlank()) {
            results = CarSearchResults()
            return invalidate()
        }
        searching = lifecycleScope.launch {
            if (!submitted) delay(DEBOUNCE_MS)
            // Earlier suggestions stay up while the next load; a blank list reads as nothing found.
            if (results.places.isEmpty()) {
                loading = true
                invalidate()
            }
            val found = try {
                container.carPlanner.search(text, searchCenter(session), submitted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CarSearchResults(failed = true)
            } finally {
                loading = false
            }
            results = found
            if (submitted) {
                found.match?.let { return@launch screenManager.push(CarPreviewScreen(carContext, session, it)) }
                driveTimes.fetch(found.places.take(limit))
            }
            invalidate()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 300L
    }
}

/** Places of one category around the car, nearest first, each with its drive time. */
class CarCategoryScreen(carContext: CarContext, private val session: CarMainSession, private val category: CommonCategory) : Screen(carContext) {
    private val container = session.container
    private val driveTimes = CarDriveTimes(this, container.carPlanner)
    private var results: CarSearchResults? = null

    init {
        lifecycleScope.launch {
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
