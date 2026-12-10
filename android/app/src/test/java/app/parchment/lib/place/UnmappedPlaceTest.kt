package app.parchment.lib.place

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
        assertEquals(UnmappedPlace(false, "dyadcoffee.com", null), unmappedPlace(place("""{"noteText":"x"}""")))
        assertEquals(UnmappedPlace(true, "dyadcoffee.com", "Old Cafe"), unmappedPlace(place("""{"opensSoon":true,"replaces":{"formerName":"Old Cafe","type":"node","id":1}}""")))
    }

    @Test
    fun `shows only for a placed web find OpenStreetMap lacks`() {
        assertNull(unmappedPlace(place(null)))
        assertNull(unmappedPlace(place("{}", externalIds = mapOf("osm" to "node/1"))))
        assertNull(unmappedPlace(place("{}", geometry = null)))
    }
}
