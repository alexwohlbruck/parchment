package app.parchment.components.sheet

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetDetentsTest {
    private fun resolve(containerHeight: Float, peek: Float) = resolveDetentOffsets(
        containerHeight = containerHeight,
        topInset = 40f,
        peekHeight = peek,
        minGap = 24f,
    )

    @Test
    fun `peek is measured from the bottom and half covers half the screen`() {
        assertEquals(DetentOffsets(peek = 900f, half = 500f, full = 40f), resolve(1000f, peek = 100f))
    }

    @Test
    fun `half stays clear of a tall peek`() {
        assertEquals(376f, resolve(1000f, peek = 600f).half)
    }

    @Test
    fun `peek never rises above full on a tiny screen`() {
        assertEquals(88f, resolve(100f, peek = 100f).peek)
    }
}
