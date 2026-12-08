package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameStatsTest {
    @Test fun summarisesASecondOfFramesThenStartsAgain() {
        val window = FrameStatsWindow()
        assertNull(window.add(0, 2.0, doubleArrayOf(1.0, 0.5), 3))
        assertNull(window.add(400, 8.0, doubleArrayOf(6.0, 1.5), 0))
        assertEquals(
            "frames=3 gpuFrameMs p50=4.00 max=8.00 gpuPassMs p50=[2.00,1.00] max=[6.00,1.50] vertexArraysCreated sum=4 max=3",
            window.add(1_000, 4.0, doubleArrayOf(2.0, 1.0), 1),
        )
        assertNull(window.add(1_016, 4.0, null, 0))
    }
}
