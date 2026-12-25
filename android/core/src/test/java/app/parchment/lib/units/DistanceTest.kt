package app.parchment.lib.units

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DistanceTest {
    @Test fun `metric`() {
        assertEquals("850 m", formatDistance(849.6, metric = true, Locale.US))
        assertEquals("1.2 km", formatDistance(1234.0, metric = true, Locale.US))
    }

    @Test fun `imperial`() {
        assertEquals("328 ft", formatDistance(100.0, metric = false, Locale.US))
        assertEquals("0.6 mi", formatDistance(1000.0, metric = false, Locale.US))
    }

    @Test fun `long distances are whole`() {
        assertEquals("533 mi", formatDistance(533.04 * 1609.344, metric = false, Locale.US))
        assertEquals("9.8 mi", formatDistance(9.8 * 1609.344, metric = false, Locale.US))
        assertEquals("12 km", formatDistance(12_345.0, metric = true, Locale.US))
    }
}
