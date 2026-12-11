package app.parchment.lib.map.interaction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OsmFeatureIdTest {
    @Test fun `decodes node, way and relation`() {
        assertEquals(OsmFeature("node", 12345), parsePlanetilerOsmId(123451))
        assertEquals(OsmFeature("way", 12345), parsePlanetilerOsmId("123452"))
        assertEquals(OsmFeature("relation", 12345), parsePlanetilerOsmId(123453L))
    }

    @Test fun `anything else is nothing`() {
        listOf<Any?>(123450, 123454, 0, -11, "abc", "", null, 1.5).forEach { assertNull(it.toString(), parsePlanetilerOsmId(it)) }
    }
}
