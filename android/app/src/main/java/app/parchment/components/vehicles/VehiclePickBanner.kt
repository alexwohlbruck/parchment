package app.parchment.components.vehicles

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.vehicles.Vehicles

/**
 * `VehicleLocationPickerBanner.vue`: while a vehicle's location is being picked, the next map tap sets it, and a banner
 * at the top of the map says so with Cancel. A failed save keeps the pick open and says why.
 */
@Composable
fun VehiclePickBanner(state: MapCanvasState, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val translate = rememberTranslate()
    val save = rememberPickSaver()
    val pick by container.vehiclesStore.pick.collectAsStateWithLifecycle()
    DisposableEffect(pick) {
        if (pick == null) return@DisposableEffect onDispose {}
        state.onMapTap = { _, point -> save(point) }
        onDispose { state.onMapTap = null }
    }
    val last = remember { arrayOfNulls<String>(1) }
    pick?.let { last[0] = Vehicles.displayName(it.vehicle, translate) }
    AnimatedVisibility(pick != null, modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars), enter = slideInVertically { -it }, exit = slideOutVertically { -it }) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge, shadowElevation = 3.dp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    t("lookout.trackers.pickPrompt", mapOf("name" to last[0].orEmpty())),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                IconButton(onClick = container.vehiclesStore::cancelPick) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.cancel")) }
            }
        }
    }
}
