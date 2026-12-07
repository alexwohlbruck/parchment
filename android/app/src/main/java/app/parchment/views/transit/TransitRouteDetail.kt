package app.parchment.views.transit

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.TransitLineDrawing
import app.parchment.components.map.TransitLineStop
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.transit.alerts.ServiceAlerts
import app.parchment.components.transit.bullets.rememberOpenTransitLine
import app.parchment.components.transit.departures.rememberBoardFormat
import app.parchment.components.transit.departures.rememberTransitAlerts
import app.parchment.components.transit.routes.LineHeader
import app.parchment.components.transit.routes.LinePhase
import app.parchment.components.transit.routes.LineTimeline
import app.parchment.components.transit.routes.TransitLineState
import app.parchment.components.transit.routes.lineStops
import app.parchment.components.transit.routes.lineStopsLoading
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.shimmer
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.getStationRoute
import app.parchment.lib.recents.transitRouteToRecentPlace
import app.parchment.lib.transit.AlertQuery
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.activeDirection
import app.parchment.lib.transit.alertServiceOverrides
import app.parchment.lib.transit.alertStopSkips
import app.parchment.lib.transit.bulletTextColor
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.isReversed
import app.parchment.lib.transit.lineDirections
import app.parchment.lib.transit.runDestination
import app.parchment.lib.transit.runningAtStops
import app.parchment.lib.transit.runningSlice
import app.parchment.lib.transit.servedRouteStops
import app.parchment.lib.transit.stopShapeDistances
import app.parchment.lib.transit.stopTimes
import app.parchment.lib.transit.timeAt
import app.parchment.lib.transit.timetablePosition
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.router.TransitRouteQuery
import app.parchment.types.GeometryBounds
import app.parchment.types.RouteDetail
import app.parchment.views.map.LocalSheetPeek
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How often the followed run's timetable position moves along the spine. */
private const val MARKER_TICK_MS = 10_000L
private const val FIT_MAX_ZOOM = 15.0
private const val FIT_DURATION_MS = 800
private val PEEK_MARGIN = 12.dp

