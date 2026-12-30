package app.parchment.lib.guidance

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.InstructionLanePlan
import app.parchment.lib.directions.LaneGeometry
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.transit.StationEntrance
import app.parchment.types.Coordinates
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/nav-route.ts: one polyline per leg, indexed by distance along it (`s`). Every per-frame
// lookup is a binary search over cumulative distances.

@Serializable
data class NavSegmentInput(
    val mode: String,
    val lineColor: String? = null,
    val geometry: List<Coordinates> = emptyList(),
    /** Planned seconds for the segment, any wait at its end included. */
    val duration: Double? = null,
    val waitSeconds: Double? = null,
    val instructions: List<RouteInstruction> = emptyList(),
    val edgeSegments: List<RouteEdgeSegment> = emptyList(),
    val hazards: List<RouteHazard> = emptyList(),
    val drivingSide: DrivingSide? = null,
    val laneGeometry: LaneGeometry? = null,
    val lanePlan: List<InstructionLanePlan> = emptyList(),
    val stationEntrance: StationEntrance? = null,
    val structures: List<JsonObject> = emptyList(),
)

/** How a crosswalk is crossed, where that is worth saying. */
interface CrossingWay {
    val unmarked: Boolean
    val island: Boolean
    val button: Boolean
    val diagonal: Boolean

    /** The light, not the corner, says which crossing to take. */
    val light: Boolean

    /** The cross street where it's crossed. */
    val at: String?

    /** A second street crossed straight after, from the far corner. */
    val then: String?
}

/** A street crossed as part of a walking maneuver; [first] when it's crossed before turning. */
data class StepCrossing(
    val road: String? = null,
    val signals: Boolean,
    val first: Boolean,
    override val unmarked: Boolean = false,
    override val island: Boolean = false,
    override val button: Boolean = false,
    override val diagonal: Boolean = false,
    override val light: Boolean = false,
    override val at: String? = null,
    override val then: String? = null,
) : CrossingWay

/** A station entered at, or left by, one of its entrances. */
data class StationVisit(val name: String? = null, val ref: String? = null, val exit: Boolean)

/** Switchbacks merged into one step. */
data class StepRamp(val direction: Vertical? = null, val bridge: Boolean)

data class NavStep(
    val index: Int,
    val segmentIndex: Int,
    val startDistance: Double,
    val instruction: RouteInstruction,
    val lanePlan: LanePlan? = null,
    val crossing: StepCrossing? = null,
    val station: StationVisit? = null,
    val ramp: StepRamp? = null,
    /** At a signalled corner on foot: turned before crossing the street ahead, or after it. */
    val lightSide: LightSide? = null,
) {
    val kind: ManeuverKind get() = maneuverKind(instruction.type, instruction.modifier)
}

enum class LightSide { Before, After }

data class NavSegment(
    val index: Int,
    val mode: String,
    val lineColor: String? = null,
    /** Where the station entrance this walk uses stands, for an entrance OSM leaves unnamed. */
    val entranceCorner: String? = null,
    val startDistance: Double,
    val endDistance: Double,
    /** Planned seconds on the move, waits left out. */
    val movingSec: Double? = null,
    val structures: List<JsonObject> = emptyList(),
)

/** A [RouteEdgeSegment] rebased onto route distance, with the segment it belongs to. */
data class NavEdge(val segmentIndex: Int, val startDistance: Double, val endDistance: Double, val source: RouteEdgeSegment) {
    val surface get() = source.surface
    val roadClass get() = source.roadClass
    val roadEnvironment get() = source.roadEnvironment
    val roadAccess get() = source.roadAccess
    val getOffBike get() = source.getOffBike
    val cycleway get() = source.cycleway
    val cycleLane get() = source.cycleLane
    val cyclewaySide get() = source.cyclewaySide
    val bikeFacility get() = source.bikeFacility
    val bikeSuitability get() = source.bikeSuitability
    val averageSlope get() = source.averageSlope
    val averageSpeed get() = source.averageSpeed
    val speedLimit get() = source.speedLimit
    val crossing get() = source.crossing
    val crossingName get() = source.crossingName
    val crossingIsland get() = source.crossingIsland
    val buttonOperated get() = source.buttonOperated
    val crossingDiagonal get() = source.crossingDiagonal
    val streetName get() = source.streetName
    val streetNameSource get() = source.streetNameSource
    val overpass get() = source.overpass
    val country get() = source.country
    val state get() = source.state
    val inPark get() = source.inPark
    val parkName get() = source.parkName
    val plaza get() = source.plaza
    val passage get() = source.passage
    val entrance get() = source.entrance
    val level get() = source.level
    val conveying get() = source.conveying
    val elevator get() = source.elevator
}

