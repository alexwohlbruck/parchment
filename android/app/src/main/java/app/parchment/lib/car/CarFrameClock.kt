package app.parchment.lib.car

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/** Only the display loop waits here. Guidance and location run independently of both car displays. */
internal class CarFrameClock {
    private val running = MutableStateFlow(false)
    val visible get() = running.value
    var fps = CLUSTER_FPS

    fun update(started: Boolean, hasSurface: Boolean) {
        running.value = started && hasSurface
    }

    /** A resumed display starts its spring clock over instead of integrating the time spent hidden. */
    suspend fun awaitFrame(): Boolean {
        if (visible) delay(1000L / fps)
        if (visible) return false
        running.first { it }
        return true
    }
}
