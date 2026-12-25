package app.parchment.components.map.engine

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.parchment.components.map.DayNightState
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.TIME_CHANGE_DEBOUNCE_MS
import app.parchment.lib.mapdaynight.DAYNIGHT_COORDINATES
import app.parchment.lib.mapdaynight.dayNightOpacity
import dev.ressel.ResselMap
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val DAY_NIGHT = "daynight"
private const val OPACITY_STEPS = 10

private class NightPicture(val moment: Long, val width: Int, val height: Int, val rgba: ByteArray)

/** The day/night overlay's picture, laid over the ground and fading as the map comes near. */
@Composable
internal fun ResselDayNightEffect(map: ResselMap, state: MapCanvasState, dayNight: DayNightState?) {
    val night = dayNight?.takeIf { it.visible } ?: return
    var picture by remember { mutableStateOf<NightPicture?>(null) }
    LaunchedEffect(night) {
        if (picture?.moment == night.epochMillis) return@LaunchedEffect
        if (picture != null) delay(TIME_CHANGE_DEBOUNCE_MS)
        picture = withContext(Dispatchers.Default) {
            val bitmap = night.images.bitmap(night.epochMillis)
            val pixels = ByteBuffer.allocate(bitmap.byteCount)
            bitmap.copyPixelsToBuffer(pixels)
            NightPicture(night.epochMillis, bitmap.width, bitmap.height, pixels.array()).also { bitmap.recycle() }
        }
    }
    val step by remember(map) {
        derivedStateOf {
            state.cameraMoves
            map.camera().let(::readResselCamera)?.let { nightStep(it.zoom) } ?: 0
        }
    }
    LaunchedEffect(map, picture, step) {
        val shown = picture
        if (shown == null || step == 0) return@LaunchedEffect map.dropImage(DAY_NIGHT)
        val corners = DAYNIGHT_COORDINATES.flatMap { (lng, lat) -> listOf(lng, lat) }.toDoubleArray()
        map.putImage(DAY_NIGHT, corners, shown.width.toLong(), shown.height.toLong(), shown.rgba, step.toDouble() / OPACITY_STEPS)
    }
    DisposableEffect(map) { onDispose { map.dropImage(DAY_NIGHT) } }
}

/** The picture is given again for every opacity, so it fades in tenths. */
internal fun nightStep(zoom: Double): Int {
    val stops = dayNightOpacity(globe = false)
    val after = stops.indexOfFirst { it.first > zoom }
    val opacity = when (after) {
        -1 -> stops.last().second
        0 -> stops.first().second
        else -> {
            val (z0, a) = stops[after - 1]
            val (z1, b) = stops[after]
            a + (b - a) * (zoom - z0) / (z1 - z0)
        }
    }
    return (opacity * OPACITY_STEPS).roundToInt()
}
