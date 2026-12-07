package app.parchment.services.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.geo.projectAlong
import app.parchment.lib.guidance.Fix
import app.parchment.types.Coordinates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Debug builds only: drives the guided route at a steady speed, as the web's GuidanceDevTools replay does.

class SimulatedLocation(private val scope: CoroutineScope, private val speedMps: Double, private val route: () -> List<Coordinates>?) {
    private var job: Job? = null
    private var travelled = 0.0
    private var driven: List<Coordinates>? = null
    private var last: Coordinates? = null

    fun start(intervalMs: Long, onFix: (Fix) -> Unit) {
        job?.cancel()
        job = scope.launch {
            while (true) {
                val points = route()
                if (points != null && points.size > 1) {
                    if (points !== driven) carryOnto(points)
                    at(points, travelled)?.let { (position, heading) ->
                        last = position
                        onFix(Fix(System.currentTimeMillis() / 1000.0, position, 5.0, speedMps, heading))
                    }
                }
                delay(intervalMs)
                travelled += speedMps * intervalMs / 1000.0
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun reset() {
        travelled = 0.0
        driven = null
        last = null
    }

    /** A replanned line picks up where the drive is, rather than from its start. */
    private fun carryOnto(points: List<Coordinates>) {
        val at = last
        if (driven != null && at != null) travelled = projectAlong(points.map { listOf(it.lng, it.lat) }, at.lat, at.lng)
        driven = points
    }

    private fun at(points: List<Coordinates>, s: Double): Pair<Coordinates, Double>? {
        var left = s
        for ((a, b) in points.zipWithNext()) {
            val length = distanceMeters(a, b)
            if (left <= length) return lerpLatLng(a, b, if (length > 0) left / length else 0.0) to bearingDeg(a, b)
            left -= length
        }
        return points.last() to bearingDeg(points[points.size - 2], points.last())
    }
}
