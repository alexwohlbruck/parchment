package app.parchment.lib.directions

import app.parchment.lib.geo.haversineMeters
import java.time.Instant
import kotlin.math.max
import kotlin.math.roundToInt

// The web's lib/directions/trip-strip.ts: a trip along its timeline, one bar per leg, and the ground the traveller climbs on
// the legs they power.

/** Less climbing than this across the trip, and the profile is a flat line not worth the room. */
const val MIN_PROFILE_GAIN_METERS = 10.0

/** The profile never stretches less height than this, so a gentle street doesn't read as a mountain. */
private const val MIN_PROFILE_RANGE_METERS = 15.0

/** A walk across a station forecourt has no hill worth drawing, and its elevation data is often noise. */
private const val MIN_PROFILE_SECONDS = 180.0
private const val SMOOTH_WINDOW = 5

/** Profile samples per unit of strip width. */
private const val SAMPLES_PER_WIDTH = 140

data class StripPoint(val lat: Double, val lng: Double, val elevation: Double?)

data class StripSegment(
    val mode: String,
    val startTime: Instant,
    val endTime: Instant,
    val duration: Double,
    val waitSeconds: Double? = null,
    val distance: Double? = null,
    val lineColor: String? = null,
    val geometry: List<StripPoint> = emptyList(),
    val totalElevationGain: Double? = null,
    val hazards: List<RouteHazard> = emptyList(),
    val edgeSegments: List<RouteEdgeSegment> = emptyList(),
)

/** Start, end of the moving part, and end including any wait, as fractions of the trip. */
data class StripLeg(val index: Int, val mode: String, val lineColor: String?, val x0: Double, val x1: Double, val xEnd: Double)

/** x along the strip and y in 0–1, 1 the highest ground on the trip. */
data class StripProfile(val index: Int, val points: List<Pair<Double, Double>>)

data class StripMarker(val index: Int, val x: Double, val kind: String)

data class TripStripModel(val legs: List<StripLeg>, val profiles: List<StripProfile>, val markers: List<StripMarker>)

private data class TrackPoint(val d: Double, val e: Double)

private fun selfPowered(mode: String) = mode == "walking" || mode == "cycling" || mode == "biking"

private fun StripSegment.profiled() = selfPowered(mode) && duration - (waitSeconds ?: 0.0) >= MIN_PROFILE_SECONDS

private fun elevationTrack(geometry: List<StripPoint>): List<TrackPoint> {
    val track = mutableListOf<TrackPoint>()
    var d = 0.0
    geometry.forEachIndexed { i, p ->
        if (i > 0) d += haversineMeters(geometry[i - 1].lat, geometry[i - 1].lng, p.lat, p.lng)
        p.elevation?.let { track += TrackPoint(d, it) }
    }
    return track
}

private fun smooth(track: List<TrackPoint>): List<TrackPoint> {
    val half = SMOOTH_WINDOW / 2
    return track.mapIndexed { i, p ->
        val window = track.subList(max(0, i - half), minOf(track.size, i + half + 1))
        TrackPoint(p.d, window.sumOf { it.e } / window.size)
    }
}

/** Elevation at distance [d], interpolated along an ordered track. */
private fun sample(track: List<TrackPoint>, d: Double): Double {
    val after = track.indexOfFirst { it.d >= d }
    if (after <= 0) return if (after == 0) track[0].e else track.last().e
    val a = track[after - 1]
    val b = track[after]
    val span = (b.d - a.d).takeIf { it != 0.0 } ?: 1.0
    return a.e + ((d - a.d) / span) * (b.e - a.e)
}

/** Earliest start to latest end, in epoch ms: re-timing can leave segments out of clock order. */
fun stripSpan(segments: List<StripSegment>): Pair<Long, Long> =
    segments.minOf { it.startTime.toEpochMilli() } to segments.maxOf { it.endTime.toEpochMilli() }

