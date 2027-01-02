package app.parchment.lib.indoor

import org.junit.Assert.assertEquals
import org.junit.Test

class FloorColumnTest {
    @Test
    fun `stands whole where every floor fits`() {
        assertEquals(240f, floorColumnHeight(rows = 5, row = 48f, available = 600f))
    }

    @Test
    fun `cuts a row in half where floors are left over`() {
        assertEquals(264f, floorColumnHeight(rows = 20, row = 48f, available = 600f))
        assertEquals(168f, floorColumnHeight(rows = 5, row = 48f, available = 192f))
    }

    @Test
    fun `never outgrows the room there is`() {
        assertEquals(10f, floorColumnHeight(rows = 5, row = 48f, available = 10f))
    }
}
