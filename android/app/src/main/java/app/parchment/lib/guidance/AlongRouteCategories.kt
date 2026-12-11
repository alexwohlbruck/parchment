package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode

// The web's lib/guidance/along-route-categories.ts: what people look for mid-trip, per way of travelling, as search
// presets. [key] names the `guidance.ahead.categories.*` string.

enum class AheadCategory(val key: String, val presetIds: List<String>) {
    Fuel("fuel", listOf("amenity/fuel")),
    Charging("charging", listOf("amenity/charging_station")),
    Coffee("coffee", listOf("amenity/cafe")),
    Food("food", listOf("amenity/fast_food", "amenity/restaurant")),
    Restrooms("restrooms", listOf("amenity/toilets")),
    Parking("parking", listOf("amenity/parking")),
    Water("water", listOf("amenity/drinking_water")),
    BikeRepair("bikeRepair", listOf("shop/bicycle", "amenity/bicycle_repair_station")),
}

private val BY_MODE = mapOf(
    "driving" to listOf(AheadCategory.Fuel, AheadCategory.Charging, AheadCategory.Coffee, AheadCategory.Food, AheadCategory.Restrooms, AheadCategory.Parking),
    "cycling" to listOf(AheadCategory.Coffee, AheadCategory.Water, AheadCategory.BikeRepair, AheadCategory.Food, AheadCategory.Restrooms),
    "walking" to listOf(AheadCategory.Coffee, AheadCategory.Food, AheadCategory.Restrooms, AheadCategory.Water),
)

fun aheadCategoriesFor(mode: String): List<AheadCategory> = BY_MODE[canonicalMode(mode)] ?: BY_MODE.getValue("driving")
