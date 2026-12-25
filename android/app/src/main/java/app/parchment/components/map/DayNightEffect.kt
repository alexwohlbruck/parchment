package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import app.parchment.lib.mapdaynight.DAYNIGHT_SOURCE_ID
import app.parchment.services.map.DayNightImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.maplibre.android.style.sources.ImageSource

/** Coalesces a dragged time slider into one redraw per pause. */
internal const val TIME_CHANGE_DEBOUNCE_MS = 80L

/** The day/night overlay: whether it shows, and the moment it draws. */
data class DayNightState(val visible: Boolean, val epochMillis: Long, val images: DayNightImages)

/**
 * Redraws the overlay when the map time changes. Drawing holds a thread for a few frames, so a hidden
 * layer is only marked stale and redrawn when it shows again, and a moving map is redrawn once it rests.
 */
@Composable
internal fun DayNightEffect(state: MapCanvasState, dayNight: DayNightState?) {
    val drawn = remember { object { var style: Any? = null; var epochMillis: Long? = null } }
    LaunchedEffect(state.loadedStyle, dayNight) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val night = dayNight ?: return@LaunchedEffect
        val source = loaded.style.getSourceAs<ImageSource>(DAYNIGHT_SOURCE_ID) ?: return@LaunchedEffect
        if (drawn.style !== loaded.style) {
            drawn.style = loaded.style
            drawn.epochMillis = loaded.source.dayNightDrawnAt
        }
        if (!night.visible || drawn.epochMillis == night.epochMillis) return@LaunchedEffect
        delay(TIME_CHANGE_DEBOUNCE_MS)
        snapshotFlow { state.isMoving && state.guidance == null }.first { !it }
        val bitmap = withContext(Dispatchers.Default) { night.images.bitmap(night.epochMillis) }
        source.setImage(bitmap)
        drawn.epochMillis = night.epochMillis
    }
}
