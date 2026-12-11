package app.parchment.lib.layers

import app.parchment.lib.library.CUSTOM_FREQUENT_COLOR
import app.parchment.lib.library.CUSTOM_FREQUENT_ICON
import app.parchment.lib.library.ColorResolver
import app.parchment.lib.library.FREQUENT_META
import app.parchment.lib.library.isCanonicalFrequent
import app.parchment.types.Bookmark
import app.parchment.types.DecryptedPoint
import app.parchment.types.FrequentType
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put

// The web's lib/layers/saved-places-features.ts. On the map a place wears its parent collection's look (the most recently
// added visible one), except frequents, which wear the look fixed by their type.

/** How a collection wants its places drawn. */
data class CollectionStyle(val icon: String? = null, val iconPack: String? = null, val iconColor: String? = null)

data class SavedPlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val icon: String,
    val iconPack: String,
    val iconColor: String,
    val externalIds: Map<String, String>,
)

/** A glyph to register as a map image. */
data class MapIconSpec(val pack: String, val name: String)

private const val DEFAULT_ICON = "Bookmark"
private const val DEFAULT_ICON_COLOR = "cobalt"

private data class InheritedStyle(val icon: String, val iconPack: String, val iconColor: String)

private fun inheritedStyle(frequentType: String?, collection: CollectionStyle?): InheritedStyle {
    if (isCanonicalFrequent(frequentType)) {
        val meta = FREQUENT_META.getValue(frequentType!!)
        return InheritedStyle(meta.icon, "lucide", meta.color)
    }
    if (frequentType == FrequentType.CUSTOM) return InheritedStyle(CUSTOM_FREQUENT_ICON, "lucide", CUSTOM_FREQUENT_COLOR)
    return InheritedStyle(
        icon = collection?.icon?.takeIf { it.isNotEmpty() } ?: DEFAULT_ICON,
        iconPack = collection?.iconPack ?: "lucide",
        iconColor = collection?.iconColor?.takeIf { it.isNotEmpty() } ?: DEFAULT_ICON_COLOR,
    )
}

private fun isDrawable(lat: Double, lng: Double) = lat.isFinite() && lng.isFinite()

private fun savedPlace(
    id: String,
    name: String,
    lat: Double,
    lng: Double,
    frequentType: String?,
    externalIds: Map<String, String>,
    collection: CollectionStyle?,
    resolveColor: ColorResolver,
): SavedPlace {
    val style = inheritedStyle(frequentType, collection)
    return SavedPlace(id, name, lat, lng, style.icon, style.iconPack, resolveColor(style.iconColor), externalIds)
}

/**
 * Every place currently switched on. An unfiled bookmark follows `uncategorized`; one in several collections draws if
 * any of them is on, so hiding one can't hide a place another visible collection shows.
 */
fun selectSavedPlaces(
    bookmarks: List<Bookmark>,
    pointsByCollection: Map<String, List<DecryptedPoint>>,
    visibility: SavedPlacesVisibility,
    collectionStyles: Map<String, CollectionStyle>,
    resolveColor: ColorResolver = { it },
): List<SavedPlace> {
    if (!visibility.enabled) return emptyList()
    val places = mutableListOf<SavedPlace>()

    for (bookmark in bookmarks) {
        if (!isDrawable(bookmark.lat, bookmark.lng)) continue
        if (!bookmark.frequentType.isNullOrEmpty()) {
            if (visibility.frequents) {
                places += savedPlace(
                    bookmark.id, bookmark.name, bookmark.lat, bookmark.lng, bookmark.frequentType,
                    bookmark.externalIds, null, resolveColor,
                )
            }
            continue
        }
        val memberships = bookmark.collectionIds.orEmpty()
        val visible =
            if (memberships.isEmpty()) visibility.uncategorized else memberships.any { it in visibility.collectionIds }
        if (!visible) continue
        val styleSource = memberships.firstOrNull { it in visibility.collectionIds }
        places += savedPlace(
            bookmark.id, bookmark.name, bookmark.lat, bookmark.lng, null,
            bookmark.externalIds, styleSource?.let { collectionStyles[it] }, resolveColor,
        )
    }

    for (collectionId in visibility.collectionIds) {
        for (point in pointsByCollection[collectionId].orEmpty()) {
            if (!isDrawable(point.lat, point.lng)) continue
            places += savedPlace(
                point.id, point.name, point.lat, point.lng, point.frequentType,
                point.externalIds, collectionStyles[collectionId], resolveColor,
            )
        }
    }
    return places
}

/** Places on the map are unlabelled, so features carry no name. */
fun buildSavedPlacesGeoJSON(places: List<SavedPlace>): JsonObject = featureCollection(
    places.map { place ->
        pointFeature(place.lng, place.lat) {
            put("id", place.id)
            put("icon", place.icon)
            put("iconPack", place.iconPack)
            put("iconColor", place.iconColor)
        }
    },
)

fun savedPlaceIconSpecs(places: List<SavedPlace>): List<MapIconSpec> = places.map { MapIconSpec(it.iconPack, it.icon) }
