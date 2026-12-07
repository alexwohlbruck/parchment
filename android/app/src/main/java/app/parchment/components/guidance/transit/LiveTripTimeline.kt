package app.parchment.components.guidance.transit

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationLong
import app.parchment.stores.guidance.GuidanceState
import app.parchment.types.TimelineSegment
import kotlin.math.roundToInt

/**
 * The web's `LiveTripTimeline` in the guidance menu, for a trip of more than one segment: each segment on a rail, the
 * travelled ones faded, and the traveller's dot on the one they're on, where along it they are.
 */
@Composable
fun LiveTripTimeline(state: GuidanceState, modifier: Modifier = Modifier) {
    val segments = state.segments
    val route = state.route ?: return
    if (segments.size <= 1) return
    val t = rememberTranslate()
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val s = state.progress?.puck?.s ?: 0.0
    val span = segmentAt(route, s)
    val current = span?.index ?: 0
    val along = span?.let { ((s - it.startDistance) / (it.endDistance - it.startDistance).coerceAtLeast(1.0)).coerceIn(0.0, 1.0) } ?: 0.0
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        Column(Modifier.padding(vertical = 8.dp)) {
            segments.forEachIndexed { i, segment ->
                TimelineRow(segment, i < current, if (i == current) ((along * 20).roundToInt() / 20f) else null, use24Hour, t)
            }
        }
    }
}

@Composable
private fun TimelineRow(segment: TimelineSegment, passed: Boolean, dotAt: Float?, use24Hour: Boolean, t: Translate) {
    val colors = MaterialTheme.colorScheme
    val transit = segment.mode == "transit"
    val rail = if (transit) segment.lineColor?.let { parseCssColor("#" + it.removePrefix("#"))?.let(::Color) } ?: colors.primary else colors.outlineVariant
    val ride = if (transit) transitSegmentInput(segment) else null
    val title = when {
        ride != null -> ride.departureStop?.name ?: segment.lineName.orEmpty()
        else -> t("guidance.transit.leg.${segment.mode}", mapOf("duration" to formatDurationLong(segment.duration, t("directions.duration.hoursLong"), t("directions.duration.minutes"))))
    }
    val toward = segment.directionLabel?.ifEmpty { null } ?: segment.headsign
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 48.dp).padding(horizontal = 24.dp).alpha(if (passed) 0.5f else 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BoxWithConstraints(Modifier.width(24.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(if (transit) 6.dp else 3.dp).fillMaxHeight().background(rail, RoundedCornerShape(3.dp)))
            if (dotAt != null) {
                Box(
                    Modifier.offset(y = (maxHeight - 14.dp) * dotAt).size(14.dp).background(colors.primary, CircleShape).border(2.dp, colors.surface, CircleShape),
                )
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (transit) segment.lineName?.let { RouteBullet(it, segment.lineColor, segment.lineTextColor) }
                else LucideIcon(getSegmentIcon(segment.mode), 16.dp, tint = colors.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (dotAt != null) FontWeight.Medium else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (transit && toward != null) {
                Text(
                    toward,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(formatClock(segment.startTime, use24Hour), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant)
    }
}
