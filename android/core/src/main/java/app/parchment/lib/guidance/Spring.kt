package app.parchment.lib.guidance

// Critically damped springs (SmoothDamp). Frame-rate independent: ~59% of the
// gap closes in `smoothTime`, ~95% in 2.4×.

class Spring(var value: Double, var velocity: Double = 0.0)

fun createSpring(value: Double): Spring = Spring(value)

fun stepSpring(spring: Spring, target: Double, smoothTime: Double, dt: Double): Double {
    if (smoothTime <= 0 || dt <= 0) {
        if (smoothTime <= 0) {
            spring.value = target
            spring.velocity = 0.0
        }
        return spring.value
    }
    val omega = 2 / smoothTime
    val x = omega * dt
    val decay = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x)
    val change = spring.value - target
    val temp = (spring.velocity + omega * change) * dt
    spring.velocity = (spring.velocity - omega * temp) * decay
    spring.value = target + (change + temp) * decay
    return spring.value
}

/** Signed shortest difference `to − from`, in (−180, 180]. */
fun angleDelta(from: Double, to: Double): Double {
    val d = (((to - from) % 360) + 540) % 360 - 180
    return if (d == -180.0) 180.0 else d
}

fun normalizeDeg(deg: Double): Double = ((deg % 360) + 360) % 360

/** Steps an angular spring along the shortest arc; result in [0, 360). */
fun stepAngleSpring(spring: Spring, target: Double, smoothTime: Double, dt: Double): Double {
    val unwrappedTarget = spring.value + angleDelta(spring.value, target)
    stepSpring(spring, unwrappedTarget, smoothTime, dt)
    spring.value = normalizeDeg(spring.value)
    return spring.value
}