/** A [RouteHazard] rebased onto route distance, with the segment it belongs to. */
data class NavHazard(val segmentIndex: Int, val hazard: RouteHazard) {
    val kind get() = hazard.kind
    val severity get() = hazard.severity
    val startDistance get() = hazard.startDistance
    val endDistance get() = hazard.endDistance
    val coordinate get() = hazard.coordinate
    val variant get() = hazard.variant
    val premium get() = hazard.premium
}

/** A polyline indexed by route distance. */
interface MeasuredLine {
    val points: List<Coordinates>

    /** `cumulative[i]` = distance along the route at `points[i]`. */
    val cumulative: DoubleArray
    val length: Double
}

private class Measured(override val points: List<Coordinates>, override val cumulative: DoubleArray, override val length: Double) : MeasuredLine

fun measuredLine(points: List<Coordinates>, cumulative: DoubleArray, length: Double): MeasuredLine = Measured(points, cumulative, length)

/** What the vertical and step passes read of a route: its edges and segments. */
interface RouteEdges {
    val edges: List<NavEdge>
    val segments: List<NavSegment>
}

class NavRoute(
    override val points: List<Coordinates>,
    override val cumulative: DoubleArray,
    override val length: Double,
    override val segments: List<NavSegment>,
    val steps: List<NavStep>,
    /** Edge attributes rebased onto route distance, sorted by start. */
    override val edges: List<NavEdge>,
    /** Hazards rebased onto route distance, sorted by start. */
    val hazards: List<NavHazard>,
    val drivingSide: DrivingSide,
    /** The route drawn in its lanes, where any segment has them and every driven one does; `cumulative` is route distance. */
    val laneLine: MeasuredLine?,
    private val dividerLine: MeasuredLine? = null,
) : MeasuredLine, RouteEdges {
    /** The renderer can change mid-trip. Keep matching, steps and progress shared between both displays. */
    val dividerRoute: NavRoute by lazy {
        if (dividerLine == null) this else NavRoute(
            points, cumulative, length, segments, steps, edges, hazards, drivingSide, dividerLine,
        )
    }
    val displayLine: MeasuredLine by lazy { smoothDriveLine(laneLine ?: this, segments) }
    val displayProgress: ((Double) -> Double)? by lazy { displayLine.takeUnless { it === this }?.let(::drawnProgress) }
}

private data class LanePoint(val p: Coordinates, val s: Double)

