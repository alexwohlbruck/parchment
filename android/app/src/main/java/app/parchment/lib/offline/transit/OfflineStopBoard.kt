package app.parchment.lib.offline.transit

import app.parchment.lib.offline.search.approxMeters
import app.parchment.lib.transit.routeHex
import app.parchment.types.TimetablePackage
import app.parchment.types.TransitStopInfo
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Port of `stop-board.ts`: scheduled departures in the online board's shape. */
object OfflineStopBoard {
    const val WINDOW_MINUTES = 90
    const val LIMIT = 40
    const val NEARBY_METRES = 150.0
    private val json = Json { ignoreUnknownKeys = true }

    data class Query(val feedId: String? = null, val stopId: String? = null, val lat: Double? = null, val lng: Double? = null)

    /** The stop a place names: by feed and stop id, or else the station nearest its point. */
    fun findStop(tt: Timetable, query: Query): Int? {
        if (!query.feedId.isNullOrEmpty() && !query.stopId.isNullOrEmpty()) {
            val feed = tt.pkg.feeds.indexOfFirst { it.id == query.feedId }.takeIf { it >= 0 } ?: return null
            val index = tt.stops.indexOfFirst { it.feed == feed && it.stopId == query.stopId }.takeIf { it >= 0 } ?: return null
            return tt.stops[index].parent ?: index
        }
        val lat = query.lat ?: return null
        val lng = query.lng ?: return null
        var best: Int? = null
        var bestMetres = NEARBY_METRES
        tt.stops.forEachIndexed { i, s ->
            if (s.parent != null) return@forEachIndexed
            val metres = approxMeters(lng, lat, s.lng, s.lat)
            if (metres < bestMetres) {
                best = i
                bestMetres = metres
            }
        }
        return best
    }

    private fun format(epoch: Long, timeZone: String, pattern: String): String =
        DateTimeFormatter.ofPattern(pattern).withZone(runCatching { ZoneId.of(timeZone) }.getOrDefault(ZoneId.of("UTC"))).format(Instant.ofEpochSecond(epoch))

    private fun hex(color: String?) = color?.takeIf { it.isNotEmpty() }?.let { JsonPrimitive(routeHex(it)) } ?: JsonNull

    private fun text(value: String) = if (value.isEmpty()) JsonNull else JsonPrimitive(value)

    private fun route(r: TimetablePackage.Route) = mapOf(
        "id" to JsonPrimitive(r.routeId), "shortName" to text(r.shortName), "longName" to text(r.longName),
        "color" to hex(r.color), "textColor" to hex(r.textColor), "type" to JsonPrimitive(r.type),
    )

    /** Scheduled departures from a stop over the next 90 minutes. */
    fun board(tt: Timetable, stop: Int, after: Long): TransitStopInfo? {
        val until = after + WINDOW_MINUTES * 60
        val all = tt.departures(stop, after, LIMIT + 1)
        val shown = all.filter { it.departure <= until }.take(LIMIT)
        val s = tt.stops[stop]
        val feed = tt.pkg.feeds[s.feed]
        val departures = shown.map { d ->
            val pattern = tt.pkg.patterns[d.pattern]
            val route = tt.routes[pattern.route]
            val clock = format(d.departure, feed.timezone, "HH:mm:ss")
            buildJsonObject {
                put("departureTime", clock)
                put("departureAt", Instant.ofEpochSecond(d.departure).toString())
                put("scheduledDepartureTime", clock)
                put("serviceDate", format(d.run.base + 12 * 3600, feed.timezone, "yyyy-MM-dd"))
                put("timezone", feed.timezone)
                put("realTime", false)
                put("headsign", pattern.headsign)
                put("trip", buildJsonObject {
                    put("id", tt.pkg.trips[d.run.trip].tripId)
                    put("routeId", route.routeId)
                    put("headsign", pattern.headsign)
                    put("directionId", pattern.directionId?.let(::JsonPrimitive) ?: JsonNull)
                })
                put("route", JsonObject(route(route)))
                route.agency?.let { agency -> put("agency", buildJsonObject { put("id", feed.id); put("name", agency) }) }
            }
        }
        val order = LinkedHashSet<Int>()
        for (p in (listOf(stop) + tt.children[stop]).flatMap { tt.stopPatterns[it] }) order += tt.pkg.patterns[p.first].route
        val info = buildJsonObject {
            put("stopId", s.stopId)
            put("feedId", feed.id)
            put("lat", s.lat)
            put("lng", s.lng)
            put("name", s.name)
            put("timezone", feed.timezone)
            put("departures", JsonArray(departures))
            put("windowMinutes", WINDOW_MINUTES)
            put("hasMore", all.size > shown.size)
            put("routes", JsonArray(order.map { r -> JsonObject(route(tt.routes[r]) + ("via" to JsonPrimitive("station"))) }))
        }
        return runCatching { json.decodeFromJsonElement(TransitStopInfo.serializer(), info) }.getOrNull()
    }
}
