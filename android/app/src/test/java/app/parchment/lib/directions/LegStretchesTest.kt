package app.parchment.lib.directions

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's leg-stretches tests, on the same Charlotte bike leg. */
class LegStretchesTest {
    private val at = Coordinates(0.0, 0.0)
    private fun step(streetName: String?, distance: Double) = RouteInstruction("turn", "onto $streetName", at, distance, streetName = streetName, modifier = "right")
    private val arrive = RouteInstruction("destination", "Arrive", at, 0.0)

    private val uptown = listOf(
        step(null, 4.0), step(null, 12.0), step(null, 40.0),
        step("East Martin Luther King Jr Boulevard", 99.0),
        step(null, 9.0),
        step("Uptown CycleLink", 146.0), step("Uptown CycleLink", 344.0),
        step("East 4th Street", 5.0),
        step("South Davidson Street", 410.0), step("North Davidson Street", 353.0),
        step("East 10th Street", 178.0), step("Little Sugar Creek Greenway", 13.0), step("East 10th Street", 685.0),
        arrive,
    )

    private fun stretches(instructions: List<RouteInstruction> = uptown, edges: List<RouteEdgeSegment> = emptyList(), mode: String = "walking") =
        legStretches(mode, instructions, edges)

    @Test
    fun `finds the stretch a traveller is on`() {
        val all = stretches()
        assertEquals(0, stretchAt(all, 0.0))
        assertEquals(1, stretchAt(all, all[1].from))
        assertEquals(2, stretchAt(all, 1421.9))
        assertEquals(all.lastIndex, stretchAt(all, 9_000.0))
        assertEquals(-1, stretchAt(emptyList(), 10.0))
    }

    @Test
    fun `groups a leg into the streets you ride, not every turn`() {
        assertEquals(listOf("East Martin Luther King Jr Boulevard", "Uptown CycleLink", "Davidson Street", "East 10th Street"), stretches().map { it.name })
    }

    @Test
    fun `a jog onto another street and back stays inside the street`() {
        val tenth = stretches().last()
        assertEquals(1422.0, tenth.from, 0.0)
        assertEquals(2298.0, tenth.to, 0.0)
        assertEquals(emptyList<RouteInstruction>(), tenth.exits)
    }

    @Test
    fun `a jog between two streets is kept as a way out of the first`() {
        assertEquals(listOf("East 4th Street", "South Davidson Street"), stretches()[1].exits.map { it.streetName })
    }

    @Test
    fun `stretches cover the leg end to end from its start`() {
        val list = stretches()
        assertEquals(0.0, list[0].from, 0.0)
        list.drop(1).forEachIndexed { i, s -> assertEquals(list[i].to, s.from, 0.0) }
    }

    @Test
    fun `takes the surface most of the stretch is on, and its bike-friendliness`() {
        val edges = listOf(
            RouteEdgeSegment(0.0, 300.0, roadClass = "cycleway", bikePriority = 1.3),
            RouteEdgeSegment(300.0, 400.0, roadClass = "primary", bikePriority = 0.5),
        )
        val only = stretches(listOf(step("Path", 400.0)), edges, "cycling").single()
        assertEquals(StretchSurface.Protected, only.surface)
        assertEquals("high", only.quality?.group)
    }

    @Test
    fun `names a sustained climb`() {
        assertEquals(6, stretches(listOf(step("Hill St", 200.0)), listOf(RouteEdgeSegment(0.0, 200.0, averageSlope = 6.0))).single().climb)
    }

    @Test
    fun `streetKey ignores the direction prefix`() {
        assertEquals(streetKey("South Davidson Street"), streetKey("N Davidson Street"))
    }

    @Test
    fun `comfortableShare weighs edges by length`() {
        assertEquals(0.75, comfortableShare(listOf(RouteEdgeSegment(0.0, 75.0, bikePriority = 1.2), RouteEdgeSegment(75.0, 100.0, bikePriority = 0.5)))!!, 1e-9)
    }
}
