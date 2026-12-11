package app.parchment.lib.recents

import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentEntriesTest {
    private val untitled = "Ubicación"

    @Test fun `titles by name, then coordinates, then the untitled label`() {
        val center = Coordinates(40.712345, -74.006789)
        assertEquals("Café", toRecentPlaceEntry(Place(id = "node/1", name = AttributedValue("Café")), untitled)?.title)
        assertEquals(
            "40.7123, -74.0068",
            toRecentPlaceEntry(Place(id = "node/1", geometry = AttributedValue(PlaceGeometry("point", center))), untitled)?.title,
        )
        assertEquals(untitled, toRecentPlaceEntry(Place(id = "node/1"), untitled)?.title)
    }

    @Test fun `skips places without an id`() {
        assertNull(toRecentPlaceEntry(Place(id = ""), untitled))
    }

    @Test fun `search identities share one key space without colliding across kinds`() {
        val text = RecentSearchEntry(query = " Cafe ", at = 1)
        val category = RecentSearchEntry(query = "Cafe", at = 1, kind = "category", categoryId = "amenity/cafe")
        assertEquals("text:cafe", recentSearchIdentity(text))
        assertEquals("category:amenity/cafe", recentSearchIdentity(category))
        assertEquals("brand:Q1", recentSearchIdentity(RecentSearchEntry("Brand", 1, kind = "brand", brandKey = "Q1")))
        assertEquals("ask:why?", recentSearchIdentity(RecentSearchEntry("Why?", 1, kind = "ask")))
        assertNotEquals(recentSearchIdentity(text), recentSearchIdentity(category))
        assertEquals("place:osm/node/1", recentPlaceIdentity(RecentPlaceEntry(id = "osm/node/1", title = "x", at = 1)))
    }

    @Test fun `a rewritten entry keeps fields this client does not know`() {
        val stored = Json.parseToJsonElement("""{"id":"osm/node/1","title":"Cafe","at":5,"pinned":true,"subtitle":"old"}""").jsonObject
        val entry = decodeRecentPlace(stored)!!.copy(subtitle = null)
        val written = entry.toJson()
        assertEquals(JsonPrimitive(true), written["pinned"])
        assertEquals(JsonPrimitive("Cafe"), written["title"])
        assertFalse("subtitle" in written)
    }

    @Test fun `an item that is not a recent decodes to null`() {
        assertNull(decodeRecentSearch(Json.parseToJsonElement("""{"title":"no query"}""").jsonObject))
    }
}
