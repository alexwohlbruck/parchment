package app.parchment.components.directions.trip

import app.parchment.components.transit.trip.TransitLegLive
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import app.parchment.lib.directions.isPastEntry
import app.parchment.lib.directions.segmentAfter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.cssColor
import app.parchment.components.library.iconPackOf
import app.parchment.components.transit.trip.TransitLegCard
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.directions.LegDetail
import app.parchment.lib.directions.TimelineEntry
import app.parchment.lib.directions.TripPlaceStop
import app.parchment.lib.directions.placeRecord
import app.parchment.lib.directions.railColorAt
import app.parchment.lib.directions.verbOf
import app.parchment.lib.i18n.Translate
import app.parchment.lib.place.PlaceDisplay
import app.parchment.types.TripOption
import java.time.Instant

/** What the timeline needs besides the trip: the page's open legs, the pressed instruction, and how to format. */
class TripTimelineUi(
    val openLegs: Set<Int>,
    val onOpenLeg: (Int, Boolean) -> Unit,
    val highlighted: Pair<Int, Int>?,
    val onHighlight: (Pair<Int, Int>?) -> Unit,
    val premium: Boolean,
    val metric: Boolean,
    val distance: DistanceFormat,
    val clock: (Instant) -> String,
    val placeDisplay: (TripPlaceStop) -> PlaceDisplay?,
    val onUnlock: (String) -> Unit,
    val live: TripLiveSlots? = null,
    /** Guidance's traveller (14e's live timeline); null on the trip page. */
    val progress: TimelineProgress? = null,
)

/** Where the traveller is on the timeline while guiding: their segment, metres into it, and the ride being ridden. */
data class TimelineProgress(val current: Int, val offset: Double? = null, val ridingSegment: Int? = null, val ridingPassed: Int = 0) {
    /** Stops reached on ride [segment], counting the boarding stop: the riding stage's count, all of a ride behind, else none. */
    fun passedStops(segment: Int): Int? = when {
        segment == ridingSegment -> ridingPassed
        segment < current -> Int.MAX_VALUE
        else -> null
    }
}

/** 14c's additions by segment index: a note above a ride, a ride's live parts, and the station guidance on a walk. */
class TripLiveSlots(
    val aboveRide: @Composable (Int) -> Unit,
    val ride: (Int) -> TransitLegLive?,
    val walkGuidance: (Int) -> (@Composable () -> Unit)?,
)

/**
 * The web's `TripTimeline`: the stops, pickups and plan-made stops on a rail, with a card per leg between them. Each row
 * draws its own stretch of rail, coloured by the leg it runs along. M3: [Lists](https://m3.material.io/components/lists/overview).
 */
fun LazyListScope.tripTimeline(
    trip: TripOption,
    entries: List<TimelineEntry<TripStop>>,
    details: List<LegDetail>,
    t: Translate,
    ui: TripTimelineUi,
) {
    entries.forEachIndexed { i, entry ->
        item(key = entryKey(entry), contentType = entry::class) { TripTimelineRow(trip, entries, i, details, t, ui) }
    }
}

/**
 * The timeline as a plain column, for guidance's sheet: completed rows (`isPastEntry`) fold behind Show completed and draw
 * at half strength when shown.
 */
