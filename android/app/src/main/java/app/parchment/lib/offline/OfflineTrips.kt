package app.parchment.lib.offline

import app.parchment.lib.offline.search.PackagePlaces
import app.parchment.lib.offline.search.approxMeters
import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.streets.pathStructures
import app.parchment.lib.offline.streets.StreetGraph.Profile
import app.parchment.lib.offline.streets.StreetRouter
import app.parchment.lib.offline.transit.Raptor
import app.parchment.lib.offline.transit.Timetable
import app.parchment.lib.transit.gtfsRouteType
import app.parchment.types.Coordinates
import java.time.Instant
import kotlin.math.floor
import kotlin.math.max
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private typealias Segment = MutableMap<String, JsonElement>

/** Port of `offline-trips.ts`: trips planned on the device from saved areas, in the server planner's JSON shape. */
object OfflineTrips {
    /** [stopNodes]: per timetable stop, its nearest walkable node, or -1. */
    class Region(val id: String, val graph: StreetGraph?, val timetable: Timetable?, val stopNodes: IntArray?)

    /** [selectedMode]: `walking`, `biking`, `transit` or `multi`; [departAfter] in epoch milliseconds. */
    data class Request(val origin: Coordinates, val destination: Coordinates, val selectedMode: String, val departAfter: Long, val requestId: String? = null)

    const val MAX_ACCESS_SECONDS = 15.0 * 60
    const val DETOUR = 1.25
    const val TRANSIT_OPTIONS = 3
    const val WALK_LIMIT_METRES = 8000.0

    private val DATA_SOURCE = JsonObject(
        mapOf("id" to JsonPrimitive(PackagePlaces.SOURCE_ID), "name" to JsonPrimitive("Saved area"), "url" to JsonPrimitive(""), "type" to JsonPrimitive("gtfs_static")),
    )

    private fun iso(epoch: Double): String = Instant.ofEpochMilli(Math.round(epoch * 1000)).toString()
    private fun epoch(text: String?): Double = text?.let { runCatching { Instant.parse(it).toEpochMilli() / 1000.0 }.getOrNull() } ?: 0.0
    private fun meters(a: Coordinates, b: Coordinates) = approxMeters(a.lng, a.lat, b.lng, b.lat)
    private fun coordinate(c: Coordinates) = JsonObject(mapOf("lat" to JsonPrimitive(c.lat), "lng" to JsonPrimitive(c.lng)))
    private fun str(value: String) = JsonPrimitive(value)
    private fun num(value: Number) = JsonPrimitive(value)
    private fun Segment.string(key: String) = (this[key] as? JsonPrimitive)?.content
    private fun Segment.number(key: String) = (this[key] as? JsonPrimitive)?.doubleOrNull ?: 0.0

    fun stopNodes(graph: StreetGraph, timetable: Timetable) =
        IntArray(timetable.stops.size) { graph.nearestNode(timetable.stops[it].lng, timetable.stops[it].lat, Profile.Walking, maxMeters = 250.0) ?: -1 }

    /** The saved area covering both ends, preferring one with the data the mode needs. */
    private fun region(regions: List<Region>, a: Coordinates, b: Coordinates, transit: Boolean): Region? {
        val covering = regions.filter { r ->
            val box = r.graph?.bounds ?: r.timetable?.pkg?.bounds
            if (box == null || box.size != 4) return@filter false
            fun inside(c: Coordinates) = c.lng >= box[0] && c.lng <= box[2] && c.lat >= box[1] && c.lat <= box[3]
            inside(a) && inside(b)
        }
        return (if (transit) covering.firstOrNull { it.timetable != null } else covering.firstOrNull { it.graph != null }) ?: covering.firstOrNull()
    }

    private class StreetLeg(val points: List<Coordinates>, val distance: Double, val duration: Double, val instructions: List<JsonElement>, val structures: List<JsonObject>? = null)

