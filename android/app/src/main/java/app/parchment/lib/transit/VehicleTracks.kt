package app.parchment.lib.transit

import app.parchment.lib.geo.PolylineDistances
import app.parchment.lib.geo.interpolateAlongPolyline
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.geo.snapToPolyline
import app.parchment.types.Coordinates
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

// The web's lib/transit/vehicle-tracks.ts. A track glides from where the vehicle was drawn to its latest fix over the
// gap between fixes, then coasts on at a decaying, confidence-scaled speed. Clocks are epoch ms the caller passes in.

private const val TRANSITION_MS = 2000L
private const val DECAY_HALF_LIFE_SEC = 20.0
private val DECAY_TAU = DECAY_HALF_LIFE_SEC / ln(2.0)
private const val MAX_COAST_SEC = 60.0
private const val MIN_DR_SPEED = 0.5

/** Realistic top speed (m/s) by GTFS `route_type`, so GPS noise can't fling a streetcar down its tracks. */
private val MAX_SPEED_BY_TYPE = mapOf(0 to 14.0, 1 to 36.0, 2 to 45.0, 3 to 25.0, 4 to 14.0)
private const val DEFAULT_MAX_SPEED = 25.0

/** Coasting off-shape runs straight past corners, so it never gets full trust. */
private const val FREE_MAX_CONFIDENCE = 0.5

sealed interface TransitTrack {
    val transitionStartMs: Long
    val transitionDurationMs: Long
    val smoothedSpeed: Double
    val heading: Double?
    var lastSampleTimestamp: Long
    var drConfidence: Double
    var fixes: List<VehicleFix>
}

data class ConstrainedTransitTrack(
    val polyline: List<Coordinates>,
    val cumulativeDistances: List<Double>,
    val totalLength: Double,
    val blendFromDist: Double,
    /** Distance along the shape the latest fix snapped to. */
    val targetDist: Double,
    override val transitionStartMs: Long,
    override val transitionDurationMs: Long,
    override val smoothedSpeed: Double,
    override val heading: Double?,
    override var lastSampleTimestamp: Long,
    /** Never drawn behind this; advanced as the track is predicted. */
    var highWaterDist: Double,
    override var drConfidence: Double,
    override var fixes: List<VehicleFix>,
) : TransitTrack

data class FreeTransitTrack(
    val blendFrom: Coordinates,
    val target: Coordinates,
    override val transitionStartMs: Long,
    override val transitionDurationMs: Long,
    override val smoothedSpeed: Double,
    override val heading: Double?,
    override var lastSampleTimestamp: Long,
    override var drConfidence: Double,
    override var fixes: List<VehicleFix>,
) : TransitTrack

/** One vehicle report, times in epoch ms. */
data class SampleRow(
    val lat: Double,
    val lng: Double,
    val timestamp: Long,
    val speed: Double? = null,
    val heading: Double? = null,
    val routeType: Int? = null,
    val nextStopId: String? = null,
    val nextStopArrival: Long? = null,
)

/** A stop of the followed route, by the id a vehicle reports as its next. */
data class ShapeStop(val stopId: String, val lat: Double, val lng: Double)

data class ShapeCache(val polyline: List<Coordinates>, val distances: PolylineDistances)

/** Integrated distance with exponential speed decay: d(t) = v₀·τ·(1 − e^(−t/τ)). */
private fun decayedDist(speed: Double, sec: Double): Double {
    if (speed < MIN_DR_SPEED) return 0.0
    val capped = min(sec, MAX_COAST_SEC)
    return speed * DECAY_TAU * (1 - exp(-capped / DECAY_TAU))
}

private fun easeOut(u: Double): Double {
    if (u <= 0) return 0.0
    if (u >= 1) return 1.0
    val inv = 1 - u
    return 1 - inv * inv * inv
}

private fun maxSpeedFor(routeType: Int?): Double = MAX_SPEED_BY_TYPE[routeType ?: 3] ?: DEFAULT_MAX_SPEED

fun sampleFix(row: SampleRow) = VehicleFix(Coordinates(row.lat, row.lng), row.timestamp)

