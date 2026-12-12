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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.badgeLeading
import app.parchment.lib.directions.barSegments
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.movingDuration
import app.parchment.lib.directions.tripBarScale
import app.parchment.types.TripOption
import kotlin.math.max
import kotlin.math.roundToInt

val TRIP_BAR_HEIGHT = 28.dp
private val RIDE_HEIGHT = 6.dp
private val MIN_RIDE = 4.dp
private val WALK_WIDTH = 2.dp
private val WALK_DASH = 3.dp
private val END_DOT = 10.dp
private const val MIN_WAIT_SEC = 30.0

/** The width of a stop's cap, the bar-size waypoint node. */
private val CAP = 20.dp

/**
 * The web's `TripBar`: a trip on its own slice of the shared time axis, [width] wide. Rides are capsules in the line or mode
 * colour with the line's bullet or the mode icon at their start; walks are a faint dashed track and waits the bare hairline;
 * the ends are matching rings. With [caps], each stop draws its own cap instead, the end ones centred in an [inset] kept clear
 * of the rides. With a live [marker], what lies past it is veiled in [background] and bullets slide clear of it.
 */
@Composable
fun TripBar(
    trip: TripOption,
    width: Dp,
    modifier: Modifier = Modifier,
    inset: Dp = 0.dp,
    caps: (@Composable (index: Int) -> Unit)? = null,
    marker: Dp? = null,
    background: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val segments = trip.segments
    val walkingOnly = segments.isNotEmpty() && segments.all { it.mode == "walking" }
    val startMs = trip.startTime.toEpochMilli()
    val endMs = max(trip.endTime.toEpochMilli(), startMs + 1)
    val scale = remember(trip.id, width, inset) { tripBarScale(trip.barSegments(), startMs, endMs, width.value.toDouble(), inset.value.toDouble()) }
    val ring = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    val outline = MaterialTheme.colorScheme.outline
    val rides = segments.filter { it.mode != "walking" || walkingOnly }
    fun rideEnd(seg: app.parchment.types.TimelineSegment) = seg.startTime.toEpochMilli() + (seg.duration * 1000).toLong()

    Box(modifier.width(width).height(TRIP_BAR_HEIGHT)) {
        Canvas(Modifier.fillMaxSize()) {
            val mid = size.height / 2
            fun x(ms: Long) = scale(ms).toFloat() * density
            val dot = END_DOT.toPx() / 2
            val ends = if (caps == null) listOf(x(startMs).coerceAtLeast(dot), x(endMs).coerceAtMost(size.width - dot)) else listOf(0f, size.width)
            drawLine(outline.copy(alpha = 0.25f), Offset(ends[0], mid), Offset(ends[1], mid), strokeWidth = 1.dp.toPx())
            val dash = PathEffect.dashPathEffect(floatArrayOf(WALK_DASH.toPx(), WALK_DASH.toPx()))
            segments.filter { it !in rides }.forEach { seg ->
                val from = seg.startTime.toEpochMilli()
                val walkSec = if ((seg.waitSeconds ?: 0.0) >= MIN_WAIT_SEC) movingDuration(seg.duration, seg.waitSeconds) else seg.duration
                drawLine(ring.copy(alpha = 0.3f), Offset(x(from), mid), Offset(x(from + (walkSec * 1000).toLong()), mid), WALK_WIDTH.toPx(), pathEffect = dash)
            }
            rides.forEach { seg ->
                val left = x(seg.startTime.toEpochMilli())
                val w = max(x(rideEnd(seg)) - left, MIN_RIDE.toPx())
                val h = RIDE_HEIGHT.toPx()
                drawRoundRect(cssColor(getSegmentColor(seg.mode, seg.lineColor)), Offset(left, mid - h / 2), Size(w, h), CornerRadius(h / 2))
            }
            if (caps == null) {
                ends.forEach { cx ->
                    drawCircle(background, dot, Offset(cx, mid))
                    drawCircle(ring, dot - 1.dp.toPx(), Offset(cx, mid), style = Stroke(1.5.dp.toPx()))
                }
            }
            marker?.let { drawRect(background.copy(alpha = 0.55f), Offset(it.toPx(), 0f), Size(size.width - it.toPx(), size.height)) }
        }
        rides.forEach { seg ->
            RideBadge(scale(seg.startTime.toEpochMilli()), scale(rideEnd(seg)), marker?.value?.toDouble()) {
                val line = seg.lineName
                if (seg.mode == "transit" && !line.isNullOrEmpty()) {
                    RouteBullet(line, seg.lineColor, seg.lineTextColor, shape = seg.lineShape)
                } else {
                    LucideIcon(getSegmentIcon(seg.mode, seg.routeType), 14.dp, tint = cssColor(getTravelModeColor(seg.mode)))
                }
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

/** A ride's bullet from its boarding point, centred on the bar and slid clear of the live [marker]. */
@Composable
private fun RideBadge(start: Double, end: Double, marker: Double?, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
        val badge = measurables.first().measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            val leading = badgeLeading(start, end, badge.width / density.toDouble(), marker) ?: return@layout
            badge.place((leading * density).roundToInt(), (constraints.maxHeight - badge.height) / 2)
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
