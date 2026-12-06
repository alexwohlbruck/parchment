package app.parchment.lib.layers

import app.parchment.types.Bookmark
import app.parchment.types.Collection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedPlacesLayersTest {
    private fun bookmark(id: String, collectionIds: List<String> = emptyList(), frequentType: String? = null) = Bookmark(
        id = id,
        externalIds = mapOf("osm" to "node/$id"),
        name = "Place $id",
        lat = 35.2,
        lng = -80.8,
        icon = "map-pin",
        iconColor = "#F43F5E",
        userId = "user-1",
        collectionIds = collectionIds,
        frequentType = frequentType,
    )

    private fun collection(id: String, name: String?, scheme: String = "server-key") = Collection(
        id = id,
        userId = "user-1",
        scheme = scheme,
        resharingPolicy = "owner-only",
        name = name,
        iconColor = "#3B82F6",
    )

    private fun build(
        collections: List<Collection> = listOf(collection("col-1", "Coffee"), collection("col-2", "Trips")),
        bookmarks: List<Bookmark> = listOf(
            bookmark("bm-1", listOf("col-1")),
            bookmark("bm-2", listOf("col-1")),
            bookmark("bm-3", listOf("col-2")),
            bookmark("bm-4"),
        ),
        layerOverrides: Map<String, Boolean> = emptyMap(),
        groupOverrides: Map<String, Boolean> = emptyMap(),
    ) = buildSavedPlacesProjection(
        collections = collections,
        bookmarks = bookmarks,
        layerOverrides = layerOverrides,
        groupOverrides = groupOverrides,
        groupLabel = "Saved places",
        frequentsLabel = "Frequents",
        uncategorizedLabel = "Unfiled",
        lockedLabel = "Locked collection",
        untitledLabel = "Untitled collection",
    )

    @Test fun `recognises virtual ids so mutations can skip them`() {
        assertTrue(isVirtualLayerId(SAVED_PLACES_GROUP_ID))
        assertTrue(isVirtualLayerId(collectionLayerId("col-1")))
        assertFalse(isVirtualLayerId("default:cycling"))
    }

    @Test fun `projects one layer per non-empty collection, plus an unfiled bucket`() {
        val (group, layers) = build()
        assertEquals(SAVED_PLACES_GROUP_ID, group?.id)
        assertEquals(listOf("Coffee", "Trips", "Unfiled"), layers.map { it.name })
        assertTrue(layers.all { isVirtualLayerId(it.id) })
        assertTrue(layers.all { it.groupId == SAVED_PLACES_GROUP_ID })
    }

    @Test fun `omits collections that hold none of the user's bookmarks`() {
        val layers = build(
            collections = listOf(collection("col-1", "Coffee"), collection("col-empty", "Empty")),
            bookmarks = listOf(bookmark("bm-1", listOf("col-1"))),
        ).layers
        assertEquals(listOf("Coffee"), layers.map { it.name })
    }

    @Test fun `leaves archived collections off the selector and the map`() {
        val projection = build(
            collections = listOf(
                collection("col-1", "Coffee"),
                collection("col-2", "Trips").copy(archivedAt = "2026-11-01T00:00:00.000Z"),
            ),
        )
        assertEquals(listOf("Coffee", "Unfiled"), projection.layers.map { it.name })
        assertEquals(listOf("col-1"), projection.visibility.collectionIds.toList())
    }

    @Test fun `drops the group entirely when nothing is saved`() {
        val projection = build(bookmarks = emptyList())
        assertNull(projection.group)
        assertEquals(emptyList<Layer>(), projection.layers)
        assertFalse(projection.visibility.enabled)
    }

    @Test fun `defaults everything on, so a saved place is visible without hunting for a toggle`() {
        val visibility = build().visibility
        assertTrue(visibility.enabled)
        assertEquals(listOf("col-1", "col-2"), visibility.collectionIds.sorted())
        assertTrue(visibility.uncategorized)
    }

    @Test fun `hides only the collection the user switched off`() {
        val visibility = build(layerOverrides = mapOf(collectionLayerId("col-1") to false)).visibility
        assertEquals(listOf("col-2"), visibility.collectionIds.toList())
        assertTrue(visibility.uncategorized)
    }

    @Test fun `hides the unfiled bucket independently of the collections`() {
        val visibility = build(layerOverrides = mapOf(UNCATEGORIZED_LAYER_ID to false)).visibility
        assertEquals(listOf("col-1", "col-2"), visibility.collectionIds.sorted())
        assertFalse(visibility.uncategorized)
    }

    @Test fun `masks every child when the group is off but leaves their own state intact`() {
        val (_, layers, visibility) = build(groupOverrides = mapOf(SAVED_PLACES_GROUP_ID to false))
        assertFalse(visibility.enabled)
        assertEquals(0, visibility.collectionIds.size)
        assertFalse(visibility.uncategorized)
        assertTrue(layers.all { it.visible })
    }

    @Test fun `carries each collection's icon pack, color and count for the selector`() {
        val meta = build().meta
        assertEquals(SavedPlacesLayerMeta("lucide", "#3B82F6", 2), meta[collectionLayerId("col-1")])
        assertEquals(1, meta[UNCATEGORIZED_LAYER_ID]?.count)
    }

    @Test fun `labels a locked collection as locked, not unfiled`() {
        val layers = build(
            collections = listOf(collection("col-1", null).copy(locked = true)),
            bookmarks = listOf(bookmark("bm-1", listOf("col-1")), bookmark("bm-2")),
        ).layers
        assertEquals(listOf("Locked collection", "Unfiled"), layers.map { it.name })
    }

    @Test fun `labels a readable collection with no name as untitled`() {
        val layers = build(
            collections = listOf(collection("col-1", null)),
            bookmarks = listOf(bookmark("bm-1", listOf("col-1"))),
        ).layers
        assertEquals(listOf("Untitled collection"), layers.map { it.name })
    }

    @Test fun `buckets frequents separately from unfiled places`() {
        val projection = build(
            bookmarks = listOf(
                bookmark("bm-1", listOf("col-1")),
                bookmark("bm-2", frequentType = "home"),
                bookmark("bm-3", frequentType = "custom"),
            ),
            collections = listOf(collection("col-1", "Coffee")),
        )
        assertEquals(listOf("Frequents", "Coffee"), projection.layers.map { it.name })
        assertEquals(2, projection.meta[FREQUENTS_LAYER_ID]?.count)
        assertFalse(UNCATEGORIZED_LAYER_ID in projection.meta)
    }

    @Test fun `does not count a frequent toward its collection`() {
        val visibility = build(bookmarks = listOf(bookmark("bm-1", frequentType = "home")), collections = emptyList()).visibility
        assertTrue(visibility.frequents)
        assertEquals(0, visibility.collectionIds.size)
    }

    @Test fun `keeps an encrypted collection even though it holds no bookmark rows`() {
        val e2ee = collection("col-enc", "Private", scheme = "user-e2ee")
        val projection = build(
            collections = listOf(collection("col-1", "Coffee"), e2ee),
            bookmarks = listOf(bookmark("bm-1", listOf("col-1"))),
        )
        assertTrue("Private" in projection.layers.map { it.name })
        assertTrue("col-enc" in projection.visibility.collectionIds)
    }

    @Test fun `still builds the group when the only saved data is encrypted`() {
        val e2ee = collection("col-enc", "Private", scheme = "user-e2ee")
        val projection = build(collections = listOf(e2ee), bookmarks = emptyList())
        assertNotNull(projection.group)
        assertEquals(listOf("Private"), projection.layers.map { it.name })
    }

    @Test fun `sorts the group above every real group`() {
        assertTrue(build().group!!.order < 0)
    }
}
