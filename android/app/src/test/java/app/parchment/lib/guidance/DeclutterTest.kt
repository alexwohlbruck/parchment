package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeclutterTest {
    private fun points(vararg xy: Pair<Int, Int>) = xy.map { ScreenPoint(it.first.toDouble(), it.second.toDouble()) }

    @Test
    fun `earlier points win over later ones crowding them`() {
        assertEquals(listOf(true, false, true, true), declutter(points(0 to 0, 10 to 0, 40 to 0, 45 to 30), 30.0))
    }

    @Test
    fun `a dropped point does not crowd out the next`() {
        assertEquals(listOf(true, false, true), declutter(points(0 to 0, 25 to 0, 50 to 0), 30.0))
    }

    private val pill = ScreenBox(100.0, 300.0, 200.0, 330.0)

    @Test
    fun `overlapping boxes crowd`() {
        assertTrue(boxesCrowd(pill, ScreenBox(150.0, 280.0, 260.0, 310.0)))
    }

    @Test
    fun `boxes apart only crowd within the margin`() {
        val above = ScreenBox(120.0, 250.0, 180.0, 290.0)
        assertFalse(boxesCrowd(pill, above))
        assertTrue(boxesCrowd(pill, above, 12.0))
    }
}
