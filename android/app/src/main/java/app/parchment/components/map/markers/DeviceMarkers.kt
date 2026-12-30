package app.parchment.components.map.markers

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.devices.Devices
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.layers.FRIENDS_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import java.time.Instant

/**
 * The web's device-locations-layer.ts: the user's other devices as disc plates with the device glyph, with the Friends
 * layer, while the Devices tab is open, or for the device whose page is open. Stale ones turn the outline colour at 80 %.
 */
@Composable
fun DeviceMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val store = container.devicesStore
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val devices by store.devices.collectAsStateWithLifecycle()
    val listOpen by store.listOpen.collectAsStateWithLifecycle()
    val openDeviceId by store.openDeviceId.collectAsStateWithLifecycle()
    val now by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val canRead = remember(permissions) { container.canReadSocial() }
    val friendsShown = (container.friendsFixture || library.isLayerVisible(FRIENDS_LAYER)) && canRead
    val marks = Devices.markers(devices, listOpen || friendsShown, openDeviceId).map { marker ->
        val fresh = Devices.isFresh(marker.updatedAt, now)
        val ago = formatTimeAgo(Instant.ofEpochMilli(marker.updatedAt), translate, Instant.ofEpochMilli(now))
        LiveMark(
            id = marker.id,
            at = marker.coordinates,
            plate = LivePlate.Disc(
                size = 28f,
                fill = (if (fresh) colors.primary else colors.outline).toArgb(),
                ink = (if (fresh) colors.onPrimary else colors.surface).toArgb(),
                ring = Color.White.toArgb(),
                ringWidth = 2f,
                glyph = LiveGlyph.Drawable(if (marker.isTablet) R.drawable.ic_tablet_android else R.drawable.ic_smartphone),
                glyphSize = 15f,
            ),
            label = marker.name ?: translate(if (marker.isTablet) "friends.devices.kind.tabletTitle" else "friends.devices.kind.phoneTitle"),
            status = "${translate(if (fresh) "general.updated" else "general.lastSeen")} $ago",
            opacity = if (fresh) 1f else 0.8f,
        )
    }
    LiveMarks(state, LiveFamily.Devices, marks) { navigator.navigate(Route.DeviceDetail(it)) }
}
