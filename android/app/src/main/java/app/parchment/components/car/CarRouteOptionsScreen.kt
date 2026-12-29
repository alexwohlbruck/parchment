package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.components.guidance.RouteChoices
import app.parchment.components.guidance.candidates
import app.parchment.lib.car.CAR_CATEGORIES
import app.parchment.lib.car.carPlace
import app.parchment.lib.directions.RoutingWeights
import app.parchment.lib.directions.WeightPreference
import app.parchment.lib.directions.fieldLabel
import app.parchment.lib.guidance.AddedStop
import app.parchment.lib.guidance.aheadDetail
import app.parchment.lib.guidance.routeAhead
import app.parchment.lib.guidance.routeChoiceHeadline
import app.parchment.lib.place.CommonCategory
import app.parchment.lib.search.getSearchResultName
import app.parchment.lib.time.formatDurationLong
import app.parchment.services.guidance.AheadResult
import app.parchment.stores.UnitSystem
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive

private const val DRIVING = "driving"

/** A list over the map that keeps the map's buttons, as every screen pushed during guidance does. */
private fun overMap(session: CarMainSession, list: ListTemplate): Template =
    MapWithContentTemplate.Builder().setContentTemplate(list)
        .setMapController(MapController.Builder().setMapActionStrip(mapActions(session.carContext, session)).build()).build()

private fun header(title: String) = Header.Builder().setStartHeaderAction(Action.BACK).setTitle(title).build()

private fun CarContext.listLimit() = getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)

/**
 * Route options while guiding (14h-b): what the drive avoids, other routes, searching along the route, and the
 * overview. Avoid writes the phone's driving preferences and replans from here at once.
 */
class CarRouteOptionsScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private val t = container.strings

    override fun onGetTemplate(): Template {
        val routing = container.navigationPreferencesStore.routing.value.merged(DRIVING)
        val items = ItemList.Builder()
        AVOIDS.forEach { (weight, label) -> items.addItem(avoidRow(weight, label, weight.isChecked(routing))) }
        items.addItem(Row.Builder().setTitle(t.t("guidance.alternatives.title")).setImage(carIcon(carContext, R.drawable.ic_route)).setBrowsable(true)
            .setOnClickListener { screenManager.push(CarRouteChoicesScreen(carContext, session)) }.build())
        items.addItem(Row.Builder().setTitle(t.t("guidance.ahead.title")).setImage(carIcon(carContext, R.drawable.ic_search)).setBrowsable(true)
            .setOnClickListener { screenManager.push(CarAlongRouteScreen(carContext, session)) }.build())
        items.addItem(Row.Builder().setTitle(t.t("guidance.car.overview")).setImage(carIcon(carContext, R.drawable.ic_map)).setOnClickListener {
            session.map.showOverview()
            screenManager.pop()
        }.build())
        return overMap(session, ListTemplate.Builder().setHeader(header(t.t("guidance.car.routeOptions"))).setSingleList(items.build()).build())
    }

    private fun avoidRow(weight: WeightPreference, label: String, checked: Boolean) =
        Row.Builder().setTitle(t.t(fieldLabel(label))).setToggle(Toggle.Builder { on ->
            container.navigationPreferencesStore.setRouting(DRIVING, weight.key, JsonPrimitive(weight.flag(on)))
            container.guidanceStore.replan()
            invalidate()
        }.setChecked(checked).build()).build()

    private companion object {
        val AVOIDS = listOf(RoutingWeights.highways to "avoidHighways", RoutingWeights.tolls to "avoidTolls", RoutingWeights.ferries to "avoidFerries")
    }
}

/** The other ways to finish the drive from here, each against the one followed; choosing one switches to it. */
class CarRouteChoicesScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    private val container = session.container
    private var choices: RouteChoices? = null
    private var loaded = false

    init {
        lifecycleScope.launch {
            choices = candidates(container.guidanceStore, container.rerouteService, gated = false)
            loaded = true
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val t = container.strings
        val list = ListTemplate.Builder().setHeader(header(t.t("guidance.alternatives.title")))
        val found = choices
        when {
            !loaded -> list.setLoading(true)
            found == null || found.candidates.isEmpty() -> list.setSingleList(ItemList.Builder().setNoItemsMessage(t.t("guidance.alternatives.empty")).build())
            else -> {
                val baseline = found.current?.metrics?.duration ?: found.remaining
                list.setSingleList(ItemList.Builder().apply {
                    found.candidates.take(carContext.listLimit()).forEach { candidate ->
                        val current = candidate === found.current
                        val metrics = candidate.metrics
                        val detail = listOfNotNull(formatDurationLong(metrics.duration), metrics.via?.let { t.t("guidance.alternatives.via", mapOf("street" to it)) })
                        addItem(Row.Builder().setTitle(routeChoiceHeadline(metrics.duration, baseline, current, t)).addText(detail.joinToString(" · "))
                            .setOnClickListener {
                                if (!current) container.guidanceStore.takeAlternative(found.segmentIndex, candidate.route)
                                screenManager.popTo(CarNavigationScreen.MARKER)
                            }.build())
                    }
                }.build())
            }
        }
        return overMap(session, list.build())
    }
}

