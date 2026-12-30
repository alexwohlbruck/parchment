package app.parchment.components.map

import app.parchment.lib.car.MotorLane
import app.parchment.lib.car.carRoad
import app.parchment.lib.location.Road
import app.parchment.lib.location.isDrivableRoad
import app.parchment.types.Coordinates
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point

internal const val ROAD_SOURCE_LAYER = "transportation"
internal const val ROAD_SEARCH_LAT = 0.0025
internal const val ROAD_SEARCH_LNG = 0.0035

/** The native renderer returns the same OpenMapTiles features as GeoJSON, with bounds in west/south/east/north order. */
internal fun nativeRoads(at: Coordinates, query: (String, DoubleArray) -> String): List<Road> {
    val bounds = doubleArrayOf(at.lng - ROAD_SEARCH_LNG, at.lat - ROAD_SEARCH_LAT, at.lng + ROAD_SEARCH_LNG, at.lat + ROAD_SEARCH_LAT)
    val json = query(ROAD_SOURCE_LAYER, bounds)
    if (json.isBlank()) return emptyList()
    return try {
        FeatureCollection.fromJson(json).features().orEmpty().flatMap { roads(it, bounds) }
    } catch (_: RuntimeException) {
        // An unavailable or malformed tile response leaves the car on the filtered GPS fix.
        emptyList()
    }
}

/** Each motor lane is already oriented in its allowed direction. Never use partial rows. */
internal fun nativeMotorLanes(at: Coordinates, query: (DoubleArray) -> String): List<MotorLane> {
    val bounds = doubleArrayOf(at.lng - ROAD_SEARCH_LNG, at.lat - ROAD_SEARCH_LAT, at.lng + ROAD_SEARCH_LNG, at.lat + ROAD_SEARCH_LAT)
    val json = query(bounds)
    if (json.isBlank()) return emptyList()
    return try {
        val features = FeatureCollection.fromJson(json).features().orEmpty()
        // A truncated row could make an arbitrary lane look like the only one available.
        if (features.size >= 1024) return emptyList()
        features.mapNotNull { feature ->
            val group = feature.string("group")?.takeIf { it.isNotBlank() } ?: return emptyList()
            val lane = feature.string("lane")?.toIntOrNull()?.takeIf { it in 0..31 } ?: return emptyList()
            val width = feature.string("width")?.toDoubleOrNull()?.takeIf { it in 2.0..5.0 } ?: return emptyList()
            val turn = feature.string("turnOnly")?.toBooleanStrictOrNull() ?: return emptyList()
            val points = (feature.geometry() as? LineString)?.coordinates() ?: return emptyList()
            if (points.size < 2 || !points.reaches(bounds)) return@mapNotNull null
            MotorLane(group, lane, width, turn, points.map(Point::toCoordinates))
        }
    } catch (_: RuntimeException) {
        emptyList()
    }
}

internal fun roads(feature: Feature): List<Road> = roads(feature, null)

private fun roads(feature: Feature, bounds: DoubleArray?): List<Road> {
    if (!isDrivableRoad(feature.string("class"), feature.string("service"))) return emptyList()
    val oneway = feature.string("oneway")?.toDoubleOrNull()?.toInt() ?: 0
    val tags = if (feature.hasProperty("lanes") || feature.hasProperty("lanes:forward")) {
        feature.properties()?.entrySet()?.filter { it.value.isJsonPrimitive }?.associate { it.key to it.value.asString }
            ?.plus("highway" to (feature.string("subclass") ?: feature.string("class").orEmpty()))
    } else null
    val lines = when (val geometry = feature.geometry()) {
        is LineString -> listOf(geometry.coordinates())
        is MultiLineString -> geometry.coordinates()
        else -> emptyList()
    }
    return lines.mapNotNull { line ->
        if (line.size < 2 || bounds != null && !line.reaches(bounds)) null
        else {
            val points = line.map(Point::toCoordinates)
            val lanes = tags?.let { carRoad(points, it, divider = bounds != null)?.lanes }
            Road(points, oneway, lanes)
        }
    }
}

// The native query bounds apply to the whole MultiLineString. A single nearby street can
// otherwise bring hundreds of unrelated lines into the matcher on every GPS update.
private fun List<Point>.reaches(bounds: DoubleArray): Boolean {
    val (west, south, east, north) = bounds
    for (i in 1 until size) {
        val a = this[i - 1]
        val b = this[i]
        if (a.longitude() < west && b.longitude() < west || a.longitude() > east && b.longitude() > east) continue
        if (a.latitude() < south && b.latitude() < south || a.latitude() > north && b.latitude() > north) continue
        return true
    }
    return false
}

private fun Feature.string(key: String) = getProperty(key)?.takeIf { it.isJsonPrimitive }?.asString

private fun Point.toCoordinates() = Coordinates(latitude(), longitude())
