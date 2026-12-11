package app.parchment.components.transit.trip

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.alpha
import app.parchment.components.directions.trip.TimelineNode
import app.parchment.components.directions.trip.timelineNode
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.SegmentIcon
import app.parchment.components.directions.cssColor
import app.parchment.components.directions.longDuration
import app.parchment.components.directions.trip.CARD_START
import app.parchment.components.directions.trip.CONTENT_START
import app.parchment.components.directions.trip.FoldFooter
import app.parchment.components.directions.trip.RAIL_COLUMN
import app.parchment.components.directions.trip.ROW_GAP
import app.parchment.components.directions.trip.legCard
import app.parchment.components.directions.trip.rail
import app.parchment.components.directions.trip.warningColors
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.DisclosureContent
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.LegDetail
import app.parchment.lib.directions.TransitStop
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.rideDirection
import app.parchment.lib.directions.segmentRail
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.TimelineSegment
import java.time.Instant

/** A ride's live parts on the trip page (14c); [feedAlerts] hides the planner's alerts when the feed has its own. */
class TransitLegLive(
    val getOn: (@Composable () -> Unit)? = null,
    val board: (@Composable () -> Unit)? = null,
    val footer: (@Composable () -> Unit)? = null,
    val feedAlerts: Boolean = false,
)

/** The rail is one bullet wide: longer names get the line's mode icon there and their bullet in the title. */
private const val RAIL_GLYPHS = 3

