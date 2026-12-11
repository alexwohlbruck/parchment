package app.parchment.lib.library

import app.parchment.lib.color.ThemeColor
import app.parchment.types.RouteMode

// `RouteCard.vue`'s mode glyphs and colours, matching the travel-mode palette.

private val MODE_ICON = mapOf(RouteMode.WALKING to "Footprints", RouteMode.CYCLING to "Bike", RouteMode.DRIVING to "CarFront")
private val MODE_COLOR = mapOf(RouteMode.WALKING to ThemeColor.Cobalt, RouteMode.CYCLING to ThemeColor.Forest, RouteMode.DRIVING to ThemeColor.Violet)

fun routeModeIcon(mode: String): String = MODE_ICON[mode] ?: "Footprints"

fun routeModeColor(mode: String): ThemeColor = MODE_COLOR[mode] ?: ThemeColor.Cobalt

/** The directions mode a route's mode plans in (`backendMode`). */
fun routeDirectionsMode(mode: String): String = if (mode == RouteMode.CYCLING) "biking" else mode
