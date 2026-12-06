package app.parchment.lib.map.camera

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

const val LOCATE_ZOOM = 16.0

private const val FLY_CURVE = 1.42
private const val FLY_SPEED = 1.2
private const val TILE_SIZE = 512.0
private const val MAX_LATITUDE = 85.051129

enum class LocateFlySpeed(val id: String) {
    Instant("instant"), Fast("fast"), Normal("normal"), Slow("slow");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: Normal
    }
}

sealed interface LocateMove {
    val lat: Double
    val lng: Double
    val zoom: Double

    data class Jump(override val lat: Double, override val lng: Double, override val zoom: Double) : LocateMove

    /** A flight of [durationMs], or at the engine's own distance-based pace when null. */
    data class Fly(override val lat: Double, override val lng: Double, override val zoom: Double, val durationMs: Long?) : LocateMove
}

/** How the camera goes to the user's location. */
fun locateMove(speed: LocateFlySpeed, lat: Double, lng: Double): LocateMove = when (speed) {
    LocateFlySpeed.Instant -> LocateMove.Jump(lat, lng, LOCATE_ZOOM)
    LocateFlySpeed.Fast -> LocateMove.Fly(lat, lng, LOCATE_ZOOM, 500)
    LocateFlySpeed.Normal -> LocateMove.Fly(lat, lng, LOCATE_ZOOM, 1500)
    LocateFlySpeed.Slow -> LocateMove.Fly(lat, lng, LOCATE_ZOOM, null)
}

private fun worldX(lng: Double) = (180 + lng) / 360

private fun worldY(lat: Double): Double {
    val clamped = lat.coerceIn(-MAX_LATITUDE, MAX_LATITUDE)
    return (180 - 180 / PI * ln(tan(PI / 4 + clamped * PI / 360))) / 360
}

/**
 * MapLibre GL JS's default `flyTo` duration on a Mercator map (van Wijk and Nuij, curve 1.42,
 * speed 1.2, min zoom 0), for a viewport of [width] x [height] px.
 */
fun flyToDurationMs(
    fromLat: Double,
    fromLng: Double,
    fromZoom: Double,
    toLat: Double,
    toLng: Double,
    toZoom: Double,
    width: Double,
    height: Double,
): Double {
    val lngDelta = (toLng - fromLng).let { if (it > 180) it - 360 else if (it < -180) it + 360 else it }
    val worldSize = TILE_SIZE * 2.0.pow(fromZoom)
    val u1 = worldSize * hypot(worldX(fromLng + lngDelta) - worldX(fromLng), worldY(toLat) - worldY(fromLat))

    val w0 = max(width, height)
    val w1 = w0 / 2.0.pow(toZoom - fromZoom)
    val wMax = w0 / 2.0.pow(min(0.0, min(fromZoom, toZoom)) - fromZoom)
    val rho = min(FLY_CURVE, sqrt(wMax / u1 * 2))
    val rho2 = rho * rho

    fun zoomOutFactor(descent: Boolean): Double {
        val sign = if (descent) -1 else 1
        val b = (w1 * w1 - w0 * w0 + sign * rho2 * rho2 * u1 * u1) / (2 * (if (descent) w1 else w0) * rho2 * u1)
        return ln(sqrt(b * b + 1) - b)
    }

    var s = (zoomOutFactor(true) - zoomOutFactor(false)) / rho
    if (abs(u1) < 0.000002 || !s.isFinite()) {
        if (abs(w0 - w1) < 0.000001) return 0.0
        s = abs(ln(w1 / w0)) / rho
    }
    return 1000 * s / FLY_SPEED
}
