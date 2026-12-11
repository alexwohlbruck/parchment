package app.parchment.lib.guidance

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.ManeuverKind
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

/** The web's lanes.test.ts and lane-glyph.test.ts. */
class LanesTest {
    private val at = Coordinates(40.0, -74.0)

    /** A glyph [back] metres before the stop line, [across] metres right of the centre, heading north. */
    private fun glyph(name: String, back: Double, across: Double, direction: Double = 0.0) = RoadGlyph(
        name,
        direction,
        Coordinates(at.lat - back / 111_320, at.lng + across / (111_320 * cos(Math.toRadians(at.lat)))),
    )

    private val approach = listOf(
        glyph("road-arrow-left", 20.0, -4.5),
        glyph("road-arrow-through", 20.0, -1.5),
        glyph("road-arrow-through", 20.0, 1.5),
        glyph("road-arrow-through-right", 20.0, 4.5),
        glyph("road-arrow-left", 60.0, -4.5),
        glyph("road-arrow-right", 20.0, -9.0, 180.0),
    )

    @Test
    fun `reads the lanes left to right from the row nearest the stop line`() {
        val plan = lanePlan(approach, at, 0.0, ManeuverKind.Right)!!
        assertEquals(listOf("left", "through", "through", "through+right"), plan.lanes.map { it.arrows.joinToString("+") })
    }

    @Test
    fun `a right turn uses the rightmost lane that turns right`() {
        val plan = lanePlan(approach, at, 0.0, ManeuverKind.Right)!!
        assertEquals(
            listOf(false to false, false to false, false to false, true to true),
            plan.lanes.map { it.valid to it.recommended },
        )
    }

    @Test
    fun `straight on recommends a middle through lane`() {
        val plan = lanePlan(approach, at, 0.0, ManeuverKind.Straight)!!
        assertEquals(listOf(false, true, true, true), plan.lanes.map { it.valid })
        assertEquals(2, plan.lanes.indexOfFirst { it.recommended })
    }

    @Test
    fun `nothing without at least two painted lanes`() {
        assertNull(lanePlan(listOf(glyph("road-arrow-left", 20.0, -1.5)), at, 0.0, ManeuverKind.Left))
        assertNull(lanePlan(approach, at, 90.0, ManeuverKind.Left))
    }

    private val divided = listOf(
        RoadGlyph("road-arrow-right", 265.0, Coordinates(40.720362, -73.993781)),
        RoadGlyph("road-arrow-through", 265.0, Coordinates(40.720332, -73.993778)),
        RoadGlyph("road-arrow-through", 265.0, Coordinates(40.720301, -73.993775)),
        RoadGlyph("road-arrow-left", 265.0, Coordinates(40.720271, -73.993772)),
        RoadGlyph("road-arrow-left", 292.0, Coordinates(40.720183, -73.993466)),
        RoadGlyph("road-arrow-through", 292.0, Coordinates(40.720211, -73.993451)),
        RoadGlyph("road-arrow-through", 292.0, Coordinates(40.720239, -73.993436)),
        RoadGlyph("road-arrow-right", 292.0, Coordinates(40.720268, -73.993421)),
    )
    private val dividedPlan = lanePlan(divided, Coordinates(40.720302, -73.993994), 265.0, ManeuverKind.SlightRight)!!

    @Test
    fun `at a divided crossroad reads only the row nearest the stop line`() {
        assertEquals(listOf("left", "through", "through", "right"), dividedPlan.lanes.map { it.arrows.joinToString("+") })
    }

    @Test
    fun `a bend onto the road ahead keeps to the through lanes`() {
        assertEquals(listOf(false, true, true, false), dividedPlan.lanes.map { it.valid })
        assertEquals(2, dividedPlan.lanes.indexOfFirst { it.recommended })
    }

    @Test
    fun `a slight turn uses lanes painted for it ahead of the through lanes`() {
        val lanes = listOf(glyph("road-arrow-through", 20.0, -1.5), glyph("road-arrow-slight-right", 20.0, 1.5))
        assertEquals(listOf(false, true), lanePlan(lanes, at, 0.0, ManeuverKind.SlightRight)!!.lanes.map { it.valid })
    }

    @Test
    fun `a slight turn turns off with the turning lanes when nothing goes ahead`() {
        val lanes = listOf(glyph("road-arrow-left", 20.0, -1.5), glyph("road-arrow-right", 20.0, 1.5))
        assertEquals(listOf(false, true), lanePlan(lanes, at, 0.0, ManeuverKind.SlightRight)!!.lanes.map { it.valid })
    }

    @Test
    fun `laneHint names the lanes to use only when some do not work`() {
        assertEquals(LaneHint(LaneSide.Right, 1), laneHint(lanePlan(approach, at, 0.0, ManeuverKind.Right)!!))
        assertEquals(LaneHint(LaneSide.Left, 1), laneHint(lanePlan(approach, at, 0.0, ManeuverKind.Left)!!))
        assertEquals(LaneHint(LaneSide.Right, 3), laneHint(lanePlan(approach, at, 0.0, ManeuverKind.Straight)!!))
    }

    @Test
    fun `lights only the arrow a turn uses, drawn over the others`() {
        val strokes = laneStrokes(Lane(listOf("left", "through"), valid = true, recommended = true), ManeuverKind.Left)
        assertEquals(listOf("through" to false, "left" to true), strokes.map { it.arrow to it.lit })
    }

    @Test
    fun `lights the through arrow of a shared lane for a bend onto the road ahead`() {
        val strokes = laneStrokes(Lane(listOf("through", "right"), valid = true, recommended = true), ManeuverKind.SlightRight)
        assertEquals(listOf("through"), strokes.filter { it.lit }.map { it.arrow })
    }

    @Test
    fun `mirrors left arrows from the right-hand drawings`() {
        val left = laneStrokes(Lane(listOf("left"), valid = true, recommended = false), ManeuverKind.Left).single()
        val right = laneStrokes(Lane(listOf("right"), valid = true, recommended = false), ManeuverKind.Right).single()
        assertTrue(left.mirrored)
        assertEquals(right.d, left.d)
        assertFalse(right.mirrored)
    }

    @Test
    fun `leaves a lane that does not lead on to the maneuver unlit`() {
        assertFalse(laneStrokes(Lane(listOf("through", "right"), valid = false, recommended = false), ManeuverKind.Left).any { it.lit })
    }

    @Test
    fun `lights a valid lane whole when none of its arrows names the maneuver`() {
        assertTrue(laneStrokes(Lane(listOf("through"), valid = true, recommended = false), ManeuverKind.Arrive).all { it.lit })
    }
}
