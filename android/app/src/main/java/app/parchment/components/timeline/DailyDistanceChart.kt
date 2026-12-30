package app.parchment.components.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.lib.timeline.TimelineDays
import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.timeline.TimelineRanges
import app.parchment.types.LocationHistoryDailyStats
import java.time.LocalDate
import java.time.ZoneId

/** `DailyDistanceChart.vue`: a bar per day on a square-root scale, the range in the primary colour, tap to pick a day. */
@Composable
fun DailyDistanceChart(stats: List<LocationHistoryDailyStats>, range: TimelineRange, metric: Boolean, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val zone = ZoneId.systemDefault()
    val first = TimelineRanges.localDay(range.start, zone)
    val last = TimelineRanges.localDay(range.end, zone)
    val longest = stats.maxOfOrNull { it.distance } ?: 0.0
    val today = LocalDate.now(zone)
    val days = stats.mapNotNull { row -> TimelineRanges.date(row.date)?.takeUnless { it.isAfter(today) }?.let { it to row } }
    val primary = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            days.forEach { (date, row) ->
                val inRange = !date.isBefore(first) && !date.isAfter(last)
                val label = TimelineDays.chartDayLabel(date) + ", " + TimelineDays.formatDistance(row.distance, metric)
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Button) { onPick(date) }
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(TimelineDays.barHeight(row.distance, longest).toFloat())
                            .background(if (inRange) primary else primary.copy(alpha = 0.2f), RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            days.forEach { (date, _) ->
                Box(Modifier.weight(1f)) {
                    if (date.dayOfMonth == 1) {
                        Text(
                            TimelineDays.monthLabel(date),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            softWrap = false,
                            maxLines = 1,
                            modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                        )
                    }
                }
            }
        }
    }
}
