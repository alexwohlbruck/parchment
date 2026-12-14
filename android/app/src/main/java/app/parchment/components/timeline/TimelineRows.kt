package app.parchment.components.timeline

import app.parchment.components.ui.baseContainer
import app.parchment.components.ui.groupedContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.place.card.cssColor
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.time.formatDurationCompact
import app.parchment.lib.timeline.TimelineDays
import app.parchment.lib.timeline.TimelineRide
import app.parchment.lib.timeline.TimelineFlight
import app.parchment.lib.timeline.TimelineSegmentMode
import app.parchment.lib.timeline.TimelineSummary
import app.parchment.types.LocationHistorySegment
import app.parchment.types.LocationHistoryStop
import android.text.format.DateFormat

private val GUTTER = 24.dp
private val TABULAR = "tnum"
private val RIDE_BULLET_HEIGHT = 18.dp

/** `formatDurationCompact` in the app's language. */
@Composable
fun compactDuration(seconds: Double) =
    formatDurationCompact(seconds, t("directions.duration.hours"), t("directions.duration.hourMinutes"), t("timeline.lessThanMinute"))

/** A rail down the leading gutter behind every row's glyph. */
@Composable
private fun RailRow(onClick: (() -> Unit)?, glyph: @Composable () -> Unit, content: @Composable () -> Unit) {
    val rail = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(GUTTER)
                .heightIn(min = 48.dp)
                .drawBehind { drawLine(rail, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), strokeWidth = 1.dp.toPx()) },
            contentAlignment = Alignment.Center,
        ) { glyph() }
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) { content() }
    }
}

@Composable
fun TimelineStopRow(stop: LocationHistoryStop, dayKey: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val start = TimelineDays.parse(stop.startTime)
    val end = TimelineDays.parse(stop.endTime)
    val times = listOfNotNull(start?.let { TimelineDays.startLabel(it, dayKey, is24) }, end?.let { TimelineDays.timeLabel(it, is24) }).joinToString(" – ")
    val surface = MaterialTheme.colorScheme.baseContainer
    Box(modifier) {
        RailRow(onClick, glyph = {
            Box(Modifier.size(14.dp).background(surface, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
        }) {
            Text(
                stop.name?.trim()?.takeIf { it.isNotEmpty() } ?: t("timeline.unnamedStop"),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "$times · ${compactDuration(stop.duration)}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TimelineSegmentRow(segment: LocationHistorySegment, dayKey: String, metric: Boolean, modifier: Modifier = Modifier) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val surface = MaterialTheme.colorScheme.baseContainer
    val start = TimelineDays.parse(segment.startTime)?.let { TimelineDays.startLabel(it, dayKey, is24) }
    val distance = TimelineDays.formatDistance(segment.distance, metric)
    val ride = TimelineRide.of(segment)
    val flight = TimelineFlight.of(segment)
    val mode = TimelineSegmentMode.of(segment.mode)
    Box(modifier) {
        RailRow(null, glyph = {
            Box(Modifier.background(surface).padding(vertical = 2.dp)) {
                LucideIcon(getModeIcon(segment.mode), 18.dp, tint = cssColor(getTravelModeColor(segment.mode)))
            }
        }) {
            if (ride != null) {
                RideTitle(ride)
            } else {
                val ends = flight?.let { mapOf("from" to it.from, "to" to it.to) }
                val flightLabel = ends?.let { t("timeline.flight.label", it) }
                Text(
                    ends?.let { t("timeline.ride.stations", it) } ?: t("timeline.modes.${mode.key}", mapOf("distance" to distance)),
                    modifier = flightLabel?.let { label -> Modifier.semantics { contentDescription = label } } ?: Modifier,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                listOfNotNull(start, compactDuration(segment.duration), distance.takeIf { ride != null || mode == TimelineSegmentMode.Flight }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RideTitle(ride: TimelineRide) {
    val label = t("timeline.ride.label", mapOf("lines" to ride.lineNames, "from" to ride.from, "to" to ride.to))
    Row(
        Modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ride.lines.forEach { RouteBullet(it.name, it.color, it.textColor, height = RIDE_BULLET_HEIGHT) }
        Text(
            t("timeline.ride.stations", mapOf("from" to ride.from, "to" to ride.to)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/** The day's title and, in small numerals, its places and distance, each only when non-zero. */
@Composable
fun TimelineDayHeader(title: String, summary: TimelineSummary, metric: Boolean) {
    val meta = listOfNotNull(
        summary.places.takeIf { it > 0 }?.let { t("timeline.placeCount", mapOf("n" to it), count = it) },
        summary.distance.takeIf { it > 0 }?.let { TimelineDays.formatDistance(it, metric) },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.baseContainer).heightIn(min = 40.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Places, distance and time moving, as three equal columns. */
@Composable
fun TimelineTotals(summary: TimelineSummary, metric: Boolean, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Total(summary.places.toString(), t("timeline.stats.places"))
            Total(TimelineDays.formatDistance(summary.distance, metric), t("timeline.stats.distance"))
            Total(compactDuration(summary.moving), t("timeline.stats.moving"))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Total(value: String, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR), maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** A centred glyph, title and body, with the state's one button under them. */
@Composable
fun TimelineMessage(icon: Int, title: String, body: String? = null, detail: String? = null, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center) }
        action?.let { Box(Modifier.padding(top = 8.dp)) { it() } }
    }
}