/** Glide over the gap between fixes, so the vehicle arrives as the next one does. */
private fun transitionMs(row: SampleRow, existing: TransitTrack): Long {
    val gap = row.timestamp - existing.lastSampleTimestamp
    return if (gap > 2000) gap else TRANSITION_MS
}

fun buildConstrainedTrack(existing: TransitTrack?, row: SampleRow, shape: ShapeCache, now: Long, stops: List<ShapeStop>): ConstrainedTransitTrack {
    val polyline = shape.polyline
    val cumulativeDistances = shape.distances.cumulativeDistances
    val totalLength = shape.distances.totalLength
    fun distAlong(p: Coordinates) = snapToPolyline(p, polyline, cumulativeDistances, totalLength).fraction * totalLength

    val fixes = pushFix(existing?.fixes.orEmpty(), sampleFix(row))
    val pathFixes = fixes.map { PathFix(distAlong(it.lngLat), it.timestampMs) }
    val newTargetDist = pathFixes.last().dist
    val heading = snapToPolyline(Coordinates(row.lat, row.lng), polyline, cumulativeDistances, totalLength).bearing
    val maxSpeed = maxSpeedFor(row.routeType)

    fun track(blendFrom: Double, target: Double, durationMs: Long, speed: Double, highWater: Double, confidence: Double) =
        ConstrainedTransitTrack(
            polyline, cumulativeDistances, totalLength, blendFrom, target, now, durationMs, speed, heading, row.timestamp,
            highWater, confidence, fixes,
        )

    if (existing == null) {
        return track(newTargetDist, newTargetDist, 0, min(row.speed ?: 0.0, maxSpeed), newTargetDist, 0.0)
    }

    val currentDist = when (existing) {
        is ConstrainedTransitTrack -> predictConstrainedDist(existing, now)
        is FreeTransitTrack -> distAlong(predictFree(existing, now))
    }

    val arrivalMs = row.nextStopArrival
    val nextStopDist = arrivalMs?.let { stopDistOnShape(stops, row.nextStopId, polyline, cumulativeDistances, totalLength) }
    val smoothedSpeed = nextSpeed(
        previous = existing.smoothedSpeed,
        arrival = if (nextStopDist != null && arrivalMs != null) arrivalSpeed(nextStopDist - newTargetDist, row.timestamp, arrivalMs) else null,
        measured = measuredSpeed(pathFixes),
        feedReportsSpeed = (row.speed ?: 0.0) > 0,
        maxSpeed = maxSpeed,
    )

    val correction = correctionFor(newTargetDist - currentDist)
    if (correction != FixCorrection.Glide) {
        val settled = if (correction == FixCorrection.Hold) currentDist else newTargetDist
        return track(settled, settled, 0, smoothedSpeed, settled, 0.0)
    }

    val highWater = if (existing is ConstrainedTransitTrack) existing.highWaterDist else currentDist
    return track(currentDist, newTargetDist, transitionMs(row, existing), smoothedSpeed, highWater, fixConfidence(pathFixes))
}

fun buildFreeTrack(existing: TransitTrack?, row: SampleRow, now: Long): FreeTransitTrack {
    val samplePos = Coordinates(row.lat, row.lng)
    val fixes = pushFix(existing?.fixes.orEmpty(), sampleFix(row))
    val maxSpeed = maxSpeedFor(row.routeType)
    val heading = row.heading ?: existing?.heading

    fun track(blendFrom: Coordinates, target: Coordinates, durationMs: Long, speed: Double, confidence: Double) =
        FreeTransitTrack(blendFrom, target, now, durationMs, speed, heading, row.timestamp, confidence, fixes)

    if (existing == null) return track(samplePos, samplePos, 0, min(row.speed ?: 0.0, maxSpeed), 0.0)

    val currentPos = when (existing) {
        is FreeTransitTrack -> predictFree(existing, now)
        is ConstrainedTransitTrack -> predictConstrained(existing, now)
    }

    val pathFixes = alongTrack(fixes)
    val smoothedSpeed = nextSpeed(
        previous = existing.smoothedSpeed,
        arrival = null,
        measured = measuredSpeed(pathFixes),
        feedReportsSpeed = (row.speed ?: 0.0) > 0,
        maxSpeed = maxSpeed,
    )

    val progress = existing.heading?.let { signedProgress(currentPos, samplePos, it) } ?: 0.0
    val correction = correctionFor(progress)
    if (correction != FixCorrection.Glide) {
        val settled = if (correction == FixCorrection.Hold) currentPos else samplePos
        return track(settled, settled, 0, smoothedSpeed, 0.0)
    }

    return track(currentPos, samplePos, transitionMs(row, existing), smoothedSpeed, min(fixConfidence(pathFixes), FREE_MAX_CONFIDENCE))
}

