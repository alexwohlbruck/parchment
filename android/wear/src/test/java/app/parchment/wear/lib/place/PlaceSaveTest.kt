package app.parchment.wear.lib.place

import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.Bookmark
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceSaveTest {
    private val fields = CreateBookmarkParams(mapOf("osm" to "node/1"), "Cafe", lat = 35.2, lng = -80.8, iconColor = "cobalt")
    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun aNewPlaceIsCreatedWhereItIsFiled() {
        assertEquals(
            json("""{"externalIds":{"osm":"node/1"},"name":"Cafe","lat":35.2,"lng":-80.8,"iconColor":"cobalt","frequentType":"home","collectionIds":[]}"""),
            savedBookmarkChange(fields, null, SaveTarget.Frequent("home")),
        )
        assertEquals(json("[\"c1\"]"), savedBookmarkChange(fields, null, SaveTarget.Collection("c1", "Coffee"))["collectionIds"])
    }

    @Test
    fun aSavedPlaceIsTaggedOrFiledAlongsideItsCollections() {
        val existing = Bookmark("b1", mapOf("osm" to "node/1"), collectionIds = listOf("c0"))
        assertEquals(json("""{"frequentType":"work"}"""), savedBookmarkChange(fields, existing, SaveTarget.Frequent("work")))
        assertEquals(json("""{"collectionIds":["c0","c1"]}"""), savedBookmarkChange(fields, existing, SaveTarget.Collection("c1", "Coffee")))
        assertEquals(json("""{"collectionIds":["c0"]}"""), savedBookmarkChange(fields, existing, SaveTarget.Collection("c0", "Lunch")))
    }

    @Test
    fun aRowWithoutDetailsSavesByItsOwnId() {
        assertEquals(mapOf("osm" to "node/9"), bookmarkParams(WatchPlace("osm/node/9", "Joe's", 1.0, 2.0), null)?.externalIds)
        assertNull(bookmarkParams(WatchPlace("bb", "Joe's", 1.0, 2.0), null))
        assertNull(bookmarkParams(WatchPlace("home", "Home", 1.0, 2.0, kind = "home"), null))
    }
}
