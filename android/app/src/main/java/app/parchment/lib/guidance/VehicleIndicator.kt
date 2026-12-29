package app.parchment.lib.guidance

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// From the web's lib/guidance/vehicle-indicator.ts: which puck each travel mode draws.

enum class VehicleIndicator(val id: String) { Arrow("arrow"), Hatchback("hatchback"), Suv("suv"), Pickup("pickup"), Bike("bike") }

data class VehicleChoice(val indicator: VehicleIndicator, val color: String)

val VEHICLE_COLORS = listOf("#007aff", "#e5383b", "#f28c28", "#f2c230", "#2fa84f", "#7b5cd6", "#f2f2f2", "#3a3d42")

const val DEFAULT_VEHICLE_COLOR = "#007aff"

val PUCK_MODES = listOf("driving", "cycling", "walking")

private val INDICATORS = mapOf(
    "driving" to listOf(VehicleIndicator.Arrow, VehicleIndicator.Hatchback, VehicleIndicator.Suv, VehicleIndicator.Pickup),
    "cycling" to listOf(VehicleIndicator.Arrow, VehicleIndicator.Bike),
    "walking" to listOf(VehicleIndicator.Arrow),
)

/** What [mode] (a puck mode) can draw, the arrow first. */
fun indicatorsFor(mode: String): List<VehicleIndicator> = INDICATORS.getValue(puckMode(mode))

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

/** Both maps style estimated arrows themselves. Give 3D models a neutral finish until a fix returns. */
fun drawnVehicle(choice: VehicleChoice, allow3d: Boolean, estimated: Boolean = false): VehicleChoice = when {
    !allow3d -> choice.copy(indicator = VehicleIndicator.Arrow)
    estimated && choice.indicator != VehicleIndicator.Arrow -> choice.copy(color = "#8793a0")
    else -> choice
}

/** The stored preferences with [mode]'s vehicle changed, filling in the arrow for modes never set. */
fun withVehicle(stored: JsonElement?, mode: String, indicator: VehicleIndicator? = null, color: String? = null): JsonObject {
    val current = vehicleChoice(stored, mode)
    val modes = PUCK_MODES.associateWith { m -> vehicleChoice(stored, m) } + (puckMode(mode) to VehicleChoice(indicator ?: current.indicator, color ?: current.color))
    return JsonObject((stored as? JsonObject).orEmpty() + modes.mapValues { (_, c) -> JsonObject(mapOf("indicator" to JsonPrimitive(c.indicator.id), "color" to JsonPrimitive(c.color))) })
}

/** Below this an unsnapped puck's course says nothing about which way it faces, m/s. */
private const val HEADING_MIN_SPEED = 1.0

fun headingKnown(snapped: Boolean, speed: Double): Boolean = snapped || speed >= HEADING_MIN_SPEED

/** Glyph colour that stays legible on a disc of [hex]. */
fun inkOn(hex: String): String {
    fun linear(i: Int): Double {
        val c = hex.substring(1 + i * 2, 3 + i * 2).toInt(16) / 255.0
        return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }
    return if (0.2126 * linear(0) + 0.7152 * linear(1) + 0.0722 * linear(2) > 0.45) "#1c1c1e" else "#ffffff"
}