/**
 * A transit line's page (`TransitRouteDetail.vue` and its panel), as Google Maps shows a line: the bullet and name
 * pinned with the direction and the followed run, then alerts on the line and its stops in order. The map draws the
 * line, cut to the stops it is serving, and frames it above the sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransitRouteDetail(route: Route.TransitRoute) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val reportPeek = LocalSheetPeek.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val portolan = container.portolanStore
    val openLine = rememberOpenTransitLine()
    val clock = rememberBoardFormat().clock
    val state = remember(route.feedId, route.routeId) {
        TransitLineState(
            route.feedId, route.routeId, route.query.direction, route.query.trip.takeIf { route.query.vehicle == null },
            container.transitRoutesService, scope,
            onLoaded = { detail -> scope.launch { recordRecent(container, detail) } },
        )
    }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(state, attempt) { state.load { lineDirections(it.stops, t) } }

    val now by produceState(Instant.now()) {
        while (true) {
            delay(MARKER_TICK_MS)
            value = Instant.now()
        }
    }
    val version by portolan.version.collectAsStateWithLifecycle()
    // Drawn in its curated colour, as its bullet is, when the feed gives the line none of its own.
    val line = remember(state.route, version) {
        state.route?.let { detail ->
            val curated = portolan.bullet(detail.routeId, detail.stops.firstOrNull()?.point, detail.routeType?.let(RouteTypeValue::Gtfs), detail.routeShortName?.ifEmpty { null } ?: detail.routeLongName)
                ?.color?.ifEmpty { null }
            if (curated == null) detail else detail.copy(routeColor = curated, routeTextColor = bulletTextColor(curated))
        }
    }
    val stops = line?.stops.orEmpty()
    val directions = remember(stops, t) { lineDirections(stops, t) }
    val active = activeDirection(state.selectedDirection, directions)
    val alerts = rememberTransitAlerts(line?.let { AlertQuery(route.feedId, routeIds = listOf(route.routeId), includeUpcoming = true) }, now)
    val running = remember(state.runningAt, stops, alerts) { runningAtStops(state.runningAt, stops, alertStopSkips(alerts.inEffect)) }
    val shapeDistance = remember(stops, line?.coordinates) { stopShapeDistances(stops, line?.coordinates) }
    val served = remember(stops, running, state.boardsRead, alerts, shapeDistance) {
        servedRouteStops(stops, line?.routeId, alertServiceOverrides(alerts.inEffect, route.routeId), state.boardsRead, running, shapeDistance)
    }
    val display = if (isReversed(active, directions)) served.asReversed() else served
    val times = remember(state.followedTrip, state.tripCalls) { if (state.followedTrip == null) emptyMap() else stopTimes(state.tripCalls) }
    val marker = if (times.isEmpty()) null else timetablePosition(display.indices.map { it.toDouble() }, display.map { timeAt(it, times)?.toEpochMilli() }, now.toEpochMilli())
    val firstStop = stops.firstOrNull()?.point

    LaunchedEffect(firstStop) {
        portolan.ensureBulletsAt(firstStop)
        portolan.ensureStopIndexAt(firstStop)
    }

    val key = "${route.feedId}/${route.routeId}"
    val drawing = line?.let { detail ->
        TransitLineDrawing(
            key, detail.routeColor, runningSlice(detail.coordinates, served) ?: detail.coordinates,
            served.ifEmpty { detail.stops }.map { TransitLineStop(it.stopName, it.lat, it.lng) },
        )
    }
    DisposableEffect(drawing) {
        canvas.transitLine = drawing
        onDispose { if (canvas.transitLine?.key == key) canvas.transitLine = null }
    }
    DisposableEffect(line) {
        if (line != null) canvas.returnToSelection = { frameLine(canvas, line) }
        onDispose { canvas.returnToSelection = null }
    }
    LaunchedEffect(line) {
        line ?: return@LaunchedEffect
        snapshotFlow { canvas.contentSheetAtRest && canvas.bottomPadding > 0 }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        frameLine(canvas, line)
    }
    LaunchedEffect(active, state.followedTrip) {
        val query = TransitRouteQuery(active.takeIf { state.selectedDirection != null }, state.followedTrip, route.query.vehicle)
        if (query != route.query && navigator.current == route) navigator.replace(route.copy(query = query))
    }

    val openUrl: (String) -> Unit = { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(it)) }
    val list = rememberLazyListState()
    // M3's scrolled top bar: the pinned header lifts to the next container tone once stops pass under it.
    val headerColor by animateColorAsState(
        if (list.canScrollBackward) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        label = "header",
    )
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        when (state.phase) {
            LinePhase.Loading -> loading()
            LinePhase.NotFound -> failure {
                EmptyState(t("place.transit.routeNotFound"), null) {
                    Icon(painterResource(R.drawable.ic_location_off), contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            LinePhase.Unavailable, LinePhase.Offline -> failure {
                val offline = state.phase == LinePhase.Offline
                EmptyState(
                    title = t(if (offline) "offline.emptyState.title" else "place.unavailable.title"),
                    description = t(if (offline) "offline.emptyState.description" else "place.unavailable.description"),
                    action = t("offline.retry") to { attempt++ },
                ) {
                    Icon(painterResource(if (offline) R.drawable.ic_wifi_off else R.drawable.ic_train), contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            LinePhase.Loaded -> if (line != null) {
                stickyHeader(key = "header") {
                    LineHeader(
                        line, firstStop, directions, active, state::setDirection,
                        following = state.followedTrip != null,
                        destination = runDestination(state.tripCalls, stops),
                        onStopFollowing = { state.follow(null) },
                        modifier = Modifier
                            .background(headerColor)
                            .onSizeChanged { reportPeek(route, with(density) { it.height.toDp() } + PEEK_MARGIN) },
                    )
                }
                item(key = "alerts") {
                    ServiceAlerts(alerts, now, t("place.transit.alerts.onThisLine"), openUrl, Modifier.padding(horizontal = 16.dp).padding(top = 8.dp))
                }
                item(key = "stops-title") {
                    Text(t("place.transit.stops"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
                }
                lineStops(
                    LineTimeline(line, display, times, now, marker, running, state.boardsRead),
                    clock,
                    onOpenStop = { stop ->
                        val osm = portolan.osmForStop(state.feedOnestopId, stop.stopId, stop.point)
                        getStationRoute(stop.stopName, stop.lat, stop.lng, osm)?.let(navigator::navigate)
                    },
                    onOpenLine = { routeId -> openLine(route.feedId, routeId, null) },
                )
            }
        }
        item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars).padding(bottom = 16.dp)) }
    }
}

/** Fits the line's shape and every stop above the sheet at half, from straight above, no closer than zoom 15. */
private fun frameLine(canvas: MapCanvasState, line: RouteDetail) {
    val points = line.coordinates.orEmpty().filter { it.size >= 2 }.map { it[1] to it[0] } + line.stops.map { it.lat to it.lng }
    if (points.isEmpty()) return
    canvas.fitVisible(GeometryBounds(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second }), FIT_MAX_ZOOM, FIT_DURATION_MS, flat = true)
}

/** `recordTransitRoute`, once the account's library is open. */
private suspend fun recordRecent(container: app.parchment.AppContainer, line: RouteDetail) {
    container.accountScope.current.first { it != null }
    container.recentsStore.recordEntry(
        transitRouteToRecentPlace(
            line.feedId, line.routeId, line.routeShortName, line.routeLongName, line.routeColor, line.routeTextColor, line.agencyName,
            getRouteTypeKey(line.routeType?.let(RouteTypeValue::Gtfs)),
        ),
    )
}

/** The header's shape and skeleton stops, with the sheet's controls in reach. */
private fun LazyListScope.loading() {
    item(key = "loading-header") {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).shimmer(CircleShape))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth(0.7f).height(18.dp).shimmer(RoundedCornerShape(4.dp)))
                Box(Modifier.fillMaxWidth(0.4f).height(12.dp).shimmer(RoundedCornerShape(4.dp)))
            }
            SheetHeaderControls()
        }
    }
    lineStopsLoading()
}

/** A failure state under the sheet's controls. */
private fun LazyListScope.failure(content: @Composable () -> Unit) {
    item(key = "failure") {
        Column {
            Box(Modifier.fillMaxWidth().padding(end = 4.dp), contentAlignment = Alignment.TopEnd) { SheetHeaderControls() }
            content()
        }
    }
}
