package app.parchment.lib.power

import kotlinx.serialization.Serializable

// From the web's lib/power/power-saver.ts.

/** Battery saver level: `Normal` trims the map's extras, `Extreme` keeps only what's needed to get there. */
enum class PowerSaver(val id: String) {
    Off("off"), Normal("normal"), Extreme("extreme");

    companion object {
        fun from(id: String?) = entries.find { it.id == id }
    }
}

/** Switches battery saver on by itself once the battery runs down. Levels are 0–1. */
@Serializable
data class PowerSaverAuto(
    val enabled: Boolean = false,
    val normalAt: Double = 0.2,
    val extremeAt: Double = 0.1,
)

data class BatteryState(val level: Double, val charging: Boolean)

/** The level the battery calls for; `null` when the device won't say. */
fun autoPowerSaver(auto: PowerSaverAuto, battery: BatteryState?): PowerSaver = when {
    !auto.enabled || battery == null || battery.charging -> PowerSaver.Off
    battery.level <= auto.extremeAt -> PowerSaver.Extreme
    battery.level <= auto.normalAt -> PowerSaver.Normal
    else -> PowerSaver.Off
}

fun strongerSaver(a: PowerSaver, b: PowerSaver): PowerSaver = if (a >= b) a else b

fun isStronger(a: PowerSaver, b: PowerSaver): Boolean = a > b

/** The system's own battery saver counts as `Normal`, so the user's choice or the battery can only go further. */
fun effectiveSaver(choice: PowerSaver, fromBattery: PowerSaver, systemSaving: Boolean): PowerSaver =
    strongerSaver(strongerSaver(choice, fromBattery), if (systemSaving) PowerSaver.Normal else PowerSaver.Off)

/** How often to refresh live data that would otherwise poll every [baseMs]. */
fun pollInterval(baseMs: Long, saver: PowerSaver): Long = baseMs * when (saver) {
    PowerSaver.Off -> 1
    PowerSaver.Normal -> 3
    PowerSaver.Extreme -> 6
}

/** How finely and how often the map may draw at a saver level. */
data class MapRenderBudget(
    val maxPixelRatio: Float,
    /** Shortest interval between drawn frames; 0 leaves it to the display. */
    val minFrameMs: Int,
    /** Multisampled edges; fixed when the map is created. */
    val antialias: Boolean,
) {
    /** The engine's frame cap, or 0 for the display's own rate. */
    val maxFps: Int get() = if (minFrameMs == 0) 0 else 1000 / minFrameMs
}

fun mapRenderBudget(saver: PowerSaver): MapRenderBudget = when (saver) {
    PowerSaver.Off -> MapRenderBudget(maxPixelRatio = 2f, minFrameMs = 0, antialias = true)
    PowerSaver.Normal -> MapRenderBudget(maxPixelRatio = 1.5f, minFrameMs = 33, antialias = true)
    PowerSaver.Extreme -> MapRenderBudget(maxPixelRatio = 1f, minFrameMs = 33, antialias = false)
}
