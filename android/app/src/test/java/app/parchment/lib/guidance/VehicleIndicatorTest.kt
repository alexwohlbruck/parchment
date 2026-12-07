package app.parchment.lib.guidance

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleIndicatorTest {
    private val stored = Json.parseToJsonElement("""{"driving":{"indicator":"suv","color":"#e5383b"},"cycling":{"indicator":"suv","color":"red"}}""")

    @Test
    fun `defaults every mode to the blue arrow`() {
        assertEquals(VehicleChoice(VehicleIndicator.Arrow, DEFAULT_VEHICLE_COLOR), vehicleChoice(null, "driving"))
    }

    @Test
    fun `takes a stored vehicle the mode offers`() {
        assertEquals(VehicleChoice(VehicleIndicator.Suv, "#e5383b"), vehicleChoice(stored, "truck"))
    }

    @Test
    fun `falls back to the arrow and default colour for what a mode doesn't offer`() {
        assertEquals(VehicleChoice(VehicleIndicator.Arrow, DEFAULT_VEHICLE_COLOR), vehicleChoice(stored, "biking"))
    }

    @Test
    fun `draws the arrow when 3D isn't allowed`() {
        assertEquals(VehicleIndicator.Arrow, drawnVehicle(vehicleChoice(stored, "driving"), allow3d = false).indicator)
    }

    @Test
    fun `changes one mode's vehicle and fills in the others`() {
        val next = withVehicle(null, "cycling", indicator = VehicleIndicator.Bike)
        assertEquals(VehicleChoice(VehicleIndicator.Bike, DEFAULT_VEHICLE_COLOR), vehicleChoice(next, "cycling"))
        assertEquals(VehicleChoice(VehicleIndicator.Arrow, DEFAULT_VEHICLE_COLOR), vehicleChoice(next, "driving"))
        assertEquals(setOf("driving", "cycling", "walking"), next.keys)
    }

    @Test
    fun `keeps the model when only the colour changes`() {
        assertEquals(VehicleChoice(VehicleIndicator.Suv, "#2fa84f"), vehicleChoice(withVehicle(stored, "driving", color = "#2fa84f"), "driving"))
    }
}
