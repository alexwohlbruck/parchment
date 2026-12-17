package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.lib.car.CarCollection
import app.parchment.lib.car.CarLibrary
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.CarPlacesSection
import app.parchment.lib.car.carFrequents
import app.parchment.lib.car.carPlacesSections
import app.parchment.lib.car.carRecents
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.units.formatDistance
import app.parchment.stores.UnitSystem
import app.parchment.stores.identity.IdentityStatus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The car's root (14h-a): our map with Places beside it, Search in the header. */
class CarHomeScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private val driveTimes = mutableMapOf<String, Double>()

    init {
        session.map.onFollowingChange = { invalidate() }
        lifecycleScope.launch {
            combine(container.bookmarksStore.bookmarks, container.recentsStore.places.entries, container.collectionsStore.collections,
                container.authStore.signedIn, container.identityStore.state) { _, _, _, _, _ -> }.collect { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val t = container.strings
        val frequents = if (library == CarLibrary.Open) carFrequents(container.bookmarksStore.bookmarks.value, t) else emptyList()
        fetchDriveTimes(frequents)
        val collections = container.collectionsStore.collections.value.filter { !it.locked }
            .map { CarCollection(it.id, container.collectionsStore.displayName(it)) }
        val sections = carPlacesSections(library, frequents, carRecents(container.recentsStore.places.entries.value), collections, t)
        val list = ListTemplate.Builder()
            .setHeader(Header.Builder().setTitle(t.t("guidance.car.places")).setStartHeaderAction(Action.APP_ICON)
                .addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_search)).setOnClickListener {
                    screenManager.push(CarSearchScreen(carContext, session, null))
                }.build()).build())
        sections.forEach { section ->
            when (section) {
                is CarPlacesSection.Message -> list.addSectionedList(SectionedItemList.create(
                    ItemList.Builder().addItem(Row.Builder().setTitle(section.text).build()).build(), t.t("guidance.car.places")))
                is CarPlacesSection.Frequents -> list.addSectionedList(SectionedItemList.create(
                    places(section.places) { driveTimes[it.id]?.let { s -> t.t("guidance.car.driveTime", mapOf("duration" to formatDurationLong(s))) } },
                    t.t("layers.savedPlaces.frequents")))
                is CarPlacesSection.Recents -> list.addSectionedList(SectionedItemList.create(places(section.places) { null }, t.t("general.recents")))
                is CarPlacesSection.Collections -> list.addSectionedList(SectionedItemList.create(
                    ItemList.Builder().apply {
                        section.collections.take(limit).forEach { collection ->
                            addItem(Row.Builder().setTitle(collection.name).setBrowsable(true)
                                .setOnClickListener { screenManager.push(CarCollectionScreen(carContext, session, collection)) }.build())
                        }
                    }.build(),
                    t.t("layers.savedPlaces.group")))
            }
        }
        return MapWithContentTemplate.Builder()
            .setContentTemplate(list.build())
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build())
            .build()
    }

    private val library: CarLibrary
        get() = when {
            !container.authStore.signedIn.value -> CarLibrary.SignedOut
            container.identityStore.state.value.status != IdentityStatus.Ready -> CarLibrary.Locked
            else -> CarLibrary.Open
        }

    private val limit get() = carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)

    private fun places(places: List<CarPlace>, detail: (CarPlace) -> String?): ItemList =
        ItemList.Builder().apply {
            places.take(limit).forEach { place -> addItem(placeRow(carContext, session, place, detail(place))) }
        }.build()

    /** Frequents gain "{duration} drive" as each plan comes back, at most one request per row per 5 min. */
    private fun fetchDriveTimes(places: List<CarPlace>) {
        places.filter { it.id !in driveTimes }.forEach { place ->
            lifecycleScope.launch {
                container.carPlanner.driveTime(place)?.let {
                    driveTimes[place.id] = it
                    invalidate()
                }
            }
        }
    }
}

/** A place: the name, its address and straight-line distance; choosing it opens the preview. */
fun placeRow(carContext: CarContext, session: CarMainSession, place: CarPlace, detail: String? = null): Row {
    val container = session.container
    val metric = container.appStore.unitSystem.value == UnitSystem.Metric
    val distance = container.carPlanner.here?.let { formatDistance(distanceMeters(it, place.coordinates), metric) }
    val text = listOfNotNull(detail, place.subtitle, distance).joinToString(" · ")
    return Row.Builder().setTitle(place.title).apply { if (text.isNotEmpty()) addText(text) }
        .setOnClickListener { session.carContext.getCarService(androidx.car.app.ScreenManager::class.java).push(CarPreviewScreen(carContext, session, place)) }
        .build()
}

fun mapActions(carContext: CarContext, session: CarMainSession): ActionStrip =
    mapActions(carContext, session.map.isFollowing, session.map::recenter, session.map::zoom)

/** Pan, zoom in, zoom out, and Recenter when the map isn't following; the map strip takes icons only. */
fun mapActions(context: android.content.Context, following: Boolean, recenter: () -> Unit, zoom: (Double) -> Unit): ActionStrip {
    val strip = ActionStrip.Builder().addAction(Action.PAN)
    if (!following) strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_my_location)).setOnClickListener { recenter() }.build())
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_add)).setOnClickListener { zoom(1.0) }.build())
    strip.addAction(Action.Builder().setIcon(carIcon(context, R.drawable.ic_remove)).setOnClickListener { zoom(-1.0) }.build())
    return strip.build()
}

fun carIcon(context: android.content.Context, drawable: Int): CarIcon = CarIcon.Builder(IconCompat.createWithResource(context, drawable)).build()
