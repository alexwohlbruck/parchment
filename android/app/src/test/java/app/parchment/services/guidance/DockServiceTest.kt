package app.parchment.services.guidance

import app.parchment.lib.guidance.DockNeed
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DockServiceTest {
    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `counts e-bikes with bikes`() {
        val status = stationStatus(json("""{"stationId":"72","name":"Bank St","numBikesAvailable":3,"numEbikesAvailable":2,"numDocksAvailable":11}"""))!!
        assertEquals(StationStatus("72", "Bank St", bikes = 5, docks = 11), status)
        assertEquals(11, status.available(DockNeed.Dock))
        assertEquals(5, status.available(DockNeed.Bike))
    }

    @Test
    fun `no station nearby`() {
        assertNull(stationStatus(json("""{"stationId":null}""")))
        assertNull(stationStatus(null))
    }

    @Test
    fun `reads alternatives and skips any without a location`() {
        val alternatives = dockAlternatives(
            json(
                """{"alternatives":[
                {"stationId":"9","name":"Oak St","location":{"lat":40.7,"lng":-74.0},"available":6,"fromOriginal":220.5,"toTarget":null},
                {"stationId":"10","name":"Broken","available":2,"fromOriginal":10}
            ]}""",
            ),
        )
        assertEquals(1, alternatives.size)
        with(alternatives.single()) {
            assertEquals("Oak St", name)
            assertEquals(Coordinates(40.7, -74.0), location)
            assertEquals(6, available)
            assertEquals(220.5, fromOriginal, 0.0)
            assertNull(toTarget)
        }
    }
}
