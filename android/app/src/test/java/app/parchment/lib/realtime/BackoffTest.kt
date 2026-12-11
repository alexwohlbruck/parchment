package app.parchment.lib.realtime

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {
    @Test
    fun `doubles from 500 ms and caps at 30 s`() {
        val bases = (0..7).map { backoffMs(it, 0.5) }
        assertEquals(listOf(500L, 1_000, 2_000, 4_000, 8_000, 16_000, 30_000, 30_000), bases)
    }

    @Test
    fun `jitter stays within 10 percent`() {
        assertEquals(450L, backoffMs(0, 0.0))
        assertEquals(27_000L, backoffMs(9, 0.0))
        assertEquals(550L, backoffMs(0, 0.999_999))
        assertEquals(33_000L, backoffMs(9, 0.999_999))
    }
}
