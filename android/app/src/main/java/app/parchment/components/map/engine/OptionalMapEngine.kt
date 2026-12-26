package app.parchment.components.map.engine

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvasStyle
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.mapstyle.LabelSettings

/** What the settings ask the map to look like. [style] is null until the basemap has loaded. */
data class MapScene(
    val style: MapCanvasStyle?,
    val terrain3d: Boolean,
    val objects3d: Boolean,
    val buildings3d: Boolean,
    val shadows: ShadowMode,
    /** The satellite basemaps' pictures, top first; none on the drawn map. */
    val imagery: List<ImagerySource>,
    val dayNight: DayNightState? = null,
    val labels: LabelSettings = LabelSettings(),
    val hdRoads: Boolean = true,
)

/**
 * A map engine that only some builds carry. `resselEngine` names it, or is null, by the source folder the build
 * compiles (`parchment.ressel` in `build.gradle.kts`).
 */
interface OptionalMapEngine {
    /**
     * Draws [state] over the map before it, which stays until [onReady] hands over the running engine. [onFailed] says
     * the engine did not start or stopped, once, and is then taken out of composition.
     */
    @Composable
    fun Canvas(state: MapCanvasState, scene: MapScene, onReady: (MapEngine) -> Unit, onFailed: () -> Unit, modifier: Modifier)
}
