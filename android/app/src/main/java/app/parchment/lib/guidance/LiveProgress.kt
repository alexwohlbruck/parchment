package app.parchment.lib.guidance

import kotlin.math.roundToInt

/** How a stretch of the live notification's bar is coloured. */
enum class LiveSegmentKind {
    /** Driving, walking or cycling on a route with no rides: the accent. */
    Travel,

    /** A ride, in its line's colour. */
    Ride,

    /** A walk between rides: neutral. */
    Walk,
}

data class LiveSegment(val length: Int, val kind: LiveSegmentKind, val lineColor: String? = null)

enum class LivePointKind { Waypoint, Board, Alight }

data class LivePoint(val position: Int, val kind: LivePointKind)

/** The bar of a guidance notification: segments in route metres, the points on them, and the travel mode at the start. */
data class LiveProgress(val segments: List<LiveSegment>, val points: List<LivePoint>) {
    val total: Int get() = segments.sumOf { it.length }

    /** [travelled] metres as a position on the bar, quantized to whole percents so it only changes 100 times a route. */
    fun position(travelled: Double): Int {
        val total = total
        if (total <= 0) return 0
        val percent = (travelled / total * 100).toInt().coerceIn(0, 100)
        return (total.toLong() * percent / 100).toInt()
    }
}

private fun isRide(segment: NavSegment) = segment.mode == "transit"

/**
 * The bar for a leg (23c): one segment per stretch of the route, length proportional to distance, with neighbours of the
 * same look merged. Rides take their line colour and walks between them go neutral; a route with no rides is all accent.
 * Points mark where the mode changes on a route with no rides, and each ride's boarding and get-off stops.
 */
fun liveProgress(segments: List<NavSegment>): LiveProgress {
    val transit = segments.any(::isRide)
    val bars = mutableListOf<LiveSegment>()
    val points = mutableListOf<LivePoint>()
    var offset = 0
    segments.forEachIndexed { i, segment ->
        val length = (segment.endDistance - segment.startDistance).roundToInt().coerceAtLeast(0)
        if (length == 0) return@forEachIndexed
        val bar = when {
            isRide(segment) -> LiveSegment(length, LiveSegmentKind.Ride, segment.lineColor)
            transit -> LiveSegment(length, LiveSegmentKind.Walk)
            else -> LiveSegment(length, LiveSegmentKind.Travel)
        }
        val last = bars.lastOrNull()
        if (last != null && last.kind == bar.kind && last.lineColor == bar.lineColor && bar.kind != LiveSegmentKind.Ride) {
            bars[bars.lastIndex] = last.copy(length = last.length + length)
        } else {
            bars += bar
        }
        when {
            isRide(segment) -> {
                points += LivePoint(offset, LivePointKind.Board)
                points += LivePoint(offset + length, LivePointKind.Alight)
            }
            !transit && i > 0 && segments[i - 1].mode != segment.mode -> points += LivePoint(offset, LivePointKind.Waypoint)
        }
        offset += length
    }
    return LiveProgress(bars, points.filter { it.position in 1 until offset }.distinct())
}

/** What the status-bar chip shows: a short text, or a count down to a departure that ticks on its own. */
sealed interface LiveChip {
    data class Text(val text: String) : LiveChip

    data class CountDown(val atMs: Long) : LiveChip
}

/**
 * The chip for a transit stage: stops left while riding, the get-off prompt once it's time, and a count down to the
 * departure while walking to the stop or waiting. Null when the stage has nothing to count.
 */
fun transitChip(stage: TransitStage, stops: (Int) -> String, getOff: String): LiveChip? = when (stage) {
    is TransitStage.Riding -> if (stage.alighting) LiveChip.Text(getOff) else LiveChip.Text(stops(stage.stopsLeft))
    is TransitStage.ToStop, is TransitStage.Wait -> LiveChip.CountDown((stage as TransitStage.Boarding).departureMs.toLong())
    is TransitStage.MissedVehicle, is TransitStage.MissedStop -> null
}