@Composable
fun TripTimeline(
    trip: TripOption,
    entries: List<TimelineEntry<TripStop>>,
    details: List<LegDetail>,
    t: Translate,
    ui: TripTimelineUi,
    pastShown: Boolean,
    onPastShown: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val past = entries.map { isPastEntry(it, ui.progress?.current, trip.segments.size) }
    Column(modifier) {
        if (past.any { it }) Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onPastShown(!pastShown) }.padding(horizontal = 24.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                t(if (pastShown) "directions.leg.hideCompleted" else "directions.leg.showCompleted"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        entries.forEachIndexed { i, entry ->
            if (pastShown || !past[i]) key(entryKey(entry)) {
                Box(Modifier.alpha(if (past[i]) 0.5f else 1f)) { TripTimelineRow(trip, entries, i, details, t, ui) }
            }
        }
    }
}

/** One row of the timeline: a stop, a plan-made stop, a pickup or a leg's card, with its stretch of rail. */
@Composable
private fun TripTimelineRow(
    trip: TripOption,
    entries: List<TimelineEntry<TripStop>>,
    i: Int,
    details: List<LegDetail>,
    t: Translate,
    ui: TripTimelineUi,
) {
    val segmentOf = { e: TimelineEntry<TripStop> -> (e as? TimelineEntry.Segment)?.let { trip.segments[it.segmentIndex].let { s -> s.mode to s.lineColor } } }
    val entry = entries[i]
    val railAbove = railColor(railColorAt(entries, i, above = true, segmentOf))
    val railBelow = railColor(railColorAt(entries, i, above = false, segmentOf))
    val padding = Modifier.padding(horizontal = 16.dp)
    when (entry) {
        is TimelineEntry.Stop -> StopRow(
            entry.wp,
            ui.clock,
            nodeAt(entries, i),
            padding.rail(railAbove.takeIf { i > 0 }, railAbove.takeIf { i < entries.lastIndex }, 18.dp),
        )
        is TimelineEntry.PlaceStop -> PlaceStopRow(
            entry.stop,
            trip.segments.getOrNull(entry.stop.segmentIndex)?.mode,
            ui,
            t,
            nodeAt(entries, i),
            padding.rail(railAbove, railBelow, 18.dp),
        )
        is TimelineEntry.Pickup -> PickupRow(entry, railAbove, ui, t, nodeAt(entries, i), padding.rail(railAbove, railBelow, 20.dp))
        is TimelineEntry.Segment -> {
            val segment = trip.segments[entry.segmentIndex]
            val detail = details[entry.segmentIndex]
            if (segment.mode == "transit" && !segment.lineName.isNullOrEmpty()) {
                Column {
                    ui.live?.aboveRide?.invoke(entry.segmentIndex)
                    TransitLegCard(
                        segment, detail, railAbove.takeIf { i > 0 }, padding, ui.live?.ride?.invoke(entry.segmentIndex),
                        index = entry.segmentIndex, passed = ui.progress?.passedStops(entry.segmentIndex),
                    )
                }
            } else {
                LegCard(
                    segment = segment,
                    detail = detail,
                    segmentIndex = entry.segmentIndex,
                    title = legTitle(trip, details, entries, i, t),
                    railAbove = railAbove.takeIf { i > 0 },
                    open = entry.segmentIndex in ui.openLegs,
                    onOpenChange = { ui.onOpenLeg(entry.segmentIndex, it) },
                    highlighted = ui.highlighted,
                    onHighlight = ui.onHighlight,
                    premium = ui.premium,
                    metric = ui.metric,
                    distance = ui.distance,
                    arrival = walkArrival(details, trip, entry.segmentIndex, t),
                    onUnlock = ui.onUnlock,
                    modifier = padding,
                    guidance = ui.live?.walkGuidance?.invoke(entry.segmentIndex),
                    progress = ui.progress?.takeIf { it.current == entry.segmentIndex }?.offset,
                )
            }
        }
    }
}

/** The point of the route a stop row stands for: the start of the next leg, or the end of the one it follows. */
private fun nodeAt(entries: List<TimelineEntry<TripStop>>, i: Int): TimelineNode =
    entries.drop(i + 1).firstNotNullOfOrNull { (it as? TimelineEntry.Segment)?.let { s -> TimelineNode.At(s.segmentIndex, 0.0) } }
        ?: TimelineNode.End(segmentAfter(entries[i]))

@Composable
private fun railColor(hex: String?): Color = hex?.let(::cssColor) ?: emptyRail()

private fun entryKey(entry: TimelineEntry<TripStop>): String = when (entry) {
    is TimelineEntry.Stop -> "stop-${entry.waypointIndex}-${entry.wp.id}"
    is TimelineEntry.PlaceStop -> "place-${entry.stop.id}"
    is TimelineEntry.Pickup -> "pickup-${entry.segmentIndex}"
    is TimelineEntry.Segment -> "seg-${entry.segmentIndex}"
}

/** Where a leg takes you: the dock, or the next stop, vehicle or ride on the timeline. */
private fun targetOf(trip: TripOption, details: List<LegDetail>, entries: List<TimelineEntry<TripStop>>, index: Int, t: Translate): String? {
    val entry = entries[index] as TimelineEntry.Segment
    details[entry.segmentIndex].shared?.toStationName?.let { return it }
    return when (val next = entries.getOrNull(index + 1)) {
        null -> null
        is TimelineEntry.PlaceStop -> next.stop.label
        is TimelineEntry.Pickup -> t("directions.leg.yourVehicle", mapOf("vehicle" to next.vehicle))
        is TimelineEntry.Stop -> next.wp.title.ifEmpty { null }
        is TimelineEntry.Segment -> {
            val segment = trip.segments[next.segmentIndex]
            if (segment.mode == "transit") details[next.segmentIndex].departureStop?.name else details[next.segmentIndex].startLabel
        }
    }
}

/** "Walk to Union Station", or plain "Walk" without a target (`legTitle`). */
private fun legTitle(trip: TripOption, details: List<LegDetail>, entries: List<TimelineEntry<TripStop>>, index: Int, t: Translate): String {
    val segment = trip.segments[(entries[index] as TimelineEntry.Segment).segmentIndex]
    val verb = verbOf(segment.mode, segment.sharedVehicleType) ?: return segment.mode
    val target = targetOf(trip, details, entries, index, t)
    return if (target != null) t("directions.leg.to.$verb", mapOf("place" to target)) else t("directions.leg.plain.$verb")
}

/** What a walk into a ride says at its end: the stop it reaches. The station's signs come with 14c's station guidance. */
private fun walkArrival(details: List<LegDetail>, trip: TripOption, index: Int, t: Translate): String? {
    if (trip.segments.getOrNull(index + 1)?.mode != "transit") return null
    return details[index + 1].departureStop?.name?.let { t("directions.arriveAtStop", mapOf("stop" to it)) }
}

/** A requested stop: its node on the rail, a compact place row, and the time it's reached. */
@Composable
private fun StopRow(stop: TripStop, clock: (Instant) -> String, node: TimelineNode, modifier: Modifier) {
    Row(modifier.fillMaxWidth().padding(bottom = ROW_GAP)) {
        Box(Modifier.width(RAIL_COLUMN).padding(top = 4.dp).timelineNode(node)) { WaypointNode(stop, WaypointNodeSize.Rail) }
        PlaceRow(stop.title, stop.detail, stop.time?.let(clock), Modifier.padding(start = 10.dp))
    }
}

/** A name, an optional second line, and a time at the end of the first. */
@Composable
private fun PlaceRow(title: String, detail: String?, time: String?, modifier: Modifier) {
    Column(modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            time?.let { Text(it, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")) }
        }
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

/** A stop the plan makes: lock up after a ride, park after a drive, else the place itself. */
@Composable
private fun PlaceStopRow(stop: TripPlaceStop, mode: String?, ui: TripTimelineUi, t: Translate, node: TimelineNode, modifier: Modifier) {
    val display = ui.placeDisplay(stop)
    val detail = display?.summary ?: display?.placeType
    val verb = when (mode) {
        "cycling", "biking" -> t("directions.leg.handoff.lockUp")
        "driving" -> t("directions.leg.handoff.park")
        else -> null
    }
    Row(modifier.fillMaxWidth().padding(bottom = ROW_GAP)) {
        Box(Modifier.width(RAIL_COLUMN).padding(top = 4.dp)) {
            ItemIcon(
                icon = display?.icon ?: "MapPin",
                modifier = Modifier.size(28.dp).border(2.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape).timelineNode(node),
                iconPack = iconPackOf(display?.iconPack),
                customColor = display?.customColor,
                size = ItemIconSize.Sm,
                variant = ItemIconVariant.Solid,
                shape = ItemIconShape.Circle,
            )
        }
        if (verb != null) HandoffPill(verb, Modifier.padding(start = 10.dp), label = stop.label, detail = detail, time = stop.time?.let(ui.clock))
        else PlaceRow(stop.label, detail, stop.time?.let(ui.clock), Modifier.padding(start = 10.dp))
    }
}

/** Walking up to your own car or bike: a small ring on the rail, then Get in or Get on. */
@Composable
private fun PickupRow(pickup: TimelineEntry.Pickup, ring: Color, ui: TripTimelineUi, t: Translate, node: TimelineNode, modifier: Modifier) {
    val key = if (pickup.mode == "driving") "directions.leg.handoff.getIn" else "directions.leg.handoff.getOn"
    Row(modifier.fillMaxWidth().padding(bottom = ROW_GAP)) {
        Box(Modifier.width(RAIL_COLUMN).padding(top = 12.dp), contentAlignment = Alignment.TopCenter) { RingNode(ring, 16.dp, Modifier.timelineNode(node)) }
        HandoffPill(
            t(key, mapOf("vehicle" to pickup.vehicle)),
            Modifier.padding(start = 10.dp),
            icon = if (pickup.mode == "driving") "CarFront" else "Bike",
            label = pickup.label,
            time = pickup.time?.let(ui.clock),
        )
    }
}

@Composable
private fun RingNode(color: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
            .padding(2.dp)
            .border(3.dp, color, CircleShape),
    )
}

/** The place a plan-made stop is at, for its icon and second line. */
fun placeStopDisplay(stop: TripPlaceStop, toDisplay: (app.parchment.types.Place) -> PlaceDisplay): PlaceDisplay? = stop.placeRecord()?.let(toDisplay)
