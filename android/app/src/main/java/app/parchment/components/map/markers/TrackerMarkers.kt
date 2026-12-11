package app.parchment.components.map.markers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.layers.TRACKERS_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.vehicles.VehicleStaleness
import app.parchment.lib.vehicles.Vehicles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.UserVehicle
import java.time.Instant
import kotlin.math.roundToInt

private val PLATE = 28.dp

/**
 * The web's tracker-locations-layer.ts as views over the map: a disc plate with the type glyph for each active vehicle
 * with a location, while the Trackers layer is on. Updated in the last 2 h pulses; a week old turns grey.
 */
@Composable
fun TrackerMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val vehicles by container.vehiclesStore.vehicles.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    if (!container.friendsFixture && !library.isLayerVisible(TRACKERS_LAYER)) return
    val reduceMotion = rememberReduceMotion()
    vehicles.filter { it.isActive && it.lastKnownLocation != null }.forEach { vehicle ->
        key(vehicle.id) { TrackerMarker(state, vehicle, tick, reduceMotion) { navigator.navigate(Route.TrackerDetail(vehicle.id)) } }
    }
}

@Composable
private fun TrackerMarker(state: MapCanvasState, vehicle: UserVehicle, now: Long, reduceMotion: Boolean, onTap: () -> Unit) {
    val point = vehicle.lastKnownLocation ?: return
    val density = LocalDensity.current
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val staleness = Vehicles.staleness(vehicle, now)
    val muted = staleness == VehicleStaleness.Stale || staleness == VehicleStaleness.VeryStale
    val plate = if (muted) colors.outline else colors.primary
    val half = with(density) { (PLATE / 2).roundToPx() }
    val status = parseIsoMillis(vehicle.locationUpdatedAt)?.let {
        "${t(if (staleness.isRecent) "general.updated" else "general.lastSeen")} ${formatTimeAgo(Instant.ofEpochMilli(it), translate, Instant.ofEpochMilli(now))}"
    }.orEmpty()
    Box(
        Modifier
            .offset {
                state.cameraMoves
                val screen = state.screenLocation(point) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(screen.first.roundToInt() - half, screen.second.roundToInt() - half)
            }
            .size(PLATE)
            .graphicsLayer { alpha = if (muted) 0.8f else 1f }
            .semantics {
                contentDescription = Vehicles.displayName(vehicle, translate)
                stateDescription = status
            }
            .clickable(role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        if (staleness == VehicleStaleness.Fresh && !reduceMotion) LivePulse(plate, PLATE)
        Box(
            Modifier.size(PLATE).shadow(3.dp, CircleShape).background(plate, CircleShape).border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) { LucideIcon(Vehicles.icon(vehicle.type), 15.dp, tint = if (muted) colors.surface else colors.onPrimary) }
    }
}
