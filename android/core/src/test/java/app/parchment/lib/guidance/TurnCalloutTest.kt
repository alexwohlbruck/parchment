package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.VoiceFixtures.instruction
import app.parchment.lib.guidance.VoiceFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Test

class TurnCalloutTest {
    @Test fun `names the road turned onto, on the side of the turn`() {
        val geometry = polyline(0.0 to 100.0, 270.0 to 100.0)
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "cycling",
                    geometry = geometry,
                    instructions = listOf(
                        instruction("depart", geometry[0], 100.0, streetName = "Sterling Place"),
                        instruction("turn", geometry[10], 100.0, modifier = "left", streetName = "Underhill Avenue"),
                        instruction("destination", geometry.last()),
                    ),
                ),
            ),
        )
        val step = route.steps.first { it.instruction.type == "turn" }
        val callout = turnCallout(route, step)
        assertEquals(RoadSide.Left, callout.side)
        assertEquals(ManeuverKind.Left, callout.kind)
        assertEquals(RoadLabel.Named("Underhill Avenue"), callout.road)
        assertEquals(step.startDistance, callout.at, 1e-6)
    }
}
