package app.parchment.components.map.accessibility

import app.parchment.lib.directions.webTranslate
import app.parchment.types.Coordinates
import app.parchment.types.TransitVehiclePosition
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleLabelTest {
    private val now = Instant.parse("2026-12-07T12:00:00Z")
    private fun vehicle(name: String?, type: Int?) =
        TransitVehiclePosition("v1", feedId = "f", position = Coordinates(35.2, -80.8), timestamp = "2026-12-07T11:57:00Z", routeShortName = name, routeType = type)

    @Test
    fun `reads the line, its mode and how fresh the fix is`() {
        assertEquals("Blue · train, Updated 3m ago", vehicleLabel(vehicle("Blue", 1), webTranslate(), now))
    }

    @Test
    fun `falls back to the mode alone, in Spanish too`() {
        assertEquals("autobús, Actualizado hace 3 min", vehicleLabel(vehicle(null, 3), webTranslate("es-ES"), now))
    }
}
