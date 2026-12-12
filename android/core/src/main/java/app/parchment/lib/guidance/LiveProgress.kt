package app.parchment.lib.guidance

import app.parchment.lib.i18n.Translate
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** How a stretch of the live notification's bar is coloured. */
@Serializable
enum class LiveSegmentKind {
    /** The route's main way of travelling: the accent. */
    Travel,

    /** A ride, in its line's colour. */
    Ride,

    /** A walk on a route that mostly isn't one: neutral. */
    Walk,
}

@Serializable
data class LiveSegment(val length: Int, val kind: LiveSegmentKind, val lineColor: String? = null)

@Serializable
enum class LivePointKind {
    /** Boarding a ride after an earlier one. */
    Transfer,

    /** Getting off the last ride. */
    GetOff,
}

/** A moment to act on, drawn in the colour of the [lineColor] ride it belongs to. */
@Serializable
data class LivePoint(val position: Int, val kind: LivePointKind, val lineColor: String? = null)

/** The bar of a guidance notification: segments in route metres and the points on them. */
@Serializable
data class LiveProgress(val segments: List<LiveSegment>, val points: List<LivePoint>) {
    val total: Int get() = segments.sumOf { it.length }

    /** [travelled] metres as a position on the bar, quantized to whole percents so it only changes 100 times a route. */
    fun position(travelled: Double): Int {
        val total = total
        if (total <= 0) return 0
        val percent = (travelled / total * 100).toInt().coerceIn(0, 100)
        return (total.toLong() * percent / 100).toInt()
    }

    /** [percent] of the way along, in route metres. */
    fun atPercent(percent: Int): Int = (total.toLong() * percent / 100).toInt()

    /** The segment under [position]; a boundary belongs to the segment that starts there. */
    fun segmentAt(position: Int): LiveSegment? {
        var end = 0
        segments.forEach { segment ->
            end += segment.length
            if (position < end) return segment
        }
        return segments.lastOrNull()
    }
}

private fun isRide(segment: NavSegment) = segment.mode == "transit"

/** `ProgressStyle` shows at most four points. */
private const val MAX_POINTS = 4

/**
 * The bar for a leg (23c): one segment per stretch of the route, length proportional to distance, with neighbours of the
 * same look merged. Rides take their line colour; walks go neutral unless the whole route is a walk; anything else is
 * the accent. Points mark only what to act on: each transfer onto a later ride, and getting off the last one.
 */
fun liveProgress(segments: List<NavSegment>): LiveProgress {
    val walkIsTravel = segments.all { it.mode == "walking" }
    val bars = mutableListOf<LiveSegment>()
    val rides = mutableListOf<Triple<Int, Int, String?>>()
    var offset = 0
    segments.forEach { segment ->
        val length = (segment.endDistance - segment.startDistance).roundToInt().coerceAtLeast(0)
        if (length == 0) return@forEach
        val bar = when {
            isRide(segment) -> LiveSegment(length, LiveSegmentKind.Ride, segment.lineColor)
            segment.mode == "walking" && !walkIsTravel -> LiveSegment(length, LiveSegmentKind.Walk)
            else -> LiveSegment(length, LiveSegmentKind.Travel)
        }
        val last = bars.lastOrNull()
        if (last != null && last.kind == bar.kind && bar.kind != LiveSegmentKind.Ride) {
            bars[bars.lastIndex] = last.copy(length = last.length + length)
        } else {
            bars += bar
        }
        if (isRide(segment)) rides += Triple(offset, offset + length, segment.lineColor)
        offset += length
    }
    val transfers = rides.drop(1).map { (start, _, color) -> LivePoint(start, LivePointKind.Transfer, color) }
    val getOff = rides.lastOrNull()?.let { (_, end, color) -> LivePoint(end, LivePointKind.GetOff, color) }
    val points = (listOfNotNull(getOff) + transfers).filter { it.position in 1 until offset }.take(MAX_POINTS)
    return LiveProgress(bars, points.sortedBy { it.position })
}

/** What the status-bar chip shows: a short text, or a count down to a departure that ticks on its own. */
sealed interface LiveChip {
    data class Text(val text: String) : LiveChip

    data class CountDown(val atMs: Long) : LiveChip
}

/** Text of this many characters always shows whole in the 96 dp status-bar chip; longer text may be cut or dropped. */
const val CHIP_WHOLE_CHARS = 6

/** The first of [candidates] the chip shows whole, longest wording first; null leaves the chip as its icon. */
fun chipText(candidates: List<String?>): String? =
    candidates.firstOrNull { !it.isNullOrBlank() && it.codePointCount(0, it.length) <= CHIP_WHOLE_CHARS }

/**
 * The chip for a transit stage: stops left while riding, the get-off prompt once it's time, and a count down to the
 * departure while walking to the stop or waiting. Null when the stage has nothing to count or no wording fits.
 */
fun transitChip(stage: TransitStage, stops: (Int) -> List<String>, getOff: List<String>): LiveChip? = when (stage) {
    is TransitStage.Riding -> chipText(if (stage.alighting) getOff else stops(stage.stopsLeft))?.let(LiveChip::Text)
    is TransitStage.ToStop, is TransitStage.Wait -> LiveChip.CountDown((stage as TransitStage.Boarding).departureMs.toLong())
    is TransitStage.MissedVehicle, is TransitStage.MissedStop -> null
}

/** [transitChip] in the app's own words. */
fun stageChip(stage: TransitStage, t: Translate): LiveChip? = transitChip(
    stage,
    { n -> listOf(t.plural("platform.chip.stops", n, mapOf("n" to n.toString())), t("platform.chip.stopsLeft", mapOf("n" to n.toString()))) },
    listOf(t("directions.leg.getOff"), t("platform.chip.getOff")),
)

/** The chip for a maneuver [value] [unit] away: spaced if it fits, else tight. */
fun distanceChip(value: String, unit: String): String? = chipText(listOf("$value $unit", "$value$unit"))
