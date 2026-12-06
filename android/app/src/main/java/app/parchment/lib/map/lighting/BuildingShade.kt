package app.parchment.lib.map.lighting

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// The sun's half of the web's lib/map/lighting/building-shade.ts: where the buildings' shadows fall, and the style
// light that agrees with them.

private const val RAD = PI / 180

/** Below this the sun casts no shadow worth drawing. */
private const val MIN_SUN_ALTITUDE = 4 * RAD

/** The longest shadow, as a multiple of its building's height. */
private const val MAX_SHADOW_LENGTH = 2.2

/** How near the horizon the shading light may fall, as a polar angle in degrees. */
private const val MAX_LIGHT_POLAR = 58.0

private object NightLight {
    const val MOON_MIN = 0.25
    const val MOON_FULL = 0.5
    const val SKY = 0.3
    const val MOON_ALTITUDE = 10 * RAD
    const val SKY_ALTITUDE = 62 * RAD
    const val SKY_AZIMUTH = 300 * RAD
}

/**
 * A cast shadow: the ground-plane direction it falls ([offset], +x east, +y north), the light's [altitude] in radians,
 * its length as a multiple of height, [daylight] (0 with the sun down, easing in as it clears the horizon) and
 * [strength], its darkness against the noon sun's.
 */
data class CastShadow(val offset: Pair<Double, Double>, val altitude: Double, val heightScale: Double, val daylight: Double, val strength: Double)

private fun shadowFrom(azimuth: Double, altitude: Double, daylight: Double, strength: Double) = CastShadow(
    offset = -sin(azimuth) to -cos(azimuth),
    altitude = altitude,
    heightScale = min(1 / tan(max(altitude, MIN_SUN_ALTITUDE)), MAX_SHADOW_LENGTH),
    daylight = daylight,
    strength = strength,
)

/** The sun's shadow at full strength, whatever the hour. */
fun sunShadow(sun: SkyPosition): CastShadow {
    val daylight = ((sun.altitude - MIN_SUN_ALTITUDE) / (6 * RAD)).coerceIn(0.0, 1.0)
    return shadowFrom(sun.azimuth, sun.altitude, daylight, 1.0)
}

/** The night's light: the moon while it is well up, stronger the fuller it is, else the sky's glow from nearly overhead. */
fun nightShadow(epochMillis: Long, lat: Double, lng: Double): CastShadow {
    val moon = moonPosition(epochMillis, lat, lng)
    if (moon.altitude > NightLight.MOON_ALTITUDE) {
        val strength = NightLight.MOON_MIN + (NightLight.MOON_FULL - NightLight.MOON_MIN) * moonIllumination(epochMillis)
        return shadowFrom(moon.azimuth + PI, moon.altitude, 0.0, strength)
    }
    return shadowFrom(NightLight.SKY_AZIMUTH, NightLight.SKY_ALTITUDE, 0.0, NightLight.SKY)
}

/** The sun's shadow by day and through twilight, the night's once it is down. [sun] overrides the computed sun. */
fun castShadow(epochMillis: Long, lat: Double, lng: Double, sun: SkyPosition = sunPosition(epochMillis, lat, lng)): CastShadow {
    val day = sunShadow(sun)
    if (day.daylight >= 1) return day
    val night = nightShadow(epochMillis, lat, lng)
    return if (day.daylight > 0) day.copy(strength = max(day.daylight, night.strength)) else night
}

/** The style light, `[radial, azimuthal, polar]` in degrees, anchored to the map. */
data class ShadeLight(val position: Triple<Double, Double, Double>, val intensity: Double)

/** The map light that lights the walls the way their shadows fall; the polar angle is held 12–58° from overhead. */
fun shadeLight(offset: Pair<Double, Double>, altitude: Double?, intensity: Double): ShadeLight {
    val (x, y) = offset
    val azimuth = (atan2(-x, -y) * 180 / PI + 360) % 360
    val polar = altitude?.let { (90 - it * 180 / PI).coerceIn(12.0, MAX_LIGHT_POLAR) } ?: 30.0
    return ShadeLight(Triple(1.2, azimuth, polar), intensity)
}
