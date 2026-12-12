package app.parchment.lib.guidance

// From the web's lib/guidance/power-budget.ts: how hard navigation may work the display.

/** Battery saver level: `Normal` trims the map's extras, `Extreme` keeps only what's needed to get there. */
enum class PowerSaver { Off, Normal, Extreme }

data class NavPowerBudget(
    /** Shortest interval between drawn frames; 0 leaves it to the display. */
    val minFrameMs: Double,
    /** How far, px, the following camera lets the view slide between frames. */
    val frameStepPx: Double,
    /** Tilted camera and 3D vehicle models. */
    val allow3d: Boolean,
)

fun navPowerBudget(saver: PowerSaver): NavPowerBudget = when (saver) {
    PowerSaver.Off -> NavPowerBudget(minFrameMs = 0.0, frameStepPx = 1.5, allow3d = true)
    PowerSaver.Normal -> NavPowerBudget(minFrameMs = 33.0, frameStepPx = 3.0, allow3d = true)
    PowerSaver.Extreme -> NavPowerBudget(minFrameMs = 66.0, frameStepPx = 6.0, allow3d = false)
}

fun navCameraMode(mode: CameraMode, budget: NavPowerBudget): CameraMode =
    if (mode == CameraMode.Follow3d && !budget.allow3d) CameraMode.HeadingUp else mode
