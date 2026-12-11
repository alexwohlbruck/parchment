package app.parchment.components.guidance

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.directions.trip.LocalTimelineNodes
import app.parchment.components.directions.trip.RAIL_COLUMN
import app.parchment.components.directions.trip.StripProgress
import app.parchment.components.directions.trip.TimelineNode
import app.parchment.components.directions.trip.TimelineNodes
import app.parchment.components.directions.trip.TimelineProgress
import app.parchment.components.directions.trip.TripStop
import app.parchment.components.directions.trip.TripStrip
import app.parchment.components.directions.trip.TripTimeline
import app.parchment.components.directions.trip.TripTimelineUi
import app.parchment.components.directions.trip.placeStopDisplay
import app.parchment.components.directions.trip.rememberTripWaypoints
import app.parchment.lib.directions.TimelineEntry
import app.parchment.lib.directions.WaypointRole
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.legDetail
import app.parchment.lib.directions.stripSegments
import app.parchment.lib.directions.timelineLegs
import app.parchment.lib.directions.tripTimelineEntries
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.TimelineAnchor
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.drawnVehicle
import app.parchment.lib.guidance.rideStops
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.timelineY
import app.parchment.lib.guidance.transitSegmentInput
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.placeToDisplay
import app.parchment.stores.place.colorFor
import app.parchment.lib.units.formatDistance
import app.parchment.stores.guidance.GuidanceState
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.TripOption
import kotlin.math.roundToInt

/** Cards redraw at most once per this many metres travelled. */
private const val PROGRESS_STEP = 5.0

private val PUCK_WIDTH = 48.dp

/**
 * The leg in the guidance menu as the trip page shows it, live (`LiveTripTimeline.vue`): the strip with the traveller's place,
 * then the trip timeline from the current leg on, with the vehicle riding the rail between the nodes either side.
 */
@Composable
fun LiveTripTimeline(store: GuidanceStore, state: GuidanceState, metric: Boolean, modifier: Modifier = Modifier) {
    val route = state.route ?: return
    val base = state.trip ?: return
    val passed = state.passedSegments.size
    val trip = remember(base, state.passedSegments, state.segments) { legTrip(base, state) }
    if (trip.segments.size <= 1) return
    val container = LocalAppContainer.current
    val t = rememberTranslate()
    val dark = LocalDarkTheme.current
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val directions by container.directionsStore.state.collectAsStateWithLifecycle()
    val planned = directions.trips?.takeIf { response -> response.trips.any { it.id == base.id } }
    val stops = rememberTripWaypoints(planned?.waypoints?.drop(state.legIndex)?.take(2), trip.startTime, trip.endTime)
    val details = remember(trip) { trip.segments.map(::legDetail) }
    val strip = remember(trip) { trip.stripSegments() }
    val entries: List<TimelineEntry<TripStop>> = remember(trip, stops) {
        val last = trip.segments.last()
        tripTimelineEntries(
            trip.timelineLegs(),
            stops,
            origin = { stubStop("origin", WaypointRole.Origin, t("directions.leg.start"), trip.segments.first().startTime) },
            destination = {
                stubStop("destination", WaypointRole.Destination, details.last().end?.label ?: state.destinationLabel ?: t("directions.leg.destination"), last.endTime)
            },
            stopLabel = t("directions.waypointName.stop"),
        )
    }
    val progress = progressOf(state, route, passed)
    val openLegs = remember { mutableStateListOf<Int>() }
    LaunchedEffect(progress.current) { if (progress.current !in openLegs) openLegs.add(progress.current) }
    var pastShown by rememberSaveable { mutableStateOf(false) }
    val nodes = remember { TimelineNodes() }
    var top by remember { mutableFloatStateOf(0f) }

    Column(modifier.fillMaxWidth()) {
        TripStrip(
            trip, strip, stops, null, dark, Modifier.padding(horizontal = 16.dp),
            progress = progress.offset?.let { StripProgress(progress.current, it) },
        )
        Spacer(Modifier.height(12.dp))
        CompositionLocalProvider(LocalTimelineNodes provides nodes) {
            Box(Modifier.fillMaxWidth().onGloballyPositioned { top = it.positionInRoot().y }) {
                TripTimeline(
                    trip, entries, details, t,
                    TripTimelineUi(
                        openLegs = openLegs.toSet(),
                        onOpenLeg = { i, open -> if (open) openLegs.add(i) else openLegs.remove(i) },
                        highlighted = null,
                        onHighlight = {},
                        premium = state.richGuidance,
                        metric = metric,
                        distance = { formatDistance(it, metric) },
                        clock = { formatClock(it, use24Hour) },
                        placeDisplay = { stop -> placeStopDisplay(stop) { place -> placeToDisplay(place, t, { palette.colorFor(it, dark) }, use24Hour) } },
                        onUnlock = {},
                        progress = progress,
                    ),
                    pastShown = pastShown,
                    onPastShown = { pastShown = it },
                )
                RailPuck(store, state, route, passed, nodes, top)
            }
        }
    }
}

