package app.parchment.lib.guidance

import kotlin.math.max

// How often guidance asks the OS for a fix. Between fixes the engine dead-reckons
// along the route, so a cruise with nothing to do can afford a sparser feed.

const val PRECISE_INTERVAL_MS = 1000
const val CRUISE_INTERVAL_MS = 3000
/** Under the ride estimator's 10 s freshness, so its fixes stay trusted. */
const val RIDE_INTERVAL_MS = 5000

/** Driving at least this fast (m/s, ~65 km/h) counts as cruising. */
const val CRUISE_MIN_SPEED = 18.0
/** Cruising this long before the feed relaxes. */
const val CRUISE_SETTLE_SEC = 20.0
/** The feed tightens this far, or this many seconds, before the next maneuver. */
const val TIGHTEN_METERS = 1500.0
const val TIGHTEN_SEC = 45.0
/** Extra distance needed to relax again, so the boundary can't flap. */
private const val RELAX_MARGIN_METERS = 500.0
/** A ride tightens this close to the alighting stop. */
const val ALIGHT_TIGHTEN_METERS = 800.0

data class CadenceRide(val stopsLeft: Int, val remaining: Double)

data class CadenceInput(
    /** Seconds. */
    val t: Double,
    /** On the route and following it; anything else needs every fix. */
    val tracking: Boolean,
    val mode: String,
    val speed: Double,
    /** Metres to the next maneuver; null when none is left. */
    val distanceToManeuver: Double?,
    /** Aboard a transit ride. */
    val ride: CadenceRide?,
)

class GpsCadence {
    private var cruisingSince: Double? = null

    var interval = PRECISE_INTERVAL_MS
        private set

    fun update(input: CadenceInput): Int {
        interval = next(input)
        return interval
    }

    fun reset() {
        cruisingSince = null
        interval = PRECISE_INTERVAL_MS
    }

    private fun next(input: CadenceInput): Int {
        val ride = input.ride
        if (!input.tracking) {
            cruisingSince = null
            return PRECISE_INTERVAL_MS
        }
        if (ride != null) {
            cruisingSince = null
            return if (ride.stopsLeft > 1 && ride.remaining > ALIGHT_TIGHTEN_METERS) RIDE_INTERVAL_MS else PRECISE_INTERVAL_MS
        }
        if (input.mode != "driving" || input.speed < CRUISE_MIN_SPEED) {
            cruisingSince = null
            return PRECISE_INTERVAL_MS
        }
        val since = cruisingSince ?: input.t.also { cruisingSince = it }
        val relaxed = interval == CRUISE_INTERVAL_MS
        val clearance = max(TIGHTEN_METERS, input.speed * TIGHTEN_SEC) + if (relaxed) 0.0 else RELAX_MARGIN_METERS
        val clear = input.distanceToManeuver == null || input.distanceToManeuver > clearance
        val settled = input.t - since >= CRUISE_SETTLE_SEC
        return if (clear && settled) CRUISE_INTERVAL_MS else PRECISE_INTERVAL_MS
    }
}
