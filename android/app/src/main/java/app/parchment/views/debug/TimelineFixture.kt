package app.parchment.views.debug

import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.timeline.TimelineRanges
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistory
import app.parchment.types.LocationHistoryDailyStats
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.LocationHistorySegment
import app.parchment.types.LocationHistoryStation
import app.parchment.types.LocationHistoryStop
import app.parchment.types.LocationHistoryTransitLeg
import app.parchment.types.LocationHistoryTransitLine
import app.parchment.types.PlaceVisitHistory
import app.parchment.types.PlaceVisitSummary
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A day in Philadelphia for every day of a range, as `embed/showcase/timeline.ts` shows Timeline. Debug screenshots only. */
object TimelineFixture {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val rittenhouse = Coordinates(39.9496, -75.1718)
    private val museum = Coordinates(39.9656, -75.1810)
    private val market = Coordinates(39.9533, -75.1590)
    private val hall = Coordinates(39.9489, -75.1500)
    private val fourthAvenue = listOf(
        Coordinates(40.6840, -73.9776),
        Coordinates(40.6773, -73.9831),
        Coordinates(40.6707, -73.9889),
        Coordinates(40.6655, -73.9929),
        Coordinates(40.6604, -73.9980),
    )

    fun history(range: TimelineRange): LocationHistory {
        val entries = mutableListOf<LocationHistoryEntry>()
        var day = TimelineRanges.localDay(range.start, zone)
        val last = TimelineRanges.localDay(range.end, zone)
        while (!day.isAfter(last)) {
            if (day.dayOfWeek != DayOfWeek.SUNDAY) entries += day(day)
            day = day.plusDays(1)
        }
        return LocationHistory(entries, stats(TimelineRanges.stats(range, zone)))
    }

    fun visits(now: Instant = Instant.now()) = PlaceVisitHistory(
        totalVisits = 12,
        lastVisit = now.minus(Duration.ofDays(3)).toString(),
        firstVisit = now.minus(Duration.ofDays(280)).toString(),
        totalDuration = 6.4 * 3600,
        recentVisits = listOf(3.0, 10.0, 10.2, 24.0, 41.0).zip(listOf(2400.0, 1800.0, 50.0, 3900.0, 5200.0)).mapIndexed { i, (daysAgo, duration) ->
            val start = now.minusSeconds((daysAgo * 86_400).toLong())
            PlaceVisitSummary("v$i", start.toString(), start.plusSeconds(duration.toLong()).toString(), duration)
        },
    )

    private fun day(day: LocalDate): List<LocationHistoryEntry> {
        val key = day.toString()
        fun at(h: Int, m: Int) = day.atTime(h, m).atZone(zone).toInstant()
        fun stop(id: String, name: String, from: Instant, to: Instant, point: Coordinates) = LocationHistoryEntry.Stop(
            LocationHistoryStop("$key-$id", name, point, from.toString(), to.toString(), Duration.between(from, to).seconds.toDouble()),
        )
        fun move(id: String, mode: String, from: Instant, to: Instant, metres: Double, path: List<Coordinates>) = LocationHistoryEntry.Segment(
            LocationHistorySegment("$key-$id", mode, from.toString(), to.toString(), Duration.between(from, to).seconds.toDouble(), metres, path),
        )
        return listOf(
            stop("rittenhouse", "Rittenhouse Square", at(8, 5), at(8, 40), rittenhouse),
            move("ride", "cycling", at(8, 40), at(8, 52), 2900.0, listOf(rittenhouse, Coordinates(39.9530, -75.1712), Coordinates(39.9580, -75.1745), museum)),
            stop("museum", "Philadelphia Museum of Art", at(8, 52), at(11, 30), museum),
            move("train", "transit", at(11, 34), at(11, 48), 2600.0, listOf(museum, Coordinates(39.9601, -75.1710), Coordinates(39.9545, -75.1640), market)),
            stop("market", "Reading Terminal Market", at(11, 48), at(12, 35), market),
            move("walk", "walking", at(12, 35), at(12, 50), 1100.0, listOf(market, Coordinates(39.9510, -75.1545), hall)),
            stop("hall", "Independence Hall", at(12, 50), at(13, 40), hall),
            rideOnTheR(key, at(16, 33), at(17, 1)),
        )
    }

    private fun rideOnTheR(key: String, from: Instant, to: Instant): LocationHistoryEntry {
        val leg = LocationHistoryTransitLeg(
            LocationHistoryTransitLine("R", "FCCC0A", "000000", "subway"),
            LocationHistoryStation("Atlantic Av–Barclays Ctr", fourthAvenue.first()),
            LocationHistoryStation("25 St", fourthAvenue.last()),
            from.toString(),
            to.toString(),
            fourthAvenue,
        )
        return LocationHistoryEntry.Segment(
            LocationHistorySegment(
                "$key-subway", "transit", from.toString(), to.toString(), Duration.between(from, to).seconds.toDouble(), 11265.0, fourthAvenue,
                transitLegs = listOf(leg),
            ),
        )
    }

    private fun stats(window: TimelineRange): List<LocationHistoryDailyStats> {
        val rows = mutableListOf<LocationHistoryDailyStats>()
        var day = TimelineRanges.localDay(window.start, zone)
        val last = TimelineRanges.localDay(window.end, zone)
        var i = 0
        while (!day.isAfter(last)) {
            val weekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
            val metres = ((if (weekend) 9000 else 4200) + (i * 2654) % 5200).toDouble()
            rows += LocationHistoryDailyStats(day.toString(), metres, metres / 2)
            day = day.plusDays(1)
            i++
        }
        return rows
    }
}
