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
}
