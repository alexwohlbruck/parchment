package app.parchment.lib.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test fun spansOneToTwentyOne() {
        assertEquals(1.0, contrastRatio(0xFF777777, 0xFF777777), 0.0)
        assertEquals(21.0, contrastRatio(0xFF000000, 0xFFFFFFFF), 1e-5)
    }

    @Test fun isSymmetric() {
        assertEquals(contrastRatio(0xFFDC2626, 0xFFFFFFFF), contrastRatio(0xFFFFFFFF, 0xFFDC2626), 0.0)
    }

    @Test fun matchesPublishedWcagValues() {
        assertEquals(4.54, contrastRatio(0xFF767676, 0xFFFFFFFF), 0.005)
        assertEquals(8.59, contrastRatio(0xFF0000FF, 0xFFFFFFFF), 0.005)
    }

    @Test fun weighsGreenAboveRedAboveBlue() {
        assertTrue(relativeLuminance(0xFF00FF00) > relativeLuminance(0xFFFF0000))
        assertTrue(relativeLuminance(0xFFFF0000) > relativeLuminance(0xFF0000FF))
    }
}
