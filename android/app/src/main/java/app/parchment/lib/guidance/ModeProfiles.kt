package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode

// The web's lib/guidance/mode-profiles.ts: everything guidance tunes per way of travelling, in one place.

data class CameraProfile(
    val minAhead: Double,
    val maxAhead: Double,
    val minZoom: Double,
    val maxZoom: Double,
    val minManeuverZone: Double,
    val pitchScale: Double,
)

data class ModeProfile(
    /** Speed prompts and framing are sized for when the traveller is slower. */
    val baseSpeed: Double,
    /** Distance from the leg's end that counts as arrived. */
    val arrivalRadius: Double,
    /** Distance from a segment's end at which its handoff card shows. */
    val handoffRadius: Double,
    /** Kalman jerk noise: higher follows sharper speed changes. */
    val jerkSigma: Double,
    /** Below this reported speed a fix counts as stationary. */
    val stillSpeed: Double,
    /** Fastest plausible travel, m/s; a fix implying more is a glitch. */
    val maxSpeed: Double,
    /** What dead reckoning settles to when nothing says how fast the traveller is going. */
    val coastSpeed: Double,
    val camera: CameraProfile,
    /** Which speed widgets the screen shows. */
    val speedometer: Boolean,
    val speedLimit: Boolean,
)

val MODE_PROFILES: Map<String, ModeProfile> = mapOf(
    "driving" to ModeProfile(
        baseSpeed = 13.9, arrivalRadius = 30.0, handoffRadius = 40.0, jerkSigma = 1.5, stillSpeed = 0.7, maxSpeed = 45.0, coastSpeed = 8.0,
        camera = CameraProfile(minAhead = 150.0, maxAhead = 2000.0, minZoom = 13.0, maxZoom = 17.5, minManeuverZone = 180.0, pitchScale = 1.0),
        speedometer = true, speedLimit = true,
    ),
    "cycling" to ModeProfile(
        baseSpeed = 5.0, arrivalRadius = 20.0, handoffRadius = 30.0, jerkSigma = 1.0, stillSpeed = 0.5, maxSpeed = 12.0, coastSpeed = 3.0,
        camera = CameraProfile(minAhead = 90.0, maxAhead = 600.0, minZoom = 15.0, maxZoom = 18.0, minManeuverZone = 80.0, pitchScale = 0.9),
        speedometer = true, speedLimit = false,
    ),
    "walking" to ModeProfile(
        baseSpeed = 1.4, arrivalRadius = 15.0, handoffRadius = 20.0, jerkSigma = 0.5, stillSpeed = 0.3, maxSpeed = 2.5, coastSpeed = 1.0,
        camera = CameraProfile(minAhead = 50.0, maxAhead = 250.0, minZoom = 16.5, maxZoom = 18.5, minManeuverZone = 40.0, pitchScale = 0.8),
        speedometer = false, speedLimit = false,
    ),
    "transit" to ModeProfile(
        baseSpeed = 10.0, arrivalRadius = 40.0, handoffRadius = 40.0, jerkSigma = 1.5, stillSpeed = 0.7, maxSpeed = 40.0, coastSpeed = 6.0,
        camera = CameraProfile(minAhead = 300.0, maxAhead = 2500.0, minZoom = 12.5, maxZoom = 16.5, minManeuverZone = 0.0, pitchScale = 0.6),
        speedometer = false, speedLimit = false,
    ),
)

/** Server and client spell modes a few ways; bike-share rides are cycling. */
fun modeProfile(mode: String): ModeProfile = MODE_PROFILES[canonicalMode(mode)] ?: MODE_PROFILES.getValue("driving")
