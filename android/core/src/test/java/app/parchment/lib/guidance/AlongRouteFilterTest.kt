package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlongRouteFilterTest {
    @Test
    fun `tracks a constant speed and predicts ahead of the last fix`() {
        val filter = AlongRouteFilter(FilterSeed(s = 0.0, t = 0.0))
        for (t in 1..20) filter.update(FilterFix(t.toDouble(), 10.0 * t, 5.0, 10.0))
        assertEquals(10.0, filter.state.v, 0.5)
        assertEquals(205.0, filter.predict(20.5).s, 5.0)
    }

    @Test
    fun `never predicts backwards while braking to a stop`() {
        val filter = AlongRouteFilter(FilterSeed(s = 0.0, v = 10.0, t = 0.0))
        filter.update(FilterFix(1.0, 9.0, 3.0, 6.0))
        filter.update(FilterFix(2.0, 14.0, 3.0, 2.0))
        var last = filter.predict(2.0).s
        var t = 2.1
        while (t < 12) {
            val s = filter.predict(t).s
            assertTrue(s >= last - 1e-9)
            last = s
            t += 0.1
        }
    }

    @Test
    fun `gates a single outlier but re-seeds after repeated disagreement`() {
        val filter = AlongRouteFilter(FilterSeed(s = 0.0, t = 0.0))
        for (t in 1..10) filter.update(FilterFix(t.toDouble(), 10.0 * t, 3.0, 10.0))
        assertFalse(filter.update(FilterFix(11.0, 400.0, 3.0)))
        assertTrue(filter.state.s < 130)
        filter.update(FilterFix(12.0, 410.0, 3.0))
        filter.update(FilterFix(13.0, 420.0, 3.0))
        assertTrue(filter.state.s > 400)
    }

    @Test
    fun `hold stops the vehicle in place`() {
        val filter = AlongRouteFilter(FilterSeed(s = 0.0, t = 0.0))
        for (t in 1..5) filter.update(FilterFix(t.toDouble(), 5.0 * t, 3.0, 5.0))
        filter.hold(6.0)
        assertEquals(0.0, filter.state.v, 0.0)
        assertEquals(filter.state.s, filter.predict(10.0).s, 1e-6)
    }
}
