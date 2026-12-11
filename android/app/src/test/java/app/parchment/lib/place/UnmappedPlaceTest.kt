package app.parchment.lib.place

import app.parchment.router.Route
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.SourceReference
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When the Not on the map yet card shows, and its wording. */
class UnmappedPlaceTest {
    private val at = AttributedValue(PlaceGeometry("point", Coordinates(35.2, -80.8)), "web")
    private fun place(unmapped: String?, externalIds: Map<String, String> = emptyMap(), geometry: AttributedValue<PlaceGeometry>? = at) = Place(
        "web/1", externalIds = externalIds, geometry = geometry, sources = listOf(SourceReference("web", "dyadcoffee.com")),
        unmapped = unmapped?.let(Json::parseToJsonElement),
    )

    @Test
    fun `reads the site and the place it replaces`() {
        val point = Coordinates(35.2, -80.8)
        assertEquals(UnmappedPlace(false, "dyadcoffee.com", null, "web/1", point, null, "x"), unmappedPlace(place("""{"noteText":"x"}""")))
        assertEquals(
            UnmappedPlace(true, "dyadcoffee.com", "Old Cafe", "web/1", point, "node" to "1"),
            unmappedPlace(place("""{"opensSoon":true,"replaces":{"formerName":"Old Cafe","type":"node","id":1}}""")),
        )
    }

    @Test
    fun `adds a new place, or updates the one it replaces, and tells mappers with its note`() {
        val adds = unmappedPlace(place("""{"noteText":"Dyad Coffee opened here"}"""))!!
        assertEquals(Route.QuickEditNew(35.2, -80.8, "web/1"), adds.addRoute)
        assertEquals(Route.NoteCreate(35.2, -80.8, "Dyad Coffee opened here", "web/1"), adds.noteRoute)
        val updates = unmappedPlace(place("""{"replaces":{"type":"way","id":42}}"""))!!
        assertEquals(Route.QuickEditElement("way", "42", "web/1"), updates.addRoute)
    }

    @Test
    fun `shows only for a placed web find OpenStreetMap lacks`() {
        assertNull(unmappedPlace(place(null)))
        assertNull(unmappedPlace(place("{}", externalIds = mapOf("osm" to "node/1"))))
        assertNull(unmappedPlace(place("{}", geometry = null)))
    }
}
