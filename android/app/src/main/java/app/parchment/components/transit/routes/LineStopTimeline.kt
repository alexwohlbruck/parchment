package app.parchment.components.transit.routes

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.shimmer
import app.parchment.lib.transit.routeHex
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.transit.bullets.dimmedBullet
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.StopRouteRef
import app.parchment.lib.transit.isPassed
import app.parchment.lib.transit.isRunningAt
import app.parchment.lib.transit.stopBullets
import app.parchment.lib.transit.timeAt
import app.parchment.types.RouteDetail
import app.parchment.types.RouteDetailStop
import java.time.Instant
import kotlin.math.floor
import kotlin.math.roundToInt

/** The spine's column, the side gutter, and where each row's dot sits below its top: the middle of the name's first line. */
private val SIDE = 16.dp
private val COLUMN = 28.dp
private val DOT_CENTER = 24.dp
private val MARKER = 22.dp

/** What the timeline draws each stop against. */
class LineTimeline(
    val line: RouteDetail,
    val stops: List<RouteDetailStop>,
    val times: Map<String, Instant>,
    val now: Instant,
    /** The followed run's place on the list as a fractional stop index, from its timetable. */
    val marker: Double?,
    val runningAt: Map<String, Set<String>>,
    val boardsRead: Set<String>,
    /** Live vehicles at their fractional stop index (15d); [selectedVehicle] stands out and the spine mutes behind it. */
    val vehicles: List<TimelineVehicle> = emptyList(),
    val selectedVehicle: String? = null,
    val onVehicle: (String) -> Unit = {},
)

data class TimelineVehicle(val id: String, val position: Double)

/**
 * The line's stops in order (`TransitRouteDetailPanel.vue`'s timeline) as Google Maps lists a line: the spine and dots
 * in the line's colour down a leading column, the name opening the station, the other lines there as bullets opening
 * theirs (dimmed where they aren't running), and the followed run's time at each call, with its timetable position
 * on the spine.
 */
