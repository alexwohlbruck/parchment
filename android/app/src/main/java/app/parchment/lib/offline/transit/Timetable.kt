package app.parchment.lib.offline.transit

import app.parchment.lib.offline.search.approxMeters
import app.parchment.types.TimetablePackage
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.roundToInt

/** Port of `timetable.ts`: a saved area's scheduled transit, decoded for lookups. */
class Timetable(val pkg: TimetablePackage) {
    /** [base]: epoch seconds the trip's GTFS times count from. */
    data class Run(val trip: Int, val base: Long)

    data class Departure(val stop: Int, val pattern: Int, val run: Run, val position: Int, val departure: Long)

    val stops get() = pkg.stops
    val routes get() = pkg.routes
    val patternStops: List<List<Int>> = pkg.patterns.map { it.stops }

    /** Per trip, arrival and departure at each pattern stop, in GTFS seconds. */
    val tripTimes: List<IntArray>
    val tripsByPattern: List<List<Int>>

    /** Per stop, `(pattern, position)` pairs. */
    val stopPatterns: List<List<Pair<Int, Int>>>

    /** Per stop, walking transfers both ways, as `(stop, seconds)`. */
    val transfers: List<List<Pair<Int, Int>>>
    val children: List<List<Int>>

    /** Epoch seconds of each feed's service-day midnight on day 0. */
    val dayZero: List<Long>

    init {
        val byPattern = List(pkg.patterns.size) { mutableListOf<Int>() }
        tripTimes = pkg.trips.mapIndexed { i, trip ->
            byPattern[trip.pattern] += i
            var t = 0
            IntArray(trip.times.size) { k -> t += trip.times[k]; t }
        }
        tripsByPattern = byPattern
        val sp = List(pkg.stops.size) { mutableListOf<Pair<Int, Int>>() }
        patternStops.forEachIndexed { p, list -> list.forEachIndexed { i, s -> sp[s] += p to i } }
        stopPatterns = sp

        val tr = List(pkg.stops.size) { mutableListOf<Pair<Int, Int>>() }
        val seen = HashSet<Long>()
        fun add(a: Int, b: Int, seconds: Int) {
            if (a == b || !seen.add(a.toLong() shl 32 or b.toLong())) return
            tr[a] += b to seconds
        }
        for (t in pkg.transfers) if (t.size >= 3) {
            add(t[0], t[1], t[2])
            add(t[1], t[0], t[2])
        }
        val ch = List(pkg.stops.size) { mutableListOf<Int>() }
        pkg.stops.forEachIndexed { i, s -> s.parent?.let { ch[it] += i } }
        for (platforms in ch) for (a in platforms) for (b in platforms) add(a, b, STATION_TRANSFER_SECONDS)
        addNearbyTransfers(pkg.stops, ::add)
        transfers = tr
        children = ch
        dayZero = pkg.feeds.map { localMidnight(pkg.startDate, it.timezone) }
    }

    /** Epoch seconds when the package's last service day ends. */
    val end: Long get() = (dayZero.minOrNull() ?: 0) + pkg.days.toLong() * DAY

    /** Every run of a pattern that may be under way around [epoch], by departure from its first stop. */
    fun runsAround(pattern: Int, epoch: Long): List<Run> {
        val feed = routes[pkg.patterns[pattern].route].feed
        val today = floor((epoch - dayZero[feed]).toDouble() / DAY).toInt()
        val runs = mutableListOf<Run>()
        for (day in listOf(today - 1, today, today + 1)) {
            if (day < 0 || day >= pkg.days) continue
            val base = dayZero[feed] + day.toLong() * DAY
            for (trip in tripsByPattern[pattern]) if (pkg.trips[trip].days and (1L shl day) != 0L) runs += Run(trip, base)
        }
        return runs.sortedBy { it.base + tripTimes[it.trip][1] }
    }

    fun arrival(run: Run, position: Int): Long = run.base + tripTimes[run.trip][position * 2]
    fun departure(run: Run, position: Int): Long = run.base + tripTimes[run.trip][position * 2 + 1]

    /** The next departures from a stop or any of its platforms, soonest first. */
    fun departures(from: Int, after: Long, limit: Int): List<Departure> {
        val out = mutableListOf<Departure>()
        for (s in listOf(from) + children[from]) {
            for ((pattern, position) in stopPatterns[s]) {
                if (position == patternStops[pattern].size - 1) continue
                for (run in runsAround(pattern, after)) {
                    val at = departure(run, position)
                    if (at >= after) out += Departure(s, pattern, run, position, at)
                }
            }
        }
        return out.sortedBy { it.departure }.take(limit)
    }

    companion object {
        const val DAY = 86_400L
        const val STATION_TRANSFER_SECONDS = 120
        const val NEARBY_TRANSFER_METRES = 250.0
        const val WALK_METRES_PER_SECOND = 1.2

        /** Feeds only list transfers among their own stops, so a bus to a subway needs one by distance. */
        private fun addNearbyTransfers(stops: List<TimetablePackage.Stop>, add: (Int, Int, Int) -> Unit) {
            val cell = NEARBY_TRANSFER_METRES / 111_195
            fun key(x: Int, y: Int) = x.toLong() shl 32 or (y.toLong() and 0xFFFFFFFFL)
            fun cellOf(v: Double) = floor(v / cell).toInt()
            val grid = HashMap<Long, MutableList<Int>>()
            stops.forEachIndexed { i, s -> grid.getOrPut(key(cellOf(s.lng), cellOf(s.lat))) { mutableListOf() } += i }
            stops.forEachIndexed { a, s ->
                val x = cellOf(s.lng)
                val y = cellOf(s.lat)
                for (dx in -2..2) for (dy in -1..1) for (b in grid[key(x + dx, y + dy)].orEmpty()) {
                    if (stops[b].feed == s.feed) continue
                    val metres = approxMeters(s.lng, s.lat, stops[b].lng, stops[b].lat)
                    if (metres <= NEARBY_TRANSFER_METRES) add(a, b, (metres * 1.3 / WALK_METRES_PER_SECOND).roundToInt() + 60)
                }
            }
        }

        /** Epoch seconds of local midnight on `yyyymmdd` in [timeZone]. */
        fun localMidnight(yyyymmdd: String, timeZone: String): Long {
            if (yyyymmdd.length != 8) return 0
            val date = runCatching { LocalDate.of(yyyymmdd.take(4).toInt(), yyyymmdd.substring(4, 6).toInt(), yyyymmdd.substring(6).toInt()) }.getOrNull() ?: return 0
            val zone = runCatching { ZoneId.of(timeZone) }.getOrDefault(ZoneId.of("UTC"))
            return date.atStartOfDay(zone).toEpochSecond()
        }
    }
}
