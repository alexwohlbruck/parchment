package app.parchment.lib.directions

import app.parchment.lib.i18n.webTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's route-profile-colors, route-profile-stats and route-gradient tests. */
class RouteProfileTest {
    private val en = webTranslate("en-US")
    private val es = webTranslate("es-ES")
    private fun edge(start: Double, end: Double, surface: String? = null) = RouteEdgeSegment(start, end, surface = surface)

    @Test
    fun `colours an edge exactly as the suitability layer draws its way`() {
        val category = getEdgeCategory(RouteProfileType.Stress, RouteEdgeSegment(0.0, 10.0, bikeSuitability = 42.0, bikePriority = 1.3))
        assertEquals(bikeSuitabilityColor(42.0), category.color)
        assertEquals("low", category.group)
    }

    @Test
    fun `falls back to bike_priority where the route carries no scores`() {
        assertEquals("very_high", getEdgeCategory(RouteProfileType.Stress, RouteEdgeSegment(0.0, 10.0, bikePriority = 1.3)).group)
    }

    @Test
    fun `matches the server's suitability ramp`() {
        assertEquals("#d11a20", bikeSuitabilityColor(0.0))
        assertEquals("#1f8e48", bikeSuitabilityColor(100.0))
        assertEquals("#f67713", bikeSuitabilityColor(42.0))
        assertEquals("#306925", bikeSuitabilityColor(90.0, 0.35))
    }

    @Test
    fun `groups each bike facility the way a rider would tell them apart`() {
        val groups = listOf("path", "track", "buffered_lane", "sharrow", "none", null).map {
            getEdgeCategory(RouteProfileType.Infrastructure, RouteEdgeSegment(0.0, 10.0, bikeFacility = it)).group
        }
        assertEquals(listOf("path", "protected", "lane", "shared", "none", "unknown"), groups)
    }

    @Test
    fun `shares distance between categories, largest first, merging a group`() {
        val stats = profileStats(listOf(edge(0.0, 60.0, "paved"), edge(60.0, 80.0, "paved_smooth"), edge(80.0, 100.0, "gravel")), RouteProfileType.Surface)
        assertEquals(
            listOf(Triple("paved", "directions.colorBy.surface.paved", 80), Triple("unpaved", "directions.colorBy.surface.gravel", 20)),
            stats.map { Triple(it.key, it.labelKey, it.percentage) },
        )
    }

    private fun stat(labelKey: String, percentage: Int) = ProfileStat(labelKey, labelKey, "", percentage)
    private val paved = "directions.colorBy.surface.paved"
    private val gravel = "directions.colorBy.surface.gravel"
    private val dirt = "directions.colorBy.surface.dirt"

    @Test
    fun `says one category, mostly, a pair, or mixed as the split evens out`() {
        assertEquals("Paved", profileSummary(listOf(stat(paved, 95), stat(gravel, 5)), RouteProfileType.Surface, en))
        assertEquals("Mostly paved", profileSummary(listOf(stat(paved, 70), stat(gravel, 30)), RouteProfileType.Surface, en))
        assertEquals("Paved & gravel", profileSummary(listOf(stat(paved, 60), stat(gravel, 40)), RouteProfileType.Surface, en))
        assertEquals("Mixed surfaces", profileSummary(listOf(stat(paved, 50), stat(gravel, 30), stat(dirt, 20)), RouteProfileType.Surface, en))
        assertEquals("Mayormente asfaltado", profileSummary(listOf(stat(paved, 70), stat(gravel, 30)), RouteProfileType.Surface, es))
    }

    @Test
    fun `every colour-by label resolves in both locales`() {
        val keys = PROFILE_TABS.map { it.labelKey } +
            listOf(SURFACE_CATEGORIES, INCLINE_CATEGORIES, STRESS_CATEGORIES, INFRASTRUCTURE_CATEGORIES).flatMap { m -> m.values.map { it.labelKey } } +
            PROFILE_TABS.map { "directions.colorBy.mixed.${it.id.id}" }
        keys.forEach { en(it); es(it) }
    }

    @Test
    fun `a route with no length or no edges is one flat colour`() {
        val flat = listOf(GradientStop(0.0, "#abc"), GradientStop(1.0, "#abc"))
        assertEquals(flat, routeGradientStops(listOf(edge(0.0, 10.0, "paved")), 0.0, RouteProfileType.Surface, "#abc", false))
        assertEquals(flat, routeGradientStops(emptyList(), 100.0, RouteProfileType.Surface, "#abc", false))
        assertEquals(flat, routeGradientStops(listOf(edge(5.0, 5.0, "paved")), 100.0, RouteProfileType.Surface, "#abc", false))
    }

    @Test
    fun `blends across each colour change with strictly ascending stops`() {
        val pavedEdge = edge(0.0, 500.0, "asphalt")
        val gravelEdge = edge(500.0, 1000.0, "gravel")
        val a = getEdgeColor(RouteProfileType.Surface, pavedEdge, "#abc")
        val b = getEdgeColor(RouteProfileType.Surface, gravelEdge, "#abc")
        assertNotEquals(a, b)
        val stops = routeGradientStops(listOf(pavedEdge, gravelEdge), 1000.0, RouteProfileType.Surface, "#abc", false)
        assertEquals(listOf(a, a, b, b), stops.map { it.color })
        val f = stops.map { it.fraction }
        assertEquals(0.0, f[0], 0.0)
        assertEquals(0.496, f[1], 1e-6)
        assertEquals(0.504, f[2], 1e-6)
        assertEquals(1.0, f[3], 0.0)
        assertTrue(f.zipWithNext().all { (x, y) -> y > x })
    }

    @Test
    fun `a stretch no edge covers takes the fallback colour`() {
        val colors = routeGradientStops(listOf(edge(400.0, 600.0, "gravel")), 1000.0, RouteProfileType.Surface, "#abc", false).map { it.color }
        assertEquals("#abc", colors.first())
        assertEquals("#abc", colors.last())
        assertEquals(2, colors.toSet().size)
    }
}
