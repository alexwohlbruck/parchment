package app.parchment.lib.weather

import app.parchment.lib.geo.haversineMeters
import app.parchment.types.AirQuality
import app.parchment.types.Coordinates
import java.util.Locale
import kotlin.math.roundToInt

// `lib/weather/weather-units.ts`, `lib/weather/aqi.ts` and the refresh rules of `services/weather.service.ts`.

private val COMPASS_POINTS = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

/** Whole degrees, or null for a missing reading. */
fun displayTemperature(celsius: Double?, imperial: Boolean): Int? {
    if (celsius == null || celsius.isNaN()) return null
    return (if (imperial) celsius * 9 / 5 + 32 else celsius).roundToInt()
}

/** `8°`, or `–°` with no reading. */
fun degrees(celsius: Double?, imperial: Boolean): String = "${displayTemperature(celsius, imperial) ?: "–"}°"

fun displayWindSpeed(metersPerSecond: Double, imperial: Boolean): Int = (metersPerSecond * if (imperial) 2.237 else 3.6).roundToInt()

/** Whole from 10 up, one decimal below. */
fun displayVisibility(meters: Double, imperial: Boolean): String {
    val value = meters / if (imperial) 1609.34 else 1000.0
    return if (value >= 10) value.roundToInt().toString() else String.format(Locale.ROOT, "%.1f", value)
}

fun compassPoint(degrees: Double): String = COMPASS_POINTS[(degrees / 22.5).roundToInt() % 16]

/** The condition glyph `WeatherControl.vue` picks from OpenWeatherMap's condition, description and icon code. */
enum class WeatherGlyph {
    Sun, Moon, Cloud, CloudSun, CloudMoon, Rain, SunRain, HeavyRain, Drizzle, Sleet, Snow, Snowflake, Fog, Wind, Thunderstorm;

    companion object {
        fun of(condition: String, description: String, icon: String): WeatherGlyph {
            val c = condition.lowercase()
            val d = description.lowercase()
            val night = icon.endsWith("n")
            fun String.has(vararg words: String) = words.any { contains(it) }
            return when {
                c.has("thunder", "storm") -> Thunderstorm
                c.has("drizzle") -> if (d.has("light") && !night) SunRain else Drizzle
                c.has("rain") -> when {
                    d.has("freezing", "sleet") -> Sleet
                    d.has("light", "shower") && !night -> SunRain
                    d.has("heavy", "extreme", "ragged") -> HeavyRain
                    else -> Rain
                }
                c.has("snow") -> when {
                    d.has("sleet", "rain") -> Sleet
                    d.has("heavy") -> Snowflake
                    else -> Snow
                }
                c.has("mist", "fog", "haze", "dust", "sand", "ash", "smoke") -> Fog
                c.has("squall", "tornado") -> Wind
                c.has("cloud") -> if (d.has("few", "scattered")) (if (night) CloudMoon else CloudSun) else Cloud
                else -> if (night) Moon else Sun
            }
        }
    }
}

const val WEATHER_MIN_ZOOM = 9.0
private const val WEATHER_MAX_DISTANCE_M = 25_000.0
private const val WEATHER_MAX_AGE_MS = 10 * 60 * 1000L

/** Where and when the cached reading was taken. */
data class WeatherTaken(val at: Coordinates, val timeMs: Long)

/** Zoomed in to 9, and with no reading, an old one, or one taken far away. */
fun shouldFetchWeather(taken: WeatherTaken?, center: Coordinates, zoom: Double, nowMs: Long): Boolean {
    if (zoom < WEATHER_MIN_ZOOM) return false
    if (taken == null) return true
    if (nowMs - taken.timeMs > WEATHER_MAX_AGE_MS) return true
    return haversineMeters(taken.at.lat, taken.at.lng, center.lat, center.lng) > WEATHER_MAX_DISTANCE_M
}

fun aqiSeverity(severity: Int): Int = severity.coerceIn(1, 6)

fun aqiLevelKey(severity: Int): String = "weather.aqi.levels.${aqiSeverity(severity)}"

/** The reading's own regional category name, else the generic severity word. */
fun aqiCategoryKey(quality: AirQuality, exists: (String) -> Boolean): String {
    val key = "weather.aqi.categories.${quality.standard}.${aqiSeverity(quality.severity)}"
    return if (exists(key)) key else aqiLevelKey(quality.severity)
}
