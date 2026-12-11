package app.parchment.lib.geo

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Degrees within which a settled rotation snaps to a grid-aligned bearing; GL's `bearingSnap`. */
const val GRID_SNAP_THRESHOLD_DEG = 7.0

private const val EARTH_RADIUS_KM = 6371.0088

/** A city whose street grid sits [bearing] degrees clockwise from north, within [radiusKm] of its centre. */
data class GriddedCity(
    val name: String,
    val lat: Double,
    val lng: Double,
    val bearing: Double,
    val radiusKm: Double,
)

enum class GridSnapMode(val id: String) {
    Off("off"), NorthUp("north-up"), All("all");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: NorthUp
    }
}

@Serializable
private data class GriddedCityJson(val name: String, val center: Center, val bearing: Double, val radiusKm: Double) {
    @Serializable
    data class Center(val lng: Double, val lat: Double)
}

private val json = Json { ignoreUnknownKeys = true }

/** Decodes the web's exported `GRIDDED_CITIES`. */
fun parseGriddedCities(text: String): List<GriddedCity> =
    json.decodeFromString<List<GriddedCityJson>>(text).map {
        GriddedCity(it.name, it.center.lat, it.center.lng, it.bearing, it.radiusKm)
    }

private fun normalizeBearing(deg: Double) = ((deg % 360) + 360) % 360

/** The smallest angle between two bearings, in [0, 180]. */
fun angularDistanceDeg(a: Double, b: Double): Double {
    val diff = normalizeBearing(a - b)
    return if (diff > 180) 360 - diff else diff
}

/** Great-circle distance in km, as turf's `distance` measures it. */
fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).let { it * it } +
        sin(dLng / 2).let { it * it } * cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2))
    return 2 * EARTH_RADIUS_KM * asin(min(1.0, sqrt(a)))
}

/** The city whose radius contains the point, the nearest centre winning where radii overlap. */
fun findGriddedCity(lat: Double, lng: Double, cities: List<GriddedCity>): GriddedCity? =
    cities
        .map { it to distanceKm(lat, lng, it.lat, it.lng) }
        .filter { (city, d) -> d <= city.radiusKm }
        .minByOrNull { it.second }
        ?.first

/** The grid-aligned bearings worth snapping to: the most upright one, or all four rotations. */
fun gridOrientations(gridBearing: Double, mode: GridSnapMode): List<Double> {
    if (mode == GridSnapMode.Off) return emptyList()
    val base = normalizeBearing(gridBearing) % 90
    val all = (0..3).map { normalizeBearing(base + it * 90) }
    if (mode == GridSnapMode.All) return all
    return all.filter { angularDistanceDeg(it, 0.0) <= 45 + 1e-9 }
}
