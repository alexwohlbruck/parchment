package app.parchment.components.library.libraryimport

import app.parchment.lib.color.closestThemeColor
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.libraryimport.ImportedPlace
import app.parchment.lib.libraryimport.LabeledEntry
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.isSamePlace
import app.parchment.services.library.CollectionDraft
import app.parchment.stores.AuthStore
import app.parchment.stores.library.BookmarksStore
import app.parchment.stores.library.CollectionsStore
import app.parchment.stores.library.PrivatePointsStore
import app.parchment.stores.library.SavedPlaces
import app.parchment.stores.place.colorFor
import app.parchment.types.CategoryColors
import app.parchment.types.Collection
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/** Saves an import through the Library stores, encrypting private collections' places as saving one by hand does. */
class LibraryImportWriter(
    private val auth: AuthStore,
    private val collections: CollectionsStore,
    private val bookmarks: BookmarksStore,
    private val points: PrivatePointsStore,
    private val savedPlaces: SavedPlaces,
    private val palette: () -> Map<String, CategoryColors>,
) : ImportWriter {
    private fun fields(place: ImportedPlace) = CreateBookmarkParams(
        externalIds = place.externalIds,
        name = place.name,
        address = place.address,
        lat = place.lat,
        lng = place.lng,
        icon = place.icon,
        iconPack = place.iconPack,
        iconColor = closestThemeColor(place.category?.let { palette().colorFor(it, dark = false) }).id,
    )

    /** The user's own collection with this name, so importing the same export twice adds to it. */
    private suspend fun target(name: String, scheme: String): Collection {
        val wanted = name.trim().lowercase()
        val userId = auth.me.value?.id
        return collections.collections.value.firstOrNull { it.userId == userId && it.name?.trim()?.lowercase() == wanted }
            ?: collections.createQuietly(CollectionDraft(name = name, scheme = scheme))
    }

    override suspend fun saveList(name: String, places: List<ImportedPlace>, scheme: String): Pair<Int, Int> {
        val collection = target(name, scheme)
        var saved = 0
        if (collection.isPrivate) {
            val existing = points.load(collection).map { it.externalIds }.toMutableList()
            for (place in places) {
                if (existing.any { isSamePlace(place.externalIds, it) }) continue
                val f = fields(place)
                savedPlaces.writePoint(collection, CollectionPoint(f.externalIds, f.name, f.address, f.lat, f.lng, f.icon ?: "map-pin", f.iconPack ?: "lucide", f.iconColor ?: "cobalt"))
                existing += place.externalIds
                saved++
            }
            return saved to places.size - saved
        }
        val filed = bookmarks.bookmarks.value.filter { collection.id in it.collectionIds.orEmpty() }.map { it.externalIds }.toMutableList()
        for (place in places) {
            if (filed.any { isSamePlace(place.externalIds, it) }) continue
            val elsewhere = bookmarks.bookmarks.value.firstOrNull { it.frequentType == null && it.collectionIds != null && isSamePlace(place.externalIds, it.externalIds) }
            if (elsewhere != null) {
                bookmarks.update(elsewhere.id, mapOf("collectionIds" to JsonArray((elsewhere.collectionIds.orEmpty() + collection.id).map(::JsonPrimitive))))
            } else {
                bookmarks.create(fields(place), listOf(collection.id))
            }
            filed += place.externalIds
            saved++
        }
        return saved to places.size - saved
    }

    override suspend fun saveFrequents(labeled: List<LabeledEntry>): Int {
        var saved = 0
        for (item in labeled) {
            val lat = item.entry.lat ?: continue
            val lng = item.entry.lng ?: continue
            val taken = bookmarks.bookmarks.value.any {
                if (item.label == LabeledEntry.Label.Custom) it.frequentType == "custom" && it.name.lowercase() == item.name.lowercase()
                else it.frequentType == item.label.id
            }
            if (taken) continue
            bookmarks.create(
                CreateBookmarkParams(
                    externalIds = mapOf("coords" to String.format(Locale.ROOT, "%.6f/%.6f", lat, lng)),
                    name = item.name,
                    address = item.entry.address,
                    lat = lat,
                    lng = lng,
                    frequentType = item.label.id,
                ),
                emptyList(),
            )
            saved++
        }
        return saved
    }

    override suspend fun refresh() {
        bookmarks.refresh()
        collections.refresh()
    }
}
