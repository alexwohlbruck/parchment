package app.parchment.components.map.markers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.t
import app.parchment.lib.devices.DeviceMarker
import app.parchment.lib.devices.Devices
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.layers.FRIENDS_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import java.time.Instant
import kotlin.math.roundToInt

private val PLATE = 28.dp

/**
 * The web's device-locations-layer.ts as views over the map: the user's other devices as disc plates with the device
 * glyph, with the Friends layer, while the Devices tab is open, or for the device whose page is open.
 */
@Composable
fun DeviceMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val store = container.devicesStore
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val devices by store.devices.collectAsStateWithLifecycle()
    val listOpen by store.listOpen.collectAsStateWithLifecycle()
    val openDeviceId by store.openDeviceId.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val canRead = remember(permissions) { container.canReadSocial() }
    val friendsShown = (container.friendsFixture || library.isLayerVisible(FRIENDS_LAYER)) && canRead
    Devices.markers(devices, listOpen || friendsShown, openDeviceId).forEach { marker ->
        key(marker.id) { DeviceMarker(state, marker, Devices.isFresh(marker.updatedAt, tick), tick) { navigator.navigate(Route.DeviceDetail(marker.id)) } }
    }
}

/** `DeviceMarker.vue`: the primary-colour disc with the device glyph and no pulse; the outline colour at 80 % once stale. */
@Composable
private fun DeviceMarker(state: MapCanvasState, marker: DeviceMarker, fresh: Boolean, now: Long, onTap: () -> Unit) {
    val density = LocalDensity.current
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val plate = if (fresh) colors.primary else colors.outline
    val half = with(density) { (PLATE / 2).roundToPx() }
    val name = marker.name ?: t(if (marker.isTablet) "friends.devices.kind.tabletTitle" else "friends.devices.kind.phoneTitle")
    val status = "${t(if (fresh) "general.updated" else "general.lastSeen")} ${formatTimeAgo(Instant.ofEpochMilli(marker.updatedAt), translate, Instant.ofEpochMilli(now))}"
    Box(
        Modifier
            .offset {
                state.cameraMoves
                val screen = state.screenLocation(marker.coordinates) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(screen.first.roundToInt() - half, screen.second.roundToInt() - half)
            }
            .size(PLATE)
            .graphicsLayer { alpha = if (fresh) 1f else 0.8f }
            .shadow(3.dp, CircleShape)
            .background(plate, CircleShape)
            .border(2.dp, Color.White, CircleShape)
            .semantics {
                contentDescription = name
                stateDescription = status
            }
            .clickable(role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (marker.isTablet) R.drawable.ic_tablet_android else R.drawable.ic_smartphone),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = if (fresh) colors.onPrimary else colors.surface,
        )
    }
}
