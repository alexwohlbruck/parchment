package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DockWatchTest {
    private val minute = 60_000.0

    private fun samples(vararg counts: Int) = counts.mapIndexed { i, available -> DockSample(i * minute, available) }

    private fun details(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) })

    private fun segment(mode: String, geometry: List<Coordinates> = emptyList(), ownership: String = "personal", details: JsonObject? = null, end: JsonObject? = null) =
        TimelineSegment("", 0, mode, mode, Instant.EPOCH, Instant.EPOCH, 0.0, 0.0, geometry = geometry, ownership = ownership, sharedMobilityDetails = details, end = end)

    @Test
    fun `follows the trend to the arrival time`() {
        assertEquals(0.0, projectAvailability(samples(10, 8, 6), 6 * minute), 1e-9)
        assertEquals(4.0, projectAvailability(samples(4, 4, 4), 10 * minute), 0.0)
    }

    @Test
    fun `never goes below zero, and a single sample is taken as is`() {
        assertEquals(0.0, projectAvailability(samples(3, 1), 20 * minute), 0.0)
        assertEquals(5.0, projectAvailability(samples(5), 20 * minute), 0.0)
    }

    @Test
    fun `ok, at risk when the trend runs short by arrival, gone at zero`() {
        assertEquals(DockRisk.Ok, dockRisk(samples(12, 12), 5 * minute))
        assertEquals(DockRisk.AtRisk, dockRisk(samples(9, 7, 5), 5 * minute))
        assertEquals(DockRisk.Gone, dockRisk(samples(2, 0), 2 * minute))
    }

    private val walk = segment("walking", listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 1.0)))
    private val ride = segment(
        "cycling",
        listOf(Coordinates(0.0, 1.0), Coordinates(0.0, 2.0)),
        ownership = "shared",
        details = details("stationName" to "W 3 St", "toStationName" to "College St"),
    )

    @Test
    fun `watches the pickup bike while walking to it`() {
        assertEquals(WatchedDock(0, DockNeed.Bike, Coordinates(0.0, 1.0), "W 3 St"), watchedDock(listOf(walk, ride, walk), 0))
    }

    @Test
    fun `watches the dropoff dock while riding`() {
        assertEquals(WatchedDock(1, DockNeed.Dock, Coordinates(0.0, 2.0), "College St"), watchedDock(listOf(walk, ride, walk), 1))
    }

    @Test
    fun `nothing to watch on a personal bike`() {
        assertNull(watchedDock(listOf(walk, ride.copy(ownership = "personal")), 1))
    }

    @Test
    fun `polls every 30 s once close, else every minute`() {
        assertEquals(60_000L, dockPollInterval(3000.0, 900.0))
        assertEquals(30_000L, dockPollInterval(800.0, 900.0))
        assertEquals(30_000L, dockPollInterval(3000.0, 200.0))
    }

    @Test
    fun `replans into and out of the new station, renaming it on both`() {
        val station = StationSwitch("College St", Coordinates(1.0, 1.0))
        val full = segment("cycling", ownership = "shared", details = details("toStationName" to "Full St"))
        val home = segment("walking", end = buildJsonObject { put("label", "Home") })
        val into = buildJsonObject { put("geometry", buildJsonArray {}) }
        val outOf = buildJsonObject {
            put("geometry", buildJsonArray { add(buildJsonObject { put("lat", 1.0); put("lng", 1.0) }) })
        }
        val tail = segment("walking")
        val (first, second, rest) = switchStation(listOf(full, home, tail), 0, into, outOf, station).let { Triple(it[0], it[1], it.drop(2)) }
        assertEquals(emptyList<Coordinates>(), first.geometry)
        assertEquals("College St", (first.sharedMobilityDetails?.get("toStationName") as JsonPrimitive).content)
        assertEquals(listOf(station.location), second.geometry)
        assertEquals("Home", (second.end?.get("label") as JsonPrimitive).content)
        assertEquals(listOf(tail), rest)
    }

    private fun station(id: String, lat: Double, toTarget: Double?) =
        DockAlternative(id, id, Coordinates(lat, 0.0), available = 5, fromOriginal = 100.0, toTarget = toTarget)

    @Test
    fun `drops off where the walk on is shortest`() {
        val options = stationOptions(listOf(station("far", 0.0, 600.0), station("near", 0.0, 150.0)), DockNeed.Dock, null)
        assertEquals(listOf("near", "far"), options.map { it.id })
        assertTrue(options[0].walkSeconds > 150.0 / 2)
    }

    @Test
    fun `picks up where the walk from the rider is shortest`() {
        val options = stationOptions(listOf(station("behind", 0.004, 50.0), station("beside", 0.001, 900.0)), DockNeed.Bike, Coordinates(0.0, 0.0))
        assertEquals(listOf("beside", "behind"), options.map { it.id })
    }
}
