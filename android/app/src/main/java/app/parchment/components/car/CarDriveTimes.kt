package app.parchment.components.car

import androidx.car.app.Screen
import androidx.lifecycle.lifecycleScope
import app.parchment.lib.car.CarPlace
import app.parchment.lib.i18n.Translate
import app.parchment.lib.time.formatDurationLong
import app.parchment.services.car.CarPlanner
import kotlinx.coroutines.launch

/** "{duration} drive" for a screen's rows, each filled in as its plan comes back; the planner caches them for 5 min. */
class CarDriveTimes(private val screen: Screen, private val planner: CarPlanner, private val t: Translate) {
    private val seconds = mutableMapOf<String, Double>()
    private val asked = mutableSetOf<String>()

    fun detail(place: CarPlace): String? =
        seconds[place.id]?.let { t("guidance.car.driveTime", mapOf("duration" to formatDurationLong(it))) }

    fun fetch(places: List<CarPlace>) {
        places.filter { asked.add(it.id) }.forEach { place ->
            screen.lifecycleScope.launch {
                planner.driveTime(place)?.let {
                    seconds[place.id] = it
                    screen.invalidate()
                }
            }
        }
    }
}
