package app.parchment.wear.lib.guidance

import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.CueTurn
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchGuidanceState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HapticCuesTest {
    @Test
    fun patternsFollowTheSpecTable() {
        assertArrayEquals(longArrayOf(0, 80), hapticPattern(WatchCue(CueKind.Prepare, CueTurn.Left, "a")))
        assertArrayEquals(longArrayOf(0, 80, 120, 80), hapticPattern(WatchCue(CueKind.Now, CueTurn.Left, "b")))
        assertArrayEquals(longArrayOf(0, 80, 120, 80, 120, 80), hapticPattern(WatchCue(CueKind.Now, CueTurn.Right, "c")))
        assertArrayEquals(longArrayOf(0, 250), hapticPattern(WatchCue(CueKind.Now, CueTurn.UTurn, "d")))
        assertArrayEquals(longArrayOf(0, 250, 120, 250), hapticPattern(WatchCue(CueKind.GetOff, CueTurn.Other, "e")))
        assertArrayEquals(longArrayOf(0, 250), hapticPattern(WatchCue(CueKind.Arrive, CueTurn.Other, "f")))
        assertNull(hapticPattern(WatchCue(CueKind.Reroute, CueTurn.Other, "g")))
    }

    private fun state(cue: WatchCue?, sentAt: Long = 1_000, muted: Boolean = false) =
        WatchGuidanceState(active = true, headline = "Main St", cue = cue, muted = muted, sentAt = sentAt)

    @Test
    fun eachCuePlaysOnceEvenAfterAReconnect() {
        val gate = CueGate()
        val cue = WatchCue(CueKind.Now, CueTurn.Left, "1")
        assertEquals(cue, gate.take(state(cue), hapticsOn = true, nowMs = 1_500))
        assertNull(gate.take(state(cue), hapticsOn = true, nowMs = 1_600))
        assertNull(gate.take(state(cue, sentAt = 1_700), hapticsOn = true, nowMs = 1_800))
    }

    @Test
    fun staleMutedOrSwitchedOffCuesStaySilent() {
        assertNull(CueGate().take(state(WatchCue(CueKind.Now, id = "s")), hapticsOn = true, nowMs = 1_000 + CUE_FRESH_MS + 1))
        assertNull(CueGate().take(state(WatchCue(CueKind.Now, id = "m"), muted = true), hapticsOn = true, nowMs = 1_100))
        assertNull(CueGate().take(state(WatchCue(CueKind.Now, id = "o")), hapticsOn = false, nowMs = 1_100))
        assertNull(CueGate().take(state(null), hapticsOn = true, nowMs = 1_100))
    }
}
