package app.parchment.lib.guidance.instructions

import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavRouteFixtures.gridWalk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's blocks.test.ts. */
class BlocksTest {
    private fun grid(vararg starts: Double) = starts.mapIndexed { i, s -> s to "Street ${i + 1}" }
    private fun blocks(route: NavRoute, from: Double = 0.0) = blocksTo(route, from, route.steps[1])

    @Test fun `counts the corners to the turn on a regular grid`() {
        assertEquals(5, blocks(gridWalk(grid(200.0, 400.0, 600.0, 800.0)), 20.0))
        assertEquals(3, blocks(gridWalk(grid(200.0, 400.0, 600.0, 800.0)), 520.0))
    }

    @Test fun `a parkway's service roads and malls are one junction`() {
        val parkway = listOf(480.0 to "Eastern Parkway Service Road", 510.0 to "Eastern Parkway", 545.0 to "Eastern Parkway Service Road")
        assertEquals(4, blocks(gridWalk(listOf(200.0 to "Lincoln Place") + parkway + listOf(800.0 to "Union Street"))))
    }

    @Test fun `crossing the street walked along is no block`() {
        assertEquals(4, blocks(gridWalk(grid(200.0, 500.0, 800.0) + listOf(600.0 to "Rogers Avenue"))))
    }

    @Test fun `gives up where a long block could hide a junction the route never crosses`() {
        assertNull(blocks(gridWalk(grid(200.0, 400.0, 600.0)), 20.0))
        assertNull(blocks(gridWalk(grid(700.0, 850.0)), 20.0))
    }

    @Test fun `one corner away is not counted in blocks`() {
        assertNull(blocks(gridWalk(grid(500.0)), 400.0))
    }
}