/** The vehicle on the rail, placed each frame from the engine's sample while the timeline is composed (the sheet is open). */
@Composable
private fun RailPuck(store: GuidanceStore, state: GuidanceState, route: NavRoute, passed: Int, nodes: TimelineNodes, top: Float) {
    val density = LocalDensity.current
    val prefs by LocalAppContainer.current.navigationPreferencesStore.guidance.collectAsStateWithLifecycle()
    var s by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(store) {
        while (true) {
            withFrameNanos { }
            s = store.samplePuck()?.s
        }
    }
    val anchors = anchors(nodes.centers, route, state, passed, top)
    val y = s?.let { timelineY(anchors, it) } ?: return
    val choice = drawnVehicle(vehicleChoice(prefs.vehicle, state.travelMode), allow3d = false)
    val width = with(density) { PUCK_WIDTH.toPx() }
    VehicleThumbnail(
        choice,
        Modifier
            .width(PUCK_WIDTH)
            .offset(x = 16.dp + RAIL_COLUMN / 2 - PUCK_WIDTH / 2)
            .graphicsLayer { translationY = y.toFloat() - width * 36f / 56f / 2f }
            .rotate(if (choice.indicator == app.parchment.lib.guidance.VehicleIndicator.Arrow) 180f else 0f),
    )
}

/** Every node drawn on the rail with the route distance it stands for, top to bottom, relative to the timeline's top. */
private fun anchors(centers: Map<TimelineNode, Float>, route: NavRoute, state: GuidanceState, passed: Int, top: Float): List<TimelineAnchor> {
    val rides = HashMap<Int, List<app.parchment.lib.guidance.RideStop>>()
    fun span(segment: Int) = route.segments.getOrNull(segment - passed)
    fun distance(node: TimelineNode): Double? = when (node) {
        is TimelineNode.At -> span(node.segment)?.let { it.startDistance + node.offset }
        is TimelineNode.End -> span(node.segment)?.endDistance
        is TimelineNode.Stop -> {
            val i = node.segment - passed
            state.segments.getOrNull(i)?.takeIf { it.mode == "transit" && span(node.segment) != null }?.let { segment ->
                rides.getOrPut(i) { rideStops(route, i, transitSegmentInput(segment)) }.getOrNull(node.index)?.s
            }
        }
    }
    return centers.mapNotNull { (node, y) -> distance(node)?.let { TimelineAnchor(it, (y - top).toDouble()) } }
        .sortedWith(compareBy({ it.y }, { it.s }))
}

/** The traveller's segment, metres into it in steps, and the ride being ridden. */
private fun progressOf(state: GuidanceState, route: NavRoute, passed: Int): TimelineProgress {
    val s = state.progress?.puck?.s
    val span = s?.let { segmentAt(route, it) }
    val riding = state.transit as? TransitStage.Riding
    return TimelineProgress(
        current = passed + (span?.index ?: 0),
        offset = if (span != null && s != null) ((s - span.startDistance) / PROGRESS_STEP).roundToInt().coerceAtLeast(0) * PROGRESS_STEP else null,
        ridingSegment = riding?.let { it.segmentIndex + passed },
        ridingPassed = riding?.passed ?: 0,
    )
}

/** The leg as a trip of its own, with the segments a reroute left behind first. */
private fun legTrip(trip: TripOption, state: GuidanceState): TripOption {
    val segments = state.passedSegments + state.segments
    return trip.copy(segments = segments, startTime = segments.first().startTime, endTime = segments.last().endTime)
}

/** An end the request didn't name: a hollow ring for the origin, a pin for the destination. */
private fun stubStop(id: String, role: WaypointRole, title: String, time: java.time.Instant) =
    TripStop(id, role, title, time, "MapPin", "lucide", null, ownIcon = false, detail = null)
