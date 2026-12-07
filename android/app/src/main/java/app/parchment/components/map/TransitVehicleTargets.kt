package app.parchment.components.map

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.parseIsoMillis
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.types.TransitVehiclePosition
import java.time.Instant
import kotlin.math.roundToInt

private val TARGET = 32.dp

/**
 * TalkBack targets over the map's vehicle badges, which as symbols have no semantics of their own: each reads
 * "{short name} · {mode}, Updated {ago}" and selects like a tap where the badge does.
 */
@Composable
fun TransitVehicleTargets(state: MapCanvasState) {
    if (!rememberTouchExploration()) return
    val drawing = state.transitVehicles ?: return
    val t = rememberTranslate()
    state.cameraMoves
    val half = with(LocalDensity.current) { (TARGET / 2).roundToPx() }
    drawing.vehicles.forEach { vehicle ->
        val (x, y) = state.screenLocation(vehicle.position) ?: return@forEach
        val label = vehicleLabel(vehicle, t)
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt() - half, y.roundToInt() - half) }
                .size(TARGET)
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    selected = vehicle.vehicleId == drawing.selected
                    drawing.onTap?.let { tap -> onClick { tap(vehicle.vehicleId); true } }
                },
        )
    }
}

internal fun vehicleLabel(vehicle: TransitVehiclePosition, t: Translate, now: Instant = Instant.now()): String {
    val mode = t.plural("place.transit.vehicleType.${getRouteTypeKey(vehicle.routeType?.let(RouteTypeValue::Gtfs))}", 1)
    val name = listOfNotNull(vehicle.routeShortName?.ifEmpty { null }, mode).joinToString(" · ")
    val updated = parseIsoMillis(vehicle.timestamp)?.let { t("place.transit.updatedAgo", mapOf("ago" to formatTimeAgo(Instant.ofEpochMilli(it), t, now))) }
    return listOfNotNull(name, updated).joinToString(", ")
}

@Composable
private fun rememberTouchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService<AccessibilityManager>() ?: return false
    var enabled by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return enabled
}