    /** A street route between two points, or a straight line on foot where no street reaches them. */
    private fun streetLeg(graph: StreetGraph?, from: Coordinates, to: Coordinates, profile: Profile): StreetLeg? {
        fun straight(): StreetLeg {
            val distance = meters(from, to) * DETOUR
            return StreetLeg(listOf(from, to), distance, distance / StreetRouter.speed(profile), emptyList())
        }
        if (graph == null || !graph.contains(from.lng, from.lat)) return if (profile == Profile.Walking) straight() else null
        val a = graph.nearestNode(from.lng, from.lat, profile)
        val b = graph.nearestNode(to.lng, to.lat, profile)
        if (a == null || b == null) return if (profile == Profile.Walking) straight() else null
        val path = StreetRouter.shortestPath(graph, a, b, profile) ?: return null
        val inner = StreetRouter.points(graph, path.steps).map { Coordinates(it[1], it[0]) }
        val snap = if (inner.isEmpty()) meters(from, to) else meters(from, inner.first()) + meters(to, inner.last())
        val distance = path.distance + snap
        val instructions = StreetRouter.maneuvers(graph, path, profile).map { m ->
            JsonObject(
                buildMap {
                    put("type", str(m.type))
                    put("text", str(""))
                    put("coordinate", coordinate(Coordinates(m.lat, m.lng)))
                    put("distance", num(m.distance))
                    put("duration", num(m.duration))
                    m.modifier?.let { put("modifier", str(it)) }
                    m.streetName?.let { put("streetName", str(it)) }
                },
            )
        }
        val structures = graph.pathStructures(path.steps, approach = inner.firstOrNull()?.let { meters(from, it) } ?: 0.0)
        return StreetLeg(listOf(from) + inner + listOf(to), distance, distance / StreetRouter.speed(profile), instructions, structures)
    }

    private fun streetSegment(leg: StreetLeg, mode: String, start: Double, from: Coordinates, to: Coordinates): Segment = linkedMapOf(
        "segmentIndex" to num(0), "legIndex" to num(0), "mode" to str(mode),
        "start" to JsonObject(mapOf("location" to coordinate(from), "type" to str("origin"))),
        "end" to JsonObject(mapOf("location" to coordinate(to), "type" to str("destination"))),
        "startTime" to str(iso(start)), "endTime" to str(iso(start + leg.duration)),
        "duration" to num(leg.duration), "distance" to num(leg.distance),
        "geometry" to JsonArray(leg.points.map(::coordinate)), "instructions" to JsonArray(leg.instructions),
    ).apply { leg.structures?.let { put("structures", JsonArray(it)) } }

    private fun candidate(input: List<Segment>, requestId: String?, transfers: Int = 0, now: Instant): Segment {
        val segments = input.mapIndexed { i, s -> s.apply { put("segmentIndex", num(i)) } }
        val start = epoch(segments.first().string("startTime"))
        val end = epoch(segments.last().string("endTime"))
        val trip = linkedMapOf<String, JsonElement>(
            "segments" to JsonArray(segments.map { JsonObject(it) }),
            "tripStats" to JsonObject(
                mapOf(
                    "totalDuration" to num(end - start),
                    "totalDistance" to num(segments.sumOf { it.number("distance") }),
                    "totalWalkingDistance" to num(segments.filter { it.string("mode") == "walking" }.sumOf { it.number("distance") }),
                    "totalTransfers" to num(transfers),
                ),
            ),
            "earliestStartTime" to str(iso(start)), "latestEndTime" to str(iso(end)),
            "dataSources" to JsonArray(listOf(DATA_SOURCE)), "generatedAt" to str(now.toString()),
        )
        requestId?.let { trip["requestId"] = str(it) }
        return linkedMapOf(
            "trip" to JsonObject(trip), "rank" to num(0),
            "score" to JsonObject(listOf("overall", "time", "cost", "comfort", "environmental", "safety").associateWith { num(0) }),
        )
    }

