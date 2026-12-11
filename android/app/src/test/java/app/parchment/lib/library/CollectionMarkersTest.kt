package app.parchment.lib.library

import app.parchment.lib.mapmarker.MarkerImageSpec
import app.parchment.lib.mapmarker.MarkerShape
import app.parchment.lib.mapmarker.PlaceMark
import app.parchment.lib.mapmarker.markerPaint
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectionMarkersTest {
    private val identity: ColorResolver = { it }

    @Test fun `draws the place in its own icon, tinted as a POI marker`() {
        assertEquals(
            MarkerImageSpec(MarkerShape.Disc, "maki", "coffee", markerPaint("#d97706", MarkerShape.Disc, false)),
            collectionMarkerSpec(bookmark(), identity, false),
        )
    }

    @Test fun `draws a frequent in the look fixed by its type`() {
        val spec = collectionMarkerSpec(bookmark(frequentType = "home"), identity, false)
        assertEquals(FREQUENT_META.getValue("home").icon, spec.name)
        assertEquals("lucide", spec.pack)
    }

    @Test fun `resolves theme colour names before tinting`() {
        val spec = collectionMarkerSpec(bookmark(iconColor = "cobalt"), { "#2563eb" }, true)
        assertEquals(markerPaint("#2563eb", MarkerShape.Disc, true), spec.paint)
    }

    @Test fun `draws each place with its mark, in list order`() {
        val marks = listOf(PlaceMark("poi|badge-coffee|#a|#b|#c|#d", "#b"))
        val feature = buildCollectionMarkersGeoJSON(listOf(bookmark()), marks)["features"]!!.jsonArray[0].jsonObject
        val properties = feature["properties"]!!.jsonObject
        assertEquals(marks[0].image, properties["markerImage"]!!.jsonPrimitive.content)
        assertEquals("#b", properties["ink"]!!.jsonPrimitive.content)
        assertEquals(JsonPrimitive(0), properties["sortKey"])
        assertEquals(
            listOf(-80.8, 35.2),
            feature["geometry"]!!.jsonObject["coordinates"]!!.jsonArray.map { it.jsonPrimitive.content.toDouble() },
        )
    }

    @Test fun `skips places without coordinates`() {
        assertEquals(1, drawableBookmarks(listOf(bookmark(), bookmark(id = "bm-2", lat = Double.NaN))).size)
    }
}
