package app.parchment.lib.recents

import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.MarkerShape
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.layers.featureCollection
import app.parchment.lib.mapmarker.markerPaint
import app.parchment.lib.layers.pointFeature
import app.parchment.lib.library.ExternalIds
import app.parchment.lib.library.deriveExternalIds
import app.parchment.lib.library.isSamePlace
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

// The web's lib/recents/recent-place-markers.ts: recently viewed places as map markers, minus anything the map already marks.

/** Synthetic layer-selector row; its state lives in the layer visibility overrides. */
const val RECENT_PLACES_TOGGLE_ID = "recent-places"
const val RECENT_PLACE_MARKER_LIMIT = 15
private const val FALLBACK_ICON = "History"

/** A category's marker colour, as the live palette resolves it. */
typealias CategoryColorResolver = (String) -> String

private fun isDrawable(entry: RecentPlaceEntry) =
    !entry.id.startsWith("transit-route/") && entry.lat?.isFinite() == true && entry.lng?.isFinite() == true

/**
 * The newest [limit] drawable recents from [entries] (newest first), skipping any [saved] place, which draws its own
 * marker, and [selectedId], which wears the selected pin. Every result has a finite lat and lng.
 */
fun selectRecentPlaceMarkers(
    entries: List<RecentPlaceEntry>,
    saved: List<ExternalIds>,
    selectedId: String? = null,
    limit: Int = RECENT_PLACE_MARKER_LIMIT,
): List<RecentPlaceEntry> {
    val result = mutableListOf<RecentPlaceEntry>()
    for (entry in entries) {
        if (result.size >= limit) break
        if (!isDrawable(entry) || entry.id == selectedId) continue
        val ids = deriveExternalIds(entry.id)
        if (saved.any { isSamePlace(ids, it) }) continue
        result += entry
    }
    return result
}

data class RecentPlaceIcon(val pack: String, val name: String)

fun recentPlaceIcon(entry: RecentPlaceEntry): RecentPlaceIcon =
    entry.icon?.takeIf { it.isNotEmpty() }?.let { RecentPlaceIcon(entry.iconPack ?: "lucide", it) }
        ?: RecentPlaceIcon("lucide", FALLBACK_ICON)

fun recentPlaceMarkerSpec(entry: RecentPlaceEntry, categoryColor: CategoryColorResolver, isDark: Boolean): MarkerImageSpec {
    val icon = recentPlaceIcon(entry)
    return MarkerImageSpec(
        shape = MarkerShape.Disc,
        pack = icon.pack,
        name = icon.name,
        paint = markerPaint(categoryColor(entry.category ?: "default"), MarkerShape.Disc, isDark),
    )
}

/** One point per place from [selectRecentPlaceMarkers]; [marks] lines up with [places]. The most recent wins collisions. */
fun buildRecentPlacesGeoJSON(places: List<RecentPlaceEntry>, marks: List<PlaceMark>): JsonObject = featureCollection(
    places.mapIndexed { index, place ->
        pointFeature(place.lng!!, place.lat!!) {
            put("id", place.id)
            put("name", place.title)
            put("markerImage", marks[index].image)
            put("ink", marks[index].ink)
            put("sortKey", index)
        }
    },
)