    private fun bareHex(color: String?): JsonElement = color?.removePrefix("#")?.takeIf { it.isNotEmpty() }?.let(::str) ?: JsonNull

    private fun rideSegment(tt: Timetable, p: Int, run: Timetable.Run, from: Int, to: Int, depart: Double, arrive: Double): Segment {
        val pattern = tt.pkg.patterns[p]
        val route = tt.routes[pattern.route]
        val feed = tt.pkg.feeds[route.feed].id
        val stops = (from..to).mapIndexed { i, position ->
            val s = tt.stops[tt.patternStops[p][position]]
            JsonObject(
                mapOf(
                    "id" to str("${feed}_${s.stopId}"), "name" to str(s.name), "location" to coordinate(Coordinates(s.lat, s.lng)),
                    "arrivalTime" to str(iso(tt.arrival(run, position).toDouble())), "departureTime" to str(iso(tt.departure(run, position).toDouble())),
                    "stopSequence" to num(i),
                ),
            )
        }
        val geometry = (from..to).map { tt.stops[tt.patternStops[p][it]] }.map { Coordinates(it.lat, it.lng) }
        val distance = geometry.zipWithNext().sumOf { (a, b) -> meters(a, b) }
        val color = bareHex(route.color)
        val textColor = bareHex(route.textColor)
        val departureStop = stops.first()
        val arrivalStop = stops.last()
        val shortName = if (route.shortName.isEmpty()) JsonNull else str(route.shortName)
        val details = JsonObject(
            mapOf(
                "route" to JsonObject(
                    mapOf(
                        "id" to str(route.routeId), "shortName" to shortName, "longName" to if (route.longName.isEmpty()) JsonNull else str(route.longName),
                        "type" to str(gtfsRouteType(route.type)), "color" to color, "textColor" to textColor,
                        "agency" to JsonObject(mapOf("id" to str(feed), "name" to str(route.agency.orEmpty()))),
                    ),
                ),
                "trip" to JsonObject(mapOf("id" to str(tt.pkg.trips[run.trip].tripId), "headsign" to str(pattern.headsign))),
                "stops" to JsonArray(stops), "departureStop" to departureStop, "arrivalStop" to arrivalStop,
                "headsign" to str(pattern.headsign), "shortName" to shortName, "color" to color, "textColor" to textColor,
                "directionId" to (pattern.directionId?.let { str(it.toString()) } ?: JsonNull),
            ),
        )
        return linkedMapOf(
            "segmentIndex" to num(0), "legIndex" to num(0), "mode" to str("transit"),
            "start" to JsonObject(mapOf("location" to departureStop["location"]!!, "type" to str("via"), "label" to departureStop["name"]!!)),
            "end" to JsonObject(mapOf("location" to arrivalStop["location"]!!, "type" to str("via"), "label" to arrivalStop["name"]!!)),
            "startTime" to str(iso(depart)), "endTime" to str(iso(arrive)), "duration" to num(arrive - depart),
            "distance" to num(distance), "geometry" to JsonArray(geometry.map(::coordinate)), "instructions" to JsonArray(emptyList()),
            "details" to JsonObject(mapOf("transitDetails" to details)),
        )
    }

    private fun stopPoint(tt: Timetable, stop: Int) = Coordinates(tt.stops[stop].lat, tt.stops[stop].lng)

    private fun location(segment: Segment, end: String): Coordinates {
        val c = (segment[end] as? JsonObject)?.get("location")?.jsonObject
        return Coordinates(c?.get("lat")?.jsonPrimitive?.doubleOrNull ?: 0.0, c?.get("lng")?.jsonPrimitive?.doubleOrNull ?: 0.0)
    }

    private fun timed(input: Segment, start: Double, end: Double): Segment = input.apply {
        put("waitSeconds", num(max(0.0, end - start - input.number("duration"))))
        put("endTime", str(iso(end)))
        put("duration", num(end - start))
    }

