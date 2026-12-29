package app.parchment.lib.car

import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CarFrameClockTest {
    @Test fun onlyVisibleDisplaysScheduleFramesAndEachResumesIndependently() = runTest {
        val head = CarFrameClock()
        val cluster = CarFrameClock()
        val mainFrame = async { head.awaitFrame() }
        val clusterFrame = async { cluster.awaitFrame() }
        head.update(started = true, hasSurface = false)
        cluster.update(started = false, hasSurface = true)
        advanceTimeBy(2000)
        assertFalse(mainFrame.isCompleted)
        assertFalse(clusterFrame.isCompleted)
        head.update(started = true, hasSurface = true)
        assertTrue(mainFrame.await())
        assertFalse(clusterFrame.isCompleted)
        cluster.update(started = true, hasSurface = true)
        assertTrue(clusterFrame.await())
    }

    @Test fun losingASurfaceDuringADelaySuppressesThatFrame() = runTest {
        val clock = CarFrameClock()
        clock.update(started = true, hasSurface = true)
        val frame = async { clock.awaitFrame() }
        advanceTimeBy(5)
        clock.update(started = true, hasSurface = false)
        advanceTimeBy(2000)
        assertFalse(frame.isCompleted)
        clock.update(started = true, hasSurface = true)
        assertTrue(frame.await())
    }

    @Test fun animationTracksTheRenderCapAsThePhoneHeatsUp() = runTest {
        val clock = CarFrameClock()
        clock.update(started = true, hasSurface = true)
        clock.fps = 60
        val cool = async { clock.awaitFrame() }
        advanceTimeBy(17)
        assertTrue(cool.isCompleted)
        assertFalse(cool.await())
        clock.fps = 30
        val warm = async { clock.awaitFrame() }
        advanceTimeBy(17)
        assertFalse(warm.isCompleted)
        advanceTimeBy(17)
        assertTrue(warm.isCompleted)
    }
}
