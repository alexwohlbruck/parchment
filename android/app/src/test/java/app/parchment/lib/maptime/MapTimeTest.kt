package app.parchment.lib.maptime

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val ZONE = ZoneId.of("America/New_York")

private fun at(day: Int, hour: Int = 0, minute: Int = 0, second: Int = 0) = ZonedDateTime.of(2026, 8, day, hour, minute, second, 0, ZONE)

/** Ported from `web/src/lib/map-time/map-time.test.ts`; 2026-08-17 is a Monday. */
class MapTimeTest {
    private val monday = at(17, 9, 41, 30)

    @Test
    fun `weekdayIndex is Monday-first`() {
        assertEquals(0, weekdayIndex(monday))
        assertEquals(6, weekdayIndex(at(23)))
    }

    @Test
    fun `same-day slot keeps the date and sets the time`() {
        val d = dateAtDaySlot(0, 14 * 60 + 5, monday)
        assertEquals(17, d.dayOfMonth)
        assertEquals(14, d.hour)
        assertEquals(5, d.minute)
        assertEquals(0, d.second)
    }

    @Test
    fun `an earlier weekday rolls into next week, never backwards`() {
        val thursday = at(20, 12)
        val d = dateAtDaySlot(1, 30, thursday)
        assertEquals(1, weekdayIndex(d))
        assertTrue(d.isAfter(thursday))
        assertEquals(25, d.dayOfMonth)
    }

    @Test
    fun `round-trips through minutesOfDay and weekdayIndex`() {
        for (day in 0 until 7) {
            val d = dateAtDaySlot(day, 23 * 60 + 55, monday)
            assertEquals(day, weekdayIndex(d))
            assertEquals(23 * 60 + 55, minutesOfDay(d))
        }
    }
}

/** Ported from `web/src/lib/map-time/temporal-layers.test.ts`. */
class TemporalLayersTest {
    private val transit = "default:group:transit"
    private val daynight = "default:group:daynight"
    private val layers = listOf(TemporalLayer(transit, listOf("live")), TemporalLayer(daynight))

    private fun active(visible: Set<String>, appearances: Map<String, String> = emptyMap()) =
        activeTemporalLayerIds(layers, { it in visible }, { appearances[it] })

    @Test
    fun `nothing is active while every temporal layer is off`() {
        assertEquals(emptyList<String>(), active(emptySet()))
    }

    @Test
    fun `day and night reads the time whatever its appearance`() {
        assertEquals(listOf(daynight), active(setOf(daynight)))
    }

    @Test
    fun `transit reads the time only while it shows the live network`() {
        assertEquals(listOf(transit), active(setOf(transit), mapOf(transit to "live")))
        assertEquals(emptyList<String>(), active(setOf(transit), mapOf(transit to "full-service")))
    }

    @Test
    fun `lists every active layer in declaration order`() {
        assertEquals(listOf(transit, daynight), active(setOf(daynight, transit), mapOf(transit to "live")))
    }
}
