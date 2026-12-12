package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripMemoryTest {
    private val now = 1_796_860_800_000L
    private val day = 86_400_000L
    private val work = Coordinates(40.7527, -73.9772)
    private val six = WatchedLine("nyct", "6", "6", WidgetBullet("6", "00933C"))
    private val seven = WatchedLine("nyct", "7", "7", WidgetBullet("7", "B933AD"))

    @Test
    fun `remembers the last mode to each destination`() {
        val memory = TripMemory().record(work, "driving", emptyList(), now).record(Coordinates(work.lat + 0.0005, work.lng), "transit", emptyList(), now + 60_000)
        assertEquals("transit", memory.modeTo(work))
        assertEquals(1, memory.destinations.size)
        assertNull(memory.modeTo(Coordinates(40.70, -74.0)))
    }

    @Test
    fun `watches lines ridden in the last two weeks newest first`() {
        val memory = TripMemory().record(work, "transit", listOf(six), now).record(work, "transit", listOf(seven), now + day)
        assertEquals(listOf("7", "6"), memory.recentLines(now + 2 * day).map { it.routeId })
        assertEquals(listOf("7"), memory.recentLines(now + 14 * day + day / 2).map { it.routeId })
    }

    @Test
    fun `a line ridden again is kept once as of the latest ride`() {
        val memory = TripMemory().record(work, "transit", listOf(six, seven), now).record(work, "transit", listOf(six), now + 13 * day)
        assertEquals(listOf("6", "7"), memory.rides.map { it.line.routeId })
        assertEquals(listOf("6"), memory.recentLines(now + 20 * day).map { it.routeId })
    }

    @Test
    fun `ridden lines join the saved ones once each`() {
        val lines = watchedWithRides(listOf(six), listOf(seven, six))
        assertEquals(setOf("6", "7"), lines.map { it.routeId }.toSet())
        assertEquals(2, lines.size)
    }
}
