package app.parchment.components.car

import android.annotation.SuppressLint
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.lib.car.CAR_CATEGORIES
import app.parchment.lib.car.CarCollection
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.CarPlacesSection
import app.parchment.lib.car.carCategoryDrawable
import app.parchment.lib.car.carFrequents
import app.parchment.lib.car.carPlacesSections
import app.parchment.lib.car.carRecents
import app.parchment.lib.place.CommonCategory
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Search opened from the map (14h-a), as one card over it: Home and Work with drive times, the categories a driver
 * reaches for, then recents and saved collections. Back collapses it to the map; the header's search button types.
 */
class CarSuggestionsScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private val t = container.strings
    private val driveTimes = CarDriveTimes(this, container.carPlanner)

    init {
        lifecycleScope.launch {
            combine(container.bookmarksStore.bookmarks, container.recentsStore.places.entries, container.collectionsStore.collections,
                container.authStore.signedIn, container.identityStore.state) { _, _, _, _, _ -> }.collect { invalidate() }
        }
        lifecycleScope.launch {
            container.carPlanner.location.position.map { it != null }.distinctUntilChanged().collect { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val open = libraryOpen
        val frequents = if (open) carFrequents(container.bookmarksStore.bookmarks.value, t) else emptyList()
        val recents = carRecents(container.recentsStore.places.entries.value)
        driveTimes.fetch(frequents + recents.take(limit))
        val collections = container.collectionsStore.collections.value.filter { !it.locked }
            .map { CarCollection(it.id, container.collectionsStore.displayName(it)) }
        val sections = carPlacesSections(open, frequents, recents, collections)
        val header = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(t.t("general.search"))
            .addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_history))
                .setOnClickListener {
                    screenManager.push(CarHistoryScreen(carContext, session))
                }.build())
            .addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_search)).setOnClickListener {
                screenManager.push(CarSearchScreen(carContext, session, null))
            }.build()).build()
        val items = ItemList.Builder()
        val first = sections.firstOrNull() as? CarPlacesSection.Frequents
        first?.let { rows(it).forEach(items::addItem) }
        CAR_CATEGORIES.forEach { category ->
            items.addItem(Row.Builder().setTitle(t.t(category.labelKey)).setImage(carCategoryIcon(carContext, category)).setBrowsable(true)
                .setOnClickListener { screenManager.push(CarCategoryScreen(carContext, session, category)) }.build())
        }
        sections.filter { it !== first }.forEach { section -> rows(section).forEach(items::addItem) }
        return MapWithContentTemplate.Builder().setContentTemplate(ListTemplate.Builder().setHeader(header).setSingleList(items.build()).build())
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }

    private fun rows(section: CarPlacesSection): List<Row> = when (section) {
        is CarPlacesSection.Frequents -> places(section.places) { placeRow(carContext, session, it, driveTimes.detail(it), carIcon(carContext, frequentIcon(it.frequentType), carAccent(session))) }
        is CarPlacesSection.Recents -> places(section.places) { placeRow(carContext, session, it, driveTimes.detail(it)) }
        is CarPlacesSection.Collections -> section.collections.take(limit).map { collection ->
            Row.Builder().setTitle(collection.name).setImage(carIcon(carContext, R.drawable.ic_bookmark)).setBrowsable(true)
                .setOnClickListener { screenManager.push(CarCollectionScreen(carContext, session, collection)) }.build()
        }
    }

    private fun places(places: List<CarPlace>, row: (CarPlace) -> Row): List<Row> = places.take(limit).map(row)

    /** Open whenever the device holds the library's seed, as the phone reads it; nothing to nag about otherwise. */
    private val libraryOpen: Boolean
        get() = container.authStore.signedIn.value && container.identityStore.seedForReading() != null

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
}

/** A category's icon, tinted to the host's text colour. */
@SuppressLint("DiscouragedApi")
fun carCategoryIcon(context: android.content.Context, category: CommonCategory): CarIcon {
    fun id(name: String) = context.resources.getIdentifier(name, "drawable", context.packageName)
    return carIcon(context, id(carCategoryDrawable(category) { id(it) != 0 }))
}
