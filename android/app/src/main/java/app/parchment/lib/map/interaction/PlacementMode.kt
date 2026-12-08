package app.parchment.lib.map.interaction

// The web's lib/map/interaction/placement-mode.ts.

/** How a map tool places points: under a fixed centre crosshair, or where the pointer taps. */
enum class PlacementMode { Crosshair, Tap }

/**
 * The mode for the input that started a gesture: a mouse places where it clicks, a finger or stylus (whose hand
 * covers the spot) aims with the crosshair. With no gesture behind it ([byMouse] null), a device with a mouse
 * attached places by tap.
 */
fun placementModeFor(byMouse: Boolean?, mouseAttached: Boolean = false): PlacementMode = when (byMouse) {
    true -> PlacementMode.Tap
    false -> PlacementMode.Crosshair
    null -> if (mouseAttached) PlacementMode.Tap else PlacementMode.Crosshair
}
