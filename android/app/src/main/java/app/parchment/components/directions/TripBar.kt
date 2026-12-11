package app.parchment.components.directions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.barSegments
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.movingDuration
import app.parchment.lib.directions.tripBarScale
import app.parchment.types.TripOption
import kotlin.math.floor
import kotlin.math.max

val TRIP_BAR_HEIGHT = 28.dp
private val RIDE_HEIGHT = 8.dp
private val MIN_RIDE = 4.dp
private val TICK_WIDTH = 2.5.dp
private val TICK_HEIGHT = 9.dp
private val END_DOT = 10.dp
private const val MIN_WAIT_SEC = 30.0

/** The width of a stop's cap, the bar-size waypoint node. */
private val CAP = 20.dp

/**
 * The web's `TripBar`: a trip on its own slice of the shared time axis, [width] wide. Rides are capsules in the line or mode
 * colour with the line's bullet or the mode icon at their start; walks between rides are a minute-tick track, a folded wait
 * at a walk's end is dots, and the ends are a hollow start dot and a filled end dot. With [caps], each stop draws its own
 * cap instead, the end ones centred in an [inset] kept clear of the rides.
 */
@Composable
fun TripBar(trip: TripOption, width: Dp, modifier: Modifier = Modifier, inset: Dp = 0.dp, caps: (@Composable (index: Int) -> Unit)? = null) {
    val segments = trip.segments
    val walkingOnly = segments.isNotEmpty() && segments.all { it.mode == "walking" }
    val startMs = trip.startTime.toEpochMilli()
    val endMs = max(trip.endTime.toEpochMilli(), startMs + 1)
    val scale = remember(trip.id, width, inset) { tripBarScale(trip.barSegments(), startMs, endMs, width.value.toDouble(), inset.value.toDouble()) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val outline = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerLow

    Box(modifier.width(width).height(TRIP_BAR_HEIGHT)) {
        Canvas(Modifier.fillMaxSize()) {
            val mid = size.height / 2
            fun x(ms: Long) = scale(ms).toFloat() * density
            drawLine(outline.copy(alpha = 0.25f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())
            segments.forEach { seg ->
                val from = seg.startTime.toEpochMilli()
                val to = from + (seg.duration * 1000).toLong()
                val ride = seg.mode != "walking" || walkingOnly
                if (ride) {
                    val left = x(from)
                    val w = max(x(to) - left, MIN_RIDE.toPx())
                    val h = RIDE_HEIGHT.toPx()
                    drawRoundRect(cssColor(getSegmentColor(seg.mode, seg.lineColor)), Offset(left, mid - h / 2), Size(w, h), CornerRadius(h / 2))
                } else {
                    val waitSec = seg.waitSeconds?.takeIf { it >= MIN_WAIT_SEC } ?: 0.0
                    val walkEnd = from + (movingDuration(seg.duration, seg.waitSeconds) * 1000).toLong()
                    drawTicks(x(from), x(walkEnd), TICK_HEIGHT.toPx(), mid, muted.copy(alpha = 0.6f), (movingDuration(seg.duration, seg.waitSeconds) / 60))
                    if (waitSec > 0) drawTicks(x(walkEnd), x(to), TICK_WIDTH.toPx(), mid, muted.copy(alpha = 0.6f), waitSec / 60)
                }
            }
            if (caps != null) return@Canvas
            val dot = END_DOT.toPx() / 2
            drawCircle(surface, dot, Offset(dot, mid))
            drawCircle(muted, dot - 1.dp.toPx(), Offset(dot, mid), style = Stroke(1.5.dp.toPx()))
            drawCircle(surface, dot, Offset(size.width - dot, mid))
            drawCircle(primary, dot - 1.5.dp.toPx(), Offset(size.width - dot, mid))
        }
        segments.filter { it.mode != "walking" || walkingOnly }.forEach { seg ->
            val left = scale(seg.startTime.toEpochMilli()).dp
            val badge = Modifier.align(Alignment.CenterStart).offset(x = left)
            if (seg.mode == "transit" && !seg.lineName.isNullOrEmpty()) {
                RouteBullet(seg.lineName, seg.lineColor, seg.lineTextColor, badge, shape = seg.lineShape, height = 20.dp)
            } else {
                LucideIcon(getSegmentIcon(seg.mode, seg.routeType), 14.dp, badge, tint = cssColor(getTravelModeColor(seg.mode)))
            }
        }
        if (caps != null) {
            val positions = capPositions(trip, scale)
            positions.forEachIndexed { i, x ->
                val shift = when (i) {
                    0 -> -inset.value / 2
                    positions.lastIndex -> inset.value / 2
                    else -> 0f
                }
                Box(Modifier.align(Alignment.CenterStart).offset(x = (x + shift).dp - CAP / 2)) { caps(i) }
            }
        }
    }
}

/** Where each stop sits on the bar: the start, then the end of every leg between stops. */
private fun capPositions(trip: TripOption, scale: (Long) -> Double): List<Float> {
    val segments = trip.segments
    if (segments.isEmpty()) return emptyList()
    val positions = mutableListOf(scale(segments.first().startTime.toEpochMilli()).toFloat())
    segments.forEachIndexed { i, seg ->
        if (segments.getOrNull(i + 1)?.legIndex == seg.legIndex) return@forEachIndexed
        val from = seg.startTime.toEpochMilli()
        positions += max(scale(from + (seg.duration * 1000).toLong()), scale(from) + MIN_RIDE.value).toFloat()
    }
    return positions
}

/** Rounded ticks of [height] across [from]–[to], one per minute, fewer when they would touch. */
private fun DrawScope.drawTicks(from: Float, to: Float, height: Float, mid: Float, color: Color, minutes: Double) {
    val tick = TICK_WIDTH.toPx()
    val span = to - from
    if (span <= tick) return
    val fit = floor(span / (tick * 2)).toInt()
    val count = minOf(max(1, minutes.toInt()), fit).coerceAtLeast(1)
    val step = if (count > 1) (span - tick) / (count - 1) else 0f
    repeat(count) { i ->
        val left = if (count > 1) from + i * step else from + (span - tick) / 2
        drawRoundRect(color, Offset(left, mid - height / 2), Size(tick, height), CornerRadius(tick / 2))
    }
}

