package app.parchment.lib.map.lighting

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val RAD = PI / 180

/** Days from the Unix epoch to J2000.0 (2000-01-01 12:00 UT). */
private const val J2000_OFFSET_DAYS = 10957.5
private const val MS_PER_DAY = 86_400_000.0
private const val OBLIQUITY = 23.4397 * RAD

data class GeoPoint(val lat: Double, val lng: Double)

private fun toDays(epochMillis: Long) = epochMillis / MS_PER_DAY - J2000_OFFSET_DAYS

/** The low-precision solar position from the Astronomical Almanac, as the web's `sun-position.ts`. */
private fun sunCoords(days: Double): Pair<Double, Double> {
    val g = (357.5291 + 0.98560028 * days) * RAD
    val l = g + (1.9148 * sin(g) + 0.02 * sin(2 * g) + 0.0003 * sin(3 * g)) * RAD + 102.9372 * RAD + PI
    val declination = asin(sin(OBLIQUITY) * sin(l))
    val rightAscension = atan2(sin(l) * cos(OBLIQUITY), cos(l))
    return declination to rightAscension
}

private fun siderealAngle(epochMillis: Long) = ((280.16 + 360.9856235 * toDays(epochMillis)) % 360) * RAD

/** A body's place in the sky, in radians: [azimuth] from north clockwise, [altitude] above the horizon. */
data class SkyPosition(val azimuth: Double, val altitude: Double)

/** The sun over a place, as the web's `sunPosition`. */
fun sunPosition(epochMillis: Long, lat: Double, lng: Double): SkyPosition {
    val (declination, rightAscension) = sunCoords(toDays(epochMillis))
    val hourAngle = siderealAngle(epochMillis) + lng * RAD - rightAscension
    val phi = lat * RAD
    val altitude = asin(sin(phi) * sin(declination) + cos(phi) * cos(declination) * cos(hourAngle))
    val fromSouth = atan2(sin(hourAngle), cos(hourAngle) * sin(phi) - kotlin.math.tan(declination) * cos(phi))
    return SkyPosition((fromSouth + PI) % (2 * PI), altitude)
}

/** Where the sun is directly overhead, in degrees. */
fun subSolarPoint(epochMillis: Long): GeoPoint {
    val (declination, rightAscension) = sunCoords(toDays(epochMillis))
    val longitude = (rightAscension - siderealAngle(epochMillis)) / RAD
    return GeoPoint(declination / RAD, ((longitude % 360) + 540) % 360 - 180)
}