fun tripStrip(segments: List<StripSegment>): TripStripModel {
    if (segments.isEmpty()) return TripStripModel(emptyList(), emptyList(), emptyList())
    val (t0, end) = stripSpan(segments)
    val span = (end - t0).takeIf { it != 0L }?.toDouble() ?: 1.0
    fun at(time: Instant) = (time.toEpochMilli() - t0) / span

    val legs = segments.mapIndexed { index, segment ->
        val x0 = at(segment.startTime)
        val xEnd = at(segment.endTime)
        val moving = max(0.0, segment.duration - (segment.waitSeconds ?: 0.0)) * 1000 / span
        StripLeg(index, segment.mode, segment.lineColor, x0, minOf(xEnd, x0 + moving), xEnd)
    }

    val markers = segments.flatMapIndexed { index, segment ->
        val distance = segment.distance
        if (!selfPowered(segment.mode) || distance == null || distance == 0.0) return@flatMapIndexed emptyList()
        val leg = legs[index]
        headsUpHazards(segment.mode, segment.hazards).map { StripMarker(index, leg.x0 + (it.startDistance / distance) * (leg.x1 - leg.x0), it.kind) }
    }

    val gain = segments.sumOf { if (it.profiled()) it.totalElevationGain ?: 0.0 else 0.0 }
    if (gain < MIN_PROFILE_GAIN_METERS) return TripStripModel(legs, emptyList(), markers)

    val tracks = segments.map { if (it.profiled()) smooth(elevationTrack(it.geometry)) else emptyList() }
    val all = tracks.flatten().map { it.e }
    if (all.isEmpty()) return TripStripModel(legs, emptyList(), markers)
    val lo = all.min()
    val range = max(all.max() - lo, MIN_PROFILE_RANGE_METERS)

    val profiles = tracks.mapIndexedNotNull { index, track ->
        if (track.size < 2) return@mapIndexedNotNull null
        val leg = legs[index]
        val length = track.last().d
        val n = max(6, ((leg.x1 - leg.x0) * SAMPLES_PER_WIDTH).let { kotlin.math.floor(it + 0.5) }.roundToInt())
        StripProfile(index, (0..n).map { k ->
            val f = k.toDouble() / n
            (leg.x0 + f * (leg.x1 - leg.x0)) to (sample(track, f * length) - lo) / range
        })
    }
    return TripStripModel(legs, profiles, markers)
}

/** Where on the strip a traveller [offset] metres into segment [index] is. */
fun stripX(model: TripStripModel, segments: List<StripSegment>, index: Int, offset: Double): Double {
    val leg = model.legs.getOrNull(index) ?: return 0.0
    val distance = segments.getOrNull(index)?.distance
    val f = if (distance != null && distance != 0.0) (offset / distance).coerceIn(0.0, 1.0) else 0.0
    return leg.x0 + f * (leg.x1 - leg.x0)
}

/** Whether a leg can be coloured by [profile]: a leg on foot or bike, of a mode the profile covers, with edge data. */
fun canColorBy(segment: StripSegment, profile: RouteProfileType): Boolean =
    selfPowered(segment.mode) && segment.edgeSegments.isNotEmpty() && PROFILE_TABS.first { it.id == profile }.modes.contains(canonicalMode(segment.mode))

/** The profiles at least one leg of the trip can be coloured by, in menu order. */
fun tripProfiles(segments: List<StripSegment>): List<RouteProfileType> =
    PROFILE_TABS.map { it.id }.filter { id -> segments.any { canColorBy(it, id) } }

data class ColorRun(val x0: Double, var x1: Double, val color: String)

/** A leg's stretches by [profile] colour, as strip fractions; neighbouring edges of one colour are merged. */
fun colorRuns(segment: StripSegment, leg: StripLeg, profile: RouteProfileType): List<ColorRun> {
    val distance = segment.distance?.takeIf { it != 0.0 } ?: segment.edgeSegments.lastOrNull()?.endDistance
    if (distance == null || distance == 0.0 || !canColorBy(segment, profile)) return emptyList()
    fun x(d: Double) = leg.x0 + (d / distance).coerceIn(0.0, 1.0) * (leg.x1 - leg.x0)
    val runs = mutableListOf<ColorRun>()
    for (edge in segment.edgeSegments) {
        val color = getEdgeColor(profile, edge)
        val last = runs.lastOrNull()
        if (last?.color == color) last.x1 = x(edge.endDistance) else runs += ColorRun(x(edge.startDistance), x(edge.endDistance), color)
    }
    return runs
}

/** Space kept on each side of the live marker's centre. */
const val MARKER_CLEARANCE = 9.0

/**
 * Where a ride's bullet starts on the bar: at its boarding point, slid past the live [marker] while the marker would cover it;
 * null when the ride is too short to hold it past the marker.
 */
fun badgeLeading(rideStart: Double, rideEnd: Double, width: Double, marker: Double?): Double? {
    if (marker == null) return rideStart
    val clearFrom = marker - MARKER_CLEARANCE
    val clearTo = marker + MARKER_CLEARANCE
    if (rideStart + width < clearFrom || rideStart > clearTo) return rideStart
    return clearTo.takeIf { it + width <= max(rideEnd, rideStart + width) }
}
