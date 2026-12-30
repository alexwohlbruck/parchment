package app.parchment.components.directions

import app.parchment.components.ui.baseContainer
import app.parchment.lib.directions.AdviceStatus
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationParts
import app.parchment.lib.directions.TimelineScale
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.tickIntervalsFor
import app.parchment.lib.directions.timeAxisTicks
import app.parchment.lib.directions.timelineScale
import app.parchment.lib.units.formatDistance
import app.parchment.stores.UnitSystem
import app.parchment.types.TripOption
import app.parchment.types.TripsResponse
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

val TIME_AXIS_HEIGHT = 28.dp
private val SIDE = 16.dp
private val COLUMN_GAP = 12.dp
private val DURATION_STYLE = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
private val SMALL_STYLE = TextStyle(fontSize = 10.sp)
private val AXIS_LABEL_STYLE = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

/** The timeline's shared geometry: the axis scale, the duration column's width and the room left for the bars. */
data class TimelineLayout(val scale: TimelineScale, val columnWidth: Dp, val barWidth: Dp) {
    val contentWidth: Dp get() = max(scale.contentWidth.toFloat(), barWidth.value).dp
}

/** Lays out [trips] on one axis across [width], the sheet's width. */
@Composable
fun rememberTimelineLayout(trips: TripsResponse?, width: Dp): TimelineLayout? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val unitSystem by LocalAppContainer.current.appStore.unitSystem.collectAsStateWithLifecycle()
    val t = rememberTranslate()
    return remember(trips, width, use24Hour, unitSystem) {
        if (trips == null || trips.trips.isEmpty()) return@remember null
        fun duration(seconds: Double) = formatDurationParts(seconds).joinToString(" ") { "${it.value} ${t(DURATION_UNIT_KEYS.getValue(it.unit), emptyMap())}" }
        val texts = trips.trips.flatMap { trip ->
            listOf(
                measurer.measure(duration(trip.totalDuration), DURATION_STYLE).size.width,
                measurer.measure(formatClock(trip.endTime, use24Hour), SMALL_STYLE).size.width,
                measurer.measure(formatDistance(trip.totalDistance, unitSystem == UnitSystem.Metric), SMALL_STYLE).size.width,
            )
        }
        val column = with(density) { (texts.maxOrNull() ?: 0).toDp() } + 4.dp
        val bar = (width - SIDE - column - COLUMN_GAP - SIDE).coerceAtLeast(80.dp)
        val segmentTimes = trips.trips.flatMap { trip -> trip.segments.flatMap { listOf(it.startTime.toEpochMilli(), it.endTime.toEpochMilli()) } }
        val scale = timelineScale(
            segmentTimes,
            trips.trips.map { (it.endTime.toEpochMilli() - it.startTime.toEpochMilli()) / 60_000.0 },
            trips.earliestStart.toEpochMilli(),
            trips.latestEnd.toEpochMilli(),
            bar.value.toDouble(),
        )
        TimelineLayout(scale, column, bar)
    }
}

/** The axis over the bars, pinned with the stop fields and panning with the rows. */
@Composable
fun TimeAxis(layout: TimelineLayout, scroll: ScrollState, modifier: Modifier = Modifier) {
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val screen = LocalDensity.current
    val ticks = remember(layout, use24Hour) {
        val start = Instant.ofEpochMilli(layout.scale.startMs).atZone(ZoneId.systemDefault())
        timeAxisTicks(start, layout.scale.visibleMinutes, layout.scale.pxPerMinute, tickIntervalsFor(layout.scale.fitMinutes), use24Hour)
    }
    // A label that would run into the one before it is left off; its tick stays.
    val labels = remember(ticks) {
        var clearFrom = Float.NEGATIVE_INFINITY
        ticks.filter { it.isLabel }.filter { tick ->
            val width = with(screen) { measurer.measure(tick.time, AXIS_LABEL_STYLE).size.width.toDp().value }
            val left = tick.position.toFloat() - 2
            (left >= clearFrom).also { fits -> if (fits) clearFrom = left + width + 6 }
        }
    }
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.baseContainer)) {
        Row(Modifier.height(TIME_AXIS_HEIGHT)) {
            Box(Modifier.width(SIDE + layout.columnWidth + COLUMN_GAP))
            Box(Modifier.weight(1f).horizontalScroll(scroll)) {
                Box(Modifier.width(layout.contentWidth).height(TIME_AXIS_HEIGHT)) {
                    Canvas(Modifier.width(layout.contentWidth).height(TIME_AXIS_HEIGHT)) {
                        ticks.forEach { tick ->
                            val x = tick.position.toFloat() * density
                            val h = (if (tick.isLabel) 8.dp else 6.dp).toPx()
                            drawLine(muted.copy(alpha = 0.6f), Offset(x, size.height - h), Offset(x, size.height), strokeWidth = 1.dp.toPx())
                        }
                    }
                    labels.forEach { tick ->
                        Text(
                            tick.time,
                            style = AXIS_LABEL_STYLE.copy(color = muted),
                            maxLines = 1,
                            modifier = Modifier.offset(x = (tick.position.dp - 2.dp).coerceAtLeast(0.dp), y = 4.dp),
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = Dp.Hairline)
    }
}

/** One trip on the timeline: duration, arrival and distance on the left, the bar panning with the others, the row text under it. */
@Composable
fun TripScheduleRow(
    trip: TripOption,
    layout: TimelineLayout,
    scroll: ScrollState,
    hideType: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    advice: AdviceStatus? = null,
) {
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val unitSystem by LocalAppContainer.current.appStore.unitSystem.collectAsStateWithLifecycle()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().tripContainer(trip.id).clickable(onClick = onOpen).padding(vertical = 12.dp)) {
        Column(Modifier.padding(start = SIDE).width(layout.columnWidth), horizontalAlignment = Alignment.End) {
            DurationLabel(trip.totalDuration, DURATION_STYLE.copy(color = MaterialTheme.colorScheme.onSurface), 11.sp)
            Text(formatClock(trip.endTime, use24Hour), style = SMALL_STYLE.copy(fontFeatureSettings = "tnum"), color = muted, textAlign = TextAlign.End)
            Text(formatDistance(trip.totalDistance, unitSystem == UnitSystem.Metric), style = SMALL_STYLE, color = muted, textAlign = TextAlign.End)
        }
        Column(Modifier.weight(1f).padding(start = COLUMN_GAP), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
                Box(Modifier.width(layout.contentWidth)) {
                    val left = layout.scale.x(trip.startTime.toEpochMilli()).toFloat().dp
                    val width = (layout.scale.x(trip.endTime.toEpochMilli()).toFloat().dp - left).coerceAtLeast(24.dp)
                    TripBar(trip, width, Modifier.offset(x = left))
                }
            }
            TripMeta(trip, showDistance = false, hideType = hideType, modifier = Modifier.padding(end = SIDE))
            advice?.let { AdviceStatusLine(it, Modifier.padding(end = SIDE)) }
        }
    }
}
