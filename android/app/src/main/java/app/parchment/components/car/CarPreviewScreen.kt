package app.parchment.components.car

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.parchment.R
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.CarRouteChoice
import app.parchment.lib.car.carRouteChoices
import app.parchment.lib.car.carRouteLine
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.units.formatDistance
import app.parchment.services.car.CarPlanner
import app.parchment.stores.UnitSystem
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The route preview (14h-a): up to three driving routes from here to [place], the chosen one highlighted on our map,
 * Start in the header. A `MapWithContentTemplate`, as the library's migration guide replaces the route preview template.
 * [startWhenPlanned] starts the fastest at once, for driving directions taken in place of the phone's trip.
 */
class CarPreviewScreen(
    carContext: CarContext,
    private val session: CarMainSession,
    private val place: CarPlace,
    private val startWhenPlanned: Boolean = false,
) : Screen(carContext) {
    private val container = session.container
    private var choices: List<CarRouteChoice>? = null
    private var message: String? = null
    private var selected = 0

    init {
        container.recentsStore.recordEntry(app.parchment.lib.recents.RecentPlaceEntry(
            id = place.id, title = place.title, subtitle = place.subtitle, lat = place.coordinates.lat, lng = place.coordinates.lng,
            icon = place.icon?.icon, iconPack = place.icon?.pack, category = place.icon?.category, at = System.currentTimeMillis(),
        ))
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (!container.guidanceStore.state.value.isActive) session.map.clearPreview()
            }
        })
        lifecycleScope.launch { plan() }
    }

    private suspend fun plan() {
        val t = container.strings
        val trips = try {
            container.carPlanner.plan(place)
        } catch (_: CarPlanner.Offline) {
            message = t.t("guidance.car.preview.offline")
            return invalidate()
        } catch (_: CarPlanner.NoFix) {
            message = t.t("guidance.waitingForLocation")
            invalidate()
            container.carPlanner.location.position.filterNotNull().first()
            message = null
            return plan()
        } catch (_: CarPlanner.NoLocation) {
            message = t.t("guidance.car.permission.location")
            invalidate()
            return session.requestLocation { lifecycleScope.launch { message = null; plan() } }
        } catch (_: Exception) {
            message = t.t("directions.noRoutes")
            return invalidate()
        }
        val found = carRouteChoices(trips, t) { formatDurationLong(it) }
        if (found.isEmpty()) message = t.t("directions.noRoutes") else session.map.showPreview(found.map { carRouteLine(it.trip) }, 0)
        choices = found
        invalidate()
        if (startWhenPlanned) found.firstOrNull()?.let(::start)
    }

    override fun onGetTemplate(): Template {
        val t = container.strings
        val header = Header.Builder().setTitle(carTitle(place.title)).setStartHeaderAction(Action.BACK)
        val list = ListTemplate.Builder()
        val loaded = choices
        when {
            message != null -> list.setSingleList(ItemList.Builder().addItem(Row.Builder().setTitle(message!!).build()).build())
            loaded == null -> list.setLoading(true)
            else -> {
                // A list's floating button can't carry a label, and some hosts drop a header action that has only one.
                header.addEndHeaderAction(Action.Builder().setIcon(carIcon(carContext, R.drawable.ic_navigation, carOnAccent(session))).setTitle(t.t("guidance.start"))
                    .setFlags(Action.FLAG_PRIMARY).setBackgroundColor(carAccent(session))
                    .setOnClickListener { start(loaded[selected]) }.build())
                val metric = container.appStore.unitSystem.value == UnitSystem.Metric
                val items = ItemList.Builder().setOnSelectedListener { index ->
                    selected = index
                    session.map.showPreview(loaded.map { carRouteLine(it.trip) }, index)
                    invalidate()
                }.setSelectedIndex(selected)
                loaded.forEach { choice ->
                    val note = listOfNotNull(formatDistance(choice.trip.totalDistance, metric), choice.via).joinToString(" · ")
                    items.addItem(Row.Builder().setTitle(formatDurationLong(choice.trip.totalDuration)).addText(note)
                        .apply { choice.comparison?.let(::addText) }.build())
                }
                list.setSingleList(items.build())
            }
        }
        list.setHeader(header.build())
        return MapWithContentTemplate.Builder().setContentTemplate(list.build())
            .setMapController(MapController.Builder().setMapActionStrip(mapActions(carContext, session)).build()).build()
    }

    private fun start(choice: CarRouteChoice) {
        session.start(choice.trip) { line -> CarToast.makeText(carContext, line, CarToast.LENGTH_LONG).show() }
    }
}
