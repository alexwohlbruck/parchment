package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechRateTest {
    private val long = "In two hundred feet turn right then immediately keep left"

    @Test fun `keeps the preferred rate with enough time or no estimate`() {
        assertEquals(1.15, navigationSpeechRate("Turn left", 1.15, 20.0), 0.0)
        assertEquals(0.75, navigationSpeechRate("Turn left", 0.75), 0.0)
    }

    @Test fun `speeds up long instructions in a short maneuver window within bounds`() {
        assertTrue(navigationSpeechRate(long, 1.0, 4.0) > 1)
        assertEquals(1.5, navigationSpeechRate(long, 1.0, 2.0), 0.0)
    }

    @Test fun `estimates duration at the selected speed and restores it after a busy window`() {
        assertTrue(speechDuration(long, 0.75) > speechDuration(long, 1.5))
        assertEquals(0.0, speechDuration("", 1.0), 0.0)
        assertEquals(1.5, navigationSpeechRate(long, 1.15, 3.0), 0.0)
        assertEquals(1.15, navigationSpeechRate(long, 1.15, 30.0), 0.0)
    }

    @Test fun `bounds invalid preferences and ignores unusable time estimates`() {
        assertEquals(1.0, navigationSpeechRate("Turn left", Double.NaN, -1.0), 0.0)
        assertEquals(1.5, navigationSpeechRate("Turn left", 10.0, Double.POSITIVE_INFINITY), 0.0)
    }
}
