package app.parchment.components.car

import androidx.car.app.Screen
import androidx.lifecycle.lifecycleScope
import app.parchment.lib.car.CarPlace
import app.parchment.lib.time.formatDurationLong
import app.parchment.services.car.CarPlanner
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** The drive's duration for a screen's rows, each filled in as its plan comes back; the planner caches them for 5 min. */
class CarDriveTimes(private val screen: Screen, private val planner: CarPlanner) {
    // Leave network slots free for typing and live navigation across car screens.
    private companion object { val estimates = Semaphore(2) }
    private val seconds = mutableMapOf<String, Double>()
    private val asked = mutableSetOf<String>()

    fun detail(place: CarPlace): String? =
        seconds[place.id]?.let(::formatDurationLong)

    fun fetch(places: List<CarPlace>) {
        places.filter { asked.add(it.id) }.forEach { place ->
            screen.lifecycleScope.launch {
                val drive = estimates.withPermit { planner.driveTime(place) }
                if (drive == null) asked.remove(place.id) else {
                    seconds[place.id] = drive
                    screen.invalidate()
                }
            }
        }
    }
}
