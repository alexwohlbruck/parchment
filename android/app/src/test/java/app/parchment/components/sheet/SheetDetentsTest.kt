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
        assertEquals(DetentOffsets(peek = 900f, half = 500f, full = 40f, hidden = 1000f), resolve(1000f, peek = 100f))
    }

    @Test
    fun `a lower middle height covers less of the screen`() {
        val offsets = resolveDetentOffsets(containerHeight = 1000f, topInset = 40f, peekHeight = 160f, minGap = 24f, halfRatio = 0.4f)
        assertEquals(600f, offsets.half)
    }

    @Test
    fun `half stays clear of a tall peek`() {
        assertEquals(376f, resolve(1000f, peek = 600f).half)
    }

    @Test
    fun `peek never rises above full on a tiny screen`() {
        assertEquals(88f, resolve(100f, peek = 100f).peek)
    }

    @Test
    fun `a measured half height shows exactly that much`() {
        val offsets = resolveDetentOffsets(containerHeight = 1000f, topInset = 40f, peekHeight = 100f, minGap = 24f, halfHeight = 320f)
        assertEquals(680f, offsets.half)
    }

    @Test
    fun `a measured half stays clear of the peek`() {
        assertEquals(876f, resolveDetentOffsets(1000f, 40f, peekHeight = 100f, minGap = 24f, halfHeight = 50f).half)
    }

    @Test
    fun `a sheet keeps its detent when its anchors move`() {
        assertEquals(SheetDetent.Half, retainedDetent(SheetDetent.Half, { true }) { SheetDetent.Hidden })
    }

    @Test
    fun `a sheet whose detent is gone settles at the nearest one`() {
        assertEquals(SheetDetent.Peek, retainedDetent(SheetDetent.Hidden, { it != SheetDetent.Hidden }) { SheetDetent.Peek })
    }
}
