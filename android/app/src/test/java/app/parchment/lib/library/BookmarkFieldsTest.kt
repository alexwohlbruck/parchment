package app.parchment.lib.library

import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceIcon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookmarkFieldsTest {
    private val place = Place(
        id = "osm/node/1",
        externalIds = mapOf("osm" to "node/1"),
        name = AttributedValue("Cafe"),
        address = AttributedValue(Address(formatted = "1 Main St")),
        icon = PlaceIcon(category = "food", icon = "coffee", iconPack = "lucide"),
    )

    @Test fun `records the place, its icon and where it is`() {
        assertEquals(
            CreateBookmarkParams(
                externalIds = mapOf("osm" to "node/1"),
                name = "Cafe",
                address = "1 Main St",
                lat = 1.0,
                lng = 2.0,
                icon = "coffee",
                iconPack = "lucide",
                iconColor = "amber",
            ),
            bookmarkFields(place, Coordinates(1.0, 2.0), null, "amber"),
        )
    }

    @Test fun `prefers the name it was given and tolerates a bare place`() {
        val bare = Place(id = "osm/node/2", externalIds = mapOf("osm" to "node/2"), name = AttributedValue(null))
        val fields = bookmarkFields(bare, Coordinates(0.0, 0.0), "Mine", "amber")
        assertEquals("Mine", fields.name)
        assertEquals("", bookmarkFields(bare, Coordinates(0.0, 0.0), null, "amber").name)
        assertNull(fields.address)
        assertNull(fields.icon)
    }
}
