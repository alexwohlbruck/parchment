package app.parchment.lib.guidance

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// From the web's lib/guidance/vehicle-indicator.ts: which puck each travel mode draws. The picker is 14f's.

enum class VehicleIndicator(val id: String) { Arrow("arrow"), Hatchback("hatchback"), Suv("suv"), Pickup("pickup"), Bike("bike") }

data class VehicleChoice(val indicator: VehicleIndicator, val color: String)

const val DEFAULT_VEHICLE_COLOR = "#007aff"

private val INDICATORS = mapOf(
    "driving" to listOf(VehicleIndicator.Arrow, VehicleIndicator.Hatchback, VehicleIndicator.Suv, VehicleIndicator.Pickup),
    "cycling" to listOf(VehicleIndicator.Arrow, VehicleIndicator.Bike),
    "walking" to listOf(VehicleIndicator.Arrow),
)

private val HEX = Regex("^#[0-9a-fA-F]{6}$")

fun puckMode(travelMode: String): String = when (travelMode) {
    "driving", "motorcycle", "truck" -> "driving"
    "cycling", "biking" -> "cycling"
    else -> "walking"
}

/** The stored choice for a mode (`guidance.vehicle`), falling back to the arrow for anything that mode doesn't offer. */
fun vehicleChoice(stored: JsonElement?, travelMode: String): VehicleChoice {
    val mode = puckMode(travelMode)
    val entry = (stored as? JsonObject)?.get(mode) as? JsonObject
    val id = (entry?.get("indicator") as? JsonPrimitive)?.contentOrNull
    val indicator = INDICATORS.getValue(mode).firstOrNull { it.id == id } ?: VehicleIndicator.Arrow
    val color = (entry?.get("color") as? JsonPrimitive)?.contentOrNull?.takeIf { HEX.matches(it) } ?: DEFAULT_VEHICLE_COLOR
    return VehicleChoice(indicator, color)
}

/** The vehicle to draw: the arrow when 3D models aren't allowed. */
fun drawnVehicle(choice: VehicleChoice, allow3d: Boolean): VehicleChoice = if (allow3d) choice else choice.copy(indicator = VehicleIndicator.Arrow)
