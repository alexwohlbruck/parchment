package app.parchment.lib.geo

import app.parchment.types.Coordinates
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// The web's lib/geo/geodesy.ts: cheap flat-earth helpers guidance runs per frame.

/** Planar interpolation between two points, [t] clamped to [0, 1]. */
fun lerpLatLng(a: Coordinates, b: Coordinates, t: Double): Coordinates {
    val u = t.coerceIn(0.0, 1.0)
    return Coordinates(a.lat + (b.lat - a.lat) * u, a.lng + (b.lng - a.lng) * u)
}

/** Walk `speed × seconds` metres from [origin] along a heading (0° north, 90° east), equirectangular. */
fun projectLatLng(origin: Coordinates, speedMps: Double, headingDeg: Double, seconds: Double): Coordinates {
    val distance = speedMps * seconds
    val dLat = Math.toDegrees(distance * cos(Math.toRadians(headingDeg)) / EARTH_RADIUS_M)
    val dLng = Math.toDegrees(distance * sin(Math.toRadians(headingDeg)) / (EARTH_RADIUS_M * cos(Math.toRadians(origin.lat))))
    return Coordinates(origin.lat + dLat, origin.lng + dLng)
}

/** Initial great-circle bearing from [a] to [b], degrees in [0, 360). */
fun bearingDeg(a: Coordinates, b: Coordinates): Double {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLng = Math.toRadians(b.lng - a.lng)
    val y = sin(dLng) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}

/** Equirectangular metres: cheap enough per frame, and not the same number as a haversine. */
fun distanceMeters(a: Coordinates, b: Coordinates): Double {
    val x = (Math.toRadians(b.lng) - Math.toRadians(a.lng)) * cos(Math.toRadians((a.lat + b.lat) / 2))
    val y = Math.toRadians(b.lat) - Math.toRadians(a.lat)
    return sqrt(x * x + y * y) * EARTH_RADIUS_M
}
