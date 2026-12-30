package app.parchment.lib.car

import app.parchment.lib.location.RoadSnap
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.offset
import app.parchment.services.car.RoamLimitSource
import app.parchment.types.Coordinates
import java.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoamLimitsTest {
    private val at = Coordinates(35.220998, -80.8185736)
    private val snap = RoadSnap(at, 0.0, 2.0)
    private val fix = TrackedPosition(100.0, at, 11.0, 1.0, 2.0, 4.0, false)
    private fun way(east: Double, vararg tags: Pair<String, String>) = requireNotNull(limitWay(
        listOf(offset(at, east, -20.0), offset(at, east, 20.0)), mapOf("highway" to "primary", *tags),
    ))

    @Test fun decodesTaggedRoadAndRejectsMalformedTiles() {
        // Encoded OSMR v1 with signed node deltas, a tagged crossing, 35 mph road and a footway.
        val bytes = Base64.getDecoder().decode(
            "T1NNUgEJD8NGmmX6AegHDgdoaWdod2F5ATEBMwYzNSBtcGgBNAhjcm9zc2luZwdmb290d2F5BWxhbmVzDmxhbmVzOmJh" +
                "Y2t3YXJkDWxhbmVzOmZvcndhcmQPbGVmdHxub25lfHJpZ2h0CG1heHNwZWVkCHRlcnRpYXJ5EnR1cm46bGFuZXM6Zm9yd2Fy" +
                "ZAOBoNnmHa7S8s8CibrfggYBtSGFBAHJDU8BAQEABQIFAgIBBgAMBwQLAwkCCAENCgECAgIBAAY=",
        )
        val way = decodeCarRoadTile(bytes).single()
        assertEquals(at, way.points.first())
        assertEquals("osm_roads/15/9027/12954", limitTile(at))
        assertEquals(56.32704, requireNotNull(way.forward), 1e-6)
        for (n in bytes.indices) assertTrue(decodeCarRoadTile(bytes.copyOf(n)).isEmpty())
        assertTrue(decodeCarRoadTile(bytes.copyOf(15) + ByteArray(10) { -1 }).isEmpty())
    }

    @Test fun obeysTravelDirectionUnitsAndOneWay() {
        val ways = listOf(way(0.0, "maxspeed" to "50", "maxspeed:forward" to "25 mph"))
        assertEquals(40.2336, requireNotNull(ways.limitAt(snap)), 1e-6)
        assertEquals(50.0, ways.limitAt(snap.copy(bearing = 180.0)))
        val reverse = listOf(way(0.0, "oneway" to "-1", "maxspeed" to "70 km/h"))
        assertNull(reverse.limitAt(snap))
        assertEquals(70.0, reverse.limitAt(snap.copy(bearing = 180.0)))
        assertNull(ways.limitAt(snap.copy(bearing = 90.0)))
    }

    @Test fun neverBorrowsLimitFromParallelRoadOrNextSpeedZone() {
        val near = way(0.0, "maxspeed" to "60")
        assertNull(listOf(near, way(2.5)).limitAt(snap))
        assertNull(listOf(near, way(2.5, "oneway" to "-1")).limitAt(snap))
        assertNull(listOf(way(3.8, "maxspeed" to "60"), way(0.0)).limitAt(snap))
        assertNull(listOf(near).limitAt(snap.copy(position = offset(at, 0.0, 21.0))))
        assertNull(listOf(near).limitAt(snap.copy(position = offset(at, 5.0, 0.0))))
    }

    @Test fun noGuessForConditionalVariableOrUnknownLimits() {
        for (key in listOf("maxspeed:conditional", "maxspeed:lanes:forward", "maxspeed:variable", "maxspeed:motorcar")) {
            assertNull(way(0.0, "maxspeed" to "60", key to "40").forward)
        }
        for (value in listOf("none", "50;70", "US:urban", "signals", "0", "900", "walk")) {
            assertNull(way(0.0, "maxspeed" to "60", "maxspeed:forward" to value).forward)
        }
    }

    @Test fun ignoresPoorEstimatedStaleAndContradictoryFixes() {
        assertTrue(reliableLimitFix(fix.copy(speed = 0.9), snap, 1_000L))
        assertFalse(reliableLimitFix(fix, snap, 4_100L))
        assertFalse(reliableLimitFix(fix.copy(accuracy = 45.0), snap, 0L))
        assertFalse(reliableLimitFix(fix.copy(estimated = true), snap, 0L))
        assertFalse(reliableLimitFix(fix, snap.copy(bearing = 75.0), 0L))
    }

    @Test fun lateDataCannotRestoreAStaleSignAndTileIsReused() = runBlocking {
        var calls = 0
        var shown: Double? = null
        val pending = CompletableDeferred<List<LimitWay>>()
        val source = RoamLimitSource(this, { calls++; pending.await() }, { 1_000L }) { shown = it }
        fun update(match: RoadSnap?) = source.update("https://example.org", fix, match, 990L)
        update(snap)
        yield()
        update(null)
        pending.complete(listOf(way(0.0, "maxspeed" to "55")))
        yield()
        assertNull(shown)
        repeat(10) { update(snap) }
        assertEquals(55.0, shown)
        assertEquals(1, calls)
        update(snap.copy(bearing = 90.0))
        assertNull(shown)
        source.clear()
    }
}
