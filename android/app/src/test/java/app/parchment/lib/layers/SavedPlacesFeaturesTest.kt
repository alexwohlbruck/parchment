package app.parchment.lib.layers

import app.parchment.lib.library.CUSTOM_FREQUENT_ICON
import app.parchment.lib.library.ColorResolver
import app.parchment.lib.library.FREQUENT_META
import app.parchment.types.Bookmark
import app.parchment.types.DecryptedPoint
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SavedPlacesFeaturesTest {
    private fun bookmark(
        id: String = "bm-1",
        lat: Double = 35.2,
        lng: Double = -80.8,
        frequentType: String? = null,
        collectionIds: List<String> = emptyList(),
    ) = Bookmark(
        id = id,
        externalIds = mapOf("osm" to "node/1"),
        name = "Cafe",
        lat = lat,
        lng = lng,
        icon = "cafe",
        iconPack = "maki",
        iconColor = "coral",
        frequentType = frequentType,
        userId = "user-1",
        collectionIds = collectionIds,
    )

    private fun point(id: String = "pt-1") =
        DecryptedPoint(id, "col-1", mapOf("osm" to "node/9"), "Secret spot", null, 40.7, -74.0, "lodging", "maki", "moss")

    private fun visibility(
        enabled: Boolean = true,
        collectionIds: Set<String> = setOf("col-1"),
        frequents: Boolean = true,
        uncategorized: Boolean = true,
    ) = SavedPlacesVisibility(enabled, collectionIds, frequents, uncategorized)

    private val styles = mapOf(
        "col-1" to CollectionStyle("Coffee", "lucide", "compass"),
        "col-2" to CollectionStyle("Plane", "lucide", "teal"),
    )

    private fun select(
        bookmarks: List<Bookmark> = emptyList(),
        pointsByCollection: Map<String, List<DecryptedPoint>> = emptyMap(),
        visibility: SavedPlacesVisibility = visibility(),
        resolveColor: ColorResolver = { it },
    ) = selectSavedPlaces(bookmarks, pointsByCollection, visibility, styles, resolveColor)

    @Test fun `draws nothing when the group is switched off`() {
        assertEquals(emptyList<SavedPlace>(), select(listOf(bookmark()), visibility = visibility(enabled = false)))
    }

    @Test fun `governs an unfiled bookmark by the uncategorized toggle`() {
        assertEquals(1, select(listOf(bookmark()), visibility = visibility(uncategorized = true)).size)
        assertEquals(0, select(listOf(bookmark()), visibility = visibility(uncategorized = false)).size)
    }

    @Test fun `keeps a bookmark visible while ANY of its collections is on`() {
        assertEquals(1, select(listOf(bookmark(collectionIds = listOf("col-hidden", "col-1")))).size)
    }

    @Test fun `hides a bookmark only when every collection it is in is off`() {
        assertEquals(emptyList<SavedPlace>(), select(listOf(bookmark(collectionIds = listOf("col-a", "col-b")))))
    }

    @Test fun `does not fall back to the unfiled toggle for a filed bookmark`() {
        val places = select(
            listOf(bookmark(collectionIds = listOf("col-hidden"))),
            visibility = visibility(collectionIds = emptySet(), uncategorized = true),
        )
        assertEquals(emptyList<SavedPlace>(), places)
    }

    @Test fun `merges decrypted points from visible E2EE collections only`() {
        val places = select(pointsByCollection = mapOf("col-1" to listOf(point()), "col-hidden" to listOf(point("pt-2"))))
        assertEquals(listOf("pt-1"), places.map { it.id })
    }

    @Test fun `governs frequents by the frequents toggle, not the unfiled one`() {
        val bookmarks = listOf(bookmark(frequentType = "home"))
        assertEquals(emptyList<SavedPlace>(), select(bookmarks, visibility = visibility(frequents = false)))
        assertEquals(1, select(bookmarks, visibility = visibility(frequents = true, uncategorized = false)).size)
    }

    @Test fun `skips places with no usable coordinates rather than emitting NaN geometry`() {
        val places = select(listOf(bookmark("ok"), bookmark("no-lat", lat = Double.NaN), bookmark("nan", lng = Double.NaN)))
        assertEquals(listOf("ok"), places.map { it.id })
    }

    @Test fun `dresses a bookmark in its collection's icon and colour, not its own`() {
        val place = select(listOf(bookmark(collectionIds = listOf("col-1")))).single()
        assertEquals("Coffee", place.icon)
        assertEquals("lucide", place.iconPack)
        assertEquals("compass", place.iconColor)
        assertNotEquals("cafe", place.icon)
    }

    @Test fun `uses the most recently added collection when a place is in several`() {
        val place = select(
            listOf(bookmark(collectionIds = listOf("col-2", "col-1"))),
            visibility = visibility(collectionIds = setOf("col-1", "col-2")),
        ).single()
        assertEquals("Plane", place.icon)
        assertEquals("teal", place.iconColor)
    }

    @Test fun `skips a hidden collection when choosing the look`() {
        val place = select(
            listOf(bookmark(collectionIds = listOf("col-hidden", "col-1"))),
            visibility = visibility(collectionIds = setOf("col-1")),
        ).single()
        assertEquals("compass", place.iconColor)
    }

    @Test fun `gives a canonical frequent its own fixed look`() {
        val place = select(listOf(bookmark(frequentType = "home"))).single()
        assertEquals(FREQUENT_META.getValue("home").icon, place.icon)
        assertEquals(FREQUENT_META.getValue("home").color, place.iconColor)
    }

    @Test fun `gives a custom frequent the fixed star look`() {
        assertEquals(CUSTOM_FREQUENT_ICON, select(listOf(bookmark(frequentType = "custom"))).single().icon)
    }

    @Test fun `lets a frequent's look win over any collection it happens to be in`() {
        val place = select(listOf(bookmark(frequentType = "work", collectionIds = listOf("col-1")))).single()
        assertEquals(FREQUENT_META.getValue("work").icon, place.icon)
    }

    @Test fun `falls back to a bookmark glyph for a collection that has no style yet`() {
        val place = select(
            listOf(bookmark(collectionIds = listOf("col-unknown"))),
            visibility = visibility(collectionIds = setOf("col-unknown")),
        ).single()
        assertEquals("Bookmark", place.icon)
        assertEquals("lucide", place.iconPack)
    }

    @Test fun `runs the resolved colour through the caller's resolver`() {
        val place = select(
            listOf(bookmark(collectionIds = listOf("col-1"))),
            resolveColor = { if (it == "compass") "#B45309" else it },
        ).single()
        assertEquals("#B45309", place.iconColor)
    }

    @Test fun `emits lng-lat order and the properties the layers read`() {
        val feature = buildSavedPlacesGeoJSON(select(listOf(bookmark(collectionIds = listOf("col-1")))))["features"]!!
            .jsonArray[0].jsonObject
        assertEquals(
            listOf(-80.8, 35.2),
            feature["geometry"]!!.jsonObject["coordinates"]!!.jsonArray.map { it.jsonPrimitive.content.toDouble() },
        )
        assertEquals(
            buildJsonObject {
                put("id", "bm-1")
                put("icon", "Coffee")
                put("iconPack", "lucide")
                put("iconColor", "compass")
            },
            feature["properties"],
        )
    }

    @Test fun `carries no name — places on the map are unlabelled`() {
        val feature = buildSavedPlacesGeoJSON(select(listOf(bookmark())))["features"]!!.jsonArray[0].jsonObject
        assertFalse("name" in feature["properties"]!!.jsonObject)
    }

    @Test fun `reports the collection glyphs that need registering as map images`() {
        val specs = savedPlaceIconSpecs(
            select(listOf(bookmark("bm-1", collectionIds = listOf("col-1")), bookmark("bm-2", frequentType = "home"))),
        )
        assertEquals(listOf(MapIconSpec("lucide", "Coffee"), MapIconSpec("lucide", FREQUENT_META.getValue("home").icon)), specs)
    }
}
