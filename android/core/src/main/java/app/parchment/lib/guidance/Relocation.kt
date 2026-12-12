package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters

// A fix the traveller can't have reached is a glitch until a run of good,
// mutually consistent fixes over several seconds says the estimate is wrong.

private const val RELOCATE_FIXES = 5
private const val RELOCATE_SPAN_SEC = 4.0
private const val AGREEMENT_MARGIN = 10.0

class RelocationVote {
    private val run = mutableListOf<Fix>()

    /** Adds an implausible fix; true once the run of them is strong enough to move to. */
    fun offer(fix: Fix, maxSpeed: Double): Boolean {
        val last = run.lastOrNull()
        if (last != null && !agree(last, fix, maxSpeed)) run.clear()
        run += fix
        return run.size >= RELOCATE_FIXES && fix.t - run.first().t >= RELOCATE_SPAN_SEC
    }

    fun reset() {
        run.clear()
    }
}

private fun agree(a: Fix, b: Fix, maxSpeed: Double): Boolean {
    val dt = b.t - a.t
    if (dt <= 0) return false
    return distanceMeters(a.position, b.position) - a.accuracy - b.accuracy <= maxSpeed * dt + AGREEMENT_MARGIN
}
