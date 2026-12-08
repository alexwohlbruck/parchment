package app.parchment.stores.map

import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.services.isochrone.IsochroneResult
import app.parchment.types.Coordinates
import app.parchment.types.IsochroneMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private val origin = Coordinates(35.2271, -80.8431)
private fun band(seconds: Double) = IsochroneBand(0, seconds, seconds / 60, emptyList(), 1.0, 1.0, 0.5)

private data class Call(val origin: Coordinates, val mode: IsochroneMode, val durations: List<Long>, val arriveBy: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
class IsochroneStoreTest {
    private val calls = mutableListOf<Call>()
    private val replies = ArrayDeque<CompletableDeferred<IsochroneResult>>()

    private fun TestScope.store() = IsochroneStore(backgroundScope) { o, m, d, a ->
        calls += Call(o, m, d, a)
        CompletableDeferred<IsochroneResult>().also { replies.addLast(it) }.await()
    }

    @Test
    fun `an origin requests at once with the inputs`() = runTest {
        val store = store()
        store.setOrigin(origin)
        runCurrent()
        assertEquals(listOf(Call(origin, IsochroneMode.Walk, listOf(300L, 600L, 900L), false)), calls)
        assertEquals(IsochroneStatus.Loading, store.state.value.status)
        replies.removeFirst().complete(IsochroneResult(listOf(band(300.0)), null))
        runCurrent()
        assertEquals(IsochroneStatus.Ready, store.state.value.status)
    }

    @Test
    fun `control changes debounce into one request, loading at once`() = runTest {
        val store = store()
        store.setOrigin(origin)
        runCurrent()
        replies.removeFirst().complete(IsochroneResult(listOf(band(300.0)), null))
        runCurrent()
        store.setMode(IsochroneMode.Bike)
        store.setMaxMinutes(30)
        store.setArriveBy(true)
        assertEquals(IsochroneStatus.Loading, store.state.value.status)
        assertEquals(1, store.state.value.bands.size)
        advanceTimeBy(ISOCHRONE_DEBOUNCE_MS - 1)
        runCurrent()
        assertEquals(1, calls.size)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(Call(origin, IsochroneMode.Bike, listOf(600L, 1200L, 1800L), true), calls.last())
    }

    @Test
    fun `a newer origin supersedes the one in flight`() = runTest {
        val store = store()
        val second = Coordinates(35.0, -80.0)
        store.setOrigin(origin)
        runCurrent()
        store.setOrigin(second)
        runCurrent()
        replies.last().complete(IsochroneResult(listOf(band(900.0)), null))
        runCurrent()
        assertEquals(900.0, store.state.value.bands.single().durationSeconds, 0.0)
        assertEquals(second, calls.last().origin)
    }

    @Test
    fun `no bands is unreachable, a failure is generic, and clearing keeps the inputs`() = runTest {
        val store = store()
        store.setOrigin(origin)
        runCurrent()
        replies.removeFirst().complete(IsochroneResult(emptyList(), null))
        runCurrent()
        assertEquals(IsochroneError.Unreachable, store.state.value.error)
        store.retry()
        runCurrent()
        replies.removeFirst().completeExceptionally(java.io.IOException())
        runCurrent()
        assertEquals(IsochroneError.Generic, store.state.value.error)
        store.setBandCount(5)
        store.clear()
        assertEquals(IsochroneStatus.Empty, store.state.value.status)
        assertEquals(5, store.state.value.bandCount)
        assertEquals(null, store.state.value.origin)
    }
}
