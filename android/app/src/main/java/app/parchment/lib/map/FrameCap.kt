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

/** How finely the engine draws, as the fork's `MapLibreMap.RENDER_QUALITY_*`. */
enum class RenderQuality { High, Balanced, Battery }

/** A 6 GB phone reports about 5.6 GiB, a 4 GB one about 3.7. */
private const val LOW_END_MEMORY_BYTES = 5_000_000_000L
private const val ANDROID_12 = 31

/** Battery saver draws for battery, a low-end device balanced, anything else at full quality. */
fun mapRenderQuality(powerSave: Boolean, lowEnd: Boolean): RenderQuality = when {
    powerSave -> RenderQuality.Battery
    lowEnd -> RenderQuality.Balanced
    else -> RenderQuality.High
}

/** Android calls it low-RAM, it has under about 6 GB of memory, or it declares a media performance class below Android 12's. */
fun isLowEndDevice(lowRam: Boolean, totalMemoryBytes: Long, performanceClass: Int): Boolean =
    lowRam || totalMemoryBytes < LOW_END_MEMORY_BYTES || performanceClass in 1 until ANDROID_12
