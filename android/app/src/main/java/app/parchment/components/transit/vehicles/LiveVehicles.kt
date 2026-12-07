package app.parchment.components.transit.vehicles

import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.LocalAppContainer
import app.parchment.services.transit.VEHICLE_POLL_MS
import app.parchment.types.TransitVehiclePosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Battery Saver stands in for the web's power saver at its normal level. */
private const val POWER_SAVER_FACTOR = 3

/**
 * Every vehicle running [routeIds] on [feedId], polled every 5 s while the screen is started (`transit-route.store.ts`'s
 * poller). The last answer stays through a failed poll.
 */
@Composable
fun rememberLiveVehicles(feedId: String?, routeIds: List<String>): State<List<TransitVehiclePosition>> {
    val service = LocalAppContainer.current.transitVehiclesService
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    return produceState(emptyList(), feedId, routeIds) {
        if (feedId == null || routeIds.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    value = service.vehiclesOnRoutes(feedId, routeIds)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                delay(VEHICLE_POLL_MS * if (power?.isPowerSaveMode == true) POWER_SAVER_FACTOR else 1)
            }
        }
    }
}
