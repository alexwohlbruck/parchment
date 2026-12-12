package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteHazard
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's hazards.test.ts and hazard-callouts.test.ts. */
class HazardsTest {
    private val at = Coordinates(0.0, 0.0)

    private fun hazard(kind: String, startDistance: Double, severity: String = "high") = RouteHazard(kind, severity, startDistance, coordinate = at)

    private fun routeWith(vararg hazards: RouteHazard) = buildNavRoute(listOf(cityDrive().copy(hazards = hazards.toList())))

    @Test
    fun `finds the nearest alertable hazard within range`() {
        val route = routeWith(hazard("traffic_signals", 200.0, "low"), hazard("rail_crossing", 250.0))
        assertEquals("rail_crossing", upcomingHazard(route, 120.0, 12.0)?.hazard?.kind)
        assertNull(upcomingHazard(route, 0.0, 12.0))
    }

    @Test
    fun `a signalled crosswalk is covered by its light`() {
        assertNull(upcomingHazard(routeWith(hazard("crosswalk", 150.0, "medium")), 100.0, 12.0))
    }

    @Test
    fun `a crosswalk just past a turn is left to the turn prompt`() {
        val route = routeWith(hazard("crosswalk", 615.0))
        assertNull(upcomingHazard(route, 580.0, 12.0))
        assertEquals(615.0, crosswalkAfter(route, route.steps[1])?.startDistance)
    }

    @Test
    fun `bike lane changes are raised ahead of a rider`() {
        val route = routeWith(hazard("bike_lane_end", 300.0, "medium"))
        assertEquals(HazardAhead(route.hazards[0], 50.0), upcomingHazard(route, 250.0, 5.0))
    }

    @Test
    fun `hazardCounts groups by kind, most common first`() {
        assertEquals(
            listOf(HazardCount("traffic_signals", 2), HazardCount("crosswalk", 1)),
            hazardCounts(listOf(hazard("crosswalk", 1.0), hazard("traffic_signals", 2.0), hazard("traffic_signals", 3.0))),
        )
    }

    private fun kindsAt(route: NavRoute, s: Double, turnAt: Double? = null) =
        hazardCallouts(route, s, 5.0, turnAt).map { "${it.hazard.kind}@${it.hazard.startDistance.toInt()}" }

    @Test
    fun `alertable hazards ahead, nearest labelled and the rest compact`() {
        val route = routeWith(hazard("steps", 50.0), hazard("crosswalk", 120.0, "medium"), hazard("ford", 150.0), hazard("steps", 200.0))
        assertEquals(
            listOf(Triple("ford", HazardTone.Danger, false), Triple("steps", HazardTone.Caution, true)),
            hazardCallouts(route, 100.0, 5.0, null).map { Triple(it.hazard.kind, it.tone, it.compact) },
        )
    }

    @Test
    fun `lights and rail crossings are left to the signs on the line`() {
        val route = routeWith(hazard("traffic_signals", 120.0, "low"), hazard("rail_crossing", 150.0), hazard("sharp_curve", 200.0))
        assertEquals(listOf("sharp_curve@200"), kindsAt(route, 100.0))
    }

    @Test
    fun `stop and yield signs are signs too, a flood-prone road a danger bubble`() {
        val route = routeWith(hazard("stop", 120.0), hazard("give_way", 160.0), hazard("flood_prone", 200.0))
        assertEquals(listOf("flood_prone" to HazardTone.Danger), hazardCallouts(route, 100.0, 5.0, null).map { it.hazard.kind to it.tone })
    }

    @Test
    fun `a bubble beside a sign gives way to it`() {
        val route = routeWith(hazard("crosswalk", 105.0), hazard("rail_crossing", 120.0), hazard("crosswalk", 135.0), hazard("steps", 200.0))
        assertEquals(listOf("steps@200"), kindsAt(route, 100.0))
    }

    @Test
    fun `caps the count and the range, which grows with speed`() {
        val route = routeWith(*listOf(100.0, 150.0, 200.0, 250.0, 700.0).map { hazard("steep_grade", it) }.toTypedArray())
        assertEquals(listOf("steep_grade@100", "steep_grade@150", "steep_grade@200"), kindsAt(route, 0.0))
        assertEquals(emptyList<HazardCallout>(), hazardCallouts(route, 300.0, 5.0, null))
        assertEquals(listOf(700.0), hazardCallouts(route, 300.0, 15.0, null).map { it.hazard.startDistance })
    }

    @Test
    fun `stays clear of the turn callout and crosswalks folded into a turn`() {
        val route = routeWith(hazard("steps", 590.0), hazard("crosswalk", 615.0), hazard("sharp_curve", 700.0))
        assertEquals(listOf("sharp_curve@700"), kindsAt(route, 500.0, 600.0))
    }

    @Test
    fun `hazards bunched together show once`() {
        val route = routeWith(hazard("crosswalk", 100.0), hazard("crosswalk", 110.0), hazard("steps", 140.0))
        assertEquals(listOf("crosswalk@100", "steps@140"), kindsAt(route, 0.0))
    }

    @Test
    fun `every bubble left on the route, icon only, past any range`() {
        val route = routeWith(hazard("steps", 50.0), hazard("ford", 150.0), hazard("rail_crossing", 400.0), hazard("steep_grade", 900.0))
        assertEquals(listOf("ford" to true, "steep_grade" to true), routeHazardCallouts(route, 100.0, null).map { it.hazard.kind to it.compact })
    }

    @Test
    fun `the route's bubbles keep clear of signs and the turn callout`() {
        val route = routeWith(hazard("crosswalk", 105.0), hazard("traffic_signals", 120.0, "low"), hazard("steps", 590.0), hazard("sharp_curve", 900.0))
        assertEquals(listOf(900.0), routeHazardCallouts(route, 0.0, 600.0).map { it.hazard.startDistance })
    }
}
