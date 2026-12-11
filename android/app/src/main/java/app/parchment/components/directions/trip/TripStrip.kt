package app.parchment.components.directions.trip

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import app.parchment.lib.directions.stripX
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.TRIP_BAR_HEIGHT
import app.parchment.components.directions.TripBar
import app.parchment.components.directions.cssColor
import app.parchment.lib.directions.RouteProfileType
import app.parchment.lib.directions.StripSegment
import app.parchment.lib.directions.barSegments
import app.parchment.lib.directions.colorRuns
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.transit.routeHex
import app.parchment.lib.directions.tripBarScale
import app.parchment.lib.directions.tripStrip
import app.parchment.types.TripOption
import java.time.Instant
import kotlin.math.max

/** Room at each end of the bar for a stop's cap. */
private val INSET = 22.dp

/** Silhouette height; its baseline sits on the bar's centre line. */
private val PROFILE_HEIGHT = 44.dp

/** Room above a bar with hazard marks but no silhouette. */
private val MARKS_HEIGHT = 8.dp

/** Hazard marks: amber, the same in both themes as the web's amber-600 / amber-400. */
private val HAZARD_LIGHT = Color(0xFFD97706)
private val HAZARD_DARK = Color(0xFFFBBF24)

/**
 * The web's `TripStrip`: the trip's bar, its stops at their caps, the climb on the legs walked or ridden as a silhouette
 * above it, amber marks at each hazard, then the start and end times with [labels] between them. [header] sits above.
 */
@Composable
fun TripStrip(
    trip: TripOption,
    segments: List<StripSegment>,
    stops: List<TripStop>,
    colorBy: RouteProfileType?,
    dark: Boolean,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
    labels: @Composable () -> Unit = {},
    /** Live: the traveller's segment and metres into it, marked on the bar with what's ahead veiled. */
    progress: StripProgress? = null,
) {
    val card = MaterialTheme.colorScheme.surfaceContainerHigh
    val primary = MaterialTheme.colorScheme.primary
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val model = remember(segments) { tripStrip(segments) }
    val start = Instant.ofEpochMilli(segments.minOf { it.startTime.toEpochMilli() })
    val end = Instant.ofEpochMilli(segments.maxOf { it.endTime.toEpochMilli() })
    val hazardColor = if (dark) HAZARD_DARK else HAZARD_LIGHT
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(16.dp)).padding(12.dp),
    ) {
        header()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxWidth
            val top: Dp = when {
                model.profiles.isNotEmpty() -> PROFILE_HEIGHT - TRIP_BAR_HEIGHT / 2
                model.markers.isNotEmpty() -> MARKS_HEIGHT
                else -> 0.dp
            }
            val barCenter = top + TRIP_BAR_HEIGHT / 2
            val startMs = start.toEpochMilli()
            val spanMs = max(1L, end.toEpochMilli() - startMs)
            val scale = remember(trip.id, width) { tripBarScale(trip.barSegments(), startMs, startMs + spanMs, width.value.toDouble(), INSET.value.toDouble()) }
            fun px(f: Double) = scale(startMs + (f * spanMs).toLong()).toFloat()
            val markerX = progress?.let { px(stripX(model, segments, it.segment, it.offset)).dp }
            Column {
                Spacer(Modifier.height(top))
                // A stop per cap, or the bar's own end dots when the stops don't line up with its legs.
                val capCount = 1 + trip.segments.indices.count { trip.segments.getOrNull(it + 1)?.legIndex != trip.segments[it].legIndex }
                val caps: (@Composable (Int) -> Unit)? = if (stops.size == capCount) ({ i -> WaypointNode(stops[i], WaypointNodeSize.Bar) }) else null
                TripBar(trip, width, inset = INSET, caps = caps, marker = markerX, background = card)
            }
            Canvas(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                val baseline = barCenter.toPx()
                val height = PROFILE_HEIGHT.toPx()
                fun y(v: Double) = baseline - height + (2 + (1 - v) * (PROFILE_HEIGHT.value - 8)).toFloat() * density
                val inks = model.profiles.map { profile ->
                    val first = px(profile.points.first().first) * density
                    val last = px(profile.points.last().first) * density
                    val line = Path().apply {
                        profile.points.forEachIndexed { i, (x, v) -> if (i == 0) moveTo(px(x) * density, y(v)) else lineTo(px(x) * density, y(v)) }
                    }
                    val area = Path().apply {
                        addPath(line)
                        lineTo(last, baseline)
                        lineTo(first, baseline)
                        close()
                    }
                    Triple(area, line, inkBrush(segments, model.legs[profile.index], profile.index, colorBy, first, last) { x -> px(x) * density })
                }
                inks.forEach { (area, _, brush) -> drawPath(area, brush) }
                // Fades the fills from 30 % at the top of the silhouette to nothing at the bar.
                if (inks.isNotEmpty()) drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Transparent), startY = baseline - height, endY = baseline),
                    blendMode = BlendMode.DstIn,
                )
                inks.forEach { (_, line, brush) -> drawPath(line, brush, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                markerX?.let {
                    val x = it.toPx()
                    drawRect(card.copy(alpha = 0.55f), Offset(x, 0f), Size(size.width + 12.dp.toPx() - x, top.toPx()))
                    if (model.profiles.isNotEmpty()) drawLine(
                        primary, Offset(x, baseline - height + 2.dp.toPx()), Offset(x, baseline), 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx())),
                    )
                    drawCircle(Color.Black.copy(alpha = 0.15f), 7.5.dp.toPx(), Offset(x, baseline + 0.5.dp.toPx()))
                    drawCircle(card, 7.dp.toPx(), Offset(x, baseline))
                    drawCircle(primary, 5.dp.toPx(), Offset(x, baseline))
                }
                model.markers.forEach { marker ->
                    val x = px(marker.x) * density
                    val tip = baseline - 13.dp.toPx()
                    drawPath(
                        Path().apply {
                            moveTo(x, tip)
                            lineTo(x + 3.5.dp.toPx(), tip + 5.dp.toPx())
                            lineTo(x - 3.5.dp.toPx(), tip + 5.dp.toPx())
                            close()
                        },
                        hazardColor,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val clock = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(formatClock(start, use24Hour), style = clock, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { labels() }
            Text(formatClock(end, use24Hour), style = clock, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A leg's silhouette colour: hard stops by [colorBy] where the leg supports it, else its line or mode colour. */
private fun inkBrush(
    segments: List<StripSegment>,
    leg: app.parchment.lib.directions.StripLeg,
    index: Int,
    colorBy: RouteProfileType?,
    first: Float,
    last: Float,
    x: (Double) -> Float,
): Brush {
    val segment = segments[index]
    val own = cssColor(segment.lineColor?.takeIf { it.isNotEmpty() }?.let(::routeHex) ?: getTravelModeColor(segment.mode))
    val runs = colorBy?.let { colorRuns(segment, leg, it) }.orEmpty()
    if (runs.isEmpty()) return Brush.horizontalGradient(listOf(own, own))
    val span = (last - first).takeIf { it != 0f } ?: 1f
    fun offset(f: Double) = ((x(f) - first) / span).coerceIn(0f, 1f)
    val stops = runs.flatMap { run -> listOf(offset(run.x0) to cssColor(run.color), offset(run.x1) to cssColor(run.color)) }
    return Brush.horizontalGradient(*stops.toTypedArray(), startX = first, endX = last)
}

/** The traveller's place on the strip: the segment they're on and metres into it. */
data class StripProgress(val segment: Int, val offset: Double)
