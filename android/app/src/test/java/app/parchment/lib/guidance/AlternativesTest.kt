package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.i18n.Translate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's alternatives.test.ts. */
class AlternativesTest {
    private val base = RouteMetrics(duration = 1000.0, distance = 5000.0, turns = 5, protectedShare = 0.1, majorRoadShare = 0.5, crossings = 40)

    private fun candidate(name: String, overlap: Double, metrics: RouteMetrics = base) = AlternativeCandidate(name, metrics, overlap)

    private val current = candidate("current", 0.95)

    @Test
    fun `offers a clearly faster route`() {
        val offer = chooseOffer(listOf(current, candidate("fast", 0.2, base.copy(duration = 800.0, via = "Elm St"))), "driving", 1000.0)
        assertEquals(AlternativeOffer("fast", OfferReason.Faster, 200.0, "Elm St"), offer)
    }

    @Test
    fun `a small saving is not worth interrupting for`() {
        assertNull(chooseOffer(listOf(current, candidate("bit faster", 0.2, base.copy(duration = 950.0))), "driving", 1000.0))
    }

    @Test
    fun `cyclists get a more protected route at a small cost`() {
        val track = candidate("track", 0.3, base.copy(duration = 1040.0, protectedShare = 0.5))
        val offer = chooseOffer(listOf(current, track), "cycling", 1000.0)
        assertEquals("track" to OfferReason.Protected, offer?.route to offer?.reason)
        assertNull(chooseOffer(listOf(current, track), "driving", 1000.0))
    }

    @Test
    fun `walkers get a quieter route, but not a much slower one`() {
        val quiet = candidate("quiet", 0.3, base.copy(duration = 1030.0, majorRoadShare = 0.2))
        val slow = candidate("slow", 0.3, base.copy(duration = 1200.0, majorRoadShare = 0.1))
        assertEquals(OfferReason.Quieter, chooseOffer(listOf(current, quiet), "walking", 1000.0)?.reason)
        assertNull(chooseOffer(listOf(current, slow), "walking", 1000.0))
    }

    @Test
    fun `without the current route among them, compares time against what is left`() {
        assertEquals(300.0, chooseOffer(listOf(candidate("fast", 0.1, base.copy(duration = 700.0))), "driving", 1000.0)?.saved)
    }

    @Test
    fun `the route itself overlaps fully, a parallel street not at all`() {
        val line = polyline(0.0 to 1000.0)
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = line)))
        assertEquals(1.0, overlapShare(line, route, 0.0), 0.0)
        assertEquals(0.0, overlapShare(polyline(listOf(0.0 to 1000.0), polyline(90.0 to 200.0).last()), route, 0.0), 0.0)
    }

    @Test
    fun `checks only on a long stretch without a turn coming`() {
        assertTrue(shouldCheckAlternatives(1200.0, 120.0))
        assertFalse(shouldCheckAlternatives(300.0, 120.0))
        assertFalse(shouldCheckAlternatives(1200.0, 30.0))
    }

    @Test
    fun `along the way offers what each mode looks for`() {
        val categories = AlongRouteCategories(
            driving = listOf(AlongRouteCategory("amenity/fuel", "Gas Station", "Gas")),
            cycling = listOf(AlongRouteCategory("group/bike_repair", "Bike Repair Shop", "Bike repair")),
            walking = listOf(AlongRouteCategory("group/food", "Food", "Food")),
        )
        assertEquals(listOf("group/bike_repair"), categories.categoriesFor("biking").map { it.id })
        assertEquals(listOf("group/food"), categories.categoriesFor("walking").map { it.id })
        assertEquals(categories.driving, categories.categoriesFor("transit"))
    }

    @Test
    fun `routes within 30 s read as the same time, the rest as faster or slower`() {
        assertEquals(RouteChoiceDelta.Same, routeChoiceDelta(1020.0, 1000.0))
        assertEquals(RouteChoiceDelta.Faster(120.0), routeChoiceDelta(880.0, 1000.0))
        assertEquals(RouteChoiceDelta.Slower(30.0), routeChoiceDelta(1030.0, 1000.0))
    }

    @Test
    fun `a route choice reads as current, the same time, or its difference`() {
        assertEquals("guidance.alternatives.current", routeChoiceHeadline(880.0, 1000.0, current = true, keys))
        assertEquals("guidance.alternatives.sameTime", routeChoiceHeadline(1020.0, 1000.0, current = false, keys))
        assertEquals("guidance.alternatives.faster{duration=2m}", routeChoiceHeadline(880.0, 1000.0, current = false, keys))
        assertEquals("guidance.alternatives.slower{duration=4m}", routeChoiceHeadline(1240.0, 1000.0, current = false, keys))
    }

    private val keys = Translate { key, args, _ -> if (args.isEmpty()) key else "$key$args" }

    @Test
    fun `a faster offer headlines the time it saves and others their reason`() {
        assertEquals("guidance.alternatives.faster{duration=5m}", offerHeadline(OfferReason.Faster, 300.0, keys))
        assertEquals("guidance.alternatives.quieter", offerHeadline(OfferReason.Quieter, -1.0, keys))
    }
}