/** The categories to look for along the route, the phone's driving shortcuts. */
class CarAlongRouteScreen(carContext: CarContext, private val session: CarMainSession) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val t = session.container.strings
        val items = ItemList.Builder()
        CAR_CATEGORIES.forEach { category ->
            items.addItem(Row.Builder().setTitle(t.t(category.labelKey)).setImage(carCategoryIcon(carContext, category)).setBrowsable(true)
                .setOnClickListener { screenManager.push(CarAlongRouteResultsScreen(carContext, session, category)) }.build())
        }
        return overMap(session, ListTemplate.Builder().setHeader(header(t.t("guidance.ahead.title"))).setSingleList(items.build()).build())
    }
}

/** Places of one category ahead, with how far along and the detour; choosing one adds it as the next stop. */
class CarAlongRouteResultsScreen(carContext: CarContext, private val session: CarMainSession, private val category: CommonCategory) : Screen(carContext) {
    private val container = session.container
    private val t = container.strings
    private var results: List<AheadResult>? = null
    private var failed = false
    private var adding = false

    init {
        lifecycleScope.launch {
            val state = container.guidanceStore.state.value
            val route = state.route
            results = try {
                if (route == null) emptyList()
                else container.routeSearchService.aheadOrNear(routeAhead(route, state.progress?.puck?.s ?: 0.0), DRIVING, category.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
                emptyList()
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val list = ListTemplate.Builder().setHeader(header(t.t(category.labelKey)))
        val found = results
        val metric = container.appStore.unitSystem.value == UnitSystem.Metric
        when {
            found == null || adding -> list.setLoading(true)
            found.isEmpty() -> list.setSingleList(ItemList.Builder()
                .setNoItemsMessage(t.t(if (failed) "guidance.ahead.failed" else "guidance.ahead.empty")).build())
            else -> list.setSingleList(ItemList.Builder().apply {
                found.take(carContext.listLimit()).forEach { result ->
                    addItem(Row.Builder().setTitle(carTitle(getSearchResultName(result.place)))
                        .setImage(session.placeIcons.icon(carPlace(result.place)?.icon, carContext.isDarkMode))
                        .addText(aheadDetail(result.alongDistance, result.detourSeconds, metric, t))
                        .setOnClickListener { add(result) }.build())
                }
            }.build())
        }
        return overMap(session, list.build())
    }

    private fun add(result: AheadResult) {
        val location = result.place.geometry?.value?.center ?: return
        adding = true
        invalidate()
        lifecycleScope.launch {
            val added = container.guidanceStore.stops.addStop(AddedStop(getSearchResultName(result.place), location))
            adding = false
            if (added) screenManager.popTo(CarNavigationScreen.MARKER)
            else {
                CarToast.makeText(carContext, t.t("guidance.ahead.addFailed"), CarToast.LENGTH_LONG).show()
                invalidate()
            }
        }
    }
}

/** The driver chooses a mapped destination before the active route changes. */
class CarParkingScreen(
    carContext: CarContext,
    private val session: CarMainSession,
    private val parking: app.parchment.components.guidance.panels.ParkingSearch,
    private val destination: app.parchment.lib.guidance.ParkingDestination,
) : Screen(carContext) {
    private val t = session.container.strings

    override fun onGetTemplate(): Template {
        val list = ListTemplate.Builder().setHeader(header(t.t("guidance.menu.parking")))
        val rows = ItemList.Builder()
        for (option in parking.options.take(carContext.listLimit())) {
            val name = app.parchment.lib.guidance.parkingTitle(option, t)
            val minutes = app.parchment.lib.guidance.parkingWalkMinutes(option)
            val detail = listOfNotNull(app.parchment.lib.guidance.parkingDetail(option, t),
                t.t("guidance.pick.minutes", mapOf("n" to minutes.toString()))).joinToString(" · ")
            rows.addItem(Row.Builder().setTitle(carTitle(name)).addText(detail).setOnClickListener {
                val now = session.container.guidanceStore.state.value
                if (parking.parking != null) return@setOnClickListener
                if (!parking.offered(now) || app.parchment.components.guidance.panels.rideParkingDestination(now) != destination) {
                    screenManager.pop()
                    return@setOnClickListener
                }
                lifecycleScope.launch {
                    if (parking.park(option, name, destination)) screenManager.pop()
                    else CarToast.makeText(carContext, t.t("guidance.parking.failed"), CarToast.LENGTH_LONG).show()
                }
            }.build())
        }
        return overMap(session, list.setSingleList(rows.build()).build())
    }
}
