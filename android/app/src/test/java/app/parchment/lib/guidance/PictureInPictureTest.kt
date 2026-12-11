package app.parchment.lib.guidance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureInPictureTest {
    @Test
    fun shrinksOnlyWhileGuidingOffALaptop() {
        assertTrue(pipOnLeave(PipPhase.Guiding, laptop = false))
        assertFalse(pipOnLeave(PipPhase.Arrived, laptop = false))
        assertFalse(pipOnLeave(PipPhase.Off, laptop = false))
    }

    @Test
    fun neverShrinksOnALaptop() {
        PipPhase.entries.forEach { assertFalse(pipOnLeave(it, laptop = true)) }
    }
}
