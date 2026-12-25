package app.parchment.lib.search

import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.AutocompleteResult
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.PlaceIcon

/** Port of `local-search.ts`: search over what is already on the device: typed points, saved places and recent places. */
object LocalSearch {
    const val LIMIT = 20

    data class SavedPlace(
        val externalIds: Map<String, String>,
        val name: String,
        val address: String? = null,
        val lat: Double,
        val lng: Double,
        val icon: String? = null,
        val iconPack: String? = null,
    )

    /** A coordinate as JavaScript prints it, so ids match the web's and the server's. */
    fun number(value: Double): String = if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()

    fun coordinatePlaceId(lat: Double, lng: Double) = "coords/${number(lat)}/${number(lng)}"

    fun coordinateResult(query: String, reference: Coordinates? = null): AutocompleteResult? {
        val point = CoordinateQuery.parse(query, reference) ?: return null
        val plusCode = CoordinateQuery.parsePlusCode(query)
        return AutocompleteResult(
            id = coordinatePlaceId(point.lat, point.lng), type = "place",
            title = plusCode?.code ?: "${number(point.lat)}, ${number(point.lng)}",
            description = if (plusCode == null) "Coordinates" else "Plus code", icon = "MapPin", iconPack = "lucide", lat = point.lat, lng = point.lng,
        )
    }

    private const val DOTS = "｡。･・︒។։။۔።।"
    private val WHAT3WORDS = Regex("""^(?:/{3}|https?://(?:www\.)?(?:w3w\.co|what3words\.com)/)?(\p{L}+[.$DOTS]\p{L}+[.$DOTS]\p{L}+)/?$""")

    /** `parseWhat3words`: lowercase words joined by dots, whether or not they exist. */
    fun parseWhat3words(query: String): String? {
        val words = WHAT3WORDS.find(query.trim())?.groupValues?.get(1) ?: return null
        return words.map { if (it in DOTS) '.' else it }.joinToString("").lowercase()
    }

    private val SPACED_WHAT3WORDS = Regex("""^(\p{L}+)\s+(\p{L}+)\s+(\p{L}+)$""")

    /** Plain words are often an ordinary search, so a spaced address counts only this close to the map. */
    const val SPACED_WORDS_RADIUS_METERS = 100_000.0

    /** `parseSpacedWhat3words`: three plain words ("Normal ground faster") as a dotted address. */
    fun parseSpacedWhat3words(query: String): String? =
        SPACED_WHAT3WORDS.find(query.trim())?.groupValues?.drop(1)?.joinToString(".")?.lowercase()

    fun isNearMap(point: Coordinates, center: Coordinates): Boolean =
        haversineMeters(point.lat, point.lng, center.lat, center.lng) <= SPACED_WORDS_RADIUS_METERS

    fun what3wordsResult(words: String, at: Coordinates) = AutocompleteResult(
        id = coordinatePlaceId(at.lat, at.lng), type = "place", title = "///$words", description = "what3words",
        icon = "MapPin", iconPack = "lucide", lat = at.lat, lng = at.lng,
    )

    /** Saved places score half a point above recents; ties go to the nearer. */
    fun autocomplete(query: String, saved: List<SavedPlace>, recents: List<RecentPlaceEntry>, center: Coordinates? = null, limit: Int = LIMIT): List<AutocompleteResult> {
        coordinateResult(query, center)?.let { return listOf(it) }
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val scored = mutableListOf<Pair<AutocompleteResult, Double>>()
        val seen = mutableSetOf<String>()
        for (place in saved) {
            val id = savedPlaceId(place.externalIds) ?: continue
            if (id in seen) continue
            val score = matchScore(tokens, place.name, place.address)
            if (score <= 0) continue
            seen += id
            scored += AutocompleteResult(
                id = id, type = "bookmark", title = place.name, description = place.address?.ifEmpty { null },
                icon = place.icon ?: "MapPin", iconPack = place.iconPack ?: "lucide", lat = place.lat, lng = place.lng,
            ) to score + 0.5
        }
        for (recent in recents) {
            if (recent.id in seen) continue
            val score = matchScore(tokens, recent.title, recent.subtitle)
            if (score <= 0) continue
            seen += recent.id
            scored += AutocompleteResult(
                id = recent.id, type = "place", title = recent.title, description = recent.subtitle, icon = recent.icon ?: "MapPin",
                iconPack = recent.iconPack ?: "lucide", iconCategory = recent.category, lat = recent.lat, lng = recent.lng,
            ) to score
        }
        fun distance(r: AutocompleteResult): Double {
            val lat = r.lat
            val lng = r.lng
            if (center == null || lat == null || lng == null) return Double.POSITIVE_INFINITY
            return haversineMeters(center.lat, center.lng, lat, lng)
        }
        return scored.sortedWith(compareByDescending<Pair<AutocompleteResult, Double>> { it.second }.thenBy { distance(it.first) })
            .take(limit).map { it.first }
    }

    private fun matchScore(tokens: List<String>, name: String, address: String?): Double {
        val nameWords = tokenize(name)
        if (nameWords.joinToString(" ").startsWith(tokens.joinToString(" "))) return 3.0
        if (everyTokenPrefixes(tokens, nameWords)) return 2.0
        if (address != null && everyTokenPrefixes(tokens, nameWords + tokenize(address))) return 1.0
        return 0.0
    }

    /** A place built from local data alone, its detail fields empty. */
    fun place(
        id: String, name: String, at: Coordinates, address: String? = null, placeType: String? = null,
        icon: String? = null, iconPack: String? = null, externalIds: Map<String, String>? = null,
    ): Place {
        fun <T> local(value: T) = AttributedValue(value, "local")
        return Place(
            id = id,
            externalIds = externalIds.orEmpty(),
            name = local<String?>(name),
            placeType = local(placeType ?: "Place"),
            icon = PlaceIcon(icon = icon ?: "MapPin", iconPack = iconPack ?: "lucide"),
            geometry = local(PlaceGeometry(type = "point", center = at)),
            address = address?.let { local(Address(formatted = it)) },
        )
    }

    /** `localResultAsPlace`: the page-ready place for a local result. */
    fun place(result: AutocompleteResult): Place? {
        val lat = result.lat ?: return null
        val lng = result.lng ?: return null
        return place(
            result.id, result.title, Coordinates(lat, lng),
            address = result.description.takeIf { result.type == "bookmark" },
            placeType = result.description.takeIf { result.id.startsWith("coords/") },
            icon = result.icon, iconPack = result.iconPack, externalIds = externalIds(result.id),
        )
    }

    /** `placeIdExternalIds`: `osm/node/1` → `osm: node/1`, so a local place still matches its bookmark. */
    fun externalIds(placeId: String): Map<String, String> {
        val slash = placeId.indexOf('/')
        if (slash <= 0) return emptyMap()
        return mapOf(placeId.substring(0, slash) to placeId.substring(slash + 1))
    }
}
