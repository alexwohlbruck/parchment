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

/** Every vehicle running [routeIds] on [feedId]; see the overload by feed. */
@Composable
fun rememberLiveVehicles(feedId: String?, routeIds: List<String>): State<List<TransitVehiclePosition>> =
    rememberLiveVehicles(if (feedId == null || routeIds.isEmpty()) emptyMap() else mapOf(feedId to routeIds))

/**
 * Every vehicle running the routes of each feed in [routesByFeed], polled every 5 s while the screen is started
 * (`transit-route.store.ts`'s poller and `trip-focus.store.ts`'s). A feed's last answer stays through a failed poll.
 */
@Composable
fun rememberLiveVehicles(routesByFeed: Map<String, List<String>>): State<List<TransitVehiclePosition>> {
    val service = LocalAppContainer.current.transitVehiclesService
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    return produceState(emptyList(), routesByFeed) {
        if (routesByFeed.isEmpty()) {
            value = emptyList()
            return@produceState
        }
        val answers = mutableMapOf<String, List<TransitVehiclePosition>>()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                for ((feedId, routeIds) in routesByFeed) {
                    try {
                        answers[feedId] = service.vehiclesOnRoutes(feedId, routeIds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                value = answers.values.flatten()
                delay(VEHICLE_POLL_MS * if (power?.isPowerSaveMode == true) POWER_SAVER_FACTOR else 1)
            }
        }
    }
}
