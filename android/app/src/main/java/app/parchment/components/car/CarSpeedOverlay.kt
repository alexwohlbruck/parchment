package app.parchment.components.car

import android.content.Context
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.parchment.AppContainer
import app.parchment.ProvideAppContainer
import app.parchment.components.guidance.GuidanceNoticeChip
import app.parchment.lib.car.CarArea
import app.parchment.stores.UnitSystem
import app.parchment.styles.ParchmentTheme

/** Speed and posted limit on both car renderers, clear of the host's visible controls. */
class CarSpeedOverlay(context: Context, private val container: AppContainer) {
    private val owner = OverlayOwner()
    /** The part of the screen the host's cards leave clear. */
    var area by mutableStateOf<CarArea?>(null)
    var roamLimitKmh by mutableStateOf<Double?>(null)
    var dark by mutableStateOf(false)

    val view = ComposeView(context).apply { setContent { SpeedOverlay() } }

    fun attach(root: ViewGroup, dark: Boolean) {
        this.dark = dark
        root.setViewTreeLifecycleOwner(owner)
        root.setViewTreeSavedStateRegistryOwner(owner)
        root.addView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        owner.resume()
    }

    fun detach() {
        owner.destroy()
        view.disposeComposition()
    }

    @Composable
    private fun SpeedOverlay() {
        val accent by container.themeStore.accent.collectAsState()
        val state by container.guidanceStore.state.collectAsState()
        val prefs by container.navigationPreferencesStore.guidance.collectAsState()
        val units by container.appStore.unitSystem.collectAsState()
        val guiding = state.carRoute != null
        val progress = state.progress?.takeIf { guiding }
        val measuredSpeed by container.guidanceStore.measuredSpeed.collectAsState()
        val motion by container.carPlanner.location.motion.collectAsState()
        val speed = if (guiding) measuredSpeed else motion?.measuredSpeed
        val estimated = if (guiding) state.signalLost else motion?.track?.estimated == true
        val density = LocalDensity.current
        val clear = area
        val metric = units == UnitSystem.Metric
        val limit = when {
            estimated -> null
            guiding -> progress?.summary?.speedLimitKmh
            else -> roamLimitKmh
        }
        val reading = carSpeedReading(speed, limit, metric, prefs.speedDisplay)
        val hud = remember { CarSpeedHud() }
        ProvideAppContainer(container) {
            ParchmentTheme(darkTheme = dark, accent = accent) {
                Box(Modifier.fillMaxSize()) {
                    // Keep the next turn and lane information visible on the host's template.
                    if (estimated) {
                        val right = with(density) { (view.width - (clear?.right ?: view.width)).coerceAtLeast(0).toDp() } + EDGE
                        val left = with(density) { (clear?.left ?: 0).toDp() } + EDGE
                        val top = with(density) { (clear?.top ?: 0).toDp() } + EDGE
                        GuidanceNoticeChip(
                            container.strings.t("guidance.signalLost"), "SatelliteDish",
                            Modifier.align(Alignment.TopEnd).padding(start = left, top = top, end = right),
                        )
                    }
                    if (reading != null && clear != null) {
                        val unit = container.strings.t(if (metric) "guidance.units.kmh" else "guidance.units.mph")
                        val speedLabel = container.strings.t("guidance.speed.displaysShort.speedometer").uppercase()
                        val limitLabel = container.strings.t("guidance.speed.limitSign")
                        val description = listOfNotNull(
                            reading.speed?.let { "$it $unit" },
                            reading.limit?.let { "$limitLabel $it $unit" },
                        ).joinToString(", ")
                        Canvas(Modifier.fillMaxSize(), contentDescription = description) {
                            hud.draw(drawContext.canvas.nativeCanvas, clear, this.density, reading, dark, unit, speedLabel, limitLabel)
                        }
                    }
                }
            }
        }
    }

    private class OverlayOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry

        fun resume() {
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            if (registry.currentState != Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        val EDGE = 12.dp
    }
}
