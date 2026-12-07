package app.parchment.lib.mapdaynight

import app.parchment.lib.map.lighting.subSolarPoint
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

const val DAYNIGHT_TEMPLATE_ID = "default:daynight-overlay"
const val DAYNIGHT_LAYER_ID = "daynight-overlay"
const val DAYNIGHT_SOURCE_ID = "daynight"
const val NIGHT_LIGHTS_ATTRIBUTION =
    "<a href=\"https://science.nasa.gov/earth/earth-observatory/earth-at-night/maps/\" target=\"_blank\">NASA Earth Observatory / Suomi NPP VIIRS (2016)</a>"
const val MERCATOR_LATITUDE_LIMIT = 85.0511287798066
const val DAYNIGHT_WIDTH = 720
const val DAYNIGHT_HEIGHT = 360

private const val DEG2RAD = PI / 180
private const val RAD2DEG = 180 / PI

/** The raster's `raster-opacity` as zoom stops; over the globe the sky lights the dark side instead. */
fun dayNightOpacity(globe: Boolean): List<Pair<Double, Double>> = listOf(
    0.0 to if (globe) 0.0 else 1.0,
    4.0 to if (globe) 0.0 else 0.8,
    6.0 to 0.7,
    8.0 to 0.2,
    9.0 to 0.0,
)

/** RGB and alpha (0–1) for a point [angularDistance] degrees from the sub-solar point. */
private fun pixelColor(angularDistance: Double): DoubleArray {
    val d = angularDistance
    return when {
        d < 87 -> doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        d < 90 -> doubleArrayOf(255.0, 120.0, 40.0, (d - 87) / 3 * 0.06)
        d < 96 -> {
            val t = (d - 90) / 6
            doubleArrayOf(
                (255 * (1 - t * t) + 10 * t * t).roundToInt().toDouble(),
                (100 * (1 - t * t) + 10 * t * t).roundToInt().toDouble(),
                (40 * (1 - t) + 50 * t).roundToInt().toDouble(),
                0.06 + t * 0.24,
            )
        }
        d < 108 -> {
            val t = (d - 96) / 12
            doubleArrayOf(8.0, 8.0, (40 - 15 * t).roundToInt().toDouble(), 0.3 + t * 0.15)
        }
        else -> doubleArrayOf(5.0, 5.0, 20.0, 0.45)
    }
}

/** The day/night image as ARGB pixels, rows in Web Mercator latitude, as the web's `renderDayNightCanvas`. */
fun renderDayNight(width: Int, height: Int, epochMillis: Long): IntArray {
    val sun = subSolarPoint(epochMillis)
    val sinSunLat = sin(sun.lat * DEG2RAD)
    val cosSunLat = cos(sun.lat * DEG2RAD)
    val sunLng = sun.lng * DEG2RAD
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val lat = atan(sinh(PI * (1 - 2.0 * y / height)))
        val sinLat = sin(lat)
        val cosLat = cos(lat)
        for (x in 0 until width) {
            val lng = (x.toDouble() / width - 0.5) * 360 * DEG2RAD
            val cosD = sinSunLat * sinLat + cosSunLat * cosLat * cos(lng - sunLng)
            val (r, g, b, a) = pixelColor(acos(cosD.coerceIn(-1.0, 1.0)) * RAD2DEG)
            pixels[y * width + x] = ((a * 255).roundToInt() shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
    }
    return pixels
}

/** The image's corners, top left first, at the Web Mercator latitude limit. */
val DAYNIGHT_COORDINATES = listOf(
    -180.0 to MERCATOR_LATITUDE_LIMIT,
    180.0 to MERCATOR_LATITUDE_LIMIT,
    180.0 to -MERCATOR_LATITUDE_LIMIT,
    -180.0 to -MERCATOR_LATITUDE_LIMIT,
)

/**
 * The overlay as a style layer with its own image source at [imageUrl], drawn like the web's
 * `daynight-layer.service`. On the [globe] the sky lights the dark side at low zooms instead.
 */
fun dayNightOverlay(imageUrl: String, globe: Boolean): JsonObject = buildJsonObject {
    put("id", DAYNIGHT_LAYER_ID)
    put("type", "raster")
    putJsonObject("source") {
        put("id", DAYNIGHT_SOURCE_ID)
        put("type", "image")
        put("url", imageUrl)
        putJsonArray("coordinates") {
            for ((lng, lat) in DAYNIGHT_COORDINATES) addJsonArray { add(lng); add(lat) }
        }
        put("attribution", NIGHT_LIGHTS_ATTRIBUTION)
    }
    putJsonObject("paint") {
        putJsonArray("raster-opacity") {
            add("interpolate")
            addJsonArray { add("linear") }
            addJsonArray { add("zoom") }
            for ((zoom, opacity) in dayNightOpacity(globe)) {
                add(zoom)
                add(opacity)
            }
        }
        put("raster-fade-duration", 0)
    }
}
