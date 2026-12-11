package app.parchment.lib.directions

import kotlin.math.abs
import kotlin.math.roundToInt

// The web's lib/directions/elevation-profile.ts and surface-breakdown.ts: elevation against distance, its grades, and
// how much of a route is paved.

data class ProfilePoint(val distance: Double, val elevation: Double)

/** A run of the route at one grade, in percent, positive uphill. */
data class GradeStretch(val startDistance: Double, val endDistance: Double, val grade: Double)

/** Consecutive profile points on one edge; each run starts on the last point of the one before. */
data class ProfileRun(val edgeIndex: Int, val points: List<ProfilePoint>)

private const val GRADE_STEP = 10.0

/** Metres each elevation is averaged over, so the steepest grade and the colours agree. */
const val GRADE_SMOOTHING = 150.0

/** Elevation against metres travelled, for the vertices that carry one. */
fun elevationProfile(geometry: List<List<Double>>, elevation: List<Double>?): List<ProfilePoint> {
    if (elevation.isNullOrEmpty()) return emptyList()
    val distances = cumulativeDistances(geometry)
    return geometry.indices.mapNotNull { i -> elevation.getOrNull(i)?.let { ProfilePoint(distances[i], it) } }
}

fun elevationRange(data: List<ProfilePoint>): Pair<Double, Double>? =
    if (data.isEmpty()) null else data.minOf { it.elevation } to data.maxOf { it.elevation }

/** The vertical range, padded 12 % so the line clears the edges; a flat profile gets a 20 m band. */
fun elevationDomain(data: List<ProfilePoint>): Pair<Double, Double> {
    val (min, max) = elevationRange(data) ?: return 0.0 to 100.0
    val span = if (max - min == 0.0) 20.0 else max - min
    return min - span * 0.12 to max + span * 0.12
}

/** The edge covering [distance], half-open, or -1. */
fun findEdgeIndex(edges: List<RouteEdgeSegment>, distance: Double): Int {
    var lo = 0
    var hi = edges.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) / 2
        when {
            distance < edges[mid].startDistance -> hi = mid - 1
            distance >= edges[mid].endDistance -> lo = mid + 1
            else -> return mid
        }
    }
    return -1
}

/** `coloredProfilePaths` without the SVG: the profile cut where the covering edge changes. */
fun profileRuns(data: List<ProfilePoint>, edges: List<RouteEdgeSegment>): List<ProfileRun> {
    if (data.size < 2) return emptyList()
    if (edges.isEmpty()) return listOf(ProfileRun(-1, data))
    val runs = mutableListOf<ProfileRun>()
    for (point in data) {
        val index = findEdgeIndex(edges, point.distance)
        val last = runs.lastOrNull()
        if (last != null && last.edgeIndex == index) runs[runs.size - 1] = last.copy(points = last.points + point)
        else runs += ProfileRun(index, listOfNotNull(last?.points?.last()) + point)
    }
    return runs.filter { it.points.size >= 2 }
}

private fun elevationAt(data: List<ProfilePoint>, distance: Double, from: Int): Pair<Double, Int> {
    var i = from
    while (i < data.size - 2 && data[i + 1].distance < distance) i++
    val a = data[i]
    val b = data.getOrNull(i + 1) ?: a
    val span = b.distance - a.distance
    val t = if (span > 0) ((distance - a.distance) / span).coerceIn(0.0, 1.0) else 0.0
    return a.elevation + (b.elevation - a.elevation) * t to i
}

