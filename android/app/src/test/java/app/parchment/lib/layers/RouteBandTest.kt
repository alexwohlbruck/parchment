package app.parchment.lib.layers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RouteBandTest {
    private fun line(id: String) = SlotLayer(id, symbol = false)
    private fun symbol(id: String) = SlotLayer(id, symbol = true)
    private val band = setOf("trip-case", "trip-line")

    @Test fun `puts a trip's line just above the last ribbon and under the station symbols`() {
        val layers = listOf(line("roads"), line("portolan-ribbon-a"), line("buildings"), line("portolan-ribbon-a-ghost"), symbol("labels"), symbol("portolan-station-labels"))
        assertEquals(Before("labels"), aboveTransitBefore(layers, band))
        assertNull(aboveTransitBefore(listOf(line("roads"), symbol("labels")), band))
        assertEquals(Before(null), aboveTransitBefore(listOf(line("portolan-ribbon-a")), band))
    }

    @Test fun `lifts the trip back over a ribbon that mounted above it, keeping its order`() {
        val layers = listOf(line("trip-case"), line("trip-line"), line("portolan-ribbon-b-ghost"), symbol("labels"))
        assertEquals(listOf("trip-case", "trip-line") to Before("labels"), routeBandLift(layers, band))
        assertNull(routeBandLift(listOf(line("portolan-ribbon-b"), line("trip-case"), line("trip-line"), symbol("labels")), band))
        assertNull(routeBandLift(listOf(line("trip-case"), symbol("portolan-station-labels")), band))
    }
}
