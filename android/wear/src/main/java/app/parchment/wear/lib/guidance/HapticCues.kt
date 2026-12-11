package app.parchment.wear.lib.guidance

import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState

private const val SHORT_MS = 80L
private const val LONG_MS = 250L
private const val GAP_MS = 120L

/** A cue older than this when it arrives is stale: the turn has passed. */
const val CUE_FRESH_MS = 10_000L

/**
 * 31c's wrist taps, as `VibrationEffect.createWaveform` timings (off, on, off, on…): one short pulse to prepare, two
 * for a left, three for a right, one long for anything else, two long to get off. Rerouting stays silent.
 */
fun hapticPattern(cue: WatchCue): LongArray? = when (cue.kind) {
    CueKind.Prepare -> pulses(1, SHORT_MS)
    CueKind.Now -> when (cue.turn) {
        CueTurn.Left -> pulses(2, SHORT_MS)
        CueTurn.Right -> pulses(3, SHORT_MS)
        else -> pulses(1, LONG_MS)
    }
    CueKind.GetOff -> pulses(2, LONG_MS)
    CueKind.Arrive -> pulses(1, LONG_MS)
    CueKind.Reroute -> null
}

private fun pulses(count: Int, length: Long): LongArray =
    LongArray(count * 2) { i -> if (i % 2 == 1) length else if (i == 0) 0 else GAP_MS }

/** Plays each cue once, and only while it's fresh, unmuted and the setting is on. */
class CueGate {
    private val played = ArrayDeque<String>()

    fun take(state: WatchGuidanceState, hapticsOn: Boolean, nowMs: Long): WatchCue? {
        val cue = state.cue ?: return null
        if (cue.id in played) return null
        remember(cue.id)
        if (!hapticsOn || state.muted || nowMs - state.sentAt > CUE_FRESH_MS) return null
        return cue
    }

    private fun remember(id: String) {
        played.addLast(id)
        if (played.size > KEPT) played.removeFirst()
    }

    private companion object {
        const val KEPT = 32
    }
}
