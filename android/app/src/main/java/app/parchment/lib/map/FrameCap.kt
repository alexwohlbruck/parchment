package app.parchment.lib.map

/** The display's own rate: the engine draws as often as the map asks. */
const val DISPLAY_RATE = 0

private const val ANIMATING_FPS = 60
private const val POWER_SAVE_FPS = 30
private const val POWER_SAVE_GESTURE_FPS = 60

/**
 * The most frames a second the map may draw. A finger on the map or a camera flight gets the display's rate;
 * guidance following and the puck, vehicles and landmarks animating on a still camera get 60; battery saver halves both.
 */
fun mapFrameCap(moving: Boolean, gesture: Boolean, guiding: Boolean, powerSave: Boolean): Int = when {
    powerSave -> if (gesture) POWER_SAVE_GESTURE_FPS else POWER_SAVE_FPS
    gesture -> DISPLAY_RATE
    guiding -> ANIMATING_FPS
    moving -> DISPLAY_RATE
    else -> ANIMATING_FPS
}
