package app.parchment.lib.library

import app.parchment.types.DecryptedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's display-metadata and external-ids tests, plus collection-access, collection-points and frequents. */
class LibraryHelpersTest {
    @Test fun `copies only the fields the metadata carries`() {
        val row = collection(name = "Old").copy(description = "Kept", icon = "star", iconColor = "red")
        val stamped = stampMetadata(row, DisplayMetadata(name = "New", iconPack = "maki"))
        assertEquals(row.copy(name = "New", iconPack = "maki"), stamped)
    }

    @Test fun `matches on any shared provider id`() {
        assertTrue(isSamePlace(mapOf("osm" to "node/1", "foursquare" to "a"), mapOf("foursquare" to "a")))
    }

    @Test fun `a provider both have, with different ids, is a different place`() {
        assertFalse(isSamePlace(mapOf("osm" to "node/1"), mapOf("osm" to "node/2")))
    }

    @Test fun `no providers in common never matches`() {
        assertFalse(isSamePlace(mapOf("osm" to "node/1"), mapOf("foursquare" to "node/1")))
    }

    @Test fun `owners, editors and rows without a role can write, viewers cannot`() {
        assertTrue(canWriteCollection(collection()))
        assertTrue(canWriteCollection(collection().copy(role = "owner")))
        assertTrue(canWriteCollection(collection().copy(role = "editor")))
        assertFalse(canWriteCollection(collection().copy(role = "viewer")))
    }

    @Test fun `a private point becomes a bookmark row owned by the collection owner`() {
        val point = DecryptedPoint("p", "c", mapOf("osm" to "node/1"), "Spot", null, 1.0, 2.0, "Star", "lucide", "amber", createdAt = "2026-01-01")
        val row = pointAsBookmark(point, "owner")
        assertEquals("owner", row.userId)
        assertEquals("2026-01-01", row.updatedAt)
        assertEquals(1.0, row.lat, 0.0)
    }

    @Test fun `derives external ids from a place id, keeping slashes in the value`() {
        assertEquals(mapOf("osm" to "node/123"), deriveExternalIds("osm/node/123"))
        assertEquals(mapOf("pelias" to "a/b/c"), deriveExternalIds("pelias/a/b/c"))
        assertEquals(emptyMap<String, String>(), deriveExternalIds("bare"))
        assertEquals(emptyMap<String, String>(), deriveExternalIds("osm/"))
    }

    @Test fun `a frequent's chip is fixed by its type, anything else wears its own look`() {
        assertEquals(FrequentChipMeta("Home", "lucide", "cobalt", labelKey = "library.types.home"), frequentChipMeta(bookmark(frequentType = "home")))
        assertEquals(FrequentChipMeta("Star", "lucide", "amber", title = "Gym"), frequentChipMeta(bookmark(name = "Gym", frequentType = "custom")))
        assertEquals(FrequentChipMeta("coffee", "maki", "#d97706", title = "Cafe"), frequentChipMeta(bookmark()))
    }
}
