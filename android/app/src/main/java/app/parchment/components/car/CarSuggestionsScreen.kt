package app.parchment.components.car

import android.annotation.SuppressLint
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridSection
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.RowSection
import androidx.car.app.model.Section
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.SectionedItemTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.versioning.CarAppApiLevels
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.lib.car.CarCollection
import app.parchment.lib.car.CarLibrary
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.CarPlacesSection
import app.parchment.lib.car.carCategoryDrawable
import app.parchment.lib.car.carFrequents
import app.parchment.lib.car.carPlacesSections
import app.parchment.lib.car.carRecents
import app.parchment.lib.guidance.AlongRouteCategory
import app.parchment.stores.identity.IdentityStatus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Search opened from the map (14h-a): Home and Work with drive times, categories, recents and saved places, over the
 * map. Back collapses it to the map; the header's search button opens the keyboard.
 */
class CarSuggestionsScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private val t = container.strings
    private val driveTimes = CarDriveTimes(this, container.carPlanner, t)
    private var categories: List<AlongRouteCategory> = emptyList()

    init {
        lifecycleScope.launch {
            combine(container.bookmarksStore.bookmarks, container.recentsStore.places.entries, container.collectionsStore.collections,
                container.authStore.signedIn, container.identityStore.state) { _, _, _, _, _ -> }.collect { invalidate() }
        }
        lifecycleScope.launch {
            container.carPlanner.location.position.map { it != null }.distinctUntilChanged().collect { invalidate() }
        }
        lifecycleScope.launch {
            categories = container.carPlanner.categories()
            if (categories.isNotEmpty()) invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val frequents = if (library == CarLibrary.Open) carFrequents(container.bookmarksStore.bookmarks.value, t) else emptyList()
        driveTimes.fetch(frequents)
        val collections = container.collectionsStore.collections.value.filter { !it.locked }
            .map { CarCollection(it.id, container.collectionsStore.displayName(it)) }
        val sections = carPlacesSections(library, frequents, carRecents(container.recentsStore.places.entries.value), collections, t)
        val header = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(t.t("general.search"))
            .addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_search)).setOnClickListener {
                screenManager.push(CarSearchScreen(carContext, session, null))
            }.build()).build()
        val content = if (carContext.carAppApiLevel >= CarAppApiLevels.LEVEL_8) sectioned(header, sections) else list(header, sections)
        return MapWithContentTemplate.Builder().setContentTemplate(content)
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }

    /** Car API 8: the categories as a grid of tiles under Home and Work, as Google Maps shows its chips. */
    private fun sectioned(header: Header, sections: List<CarPlacesSection>): Template {
        val all = sections.map<CarPlacesSection, Section<*>> { section ->
            RowSection.Builder().apply {
                if (section !is CarPlacesSection.Message) setTitle(sectionTitle(section))
                rows(section).forEach(::addItem)
            }.build()
        }.toMutableList()
        if (categories.isNotEmpty()) {
            all.add(categoriesAt(sections), GridSection.Builder().setItemSize(GridSection.ITEM_SIZE_SMALL).apply {
                categories.forEach { category ->
                    addItem(GridItem.Builder().setTitle(category.shortName).setImage(carCategoryIcon(carContext, category), GridItem.IMAGE_TYPE_ICON)
                        .setOnClickListener { openCategory(category) }.build())
                }
            }.build())
        }
        return SectionedItemTemplate.Builder().setHeader(header).setSections(all).build()
    }

    /** Car API 7: the categories as a Nearby list in the same place. */
    private fun list(header: Header, sections: List<CarPlacesSection>): Template {
        val all = sections.map { SectionedItemList.create(ItemList.Builder().apply { rows(it).forEach(::addItem) }.build(), sectionTitle(it)) }.toMutableList()
        if (categories.isNotEmpty()) {
            all.add(categoriesAt(sections), SectionedItemList.create(ItemList.Builder().apply {
                categories.forEach { category ->
                    addItem(Row.Builder().setTitle(category.name).setImage(carCategoryIcon(carContext, category)).setBrowsable(true)
                        .setOnClickListener { openCategory(category) }.build())
                }
            }.build(), t.t("guidance.car.nearby")))
        }
        return ListTemplate.Builder().setHeader(header).apply { all.forEach(::addSectionedList) }.build()
    }

    private fun categoriesAt(sections: List<CarPlacesSection>) = if (sections.firstOrNull() is CarPlacesSection.Frequents) 1 else 0

    private fun openCategory(category: AlongRouteCategory) = screenManager.push(CarCategoryScreen(carContext, session, category))

    private fun sectionTitle(section: CarPlacesSection): String = when (section) {
        is CarPlacesSection.Frequents -> t.t("layers.savedPlaces.frequents")
        is CarPlacesSection.Recents -> t.t("general.recents")
        is CarPlacesSection.Collections, is CarPlacesSection.Message -> t.t("layers.savedPlaces.group")
    }

    private fun rows(section: CarPlacesSection): List<Row> = when (section) {
        is CarPlacesSection.Message -> listOf(Row.Builder().setTitle(section.text).build())
        is CarPlacesSection.Frequents -> places(section.places) { placeRow(carContext, session, it, driveTimes.detail(it), frequentIcon(it.frequentType)) }
        is CarPlacesSection.Recents -> places(section.places) { placeRow(carContext, session, it, icon = R.drawable.ic_history) }
        is CarPlacesSection.Collections -> section.collections.take(limit).map { collection ->
            Row.Builder().setTitle(collection.name).setImage(carIcon(carContext, R.drawable.ic_bookmark, tinted = true)).setBrowsable(true)
                .setOnClickListener { screenManager.push(CarCollectionScreen(carContext, session, collection)) }.build()
        }
    }

    private fun places(places: List<CarPlace>, row: (CarPlace) -> Row): List<Row> = places.take(limit).map(row)

    private val library: CarLibrary
        get() = when {
            !container.authStore.signedIn.value -> CarLibrary.SignedOut
            container.identityStore.state.value.status != IdentityStatus.Ready -> CarLibrary.Locked
            else -> CarLibrary.Open
        }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
}

/** A category's icon, tinted to the host's text colour. */
@SuppressLint("DiscouragedApi")
fun carCategoryIcon(context: android.content.Context, category: AlongRouteCategory): CarIcon {
    fun id(name: String) = context.resources.getIdentifier(name, "drawable", context.packageName)
    return carIcon(context, id(carCategoryDrawable(category) { id(it) != 0 }), tinted = true)
}