    private fun journeySegments(region: Region, journey: Raptor.Journey, from: Coordinates, to: Coordinates): List<Segment> {
        val tt = region.timetable!!
        val segments = mutableListOf<Segment>()
        fun walk(a: Coordinates, b: Coordinates, start: Double, end: Double) {
            val leg = streetLeg(region.graph, a, b, Profile.Walking) ?: return
            if (leg.distance < 5) return
            segments += timed(streetSegment(leg, "walking", start, a, b), start, end)
        }
        for (leg in journey.legs) when (leg) {
            is Raptor.Leg.Access -> walk(from, stopPoint(tt, leg.stop), leg.depart, leg.arrive)
            is Raptor.Leg.Egress -> walk(stopPoint(tt, leg.stop), to, leg.depart, leg.arrive)
            is Raptor.Leg.Transfer -> walk(stopPoint(tt, leg.from), stopPoint(tt, leg.to), leg.depart, leg.arrive)
            is Raptor.Leg.Ride -> segments += rideSegment(tt, leg.pattern, leg.run, leg.from, leg.to, leg.depart, leg.arrive)
        }
        var i = segments.size - 1
        while (i > 0) {
            val a = segments[i - 1]
            val b = segments[i]
            if (a.string("mode") == "walking" && b.string("mode") == "walking") {
                streetLeg(region.graph, location(a, "start"), location(b, "end"), Profile.Walking)?.let { leg ->
                    val start = epoch(a.string("startTime"))
                    val end = epoch(b.string("endTime"))
                    val merged = timed(streetSegment(leg, "walking", start, location(a, "start"), location(b, "end")), start, end)
                    segments.removeAt(i)
                    segments[i - 1] = merged
                }
            }
            i--
        }
        for (k in 0 until segments.size - 1) {
            val next = epoch(segments[k + 1].string("startTime"))
            val end = epoch(segments[k].string("endTime"))
            if (segments[k].string("mode") != "walking" || next <= end) continue
            segments[k]["waitSeconds"] = num(segments[k].number("waitSeconds") + next - end)
            segments[k]["duration"] = num(segments[k].number("duration") + next - end)
            segments[k]["endTime"] = str(iso(next))
        }
        if (segments.isEmpty()) return emptyList()
        (segments.first()["start"] as? JsonObject)?.let { segments.first()["start"] = JsonObject(it + ("type" to str("origin"))) }
        (segments.last()["end"] as? JsonObject)?.let { segments.last()["end"] = JsonObject(it + ("type" to str("destination"))) }
        return segments
    }

    /** Seconds of walking between a point and every stop within reach, in stop order. */
    private fun stopsInReach(region: Region, point: Coordinates): List<Pair<Int, Double>> {
        val tt = region.timetable!!
        val reach = mutableListOf<Pair<Int, Double>>()
        val graph = region.graph
        val stopNodes = region.stopNodes
        if (graph != null && stopNodes != null && graph.contains(point.lng, point.lat)) {
            graph.nearestNode(point.lng, point.lat, Profile.Walking)?.let { node ->
                val walking = StreetRouter.speed(Profile.Walking)
                val snap = approxMeters(point.lng, point.lat, graph.nodeLng[node], graph.nodeLat[node]) / walking
                val times = StreetRouter.travelTimes(graph, node, Profile.Walking, MAX_ACCESS_SECONDS)
                stopNodes.forEachIndexed { stop, n ->
                    if (n < 0) return@forEachIndexed
                    val t = times[n] ?: return@forEachIndexed
                    val stopSnap = approxMeters(tt.stops[stop].lng, tt.stops[stop].lat, graph.nodeLng[n], graph.nodeLat[n]) / walking
                    reach += stop to t + snap + stopSnap
                }
                if (reach.isNotEmpty()) return reach
            }
        }
        tt.stops.forEachIndexed { stop, s ->
            val seconds = approxMeters(point.lng, point.lat, s.lng, s.lat) * DETOUR / StreetRouter.speed(Profile.Walking)
            if (seconds <= MAX_ACCESS_SECONDS) reach += stop to seconds
        }
        return reach
    }

