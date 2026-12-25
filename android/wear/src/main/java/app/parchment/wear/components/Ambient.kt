package app.parchment.wear.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.wear.ambient.AmbientLifecycleObserver

/**
 * Always-on while guiding: the activity stays on screen when the watch dims, as Google Maps does. The system has no
 * way to turn it off again, so dimming with nothing to guide goes back to the watch face, as any other app would.
 */
@Stable
class AmbientSupport(private val activity: ComponentActivity) {
    var ambient by mutableStateOf(false)
        private set
    private var guiding = false
    private var observer: AmbientLifecycleObserver? = null

    private val callback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            ambient = true
            if (!guiding) activity.moveTaskToBack(true)
        }

        override fun onExitAmbient() {
            ambient = false
        }
    }

    fun guiding(on: Boolean) {
        guiding = on
        if (on && observer == null) observer = AmbientLifecycleObserver(activity, callback).also(activity.lifecycle::addObserver)
    }
}

val LocalAmbient = staticCompositionLocalOf<AmbientSupport?> { null }
