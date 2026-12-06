package app.parchment.lib.map.lighting

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

// SunCalc's `getMoonPosition` and `getMoonIllumination` (suncalc.js), which the web's night shadows read.

private const val RAD = PI / 180
private const val DAY_MS = 86_400_000.0
private const val J1970 = 2440588.0
private const val J2000 = 2451545.0
private const val OBLIQUITY = RAD * 23.4397

private fun toDays(epochMillis: Long) = epochMillis / DAY_MS - 0.5 + J1970 - J2000

private fun rightAscension(l: Double, b: Double) = atan2(sin(l) * cos(OBLIQUITY) - tan(b) * sin(OBLIQUITY), cos(l))

private fun declination(l: Double, b: Double) = asin(sin(b) * cos(OBLIQUITY) + cos(b) * sin(OBLIQUITY) * sin(l))

private fun siderealTime(d: Double, lw: Double) = RAD * (280.16 + 360.9856235 * d) - lw

private fun astroRefraction(h: Double): Double {
    val clamped = if (h < 0) 0.0 else h
    return 0.0002967 / tan(clamped + 0.00312536 / (clamped + 0.08901179))
}

private class Equatorial(val ra: Double, val dec: Double, val dist: Double = 0.0)

private fun moonCoords(d: Double): Equatorial {
    val l0 = RAD * (218.316 + 13.176396 * d)
    val m = RAD * (134.963 + 13.064993 * d)
    val f = RAD * (93.272 + 13.229350 * d)
    val l = l0 + RAD * 6.289 * sin(m)
    val b = RAD * 5.128 * sin(f)
    return Equatorial(rightAscension(l, b), declination(l, b), 385001 - 20905 * cos(m))
}

private fun sunCoords(d: Double): Equatorial {
    val m = RAD * (357.5291 + 0.98560028 * d)
    val c = RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m))
    val l = m + c + RAD * 102.9372 + PI
    return Equatorial(rightAscension(l, 0.0), declination(l, 0.0))
}

/** The moon over a place, its altitude corrected for refraction. Azimuth as SunCalc gives it: from south, clockwise. */
fun moonPosition(epochMillis: Long, lat: Double, lng: Double): SkyPosition {
    val lw = RAD * -lng
    val phi = RAD * lat
    val d = toDays(epochMillis)
    val c = moonCoords(d)
    val h = siderealTime(d, lw) - c.ra
    val altitude = asin(sin(phi) * sin(c.dec) + cos(phi) * cos(c.dec) * cos(h))
    val azimuth = atan2(sin(h), cos(h) * sin(phi) - tan(c.dec) * cos(phi))
    return SkyPosition(azimuth, altitude + astroRefraction(altitude))
}

/** The lit share of the moon's disc, 0 new to 1 full. */
fun moonIllumination(epochMillis: Long): Double {
    val d = toDays(epochMillis)
    val s = sunCoords(d)
    val m = moonCoords(d)
    val sunDistance = 149598000.0
    val phi = acos(sin(s.dec) * sin(m.dec) + cos(s.dec) * cos(m.dec) * cos(s.ra - m.ra))
    val inc = atan2(sunDistance * sin(phi), m.dist - sunDistance * cos(phi))
    return (1 + cos(inc)) / 2
}
