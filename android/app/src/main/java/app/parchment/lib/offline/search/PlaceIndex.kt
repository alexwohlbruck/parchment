package app.parchment.lib.offline.search

import app.parchment.lib.search.everyTokenPrefixes
import app.parchment.lib.search.tokenize
import app.parchment.types.Coordinates
import app.parchment.types.PackagePlace
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

/** Equirectangular metres, as the web's `approxMeters`. */
fun approxMeters(lng1: Double, lat1: Double, lng2: Double, lat2: Double): Double {
    val x = (lng2 - lng1) * cos((lat1 + lat2) / 2 * PI / 180)
    val y = lat2 - lat1
    return sqrt(x * x + y * y) * 111_195
}

/** Port of `place-index.ts`: the saved areas' named places, ranked against typed text. */
class PlaceIndex(places: Iterable<PackagePlace>) {
    private class Entry(val place: PackagePlace, val name: String, val words: List<String>, val extra: List<String>)

    private val entries = mutableListOf<Entry>()
    val byId = LinkedHashMap<String, PackagePlace>()

    init {
        val streets = HashMap<String, MutableList<PackagePlace>>()
        for (place in places) {
            if (place.id in byId) continue
            if (place.category?.startsWith("highway/") == true) {
                val seen = streets.getOrPut(place.name) { mutableListOf() }
                if (seen.any { approxMeters(it.lng, it.lat, place.lng, place.lat) < STREET_DEDUPE_METRES }) continue
                seen += place
            }
            byId[place.id] = place
            val words = tokenize(place.name)
            val extra = tokenize(listOfNotNull(place.placeType, place.address?.street).filter { it.isNotEmpty() }.joinToString(" "))
            entries += Entry(place, words.joinToString(" "), words, extra)
        }
    }

    fun search(query: String, near: Coordinates? = null, limit: Int = 20): List<PackagePlace> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val phrase = tokens.joinToString(" ")
        val matches = mutableListOf<Pair<PackagePlace, Double>>()
        for (entry in entries) {
            var score = when {
                entry.name == phrase -> 4.0
                entry.name.startsWith(phrase) -> 3.0
                everyTokenPrefixes(tokens, entry.words) -> 2.0
                everyTokenPrefixes(tokens, entry.words + entry.extra) -> 1.0
                else -> continue
            }
            if (near != null) score += 0.9 * 0.5.pow(approxMeters(near.lng, near.lat, entry.place.lng, entry.place.lat) / DISTANCE_HALF_METRES)
            if (entry.place.transit != null) score += 0.2
            matches += entry.place to score
        }
        return matches.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    companion object {
        const val STREET_DEDUPE_METRES = 1500.0
        const val DISTANCE_HALF_METRES = 3000.0
    }
}