    private fun transitCandidates(region: Region, request: Request, now: Instant): List<Segment> {
        val tt = region.timetable!!
        val departAfter = floor(request.departAfter / 1000.0)
        if (departAfter >= tt.end) return emptyList()
        val access = stopsInReach(region, request.origin)
        val egress = stopsInReach(region, request.destination)
        if (access.isEmpty() || egress.isEmpty()) return emptyList()
        val found = mutableListOf<Raptor.Journey>()
        var after = departAfter
        for (attempt in 0 until TRANSIT_OPTIONS) {
            val journeys = Raptor.plan(tt, Raptor.Query(access, egress, after))
            val pick = journeys.fold<Raptor.Journey, Raptor.Journey?>(null) { best, j ->
                if (best == null) j else if (j.arrive < best.arrive - 5 * 60.0 * (j.rides - best.rides)) j else best
            } ?: break
            val firstRide = pick.firstRide ?: break
            if (found.none { it.firstRide?.depart == firstRide.depart }) found += pick
            val accessSeconds = (pick.legs[0] as? Raptor.Leg.Access)?.seconds ?: 0.0
            after = firstRide.depart - accessSeconds + 60
        }
        val worth = found.filterIndexed { i, j -> found.withIndex().none { (k, o) -> k != i && o.arrive <= j.arrive && o.depart > j.depart } }
        return worth.mapNotNull { j ->
            val segments = journeySegments(region, j, request.origin, request.destination)
            if (segments.isEmpty()) null else candidate(segments, request.requestId, max(0, j.rides - 1), now)
        }
    }

    /** The planner's answer, or null when no saved area covers both ends. */
    fun plan(regions: List<Region>, request: Request, now: Instant = Instant.now()): JsonObject? {
        val started = System.nanoTime()
        val mode = request.selectedMode
        val wantTransit = mode == "transit" || mode == "multi"
        val region = region(regions, request.origin, request.destination, wantTransit) ?: return null
        val start = request.departAfter / 1000.0
        val trips = mutableListOf<Segment>()
        if (wantTransit && region.timetable != null) trips += transitCandidates(region, request, now)
        val straight = meters(request.origin, request.destination)
        if (mode == "walking" || (mode == "multi" && straight < WALK_LIMIT_METRES) || (mode == "transit" && trips.isEmpty())) {
            streetLeg(region.graph, request.origin, request.destination, Profile.Walking)?.let { walk ->
                trips += candidate(listOf(streetSegment(walk, "walking", start, request.origin, request.destination)), request.requestId, now = now)
            }
        }
        if ((mode == "biking" || mode == "multi") && region.graph != null) {
            streetLeg(region.graph, request.origin, request.destination, Profile.Cycling)?.let { ride ->
                trips += candidate(listOf(streetSegment(ride, "biking", start, request.origin, request.destination)), request.requestId, now = now)
            }
        }
        fun end(t: Segment) = epoch((t["trip"] as? JsonObject)?.get("latestEndTime")?.jsonPrimitive?.content)
        val ranked = trips.sortedBy(::end).mapIndexed { i, t ->
            t.apply {
                put("rank", num(i + 1))
                put("score", JsonObject((t["score"] as JsonObject) + mapOf("overall" to num(1.0 / (i + 1)), "time" to num(1.0 / (i + 1)))))
            }
        }
        return JsonObject(
            mapOf(
                "trips" to JsonArray(ranked.map { JsonObject(it) }),
                "metadata" to JsonObject(
                    mapOf(
                        "totalCandidatesGenerated" to num(ranked.size),
                        "processingTime" to num((System.nanoTime() - started) / 1e6),
                        "dataSourcesUsed" to JsonArray(listOf(DATA_SOURCE)),
                        "providers" to JsonArray(listOf(str(PackagePlaces.SOURCE_ID))),
                    ),
                ),
            ),
        )
    }
}
