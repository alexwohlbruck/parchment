package app.parchment.components.map.markers

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.layers.TRACKERS_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.vehicles.VehicleStaleness
import app.parchment.lib.vehicles.Vehicles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import java.time.Instant

/**
 * The web's tracker-locations-layer.ts: a disc plate with the type glyph for each active vehicle with a location, while
 * the Trackers layer is on. Updated in the last 2 h pulses; a week old turns grey.
 */
@Composable
fun TrackerMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val vehicles by container.vehiclesStore.vehicles.collectAsStateWithLifecycle()
    val now by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    if (!container.friendsFixture && !library.isLayerVisible(TRACKERS_LAYER)) return
    val located = vehicles.filter { it.isActive && it.lastKnownLocation != null }
    val marks = located.map { vehicle ->
        val staleness = Vehicles.staleness(vehicle, now)
        val muted = staleness == VehicleStaleness.Stale || staleness == VehicleStaleness.VeryStale
        val fill = (if (muted) colors.outline else colors.primary).toArgb()
        val status = parseIsoMillis(vehicle.locationUpdatedAt)?.let {
            "${translate(if (staleness.isRecent) "general.updated" else "general.lastSeen")} ${formatTimeAgo(Instant.ofEpochMilli(it), translate, Instant.ofEpochMilli(now))}"
        }
        LiveMark(
            id = vehicle.id,
            at = checkNotNull(vehicle.lastKnownLocation),
            plate = LivePlate.Disc(
                size = 28f,
                fill = fill,
                ink = (if (muted) colors.surface else colors.onPrimary).toArgb(),
                ring = Color.White.toArgb(),
                ringWidth = 2f,
                glyph = LiveGlyph.Lucide(Vehicles.icon(vehicle.type)),
                glyphSize = 15f,
            ),
            label = Vehicles.displayName(vehicle, translate),
            status = status,
            opacity = if (muted) 0.8f else 1f,
            pulse = fill.takeIf { staleness == VehicleStaleness.Fresh },
        )
    }
    val pulseKey = located.filter { Vehicles.staleness(it, now) == VehicleStaleness.Fresh }.maxOfOrNull { it.locationUpdatedAt.orEmpty() }
    LiveMarks(state, LiveFamily.Trackers, marks, pulseKey) { navigator.navigate(Route.TrackerDetail(it)) }
}
