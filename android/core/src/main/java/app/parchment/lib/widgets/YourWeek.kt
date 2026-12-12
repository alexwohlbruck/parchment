package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

@Serializable
enum class WeekMode { Walking, Cycling, Transit, Driving }

/** One day of the week: its start and the metres moved by each mode. */
@Serializable
data class WeekDay(val startMs: Long, val distances: Map<WeekMode, Double> = emptyMap()) {
    val total get() = distances.values.sum()
}

/** How the user got around this week: metres, last week's over the same span, places and new places, and each day. */
@Serializable
data class WeekSummary(val distance: Double, val lastWeek: Double?, val places: Int, val newPlaces: Int, val days: List<WeekDay>)

/** A timeline entry as Your week reads it. */
sealed interface WeekEntry {
    data class Segment(val mode: String, val atMs: Long, val meters: Double) : WeekEntry
    data class Stop(val point: Coordinates, val atMs: Long) : WeekEntry
}

private const val PLACE_GRID = 0.001

fun weekMode(mode: String) = when (mode) {
    "driving", "motorcycle", "truck", "car" -> WeekMode.Driving
    "cycling", "biking" -> WeekMode.Cycling
    "transit", "bus", "train", "subway", "tram", "rail", "ferry" -> WeekMode.Transit
    else -> WeekMode.Walking
}

/** The start of the week [nowMs] falls in, the week starting on [firstDay]. */
fun weekStartMs(nowMs: Long, zone: ZoneId, firstDay: DayOfWeek): Long =
    Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(firstDay)).atStartOfDay(zone).toInstant().toEpochMilli()

/** This week against the same span of last week; [entries] should reach back to last week's start. */
fun weekSummary(entries: List<WeekEntry>, nowMs: Long, zone: ZoneId, firstDay: DayOfWeek): WeekSummary {
    val start = weekStartMs(nowMs, zone, firstDay)
    val startDate = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val lastStart = startDate.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
    val lastSameSpan = lastStart + (nowMs - start)
    val days = (0 until 7).map { startDate.plusDays(it.toLong()).atStartOfDay(zone).toInstant().toEpochMilli() }
    val byDay = Array(7) { mutableMapOf<WeekMode, Double>() }
    var distance = 0.0
    var lastWeek = 0.0
    var sawLastWeek = false
    val now = mutableSetOf<String>()
    val before = mutableSetOf<String>()
    val cell = { p: Coordinates -> "${(p.lat / PLACE_GRID).roundToLong()},${(p.lng / PLACE_GRID).roundToLong()}" }
    entries.forEach { entry ->
        when (entry) {
            is WeekEntry.Segment -> when {
                entry.atMs in start..nowMs -> {
                    distance += entry.meters
                    val index = days.indexOfLast { it <= entry.atMs }
                    if (index >= 0) byDay[index].merge(weekMode(entry.mode), entry.meters, Double::plus)
                }
                entry.atMs in lastStart until start -> {
                    sawLastWeek = true
                    if (entry.atMs <= lastSameSpan) lastWeek += entry.meters
                }
            }
            is WeekEntry.Stop -> when (entry.atMs) {
                in start..nowMs -> now += cell(entry.point)
                in lastStart until start -> before += cell(entry.point)
                else -> {}
            }
        }
    }
    return WeekSummary(distance, lastWeek.takeIf { sawLastWeek }, now.size, (now - before).size, days.mapIndexed { i, ms -> WeekDay(ms, byDay[i]) })
}

/** How full the ring is: this week over last week's same span, full at or past it. */
fun weekRing(summary: WeekSummary): Float {
    val last = summary.lastWeek?.takeIf { it > 0 } ?: return if (summary.distance > 0) 1f else 0f
    return minOf(1.0, summary.distance / last).toFloat()
}