fun LazyListScope.lineStops(timeline: LineTimeline, clock: (Instant) -> String, onOpenStop: (RouteDetailStop) -> Unit, onOpenLine: (String) -> Unit) {
    itemsIndexed(timeline.stops, key = { _, stop -> "stop-${stop.stopId}" }) { index, stop ->
        StopRow(timeline, index, stop, clock, onOpenStop, onOpenLine, Modifier.animateItem())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopRow(
    timeline: LineTimeline,
    index: Int,
    stop: RouteDetailStop,
    clock: (Instant) -> String,
    onOpenStop: (RouteDetailStop) -> Unit,
    onOpenLine: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val portolan = LocalAppContainer.current.portolanStore
    val version by portolan.version.collectAsStateWithLifecycle()
    val stops = timeline.stops
    val last = stops.lastIndex
    val terminus = index == 0 || index == last
    val selectedAt = timeline.vehicles.firstOrNull { it.id == timeline.selectedVehicle }?.position
    val passed = isPassed(index, stops, timeline.times, timeline.now, selectedAt)
    val before = index > 0 && isPassed(index - 1, stops, timeline.times, timeline.now, selectedAt)
    val time = timeAt(stop, timeline.times)
    val lineColor = rememberLineColor(timeline.line.routeColor)
    val muted = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val passedFill = MaterialTheme.colorScheme.surfaceVariant
    val bullets = remember(stop, version) {
        val refs = stop.routes.filter { it.routeId != timeline.line.routeId }
            .map { StopRouteRef(it.routeId, it.routeShortName, it.routeLongName, it.routeType, it.routeColor, it.routeTextColor) }
        stopBullets(refs, stop.point, portolan::bullet)
    }
    val markerFraction = timeline.marker?.takeIf { floor(it).toInt() == index && index < last }?.let { it - index }
    var height by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    Box(modifier.fillMaxWidth().then(if (markerFraction != null) Modifier.zIndex(1f) else Modifier).onSizeChanged { height = it.height }) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .drawBehind {
                    val x = (SIDE + COLUMN / 2).toPx()
                    val y = DOT_CENTER.toPx()
                    val w = 3.dp.toPx()
                    if (index > 0) drawLine(if (before) muted else lineColor, Offset(x, 0f), Offset(x, y), w)
                    if (index < last) drawLine(if (passed) muted else lineColor, Offset(x, y), Offset(x, size.height), w)
                    val r = (if (terminus) 5.5.dp else 4.5.dp).toPx()
                    drawCircle(if (passed) passedFill else surface, r, Offset(x, y))
                    drawCircle(if (passed) muted else lineColor, r, Offset(x, y), style = Stroke(2.dp.toPx()))
                }
                .padding(start = SIDE + COLUMN + 8.dp, end = SIDE, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f).alignByBaseline(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stop.stopName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (terminus) FontWeight.SemiBold else null,
                    color = if (passed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clickable(role = Role.Button) { onOpenStop(stop) },
                )
                if (bullets.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        bullets.forEach { (route, bullet) ->
                            val running = isRunningAt(route.routeId, stop.stopId, timeline.boardsRead, timeline.runningAt)
                            val transfer = stop.routes.firstOrNull { it.routeId == route.routeId }
                            val title = listOfNotNull(
                                transfer?.routeLongName?.ifEmpty { null } ?: route.shortName?.ifEmpty { null } ?: route.routeId,
                                t("place.transit.transfer").takeIf { transfer?.via == "transfer" },
                                t("place.transit.notRunning").takeIf { !running },
                            ).joinToString(" — ")
                            RouteBullet(
                                bullet.label, bullet.color, bullet.textColor,
                                Modifier.clickable(role = Role.Button) { onOpenLine(route.routeId) }.dimmedBullet(!running),
                                BulletSize.Sm, bullet.shape.id, title = title,
                            )
                        }
                    }
                }
            }
            time?.let {
                val past = it.isBefore(timeline.now)
                Text(
                    clock(it),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (past) null else FontWeight.Medium,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        timeline.vehicles.filter { floor(it.position).toInt() == index && index < last }.forEach { vehicle ->
            val selected = vehicle.id == timeline.selectedVehicle
            val y = with(density) { (DOT_CENTER - MARKER / 2).roundToPx() } + ((vehicle.position - index) * height).roundToInt()
            RouteVehicleDot(
                timeline.line.routeType, timeline.line.routeColor, timeline.line.routeTextColor, MARKER,
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset((SIDE + COLUMN / 2 - MARKER / 2).roundToPx(), y) }
                    .zIndex(if (selected) 2f else 1f)
                    .graphicsLayer { scaleX = if (selected) 1.1f else 1f; scaleY = scaleX }
                    .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                    .clickable(role = Role.Button) { timeline.onVehicle(vehicle.id) },
            )
        }
        markerFraction?.let { fraction ->
            val y = with(density) { (DOT_CENTER - MARKER / 2).roundToPx() } + (fraction * height).roundToInt()
            RouteVehicleDot(
                timeline.line.routeType, timeline.line.routeColor, timeline.line.routeTextColor, MARKER,
                Modifier.align(Alignment.TopStart).offset { IntOffset((SIDE + COLUMN / 2 - MARKER / 2).roundToPx(), y) },
            )
        }
    }
}

/** The line's data colour, else the theme's foreground. */
@Composable
internal fun rememberLineColor(color: String?): Color {
    val fallback = MaterialTheme.colorScheme.onSurface
    return remember(color, fallback) { color?.ifEmpty { null }?.let { cssColor(routeHex(it)) } ?: fallback }
}

/** Skeleton stops while the line loads. */
fun LazyListScope.lineStopsLoading(count: Int = 8) {
    items(count) { LoadingStop() }
}

@Composable
private fun LoadingStop() {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(start = COLUMN / 2 - 5.dp).size(10.dp).shimmer(CircleShape))
        Box(Modifier.padding(start = COLUMN / 2 + 3.dp).fillMaxWidth(0.55f).height(14.dp).shimmer(RoundedCornerShape(4.dp)))
    }
}
