package app.parchment.lib.map

// The compass beam of the web's user-location-layer.ts: how wide it fans for how sure the compass is.

private const val BEAM_SPREAD_DEFAULT = 1.0
private const val BEAM_SPREAD_MIN = 0.55
private const val BEAM_SPREAD_MAX = 2.4
private const val ACCURACY_TIGHT_DEG = 10.0
private const val ACCURACY_LOOSE_DEG = 60.0

/** The beam's horizontal scale for [accuracy] degrees of doubt: default with none, widest when uncalibrated (negative). */
fun beamSpread(accuracy: Double?): Double {
    if (accuracy == null) return BEAM_SPREAD_DEFAULT
    if (accuracy < 0) return BEAM_SPREAD_MAX
    val t = (accuracy.coerceIn(ACCURACY_TIGHT_DEG, ACCURACY_LOOSE_DEG) - ACCURACY_TIGHT_DEG) / (ACCURACY_LOOSE_DEG - ACCURACY_TIGHT_DEG)
    return BEAM_SPREAD_MIN + t * (BEAM_SPREAD_MAX - BEAM_SPREAD_MIN)
}

/** A heading worth redrawing the beam for: a degree's turn, or a spread change past the web's 0.02. */
fun beamMoved(from: Pair<Double, Double>?, to: Pair<Double, Double>): Boolean {
    if (from == null) return true
    val turn = Math.abs(((to.first - from.first + 540) % 360) - 180)
    return turn >= 1 || Math.abs(to.second - from.second) >= 0.02
}
