package app.parchment.components.guidance

import app.parchment.types.Coordinates
import app.parchment.components.map.markers.NavigationPose
import app.parchment.lib.guidance.PuckState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.map.GuidanceDrawing
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.guidance.drawnPoint
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.VehicleIndicator
import app.parchment.lib.guidance.vehicleChoice
import org.maplibre.android.maps.VehiclePuck
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.getPlaceRoute
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.guidance.transit.stageText
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.stores.directions.DirectionsStore
import app.parchment.types.TripOption
import kotlin.math.floor
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Guidance at app level: the route line and puck on whatever map is showing, the return bar away from `/navigate`
 * (`GuidanceReturnBar`, `BackgroundGuidance`), the notification's way back in, and what an ended session shows.
 */
@Composable
fun GuidanceSession(canvas: MapCanvasState, navigator: AppNavigator) {
    val container = LocalAppContainer.current
    val store = container.guidanceStore
    val state by store.state.collectAsStateWithLifecycle()
    val opens by container.guidanceOpenRequests.collectAsStateWithLifecycle()
    val top = navigator.backStack.last()
    val travelled = state.progress?.puck?.s?.let(::floor) ?: 0.0
    LaunchedEffect(state.route, travelled) {
        val route = state.route
        if (route != null) canvas.guidance = GuidanceDrawing(route, travelled, lineShown = state.roam == null)
        else {
            canvas.showVehiclePuck(null, 0, 0.0, 0.0, 0.0)
            if (top != Route.RoutePreview) canvas.guidance = null
        }
    }
    LaunchedEffect(state.progress, top) {
        if (top == Route.Guidance) return@LaunchedEffect
        val route = state.route ?: return@LaunchedEffect
        val puck = state.progress?.puck ?: return@LaunchedEffect
        val shown = if (puck.snapped) drawnPoint(route, puck.s) else puck.position
        val choice = vehicleChoice(container.navigationPreferencesStore.guidance.value.vehicle, state.travelMode)
        drawGuidancePuck(canvas, choice, puck, shown, container.facingService.sample()?.bearing, canvas.deckLiftAt(puck.s))
    }
    LaunchedEffect(opens) { if (opens > 0 && store.state.value.isActive && navigator.current != Route.Guidance) navigator.navigate(Route.Guidance) }
    val stoppedForOther by container.carStoppedForOther.collectAsStateWithLifecycle()
    LaunchedEffect(stoppedForOther) {
        if (!stoppedForOther) return@LaunchedEffect
        container.carStoppedForOther.value = false
        container.historyStore.show(container.strings.t("guidance.car.stoppedForOther"))
    }
    LaunchedEffect(store) {
        store.ended.collect { ended ->
            val id = ((ended.destination?.get("place") as? JsonObject)?.get("id") as? JsonPrimitive)?.content
            when {
                ended.arrived && id != null -> navigator.show(getPlaceRoute(id))
                ended.trip != null -> returnToTrip(navigator, ended.trip, container.directionsStore)
            }
        }
    }
}

/** Opens [route] in guidance's place, or over whatever is open when guidance ended elsewhere. */
private fun AppNavigator.show(route: Route) = if (current == Route.Guidance) replace(route) else navigate(route)

/** Back to the trip guidance was started from, or the trip opened afresh when it isn't in the history. */
private fun returnToTrip(navigator: AppNavigator, trip: TripOption, directions: DirectionsStore) {
    val index = navigator.backStack.indexOfLast { it is Route.Trip }
    if (index >= 0) {
        repeat(navigator.backStack.lastIndex - index) { navigator.back() }
        return
    }
    directions.showOpenedTrip(trip)
    navigator.show(Route.Trip(trip.id))
}

/**
 * Draws the traveller turned to [facing]: the chosen 3D vehicle where one applies (`useGuidanceVehicle`), else the
 * navigation disc, which shows a dot while the facing is unknown.
 */
fun drawGuidancePuck(canvas: MapCanvasState, choice: VehicleChoice, puck: PuckState, at: Coordinates, facing: Double?, lift: Double) {
    val model = VEHICLE_MODELS[choice.indicator]
    val color = android.graphics.Color.parseColor(choice.color)
    canvas.showVehiclePuck(model, color, at.lat, at.lng, facing ?: puck.bearing, lift)
    canvas.showGuidancePuck?.invoke(if (model == null) NavigationPose(at, facing, color, choice.color, puck.estimated, lift) else null)
}

private val VEHICLE_MODELS = mapOf(
    VehicleIndicator.Hatchback to VehiclePuck.MODEL_HATCHBACK,
    VehicleIndicator.Suv to VehiclePuck.MODEL_SUV,
    VehicleIndicator.Pickup to VehiclePuck.MODEL_PICKUP,
    VehicleIndicator.Bike to VehiclePuck.MODEL_BIKE,
)

/** The return bar's height and the gaps above and below it, which the map screen's sheets and controls stay under. */
val RETURN_BAR_INSET = 72.dp

/** Whether guidance runs while another screen shows, so the return bar is up. */
@Composable
fun returnBarShown(navigator: AppNavigator): Boolean {
    val state by LocalAppContainer.current.guidanceStore.state.collectAsStateWithLifecycle()
    val top = navigator.backStack.last()
    return state.isActive && top != Route.Guidance && top != Route.RoutePreview
}

/** A capsule under the status bar while guidance runs elsewhere: the next turn or the status, and a way back. */
@Composable
fun GuidanceReturnBar(navigator: AppNavigator, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val state by container.guidanceStore.state.collectAsStateWithLifecycle()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val t = rememberTranslate()
    if (!returnBarShown(navigator)) return
    val content = bannerContent(state, units == UnitSystem.Metric, t)
    val stage = state.transit
    val ride = stage?.let { state.segments.getOrNull(it.segmentIndex) }
    val stageText = stage?.let { stageText(it, System.currentTimeMillis().toDouble(), DateFormat.is24HourFormat(LocalContext.current), t) }
    val label = t("guidance.resume")
    val roam = state.roam
    Surface(
        modifier.fillMaxWidth().height(56.dp).clickable { navigator.navigate(Route.Guidance) }.semantics { contentDescription = label },
        shape = MaterialTheme.shapes.extraLarge,
        color = guidanceBannerColors().first,
        contentColor = guidanceBannerColors().second,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                stageText != null -> {
                    ride?.lineName?.let { RouteBullet(it, ride.lineColor, ride.lineTextColor) }
                    Text(stageText.headline, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                roam != null -> Text(t("guidance.free.title.${roam.mode.id}"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                content is BannerContent.Maneuver -> {
                    ManeuverIcon(content.kind, Modifier.size(28.dp), exit = content.exit)
                    Text("${content.value} ${content.unit}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(content.road, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
                content is BannerContent.Headline -> Text(content.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
                content is BannerContent.TurnAround -> Text(t("guidance.banner.turnAround"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                else -> Text(t("guidance.waitingForLocation"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
        }
    }
}
