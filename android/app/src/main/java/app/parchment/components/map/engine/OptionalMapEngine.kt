package app.parchment.components.map.engine

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.parchment.AppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvasStyle
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapStyleVariant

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
    /** The look the settings ask for, known before [style] has loaded. */
    val variant: MapStyleVariant? = null,
)

/**
 * A map engine that only some builds carry. `resselEngine` names it, or is null, by the source folder the build
 * compiles (`parchment.ressel` in `build.gradle.kts`).
 */
interface OptionalMapEngine {
    /** Loads what the engine needs before there is a window; returns at once. */
    fun prepare() {}

    /** Opens the map as it was last seen while the first screen is still being built; [Canvas] then shows that one. */
    fun openAhead(context: Context, container: AppContainer) {}

    /** Lets go of a map opened ahead that nothing will show. */
    fun dropAhead() {}

    /**
     * Draws [state] over the map before it, if there is one. [onReady] hands over the running engine, whose camera and
     * touches work; [onShown] says that it has drawn ground, and only then does the map before it go. [onFailed] says
     * the engine did not start or stopped, once, and is then taken out of composition.
     */
    @Composable
    fun Canvas(state: MapCanvasState, scene: MapScene, onReady: (MapEngine) -> Unit, onShown: (MapEngine) -> Unit, onFailed: () -> Unit, modifier: Modifier)
}
