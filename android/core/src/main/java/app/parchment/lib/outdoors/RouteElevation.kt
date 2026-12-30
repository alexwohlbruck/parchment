package app.parchment.lib.outdoors

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.lib.directions.canonicalMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs

/** `POST /directions/ { elevation: true }`'s `elevationProfile` (31n): heights in metres along a route. */
@Serializable
data class RouteElevation(
    /** Metres from the start, rising. */
    val distances: List<Double>,
    val elevations: List<Double>,
    val ascent: Double,
    val descent: Double,
) {
    val isEmpty: Boolean get() = distances.size < 2 || distances.size != elevations.size
    val length: Double get() = distances.lastOrNull() ?: 0.0
    val lowest: Double get() = elevations.minOrNull() ?: 0.0
    val highest: Double get() = elevations.maxOrNull() ?: 0.0

    /** The height [distance] metres along, between samples. */
    fun elevationAt(distance: Double): Double? {
        if (isEmpty) return null
        val s = distance.coerceIn(distances[0], length)
        val upper = distances.indexOfFirst { it >= s }
        if (upper <= 0) return elevations[0]
        val span = distances[upper] - distances[upper - 1]
        val f = if (span > 0) (s - distances[upper - 1]) / span else 0.0
        return elevations[upper - 1] + (elevations[upper] - elevations[upper - 1]) * f
    }

    /** Metres to the highest point still ahead, or null once it's behind or level with you. */
    fun toTop(distance: Double): Double? {
        val here = elevationAt(distance) ?: return null
        val top = distances.indices.filter { distances[it] > distance }.maxByOrNull { elevations[it] } ?: return null
        if (elevations[top] - here <= TOP_MARGIN) return null
        return distances[top] - distance
    }

    /** The route walked the other way. */
    fun reversed(): RouteElevation =
        RouteElevation(distances.reversed().map { length - it }, elevations.reversed(), ascent = descent, descent = ascent)

    companion object {
        const val MAX_SAMPLES = 200
        /** Climbs smaller than this are GPS and DEM noise, not hills. */
        const val NOISE = 3.0
        /** A top closer than this above you is already reached. */
        const val TOP_MARGIN = 5.0

        private val json = Json { ignoreUnknownKeys = true }

        /** Walks and rides show heights; transit and driving don't. */
        fun isShown(mode: String): Boolean = canonicalMode(mode) in setOf("walking", "cycling")

        /** A `trips[]` entry's `elevationProfile` (beside `trip`, or inside it), when it has enough samples to draw. */
        fun from(entry: JsonObject?): RouteElevation? {
            val raw = entry?.get("elevationProfile") ?: (entry?.get("trip") as? JsonObject)?.get("elevationProfile") ?: return null
            return runCatching { json.decodeFromJsonElement(serializer(), raw) }.getOrNull()?.takeUnless { it.isEmpty }
        }

        /** A profile from heights along a line (Backtrack's fixes), at most [maxSamples] evenly spaced. */
        fun sampled(points: List<Pair<Coordinates, Double>>, maxSamples: Int = MAX_SAMPLES): RouteElevation? {
            if (points.size < 2) return null
            val along = mutableListOf(0.0)
            for (i in 1 until points.size) along += along[i - 1] + distanceMeters(points[i - 1].first, points[i].first)
            val raw = RouteElevation(along, points.map { it.second }, 0.0, 0.0)
            if (raw.length <= 0) return null
            val count = minOf(points.size, maxSamples)
            val distances = (0 until count).map { raw.length * it / (count - 1) }
            val (ascent, descent) = climb(points.map { it.second })
            return RouteElevation(distances, distances.map { raw.elevationAt(it) ?: 0.0 }, ascent, descent)
        }

        /** Total climb and drop, counting a change only once it passes [noise]. */
        fun climb(elevations: List<Double>, noise: Double = NOISE): Pair<Double, Double> {
            var anchor = elevations.firstOrNull() ?: return 0.0 to 0.0
            var ascent = 0.0
            var descent = 0.0
            var rising: Boolean? = null
            for (e in elevations.drop(1)) {
                val change = e - anchor
                if (abs(change) < noise) continue
                if (change > 0) ascent += change else descent -= change
                rising = change > 0
                anchor = e
            }
            val rest = elevations.last() - anchor
            if (rising == true && rest > 0) ascent += rest
            if (rising == false && rest < 0) descent -= rest
            return ascent to descent
        }
    }
}