/** A stop's distance along the shape, matched by id or by either side of a direction suffix (`101N` and `101`). */
fun stopDistOnShape(
    stops: List<ShapeStop>,
    stopId: String?,
    polyline: List<Coordinates>,
    cumulativeDistances: List<Double>,
    totalLength: Double,
): Double? {
    if (stopId.isNullOrEmpty() || stops.isEmpty()) return null
    val stop = stops.firstOrNull { it.stopId == stopId }
        ?: stops.firstOrNull { stopId.startsWith(it.stopId) }
        ?: stops.firstOrNull { it.stopId.startsWith(stopId) }
        ?: return null
    return snapToPolyline(Coordinates(stop.lat, stop.lng), polyline, cumulativeDistances, totalLength).fraction * totalLength
}

/** Whether [predictTransit] still moves the vehicle: inside its blend from the last fix, or coasting on. */
fun isGliding(track: TransitTrack, now: Long): Boolean {
    val elapsed = now - track.transitionStartMs
    if (elapsed < track.transitionDurationMs) return true
    return track.smoothedSpeed * track.drConfidence >= MIN_DR_SPEED && (elapsed - track.transitionDurationMs) / 1000.0 < MAX_COAST_SEC
}

fun predictTransit(track: TransitTrack, now: Long): Coordinates = when (track) {
    is ConstrainedTransitTrack -> predictConstrained(track, now)
    is FreeTransitTrack -> predictFree(track, now)
}

fun predictConstrained(track: ConstrainedTransitTrack, now: Long): Coordinates {
    val dist = predictConstrainedDist(track, now)
    val fraction = if (track.totalLength > 0) dist / track.totalLength else 0.0
    return interpolateAlongPolyline(fraction.coerceIn(0.0, 1.0), track.polyline, track.cumulativeDistances, track.totalLength).position
}

fun predictConstrainedDist(track: ConstrainedTransitTrack, now: Long): Double {
    val elapsed = now - track.transitionStartMs

    if (track.transitionDurationMs > 0 && elapsed < track.transitionDurationMs) {
        val u = elapsed.toDouble() / track.transitionDurationMs
        val dist = track.blendFromDist + (track.targetDist - track.blendFromDist) * u
        track.highWaterDist = max(dist, track.highWaterDist)
        return min(track.highWaterDist, track.totalLength)
    }

    val sinceArrival = (elapsed - track.transitionDurationMs) / 1000.0
    val effectiveSpeed = track.smoothedSpeed * track.drConfidence
    if (sinceArrival > 0 && effectiveSpeed >= MIN_DR_SPEED && sinceArrival < MAX_COAST_SEC) {
        track.highWaterDist = max(track.highWaterDist, track.targetDist + decayedDist(effectiveSpeed, sinceArrival))
    }
    return min(track.highWaterDist, track.totalLength)
}

fun predictFree(track: FreeTransitTrack, now: Long): Coordinates {
    val elapsed = now - track.transitionStartMs
    val effectiveSpeed = track.smoothedSpeed * track.drConfidence
    val heading = track.heading
    val ideal = if (effectiveSpeed >= MIN_DR_SPEED && heading != null) {
        projectLatLng(track.target, 1.0, heading, decayedDist(effectiveSpeed, elapsed / 1000.0))
    } else {
        track.target
    }

    if (track.transitionDurationMs > 0 && elapsed < track.transitionDurationMs) {
        return lerpLatLng(track.blendFrom, ideal, easeOut(elapsed.toDouble() / track.transitionDurationMs))
    }
    return ideal
}
