package app.parchment.lib.guidance.sim

import app.parchment.lib.guidance.Vec3
import kotlin.math.PI
import kotlin.math.sin

// The web's dev/gpx-simulator/motion-synth.ts: a phone barely jostled while the traveller stands, bouncing with each
// step on foot, shaken in a vehicle.

private const val GRAVITY = 9.81
private const val MOVING_SPEED = 0.3
/** Faster than this is a vehicle, not a walk. */
private const val WALKING_TOP_SPEED = 3.0
private const val STRIDE = 0.7
private const val STEP_BOUNCE = 2.5
private const val MOVING_SHAKE = 0.6
private const val STANDING_SHAKE = 0.02

/** accelerationIncludingGravity at [t] seconds for a traveller moving at [speed] m/s. */
fun syntheticAcceleration(t: Double, speed: Double, random: () -> Double): Vec3 {
    fun jitter(shake: Double) = shake * (2 * random() - 1)
    if (speed <= MOVING_SPEED) return Vec3(jitter(STANDING_SHAKE), jitter(STANDING_SHAKE), GRAVITY + jitter(STANDING_SHAKE))
    if (speed > WALKING_TOP_SPEED) return Vec3(jitter(MOVING_SHAKE), jitter(MOVING_SHAKE), GRAVITY + jitter(MOVING_SHAKE))
    val bounce = STEP_BOUNCE * sin(2 * PI * (speed / STRIDE) * t)
    return Vec3(jitter(0.3), jitter(0.3), GRAVITY + bounce + jitter(0.3))
}