fun buildNavRoute(inputs: List<NavSegmentInput>): NavRoute {
    val points = mutableListOf<Coordinates>()
    val distances = mutableListOf<Double>()
    val segments = mutableListOf<NavSegment>()
    val steps = mutableListOf<NavStep>()
    val edges = mutableListOf<NavEdge>()
    val hazards = mutableListOf<NavHazard>()
    val lanePoints = mutableListOf<Coordinates>()
    val laneMeasures = mutableListOf<Double>()
    val hasLanes = { i: NavSegmentInput -> (i.laneGeometry?.coordinates?.size ?: 0) >= 2 }
    // A driven segment without lanes needs the half-lane offset, which a lane line drops.
    val laned = inputs.any(hasLanes) && inputs.all { it.mode != "driving" || hasLanes(it) }
    val dividerPoints = if (laned && inputs.any { it.laneGeometry?.dividerCoordinates != null }) mutableListOf<Coordinates>() else null
    var offset = 0.0

    inputs.forEachIndexed { segmentIndex, input ->
        val startDistance = offset
        val firstNew = points.size
        for (p in input.geometry) {
            val prev = points.lastOrNull()
            if (prev != null) {
                val d = haversineMeters(prev.lat, prev.lng, p.lat, p.lng)
                if (d < 0.01) continue
                offset += d
            }
            points.add(Coordinates(p.lat, p.lng))
            distances.add(offset)
        }
        segments.add(
            NavSegment(
                index = segmentIndex, mode = input.mode, lineColor = input.lineColor,
                structures = input.structures,
                entranceCorner = input.stationEntrance?.cornerLabel?.ifEmpty { null },
                startDistance = startDistance, endDistance = offset,
                movingSec = input.duration?.let { max(0.0, it - (input.waitSeconds ?: 0.0)) },
            ),
        )

        val from = max(0, firstNew - 1)
        if (laned) {
            val lane = input.laneGeometry
            val own = lane?.coordinates?.mapIndexed { i, p -> LanePoint(p, startDistance + lane.measures[i]) }
                ?: (from until points.size).map { LanePoint(points[it], distances[it]) }
            val divider = lane?.dividerCoordinates?.takeIf { it.size == own.size }
            for ((i, point) in own.withIndex()) {
                val (p, s) = point
                dividerPoints?.add(divider?.get(i) ?: p)
                lanePoints.add(p)
                laneMeasures.add(min(offset, max(laneMeasures.lastOrNull() ?: 0.0, s)))
            }
        }

        val local = distances.subList(from, distances.size).toDoubleArray()
        val localPoints = points.subList(from, points.size).toList()
        var searchFrom = 0
        val last = segmentIndex == inputs.size - 1
        input.instructions.forEachIndexed { k, instruction ->
            // Only the last segment ends at the destination; a mid-trip arrival is just the next segment's start.
            if (!last && maneuverKind(instruction.type, instruction.modifier) == ManeuverKind.Arrive) return@forEachIndexed
            val located = locateOnPolyline(localPoints, local, instruction.coordinate, searchFrom)
            searchFrom = located.index
            val plan = input.lanePlan.firstOrNull { it.instruction == k }
            steps.add(
                NavStep(
                    index = steps.size,
                    segmentIndex = segmentIndex,
                    startDistance = located.distance,
                    instruction = instruction,
                    lanePlan = plan?.let { LanePlan(it.lanes) },
                ),
            )
        }

        for (hazard in input.hazards) {
            hazards.add(
                NavHazard(
                    segmentIndex,
                    hazard.copy(startDistance = startDistance + hazard.startDistance, endDistance = hazard.endDistance?.let { startDistance + it }),
                ),
            )
        }

        for (edge in input.edgeSegments) {
            edges.add(NavEdge(segmentIndex, startDistance + edge.startDistance, startDistance + edge.endDistance, edge))
        }
    }

    val sortedEdges = edges.sortedBy { it.startDistance }
    val cumulative = distances.toDoubleArray()
    val measured = measuredLine(points, cumulative, offset)
    val line = WalkLine({ pointAt(measured, it) }, sortedEdges, segments)
    val measures = laneMeasures.toDoubleArray()
    return NavRoute(
        points = points,
        cumulative = cumulative,
        length = offset,
        segments = segments,
        steps = stationSteps(rampSteps(walkingSteps(drivingSteps(steps, measured, segments), line), line), line),
        edges = sortedEdges,
        hazards = hazards.sortedBy { it.startDistance },
        drivingSide = inputs.firstNotNullOfOrNull { it.drivingSide } ?: DrivingSide.Right,
        laneLine = if (laned && lanePoints.size >= 2) measuredLine(lanePoints, measures, offset) else null,
        dividerLine = dividerPoints?.takeIf { it.size >= 2 }?.let { measuredLine(it, measures, offset) },
    )
}

/** Index of the polyline segment [i, i+1] containing distance [s]. */
fun segmentIndexAt(route: MeasuredLine, s: Double): Int {
    val c = route.cumulative
    if (c.size < 2) return 0
    if (s <= c[0]) return 0
    if (s >= c[c.size - 1]) return c.size - 2
    var lo = 0
    var hi = c.size - 1
    while (hi - lo > 1) {
        val mid = (lo + hi) ushr 1
        if (c[mid] <= s) lo = mid else hi = mid
    }
    return lo
}

fun pointAt(route: MeasuredLine, s: Double): Coordinates {
    val points = route.points
    val cumulative = route.cumulative
    if (points.isEmpty()) return Coordinates(0.0, 0.0)
    if (points.size == 1) return points[0]
    val i = segmentIndexAt(route, s)
    val a = points[i]
    val b = points[i + 1]
    val span = cumulative[i + 1] - cumulative[i]
    val t = if (span > 0) ((s - cumulative[i]) / span).coerceIn(0.0, 1.0) else 0.0
    return Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
}

/** Route distance of the point nearest [target], searching forward from [fromS]. */
fun distanceAlong(route: MeasuredLine, target: Coordinates, fromS: Double = 0.0): Double {
    if (route.points.isEmpty()) return 0.0
    return locateOnPolyline(route.points, route.cumulative, target, segmentIndexAt(route, fromS)).distance
}

