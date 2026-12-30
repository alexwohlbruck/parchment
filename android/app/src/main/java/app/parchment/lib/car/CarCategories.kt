package app.parchment.lib.car

import app.parchment.lib.icons.makiDrawableName
import app.parchment.lib.place.COMMON_CATEGORIES
import app.parchment.lib.place.CommonCategory

/** The phone's browse shortcuts a driver reaches for, in the order the car offers them. */
val CAR_CATEGORIES: List<CommonCategory> = listOf(
    "amenity/fuel", "amenity/restaurant", "group/coffee_shop", "amenity/parking", "amenity/charging_station", "group/restrooms",
).map { id -> COMMON_CATEGORIES.first { it.id == id } }

/** The Maki drawable nearest a category's Lucide icon, which the car can't draw. */
fun carCategoryDrawable(category: CommonCategory, exists: (String) -> Boolean): String =
    makiDrawableName(LUCIDE_TO_MAKI[category.icon] ?: "marker", exists)

private val LUCIDE_TO_MAKI = mapOf(
    "Fuel" to "fuel", "Utensils" to "restaurant", "Coffee" to "cafe", "SquareParking" to "parking",
    "BatteryCharging" to "charging-station", "Toilet" to "toilet",
)