/**
 * The web's `TransitLegCard` as planned (14b): the line on the rail, which way it runs, where you get on and off with the
 * platform and time, the stops in between, the agency, and the planner's own alerts. [live] adds 14c's live time on the
 * get-on row, the departure board under it, and the boarding hint, station guidance and feed alerts at the foot.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransitLegCard(
    segment: TimelineSegment,
    detail: LegDetail,
    railAbove: Color?,
    modifier: Modifier = Modifier,
    live: TransitLegLive? = null,
    /** The ride's index on the timeline, for the live timeline's stop nodes. */
    index: Int = 0,
    /** Live: stops reached, counting the boarding stop. */
    passed: Int? = null,
) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val line = cssColor(segmentRail(segment.mode, segment.lineColor))
    val lineName = segment.lineName.orEmpty()
    val bulletOnRail = lineName.isNotEmpty() && lineName.length <= RAIL_GLYPHS
    val options = detail.routeOptions.takeIf { it.size > 1 }
    val bulletInTitle = lineName.isNotEmpty() && !bulletOnRail && options == null
    val direction = rideDirection(segment.directionLabel, segment.headsign, segment.lineLongName)
    var stopsOpen by rememberSaveable(segment.id) { mutableStateOf(false) }
    LaunchedEffect(passed != null) { if (passed != null) stopsOpen = true }
    val faded = { stop: Int -> if (passed != null && stop < passed - 1) 0.4f else 1f }

    Box(modifier.fillMaxWidth().legCard(MaterialTheme.colorScheme.surfaceContainerHigh).rail(railAbove, line, 24.dp).padding(bottom = ROW_GAP)) {
        Box(Modifier.width(RAIL_COLUMN).padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
            if (bulletOnRail) RouteBullet(lineName, segment.lineColor, segment.lineTextColor, shape = segment.lineShape, height = 28.dp)
            else SegmentIcon(segment.mode, routeType = segment.routeType, lineColor = segment.lineColor, lineTextColor = segment.lineTextColor, ring = MaterialTheme.colorScheme.surfaceContainerLow)
        }
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(start = CONTENT_START, end = 14.dp, top = 12.dp, bottom = 6.dp).heightIn(min = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (options != null) {
                    options.forEach { option -> option.shortName?.let { RouteBullet(it, option.color, option.textColor, shape = option.shape) } }
                    LucideIcon("ArrowRight", 14.dp, tint = muted)
                }
                if (bulletInTitle) RouteBullet(lineName, segment.lineColor, segment.lineTextColor, shape = segment.lineShape)
                Column(Modifier.weight(1f)) {
                    direction.label?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    direction.toward?.let {
                        Text(t("directions.toward", mapOf("headsign" to it)), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                detail.tripShortName?.let {
                    Text(t("directions.trainNumber", mapOf("number" to it)), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = muted)
                }
            }
            Column(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                detail.departureStop?.let {
                    StopRow(it, t("directions.leg.getOn"), formatClock(segment.startTime, use24Hour), line, TimelineNode.Stop(index, 0), live?.getOn, Modifier.alpha(faded(0)))
                }
                live?.board?.invoke()
                if (detail.intermediateStops.isNotEmpty()) {
                    Column {
                        HorizontalDivider(Modifier.padding(start = CARD_START), color = MaterialTheme.colorScheme.outlineVariant)
                        FoldFooter(
                            label = "",
                            open = stopsOpen,
                            onToggle = { stopsOpen = !stopsOpen },
                            modifier = Modifier.padding(start = CARD_START)
                                .timelineNode(*(if (stopsOpen) emptyArray() else Array(detail.intermediateStops.size) { TimelineNode.Stop(index, it + 1) })),
                            leading = {
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val n = detail.intermediateStops.size
                                    Text(t.plural("directions.leg.stops", n, mapOf("n" to n.toString())), style = MaterialTheme.typography.labelLarge)
                                    Text(longDuration(segment.duration), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = muted)
                                }
                            },
                        )
                        HorizontalDivider(Modifier.padding(start = CARD_START), color = MaterialTheme.colorScheme.outlineVariant)
                        DisclosureContent(stopsOpen) {
                            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                detail.intermediateStops.forEachIndexed { k, stop ->
                                    IntermediateStop(stop, line, use24Hour, TimelineNode.Stop(index, k + 1), reached = passed == k + 1, Modifier.alpha(faded(k + 1)))
                                }
                            }
                        }
                    }
                }
                detail.arrivalStop?.let {
                    StopRow(it, t("directions.leg.getOff"), formatClock(segment.endTime, use24Hour), line, TimelineNode.Stop(index, detail.intermediateStops.size + 1))
                }
                FlowRow(Modifier.padding(start = CONTENT_START, end = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val parts = listOfNotNull(
                        longDuration(segment.duration).takeIf { detail.intermediateStops.isEmpty() },
                        detail.agencyName,
                    )
                    if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
                    if (detail.carryingVehicle) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val bike = cssColor(getTravelModeColor("cycling"))
                        LucideIcon("Bike", 12.dp, tint = bike)
                        Text(t("directions.leg.bringBike"), style = MaterialTheme.typography.bodySmall, color = bike)
                    }
                }
                live?.footer?.invoke()
                if (live?.feedAlerts != true) detail.alerts.forEach { alert ->
                    val warning = warningColors()
                    val (ink, container) = when (alert.severity) {
                        "severe" -> MaterialTheme.colorScheme.onErrorContainer to MaterialTheme.colorScheme.errorContainer
                        "warning" -> warning.ink to warning.container
                        else -> muted to MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    Row(
                        Modifier.padding(start = CARD_START + 2.dp, end = 12.dp).fillMaxWidth().background(container, RoundedCornerShape(8.dp)).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LucideIcon("TriangleAlert", 14.dp, Modifier.padding(top = 2.dp), tint = ink)
                        Column {
                            alert.headerText?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = ink) }
                            alert.descriptionText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
            }
        }
    }
}

/** Where you get on or off: a stop dot on the rail, the stop, what you do there and the platform, and the time. */
@Composable
private fun StopRow(
    stop: TransitStop,
    verb: String,
    time: String,
    line: Color,
    node: TimelineNode,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    Box(modifier.fillMaxWidth()) {
        RailDot(line, 10.dp, top = 5.dp, Modifier.timelineNode(node))
        Row(Modifier.padding(start = CONTENT_START, end = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stop.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    verb + (stop.platformCode?.let { " · " + t("directions.leg.platform", mapOf("code" to it)) } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(time, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold)
                trailing?.invoke()
            }
        }
    }
}

@Composable
private fun IntermediateStop(stop: TransitStop, line: Color, use24Hour: Boolean, node: TimelineNode, reached: Boolean, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Box(modifier.fillMaxWidth()) {
        RailDot(line, 6.dp, top = 5.dp, Modifier.timelineNode(node))
        Row(Modifier.padding(start = CONTENT_START, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stop.name,
                style = MaterialTheme.typography.bodySmall,
                color = if (reached) MaterialTheme.colorScheme.onSurface else muted,
                fontWeight = if (reached) FontWeight.Medium else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            stop.arrivalTime?.let { at: Instant ->
                Text(formatClock(at, use24Hour), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = muted)
            }
        }
    }
}

/** A stop's dot, centred on the rail. */
@Composable
private fun RailDot(color: Color, size: Dp, top: Dp, modifier: Modifier = Modifier) {
    Box(Modifier.offset(x = RAIL_COLUMN / 2 - size / 2, y = top).then(modifier).size(size).background(color, CircleShape))
}
