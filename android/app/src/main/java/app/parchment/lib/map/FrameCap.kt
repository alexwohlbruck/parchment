package app.parchment.lib.map

/** The display's own rate: the engine draws as often as the map asks. */
const val DISPLAY_RATE = 0

private const val STANDARD_FPS = 60
private const val POWER_SAVE_FPS = 30
private const val POWER_SAVE_GESTURE_FPS = 60

/** Device thermal pressure, mapped from Android's `PowerManager.THERMAL_STATUS_*` and `getThermalHeadroom`. */
enum class ThermalTier { Nominal, Warm, Hot }

/** How long `THERMAL_STATUS_LIGHT` must persist before escalating to [ThermalTier.Hot] to prevent sustained throttling. */
const val SUSTAINED_WARM_MS = 30_000L

private const val THERMAL_LIGHT = 1
private const val THERMAL_MODERATE = 2
private const val WARM_HEADROOM_ENTER = 0.70f
private const val WARM_HEADROOM_EXIT = 0.60f
private const val HOT_HEADROOM_ENTER = 0.90f
private const val HOT_HEADROOM_EXIT = 0.80f

/**
 * Combines Android's discrete `THERMAL_STATUS_*` with `PowerManager.getThermalHeadroom` (0..1+, or NaN if
 * unavailable) using hysteresis so the app steps down before clock throttling starts and does not oscillate.
 * If OS `LIGHT` thermal status persists for [SUSTAINED_WARM_MS], escalates to [ThermalTier.Hot] so heavy
 * effects (shadows, AO, full-size drapes) shed load before sustained CPU throttling drags frame rate down.
 */
fun thermalTierOf(
    status: Int,
    headroom: Float = Float.NaN,
    current: ThermalTier = ThermalTier.Nominal,
    warmForMs: Long = 0L,
): ThermalTier {
    val validHeadroom = !headroom.isNaN()
    val hotThreshold = if (current == ThermalTier.Hot) HOT_HEADROOM_EXIT else HOT_HEADROOM_ENTER
    if (status >= THERMAL_MODERATE || (validHeadroom && headroom >= hotThreshold)) return ThermalTier.Hot
    if (status >= THERMAL_LIGHT && warmForMs >= SUSTAINED_WARM_MS) return ThermalTier.Hot
    val warmThreshold = if (current != ThermalTier.Nominal) WARM_HEADROOM_EXIT else WARM_HEADROOM_ENTER
    if (status >= THERMAL_LIGHT || (validHeadroom && headroom >= warmThreshold)) return ThermalTier.Warm
    return ThermalTier.Nominal
}

/**
 * The most frames a second the map may draw. A capable, cool device unlocks the display's own rate during gestures
 * and flights when heavy 3D terrain is off; 3D terrain caps at 60 to avoid overheating even while plugged in.
 * Battery saver or hot thermals hold 60 under a finger and 30 otherwise. With a car screen connected, the phone's map
 * holds 30 whenever no finger is on it.
 */
fun mapFrameCap(
    moving: Boolean,
    gesture: Boolean,
    guiding: Boolean,
    powerSave: Boolean,
    thermal: ThermalTier = ThermalTier.Nominal,
    lowEnd: Boolean = false,
    heavy3d: Boolean = false,
    carConnected: Boolean = false,
): Int = when {
    powerSave || thermal == ThermalTier.Hot -> if (gesture) POWER_SAVE_GESTURE_FPS else POWER_SAVE_FPS
    carConnected && !gesture -> POWER_SAVE_FPS
    thermal == ThermalTier.Warm || lowEnd || heavy3d -> STANDARD_FPS
    !gesture && (guiding || !moving) -> STANDARD_FPS
    else -> DISPLAY_RATE
}

/**
 * The car screen's map (14h): never the display's rate, since head units run at 60 Hz or less. Following drops to 30
 * when warm, as does heavy 3D; battery saver or hot thermals hold 30.
 */
fun carFrameCap(
    gesture: Boolean,
    guiding: Boolean,
    powerSave: Boolean,
    thermal: ThermalTier = ThermalTier.Nominal,
    heavy3d: Boolean = false,
): Int = when {
    powerSave || thermal == ThermalTier.Hot -> POWER_SAVE_FPS
    thermal == ThermalTier.Warm && ((guiding && !gesture) || heavy3d) -> POWER_SAVE_FPS
    else -> STANDARD_FPS
}

/** How finely the engine draws, as the fork's `MapLibreMap.RENDER_QUALITY_*`. */
enum class RenderQuality { High, Balanced, Battery }

/** A 6 GB phone reports about 5.6 GiB, a 4 GB one about 3.7. */
private const val LOW_END_MEMORY_BYTES = 5_000_000_000L
private const val ANDROID_12 = 31

/** Battery saver or hot thermals draw for battery; a warm or low-end device balances; anything else draws high. */
fun mapRenderQuality(
    powerSave: Boolean,
    lowEnd: Boolean,
    thermal: ThermalTier = ThermalTier.Nominal,
): RenderQuality = when {
    powerSave || thermal == ThermalTier.Hot -> RenderQuality.Battery
    lowEnd || thermal == ThermalTier.Warm -> RenderQuality.Balanced
    else -> RenderQuality.High
}

/** The car screen's map: balanced at most, battery under battery saver or hot thermals. */
fun carRenderQuality(powerSave: Boolean, thermal: ThermalTier = ThermalTier.Nominal): RenderQuality =
    if (powerSave || thermal == ThermalTier.Hot) RenderQuality.Battery else RenderQuality.Balanced

/** One tier down, for the phone's map while a car screen draws too. */
fun RenderQuality.lowered(): RenderQuality = if (this == RenderQuality.High) RenderQuality.Balanced else RenderQuality.Battery

/** Milliseconds between symbol-placement passes during motion. */
fun mapPlacementIntervalMs(
    quality: RenderQuality,
    thermal: ThermalTier = ThermalTier.Nominal,
): Long = when {
    quality == RenderQuality.Battery || thermal == ThermalTier.Hot -> 250L
    thermal == ThermalTier.Warm -> 200L
    else -> 150L
}

/** Android calls it low-RAM, it has under about 6 GB of memory, or it declares a media performance class below Android 12's. */
fun isLowEndDevice(lowRam: Boolean, totalMemoryBytes: Long, performanceClass: Int): Boolean =
    lowRam || totalMemoryBytes < LOW_END_MEMORY_BYTES || performanceClass in 1 until ANDROID_12
