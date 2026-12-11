package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameStatsTest {
    @Test fun summarisesASecondOfFramesThenStartsAgain() {
        val window = FrameStatsWindow()
        assertNull(window.add(0, 2.0, doubleArrayOf(1.0, 0.5), 100))
        assertNull(window.add(400, 8.0, doubleArrayOf(6.0, 1.5), 103))
        assertEquals(
            "frames=3 dtMs p50=-1.0 p95=-1.0 max=-1.0 cpuMs p50=-1.0 max=-1.0 gpuFrameMs p50=4.00 max=8.00 gpuPassMs p50=[2.00,1.00] draws=0/0 vertexArraysCreated sum=4 max=3",
            window.add(1_000, 4.0, doubleArrayOf(2.0, 1.0), 104),
        )
        assertNull(window.add(1_016, 4.0, null, 104))
    }

    @Test fun countsVertexArraysAsTheIncreaseInTheEnginesRunningTotal() {
        val window = FrameStatsWindow(windowMs = 0)
        assertEquals("vertexArraysCreated sum=0 max=0", window.add(0, 1.0, null, 5_000)?.substringAfter("draws=0/0 "))
        assertEquals("vertexArraysCreated sum=2 max=2", window.add(16, 1.0, null, 5_002)?.substringAfter("draws=0/0 "))
        assertEquals("vertexArraysCreated sum=7 max=7", window.add(32, 1.0, null, 7)?.substringAfter("draws=0/0 "))
    }
}

class SourceUpdateWindowTest {
    @Test fun countsEachSourceForASecondBusiestFirst() {
        val window = SourceUpdateWindow()
        assertNull(window.add(0, "pin"))
        assertNull(window.add(300, "vehicles"))
        assertNull(window.add(600, "vehicles"))
        assertEquals("sources vehicles=3 pin=1", window.add(1_000, "vehicles"))
        assertNull(window.add(1_020, "pin"))
    }
}
