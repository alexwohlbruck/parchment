package app.parchment.lib.transit

import app.parchment.types.TransitRoute
import org.junit.Assert.assertEquals
import org.junit.Test

// The web's lib/transit/station-lines.ts, as usePlaceTransitLines.test.ts checks it.

class StationLinesTest {
    private val routes = listOf(
        TransitRoute("2", "2", color = "EE352E", via = "station"),
        TransitRoute("A", "A", color = "0039A6", via = "station"),
        TransitRoute("1", "1", color = "EE352E"),
        TransitRoute("J", "J", color = "996633", via = "transfer"),
        TransitRoute("B62", "B62", via = "nearby", distanceM = 120.0),
        TransitRoute("B25", "B25", via = "nearby", distanceM = 40.0),
    )

    @Test
    fun `own lines in bullet order, dimmed only when the board vouched`() {
        assertEquals(listOf("A", "1", "2"), ownStationLines(routes, setOf("A"), known = true).map { it.route.id })
        assertEquals(listOf(true, false, false), ownStationLines(routes, setOf("A"), known = true).map { it.inService })
        assertEquals(listOf(true, true, true), ownStationLines(routes, emptySet(), known = false).map { it.inService })
    }

    @Test
    fun `transfers lead, then nearby lines, never dimmed`() {
        val lines = transferLinesOf(routes)
        assertEquals(listOf("J", "B25", "B62"), lines.map { it.route.id })
        assertEquals(true, lines.all { it.inService })
    }
}
