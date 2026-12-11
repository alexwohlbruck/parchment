package app.parchment.lib.layers

import app.parchment.lib.library.collectionIcon
import app.parchment.lib.library.localeCompare
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The web's lib/layers/saved-places-layers.ts. Collections join the layer selector as virtual rows, rebuilt on every read,
// because a `layers` row would store an end-to-end encrypted collection's name in cleartext.

const val SAVED_PLACES_GROUP_ID = "virtual:saved-places"
const val COLLECTION_LAYER_PREFIX = "virtual:collection:"
const val FREQUENTS_LAYER_ID = "${COLLECTION_LAYER_PREFIX}frequents"
const val UNCATEGORIZED_LAYER_ID = "${COLLECTION_LAYER_PREFIX}uncategorized"
const val BOOKMARKS_SOURCE_ID = "bookmarks-source-internal"
const val BOOKMARKS_CIRCLES_LAYER_ID = "bookmarks-circles-internal"

/** Real orders are non-negative, so this pins saved places above every real group. */
private const val SAVED_PLACES_ORDER = -2.0
private const val DEFAULT_VISIBLE = true

fun collectionLayerId(collectionId: String): String = "$COLLECTION_LAYER_PREFIX$collectionId"

/** Virtual rows have no server row, so update, delete and reorder must skip them. */
fun isVirtualLayerId(id: String): Boolean = id.startsWith("virtual:")

/** What the saved-places map layer filters its source by. [enabled] masks everything else. */
data class SavedPlacesVisibility(
    val enabled: Boolean,
    val collectionIds: Set<String>,
    val frequents: Boolean,
    val uncategorized: Boolean,
)

val EMPTY_SAVED_PLACES_VISIBILITY = SavedPlacesVisibility(false, emptySet(), frequents = false, uncategorized = false)

/** Selector extras a [Layer] has no room for. */
data class SavedPlacesLayerMeta(val iconPack: String, val iconColor: String? = null, val count: Int)

data class SavedPlacesProjection(
    val group: LayerGroup?,
    val layers: List<Layer>,
    val visibility: SavedPlacesVisibility,
    val meta: Map<String, SavedPlacesLayerMeta>,
)

private fun virtualLayer(id: String, name: String, icon: String?, order: Double, visible: Boolean) = Layer(
    id = id,
    name = name,
    type = LayerType.CUSTOM,
    icon = icon ?: "Bookmark",
    order = order,
    groupId = SAVED_PLACES_GROUP_ID,
    showInLayerSelector = true,
    visible = visible,
    isSubLayer = false,
    integrationId = null,
    archivedAt = null,
    engine = listOf("mapbox", "maplibre"),
    configuration = buildJsonObject {
        put("id", BOOKMARKS_CIRCLES_LAYER_ID)
        put("type", "circle")
        put("source", BOOKMARKS_SOURCE_ID)
    },
)

/**
 * The group, its per-collection layers and the visibility the map layer reads, all from the same override maps so the
 * selector and the map never disagree. The group is null when nothing is saved.
 */
fun buildSavedPlacesProjection(
    collections: List<Collection>,
    bookmarks: List<Bookmark>,
    layerOverrides: Map<String, Boolean>,
    groupOverrides: Map<String, Boolean>,
    frequentsLabel: String,
    uncategorizedLabel: String,
    groupLabel: String,
    lockedLabel: String,
    untitledLabel: String,
): SavedPlacesProjection {
    val active = collections.filter { it.archivedAt == null }
    // An end-to-end encrypted collection holds no bookmark rows, yet needs a toggle so its points can ever load.
    val encrypted = active.filter { it.scheme == CollectionScheme.USER_E2EE }
    if (bookmarks.isEmpty() && encrypted.isEmpty()) {
        return SavedPlacesProjection(null, emptyList(), EMPTY_SAVED_PLACES_VISIBILITY, emptyMap())
    }

    val groupVisible = groupOverrides[SAVED_PLACES_GROUP_ID] ?: DEFAULT_VISIBLE

    val counts = mutableMapOf<String, Int>()
    var frequentsCount = 0
    var uncategorizedCount = 0
    for (bookmark in bookmarks) {
        if (!bookmark.frequentType.isNullOrEmpty()) {
            frequentsCount++
            continue
        }
        val memberships = bookmark.collectionIds.orEmpty()
        if (memberships.isEmpty()) {
            uncategorizedCount++
            continue
        }
        memberships.forEach { counts[it] = (counts[it] ?: 0) + 1 }
    }

    val named = active
        .filter { it.id in counts || it.scheme == CollectionScheme.USER_E2EE }
        .sortedWith { a, b -> localeCompare(a.name.orEmpty(), b.name.orEmpty()) }

    val layers = mutableListOf<Layer>()
    val meta = LinkedHashMap<String, SavedPlacesLayerMeta>()
    val visibleCollectionIds = LinkedHashSet<String>()

    var frequentsVisible = false
    if (frequentsCount > 0) {
        val visible = layerOverrides[FREQUENTS_LAYER_ID] ?: DEFAULT_VISIBLE
        frequentsVisible = visible && groupVisible
        layers += virtualLayer(FREQUENTS_LAYER_ID, frequentsLabel, "Star", -1.0, visible)
        meta[FREQUENTS_LAYER_ID] = SavedPlacesLayerMeta("lucide", count = frequentsCount)
    }

    named.forEachIndexed { index, collection ->
        val id = collectionLayerId(collection.id)
        val visible = layerOverrides[id] ?: DEFAULT_VISIBLE
        if (visible && groupVisible) visibleCollectionIds += collection.id
        val look = collectionIcon(collection)
        val name = if (collection.locked) lockedLabel else collection.name?.takeIf { it.isNotEmpty() } ?: untitledLabel
        layers += virtualLayer(id, name, look.icon, index.toDouble(), visible)
        meta[id] = SavedPlacesLayerMeta(look.iconPack, look.color, counts[collection.id] ?: 0)
    }

    var uncategorizedVisible = false
    if (uncategorizedCount > 0) {
        val visible = layerOverrides[UNCATEGORIZED_LAYER_ID] ?: DEFAULT_VISIBLE
        uncategorizedVisible = visible && groupVisible
        layers += virtualLayer(UNCATEGORIZED_LAYER_ID, uncategorizedLabel, "Bookmark", named.size.toDouble(), visible)
        meta[UNCATEGORIZED_LAYER_ID] = SavedPlacesLayerMeta("lucide", count = uncategorizedCount)
    }

    val group = LayerGroup(
        id = SAVED_PLACES_GROUP_ID,
        name = groupLabel,
        icon = "Bookmark",
        order = SAVED_PLACES_ORDER,
        parentGroupId = null,
        showInLayerSelector = true,
        visible = groupVisible,
        integrationId = null,
        archivedAt = null,
    )

    return SavedPlacesProjection(
        group = group,
        layers = layers,
        visibility = SavedPlacesVisibility(groupVisible, visibleCollectionIds, frequentsVisible, uncategorizedVisible),
        meta = meta,
    )
}