/** Resampled every [step] metres and averaged over [window] metres. */
fun smoothedProfile(data: List<ProfilePoint>, step: Double, window: Double): List<ProfilePoint> {
    if (data.size < 2) return data
    val total = data.last().distance
    val samples = mutableListOf<ProfilePoint>()
    var index = 0
    var distance = data[0].distance
    while (distance <= total) {
        val (elevation, at) = elevationAt(data, distance, index)
        index = at
        samples += ProfilePoint(distance, elevation)
        distance += step
    }
    if (samples.last().distance < total) samples += ProfilePoint(total, data.last().elevation)
    val half = maxOf(0, (window / step / 2).roundToInt())
    if (half == 0) return samples
    return samples.indices.map { i ->
        val lo = maxOf(0, i - half)
        val hi = minOf(samples.size - 1, i + half)
        ProfilePoint(samples[i].distance, (lo..hi).sumOf { samples[it].elevation } / (hi - lo + 1))
    }
}

/** Runs of at least [length] metres (100 m, or 1/150 of a long route), each with its grade. */
fun gradeStretches(data: List<ProfilePoint>, length: Double? = null): List<GradeStretch> {
    if (data.size < 2) return emptyList()
    val run = length ?: maxOf(100.0, (data.last().distance - data[0].distance) / 150)
    val samples = smoothedProfile(data, GRADE_STEP, GRADE_SMOOTHING)
    val every = maxOf(1, (run / GRADE_STEP).roundToInt())
    return (0 until samples.size - 1 step every).mapNotNull { i ->
        val a = samples[i]
        val b = samples[minOf(i + every, samples.size - 1)]
        val span = b.distance - a.distance
        if (span > 0) GradeStretch(a.distance, b.distance, (b.elevation - a.elevation) / span * 100) else null
    }
}

/** The steepest climb over any 100 m, in percent, or 0. */
fun maxGrade(data: List<ProfilePoint>): Double {
    if (data.size < 2 || data.last().distance - data[0].distance < 100) return 0.0
    val samples = smoothedProfile(data, GRADE_STEP, GRADE_SMOOTHING)
    val every = (100 / GRADE_STEP).roundToInt()
    return (0 until samples.size - every).fold(0.0) { steepest, i ->
        val a = samples[i]
        val b = samples[i + every]
        maxOf(steepest, (b.elevation - a.elevation) / (b.distance - a.distance) * 100)
    }
}

/** What a profile is coloured by; incline reads the elevation itself, steadier than the engine's slope. */
fun edgesForProfile(profile: RouteProfileType, edges: List<RouteEdgeSegment>, data: List<ProfilePoint>): List<RouteEdgeSegment> =
    if (profile != RouteProfileType.Incline || data.size < 2) edges
    else gradeStretches(data).map { RouteEdgeSegment(it.startDistance, it.endDistance, averageSlope = it.grade) }

enum class SurfaceKind(val id: String) { Paved("paved"), Unpaved("unpaved"), Unknown("unknown") }

data class SurfaceShare(val kind: SurfaceKind, val distance: Double, val share: Double)

fun surfaceKind(surface: String?): SurfaceKind = when (surface) {
    "paved_smooth", "paved", "paved_rough" -> SurfaceKind.Paved
    "compacted", "gravel", "dirt", "path" -> SurfaceKind.Unpaved
    else -> SurfaceKind.Unknown
}

/** Stretches no edge covers count as unknown; empty without edges, so old routes show no bar. */
fun surfaceBreakdown(edges: List<RouteEdgeSegment>, total: Double): List<SurfaceShare> {
    if (total <= 0 || edges.isEmpty()) return emptyList()
    val distance = SurfaceKind.entries.associateWith { 0.0 }.toMutableMap()
    for (edge in edges) {
        val kind = surfaceKind(edge.surface)
        distance[kind] = distance.getValue(kind) + maxOf(0.0, minOf(edge.endDistance, total) - maxOf(edge.startDistance, 0.0))
    }
    distance[SurfaceKind.Unknown] = distance.getValue(SurfaceKind.Unknown) + maxOf(0.0, total - distance.values.sum())
    return SurfaceKind.entries.mapNotNull { kind -> distance.getValue(kind).takeIf { it > 0 }?.let { SurfaceShare(kind, it, it / total) } }
}

internal fun nearestPoint(data: List<ProfilePoint>, distance: Double) = data.minByOrNull { abs(it.distance - distance) }
