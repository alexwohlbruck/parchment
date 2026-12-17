package app.parchment.components.transit.vehicles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.power.pollInterval
import app.parchment.services.transit.VEHICLE_POLL_MS
import app.parchment.types.TransitVehiclePosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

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
    val power = LocalAppContainer.current.powerStore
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
                delay(pollInterval(VEHICLE_POLL_MS, power.saver.value))
            }
        }
    }
}
