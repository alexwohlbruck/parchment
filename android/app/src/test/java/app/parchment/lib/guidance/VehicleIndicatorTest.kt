package app.parchment.lib.guidance

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleIndicatorTest {
    @Test
    fun `estimated models keep their shape and restore the chosen finish on recovery`() {
        val choice = vehicleChoice(stored, "driving")
        val estimated = drawnVehicle(choice, allow3d = true, estimated = true)
        assertEquals(choice.indicator, estimated.indicator)
        assertEquals("#8793a0", estimated.color)
        assertEquals(choice, drawnVehicle(choice, allow3d = true, estimated = false))
        val arrow = choice.copy(indicator = VehicleIndicator.Arrow)
        assertEquals(arrow, drawnVehicle(choice, allow3d = false, estimated = true))
        assertEquals(arrow, drawnVehicle(arrow, allow3d = true, estimated = true))
    }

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

    @Test
    fun `knows the heading once snapped or moving`() {
        assertEquals(true, headingKnown(snapped = true, speed = 0.0))
        assertEquals(false, headingKnown(snapped = false, speed = 0.3))
        assertEquals(true, headingKnown(snapped = false, speed = 4.0))
    }

    @Test
    fun `inks a light disc dark and a dark one white`() {
        assertEquals("#1c1c1e", inkOn("#f2f2f2"))
        assertEquals("#ffffff", inkOn("#007aff"))
    }
}