/** Bearing of the polyline segment under [s]. */
fun bearingAt(route: MeasuredLine, s: Double): Double {
    val points = route.points
    if (points.size < 2) return 0.0
    val i = segmentIndexAt(route, s)
    return bearingDeg(points[i], points[i + 1])
}

/** Bearing of the chord from `s − window` to `s + window`, which turns the puck smoothly through corners. */
fun smoothedBearingAt(route: MeasuredLine, s: Double, window: Double): Double {
    val from = pointAt(route, max(0.0, s - window))
    val to = pointAt(route, min(route.length, s + window))
    if (from.lat == to.lat && from.lng == to.lng) return bearingAt(route, s)
    return bearingDeg(from, to)
}

private inline fun lastIndexAtOrBefore(count: Int, s: Double, start: (Int) -> Double): Int {
    var lo = 0
    var hi = count - 1
    var found = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (start(mid) <= s) {
            found = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return found
}

/** The step being travelled at [s] (the last maneuver passed). */
fun stepIndexAt(route: NavRoute, s: Double): Int = max(0, lastIndexAtOrBefore(route.steps.size, s) { route.steps[it].startDistance })

fun edgeAt(route: NavRoute, s: Double): NavEdge? {
    val i = lastIndexAtOrBefore(route.edges.size, s) { route.edges[it].startDistance }
    if (i < 0) return null
    val edge = route.edges[i]
    return if (s <= edge.endDistance) edge else null
}

fun segmentAt(route: NavRoute, s: Double): NavSegment? {
    val i = lastIndexAtOrBefore(route.segments.size, s) { route.segments[it].startDistance }
    return if (i < 0) route.segments.firstOrNull() else route.segments[i]
}

private data class Located(val index: Int, val distance: Double)

/**
 * Distance along [points] of the vertex or projection nearest [target], scanning forward from [fromIndex] so
 * repeated points on loops resolve to the next occurrence rather than the first.
 */
private fun locateOnPolyline(points: List<Coordinates>, cumulative: DoubleArray, target: Coordinates?, fromIndex: Int): Located {
    if (points.size == 1) return Located(0, cumulative.firstOrNull() ?: 0.0)
    var bestIndex = fromIndex
    var bestDistance = cumulative.getOrNull(fromIndex) ?: 0.0
    if (target == null) return Located(bestIndex, bestDistance)
    var bestD2 = Double.POSITIVE_INFINITY
    val cosLat = cos(Math.toRadians(target.lat))
    for (i in fromIndex until points.size - 1) {
        val proj = projectOntoSegment(points[i], points[i + 1], target, cosLat)
        if (proj.d2 < bestD2 - 1e-12) {
            bestIndex = i
            bestDistance = cumulative[i] + (cumulative[i + 1] - cumulative[i]) * proj.t
            bestD2 = proj.d2
            if (proj.d2 < 1e-14) break
        }
    }
    return Located(bestIndex, bestDistance)
}

data class SegmentProjection(val t: Double, val d2: Double)

/** Equirectangular projection of [p] onto segment ab. `d2` is in squared degrees of latitude: compare it, don't convert it. */
fun projectOntoSegment(a: Coordinates, b: Coordinates, p: Coordinates, cosLat: Double): SegmentProjection {
    val ax = a.lng * cosLat
    val bx = b.lng * cosLat
    val px = p.lng * cosLat
    val dx = bx - ax
    val dy = b.lat - a.lat
    val len2 = dx * dx + dy * dy
    val t = if (len2 > 0) (((px - ax) * dx + (p.lat - a.lat) * dy) / len2).coerceIn(0.0, 1.0) else 0.0
    val ex = ax + dx * t - px
    val ey = a.lat + dy * t - p.lat
    return SegmentProjection(t, ex * ex + ey * ey)
}

/** The route from [s] to its end, thinned to at most [maxPoints]. */
fun routeAhead(route: NavRoute, s: Double, maxPoints: Int = 500): List<Coordinates> {
    val first = min(route.points.size, segmentIndexAt(route, s) + 1)
    val rest = route.points.subList(first, route.points.size)
    val stride = max(1, ceil(rest.size.toDouble() / (maxPoints - 2)).toInt())
    val thinned = rest.filterIndexed { i, _ -> i % stride == 0 }.toMutableList()
    val last = route.points.lastOrNull()
    if (last != null && thinned.lastOrNull() !== last) thinned.add(last)
    return listOf(pointAt(route, s)) + thinned
}
