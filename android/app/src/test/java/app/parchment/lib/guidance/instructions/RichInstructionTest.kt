package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.RoadLabel
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.StepCrossing
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.instructions.RichFixtures.city
import app.parchment.lib.guidance.instructions.RichFixtures.edge
import app.parchment.lib.guidance.instructions.RichFixtures.geometry
import app.parchment.lib.guidance.instructions.RichFixtures.plan
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.directions.RouteHazard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's rich-instruction.test.ts. */
class RichInstructionTest {
    private val t = webTranslate()
    private val tEs = webTranslate("es-ES")

    private fun turnRight(route: NavRoute, from: Double = 300.0, speed: Double = 12.0, lanes: LanePlan? = null) =
        richInstruction(route, route.steps[1], InstructionContext(from, speed, lanes))

    private fun lights(vararg s: Double) = s.map { "traffic_signals" to it }

    // Landmark anchors

    @Test fun `a light at the turn`() {
        assertEquals("At the light, turn right onto Trade Street", voiceText(turnRight(city(lights(596.0))), t))
    }

    @Test fun `counts lights from the traveller`() {
        val route = city(lights(420.0, 596.0))
        assertEquals("At the second light, turn right onto Trade Street", voiceText(turnRight(route), t))
        assertEquals("At the light, turn right onto Trade Street", voiceText(turnRight(route, from = 450.0), t))
    }

    @Test fun `a light just before the turn`() {
        assertEquals("After the light, turn right onto Trade Street", voiceText(turnRight(city(lights(530.0))), t))
    }

    @Test fun `counts the lights to pass before the turn`() {
        val route = city(lights(350.0, 450.0, 530.0))
        assertEquals("After the third light, turn right onto Trade Street", voiceText(turnRight(route), t))
        assertEquals("Después del tercer semáforo, gira a la derecha hacia Trade Street", voiceText(turnRight(route), tEs))
        assertEquals("After the light, turn right onto Trade Street", voiceText(turnRight(route, from = 470.0), t))
        val many = city(lights(150.0, 250.0, 350.0, 450.0, 530.0))
        assertNotEquals(AnchorKind.TrafficSignals, turnRight(many, from = 100.0).anchor?.kind)
    }

    @Test fun `never names one of two lights close together`() {
        assertNull(turnRight(city(lights(565.0, 596.0))).anchor)
        assertNotEquals(AnchorKind.TrafficSignals, turnRight(city(lights(400.0, 430.0, 596.0))).anchor?.kind)
    }

    @Test fun `stop and yield signs`() {
        assertEquals("At the stop sign, turn right onto Trade Street", voiceText(turnRight(city(listOf("stop" to 598.0))), t))
        assertEquals("After the yield sign, turn right onto Trade Street", voiceText(turnRight(city(listOf("give_way" to 540.0))), t))
    }

    @Test fun `walkers are not told about stop signs`() {
        assertNull(turnRight(city(listOf("stop" to 598.0), mode = "walking"), speed = 1.4).anchor)
    }

    @Test fun `a bridge that ends just before the turn`() {
        val route = city(edges = listOf(edge(400.0, 540.0) { copy(roadEnvironment = "bridge") }))
        assertEquals("After the bridge, turn right onto Trade Street", voiceText(turnRight(route), t))
    }

    @Test fun `the intersection just ahead, when the turn is past it`() {
        assertEquals("Go past this intersection, then turn right onto Trade Street", voiceText(turnRight(city(lights(470.0)), from = 420.0), t))
    }

    @Test fun `an overpass just before the turn`() {
        val route = city(edges = listOf(edge(520.0, 530.0) { copy(overpass = "road") }))
        assertEquals("Go under the overpass, then turn right onto Trade Street", voiceText(turnRight(route), t))
        assertEquals("Pasa por debajo del paso elevado y luego gira a la derecha hacia Trade Street", voiceText(turnRight(route), tEs))
        assertEquals("After the overpass", bannerCue(turnRight(route), t))
    }

    @Test fun `never names one of two overpasses before the turn`() {
        val route = city(edges = listOf(edge(420.0, 430.0) { copy(overpass = "rail") }, edge(520.0, 530.0) { copy(overpass = "road") }))
        assertNull(turnRight(route).anchor)
    }

    @Test fun `prefers the light the turn is at over a bridge before it`() {
        val anchor = turnRight(city(lights(596.0), listOf(edge(400.0, 540.0) { copy(roadEnvironment = "bridge") }))).anchor
        assertEquals(AnchorKind.TrafficSignals to AnchorRelation.At, anchor?.kind to anchor?.relation)
    }

    // Road shape

    @Test fun `a fork`() {
        assertEquals("At the fork, bear right onto Trade Street", voiceText(turnRight(city(right = { copy(type = "continue", modifier = "slight-right") })), t))
    }

    @Test fun `the end of the road, where no lane goes straight on`() {
        val lanes = plan(listOf("left") to false, listOf("right") to true)
        assertEquals("At the end of the road, turn right onto Trade Street", voiceText(turnRight(city(), lanes = lanes), t, lanes = false))
    }

    @Test fun `straight on to stay on the same road`() {
        val route = city(right = { copy(type = "continue", modifier = "straight", streetName = "Tryon Street") })
        assertEquals("Continue straight to stay on Tryon Street", voiceText(turnRight(route), t))
    }

    // Lanes

    @Test fun `one lane, counted from the nearer edge`() {
        val lanes = plan(listOf("through") to false, listOf("through") to false, listOf("right") to true, listOf("right", "through") to false)
        assertEquals("Use the second lane from the right to turn right onto Trade Street", voiceText(turnRight(city(), lanes = lanes), t))
    }

    @Test fun `a pair of lanes on one side`() {
        val lanes = plan(listOf("through", "right") to true, listOf("right") to true, listOf("through") to false)
        assertEquals("Use either of the two left lanes to turn right onto Trade Street", voiceText(turnRight(city(), lanes = lanes), t))
    }

    @Test fun `the middle lane`() {
        val lanes = plan(listOf("left") to false, listOf("through", "right") to true, listOf("right", "through") to false)
        assertEquals("Use the middle lane to turn right onto Trade Street", voiceText(turnRight(city(), lanes = lanes), t))
    }

    // Signs and exits

    @Test fun `a numbered exit toward its destination`() {
        val route = city(right = { copy(type = "continue", modifier = "slight-right", exitRef = "12", destination = "Brooklyn", streetName = null) })
        assertEquals("Take exit 12 toward Brooklyn", voiceText(turnRight(route), t))
        assertEquals("Exit 12 · Brooklyn", bannerCue(turnRight(route), t))
    }

    @Test fun `an unnumbered exit off a motorway`() {
        val route = city(
            right = { copy(type = "continue", modifier = "slight-right", streetName = null) },
            edges = listOf(edge(0.0, 600.0) { copy(roadClass = "motorway") }, edge(600.0, 1000.0) { copy(roadClass = "motorway_link") }),
        )
        assertEquals("Take the exit on the right", voiceText(turnRight(route), t))
    }

    @Test fun `keeping to one side, following the signs`() {
        val route = city(right = { copy(type = "continue", modifier = "slight-right", destination = "Downtown") })
        assertEquals("Keep right, following signs for Downtown", voiceText(turnRight(route), t))
    }

    // Chained maneuvers

    @Test fun `a second turn right after the first`() {
        val route = city()
        val first = richInstruction(route, route.steps[1], InstructionContext(580.0, 12.0))
        val next = richInstruction(route, route.steps[2], InstructionContext(600.0, 12.0))
        assertEquals("Turn right onto Trade Street, then immediately turn left onto College Street", voiceText(chained(first, next, 30.0, 12.0), t))
        assertEquals("Turn right onto Trade Street, then turn left onto College Street", voiceText(chained(first, next, 300.0, 12.0), t))
    }

    @Test fun `a keep straight after a turn`() {
        val route = city(left = { copy(type = "continue", modifier = "slight-left", streetName = "Trade Street") })
        val first = richInstruction(route, route.steps[1], InstructionContext(580.0, 12.0))
        val next = richInstruction(route, route.steps[2], InstructionContext(600.0, 12.0))
        assertEquals("After turning right, keep left to stay on Trade Street", voiceText(chained(first, next, 30.0, 12.0), t))
    }

    // Roundabouts

    private fun roundabout(legs: List<Pair<Double, Double>>, exitNumber: Int): NavRoute {
        val points = polyline(legs)
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "driving",
                    geometry = points,
                    instructions = listOf(
                        instruction("start", points[0], 300.0, 30.0),
                        instruction("roundabout", points[30], 40.0, 8.0, streetName = "Main Street").copy(exitNumber = exitNumber),
                        instruction("destination", points.last()),
                    ),
                ),
            ),
        )
    }

    @Test fun `the exit to take, by its ordinal`() {
        val route = roundabout(listOf(0.0 to 300.0, 45.0 to 20.0, 90.0 to 20.0, 90.0 to 300.0), 3)
        val instruction = richInstruction(route, route.steps[1], InstructionContext(100.0, 10.0))
        assertEquals("Enter the roundabout and take the third exit onto Main Street", voiceText(instruction, t))
        assertEquals("Entra en la rotonda y toma la tercera salida hacia Main Street", voiceText(instruction, tEs))
    }

    @Test fun `straight through`() {
        val route = roundabout(listOf(0.0 to 300.0, 40.0 to 20.0, -40.0 to 20.0, 0.0 to 300.0), 2)
        assertEquals("Continue straight through the roundabout", voiceText(richInstruction(route, route.steps[1], InstructionContext(100.0, 10.0)), t))
    }

    // Arrival

    private fun arrive(side: RoadSide? = null, home: Boolean = false) = city().let { richInstruction(it, it.steps[3], InstructionContext(1400.0, 10.0, destinationSide = side, home = home)) }

    @Test fun `the side the destination is on`() {
        assertEquals("You have arrived. Your destination is on the left", voiceText(arrive(RoadSide.Left), t))
    }

    @Test fun `welcomes the traveller home`() {
        assertEquals("Welcome home. Your destination is on the right", voiceText(arrive(RoadSide.Right, home = true), t))
        assertEquals("Bienvenido a casa", voiceText(arrive(home = true), tEs))
    }

    // On foot

    private fun walk(
        edges: List<RouteEdgeSegment> = emptyList(),
        right: app.parchment.lib.directions.RouteInstruction.() -> app.parchment.lib.directions.RouteInstruction = { this },
        left: app.parchment.lib.directions.RouteInstruction.() -> app.parchment.lib.directions.RouteInstruction = { this },
        hazards: List<Pair<String, Double>> = emptyList(),
    ) = city(hazards, edges, right, left, mode = "walking")

    private val unnamed: app.parchment.lib.directions.RouteInstruction.() -> app.parchment.lib.directions.RouteInstruction = { copy(streetName = null) }

    private fun step(route: NavRoute) = richInstruction(route, route.steps[1], InstructionContext(560.0, 1.4))

    /** 1200 m north along a path, with a step straight on at 600 m. */
    private fun ahead(edges: List<RouteEdgeSegment>, streetName: String? = null): NavRoute {
        val line = polyline(0.0 to 1200.0)
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 600.0, 430.0),
                        instruction("continue", line[60], 600.0, 430.0, modifier = "straight", streetName = streetName),
                        instruction("destination", line[120]),
                    ),
                    edgeSegments = edges,
                ),
            ),
        )
    }

    @Test fun `stairs on the side of the turn`() {
        assertEquals("Take the stairs on your right", voiceText(step(walk(listOf(edge(600.0, 640.0) { copy(roadClass = "steps") }), right = unnamed)), t))
    }

    @Test fun `a pedestrian bridge`() {
        val route = walk(listOf(edge(600.0, 700.0) { copy(roadClass = "footway", roadEnvironment = "bridge") }), right = unnamed)
        assertEquals("Use the pedestrian bridge", voiceText(step(route), t))
    }

    @Test fun `an ordinary crossing is at the crosswalk, light or not`() {
        val route = ahead(listOf(edge(0.0, 600.0) { copy(roadClass = "path") }, edge(600.0, 615.0) { copy(roadClass = "footway", crossing = "traffic_signals") }))
        assertEquals("Cross at the crosswalk", voiceText(step(route), t))
        assertEquals("Cruza por el paso de peatones", voiceText(step(route), tEs))
    }

    @Test fun `a crossing names the road it crosses`() {
        fun crossing(value: String) = ahead(listOf(edge(600.0, 615.0) { copy(roadClass = "footway", crossing = value, crossingName = "7th Avenue") }))
        assertEquals("Cross 7th Avenue at the crosswalk", voiceText(step(crossing("traffic_signals")), t))
        assertEquals("Cruza 7th Avenue por el paso de peatones", voiceText(step(crossing("marked")), tEs))
        assertEquals("Cross 7th Avenue carefully, there's no crosswalk", voiceText(step(crossing("unmarked")), t))
    }

    @Test fun `a turn onto a street says nothing of crossing the one it leaves`() {
        val route = walk(listOf(edge(612.0, 625.0) { copy(roadClass = "footway", crossing = "marked") }))
        assertEquals("Turn right onto Trade Street", voiceText(step(route), t))
        assertNull(bannerCue(step(route), t))
    }

    @Test fun `turning at a light without crossing first is before it`() {
        val route = walk(listOf(edge(612.0, 625.0) { copy(roadClass = "footway", crossing = "traffic_signals") }))
        assertEquals("Turn right before the light onto Trade Street", voiceText(step(route), t))
        assertEquals("Gira a la derecha antes del semáforo hacia Trade Street", voiceText(step(route), tEs))
        assertEquals("Before the light", bannerCue(step(route), t))
    }

    @Test fun `a light at the corner with no crosswalk on the way is before it`() {
        assertEquals("Turn right before the light onto Trade Street", voiceText(step(walk(hazards = lights(598.0))), t))
    }

    @Test fun `a turn onto a path says which street it then crosses, and the banner keeps the turn`() {
        val route = walk(listOf(edge(612.0, 625.0) { copy(roadClass = "footway", crossing = "traffic_signals", crossingName = "Church Street") }), right = unnamed)
        assertEquals("Turn right, then cross Church Street", voiceText(step(route), t))
        assertEquals("Turn right", bannerTitle(step(route), t))
        assertEquals("Cross Church Street", bannerCue(step(route), t))
    }

    /** North on Tryon, across Trade at the corner, then right onto Trade. */
    private fun acrossFirst(hazards: List<Pair<String, Double>> = emptyList(), crossing: String = "traffic_signals", island: Boolean? = null): NavRoute {
        val line = polyline(0.0 to 600.0, 0.0 to 15.0, 90.0 to 400.0)
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = line,
                    instructions = listOf(
                        instruction("start", line[0], 600.0, 430.0, streetName = "Tryon Street"),
                        instruction("continue", line[60], 15.0, 10.0, modifier = "straight"),
                        instruction("turn", line[62], 400.0, 290.0, modifier = "right", streetName = "Trade Street"),
                        instruction("destination", line.last()),
                    ),
                    hazards = hazards.map { (kind, s) -> RouteHazard(kind, "low", s, coordinate = line[0]) },
                    edgeSegments = listOf(edge(600.0, 615.0) { copy(roadClass = "footway", crossing = crossing, crossingName = "Trade Street", crossingIsland = island) }),
                ),
            ),
        )
    }

    @Test fun `crossing the street turned onto first, then turning onto it`() {
        val route = acrossFirst(crossing = "marked")
        assertEquals("Cross Trade Street, then turn right onto it", voiceText(step(route), t))
        assertEquals("Cruza Trade Street y luego gira a la derecha por esa calle", voiceText(step(route), tEs))
    }

    @Test fun `crossing at the light first, then turning, is after it`() {
        val route = acrossFirst(lights(605.0))
        assertEquals("Turn right after the light onto Trade Street", voiceText(step(route), t))
        assertEquals("Gira a la derecha después del semáforo hacia Trade Street", voiceText(step(route), tEs))
        assertEquals("Trade Street", bannerTitle(step(route), t))
        assertEquals("After the light", bannerCue(step(route), t))
    }

    @Test fun `a signalled crossing with its own instructions keeps them`() {
        val route = acrossFirst(island = true)
        assertEquals("Cross Trade Street to the median, then wait for the next light, then turn right onto it", voiceText(step(route), t))
        assertNull(step(route).anchor)
    }

    @Test fun `a turn onto a road through a signalled junction stays a turn`() {
        val ride = city(edges = listOf(edge(600.0, 1000.0) { copy(roadClass = "tertiary", crossing = "traffic_signals") }), mode = "cycling")
        assertEquals("Turn right onto Trade Street", voiceText(step(ride), t))
    }

    @Test fun `entering a park`() {
        val park = edge(600.0, 1000.0) { copy(roadClass = "path", inPark = true) }
        assertEquals("Enter Freedom Park and follow the path", voiceText(step(ahead(listOf(park.copy(parkName = "Freedom Park")))), t))
        val turn = walk(listOf(park), right = unnamed)
        assertEquals("Turn right into the park", voiceText(step(turn), t))
        assertEquals("Gira a la derecha para entrar en el parque", voiceText(step(turn), tEs))
    }

    @Test fun `turning across a plaza, toward where it leads`() {
        val plaza = edge(600.0, 1000.0) { copy(roadClass = "pedestrian", plaza = true) }
        val named = walk(listOf(plaza), right = { copy(streetName = "Foley Square") })
        assertEquals("Turn right across Foley Square toward College Street", voiceText(step(named), t))
        assertEquals("Gira a la derecha y cruza Foley Square en dirección a College Street", voiceText(step(named), tEs))
        assertEquals("Foley Square", bannerTitle(step(named), t))
        assertEquals("Turn right across the plaza toward College Street", bannerTitle(step(walk(listOf(plaza), right = unnamed)), t))
    }

    @Test fun `a gentle turn into a plaza just crosses it`() {
        val route = walk(listOf(edge(600.0, 1000.0) { copy(roadClass = "pedestrian", plaza = true) }), right = { copy(type = "continue", modifier = "slight-right", streetName = null) })
        assertEquals("Cross the plaza toward College Street", voiceText(step(route), t))
    }

    @Test fun `a turn already inside a plaza or park does not enter it again`() {
        assertNull(step(walk(listOf(edge(500.0, 1000.0) { copy(roadClass = "pedestrian", plaza = true) }), right = unnamed)).plaza)
        assertNull(step(walk(listOf(edge(500.0, 1000.0) { copy(roadClass = "path", inPark = true) }), right = unnamed)).park)
    }

    @Test fun `stairs straight ahead`() {
        val route = ahead(listOf(edge(0.0, 600.0) { copy(roadClass = "path") }, edge(600.0, 1200.0) { copy(roadClass = "steps") }))
        assertEquals("Take the stairs", voiceText(step(route), t))
    }

    @Test fun `a sidewalk takes the name of the street it runs beside`() {
        val turn = walk(listOf(edge(600.0, 1000.0) { copy(roadClass = "footway", streetName = "Trade Street", streetNameSource = "geometry") }), right = unnamed)
        assertEquals("Turn right onto Trade Street", voiceText(step(turn), t))
    }

    @Test fun `sets off along the street beside an unnamed sidewalk`() {
        val route = buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "walking",
                    geometry = geometry,
                    instructions = listOf(instruction("start", geometry[0], 600.0, 430.0), instruction("destination", geometry[60])),
                    edgeSegments = listOf(edge(0.0, 600.0) { copy(roadClass = "footway", streetName = "Tryon Street", streetNameSource = "geometry") }),
                ),
            ),
        )
        assertEquals("Head north along Tryon Street", voiceText(departure(route, route.steps[0]), t))
    }

    @Test fun `sets off across a plaza`() {
        val route = ahead(listOf(edge(0.0, 600.0) { copy(roadClass = "pedestrian", plaza = true) }))
        assertEquals("Head north across the plaza", voiceText(departure(route, route.steps[0]), t))
        assertEquals("Ve hacia el norte cruzando la plaza", voiceText(departure(route, route.steps[0]), tEs))
    }

    @Test fun `sets off along the road toward the first street ahead`() {
        val route = walk()
        assertEquals("Head along Tryon Street toward Trade Street", voiceText(departure(route, route.steps[0]), t))
        assertEquals("Ve por Tryon Street en dirección a Trade Street", voiceText(departure(route, route.steps[0]), tEs))
        val crossed = walk(listOf(edge(300.0, 315.0) { copy(roadClass = "footway", crossing = "marked", crossingName = "5th Street") }))
        assertEquals("Head along Tryon Street toward 5th Street", voiceText(departure(crossed, crossed.steps[0]), t))
    }

    @Test fun `an unnamed path is named by where it leads`() {
        val path = edge(600.0, 1000.0) { copy(roadClass = "path") }
        assertEquals("Turn right onto the path toward College Street", voiceText(step(walk(listOf(path), right = unnamed)), t))
        val park = walk(listOf(path.copy(endDistance = 900.0), edge(900.0, 1500.0) { copy(roadClass = "path", inPark = true, parkName = "Marshall Park") }), right = unnamed, left = unnamed)
        assertEquals("Turn right onto the path toward Marshall Park", voiceText(step(park), t))
    }

    @Test fun `a fork in the park keeps toward where its branch leads`() {
        val route = walk(
            listOf(
                edge(0.0, 1500.0) { copy(roadClass = "path", inPark = true, parkName = "Freedom Park") },
                edge(800.0, 812.0) { copy(roadClass = "footway", crossing = "marked", crossingName = "East Boulevard") },
            ),
            right = { copy(type = "continue", modifier = "slight-right", streetName = null) },
        )
        assertEquals("At the fork, keep right toward East Boulevard", voiceText(step(route), t))
    }

    @Test fun `a fork whose branch is a crosswalk is the crossing`() {
        val route = walk(
            listOf(edge(600.0, 612.0) { copy(roadClass = "footway", crossing = "marked", crossingName = "Kings Drive") }),
            right = { copy(type = "continue", modifier = "slight-right", streetName = null) },
        )
        assertEquals("Cross Kings Drive at the crosswalk", voiceText(step(route), t))
    }

    @Test fun `a fork onto a path tagged with a crossing it passes is a path`() {
        val route = walk(
            listOf(edge(600.0, 1000.0) { copy(roadClass = "footway", crossing = "unmarked") }),
            right = { copy(type = "continue", modifier = "slight-right", streetName = null) },
            left = unnamed,
        )
        assertEquals("At the fork, bear right onto the path", voiceText(step(route), t))
    }

    // Crossing words

    private fun cross(way: Action.Crosswalk) = RichInstruction(way, ManeuverKind.Straight)

    @Test fun `the light only where it says which crossing`() {
        assertEquals("Cross Franklin Avenue at the crosswalk", voiceText(cross(Action.Crosswalk(signals = true, road = "Franklin Avenue")), t))
        assertEquals("Cross Franklin Avenue at the light", voiceText(cross(Action.Crosswalk(signals = true, light = true, road = "Franklin Avenue")), t))
        assertEquals(
            "Cross Madison Avenue at the light at East 40th Street",
            voiceText(cross(Action.Crosswalk(signals = true, light = true, road = "Madison Avenue", at = "East 40th Street")), t),
        )
        assertEquals("Cruza Madison Avenue a la altura de East 40th Street", voiceText(cross(Action.Crosswalk(signals = true, road = "Madison Avenue", at = "East 40th Street")), tEs))
    }

    @Test fun `both streets of a diagonal corner`() {
        assertEquals("Cross Bedford Avenue, then Sterling Place", voiceText(cross(Action.Crosswalk(signals = true, road = "Bedford Avenue", then = "Sterling Place")), t))
    }

    @Test fun `how to make the crossing`() {
        assertEquals("Cross Flatbush Avenue to the median, then wait for the next light", voiceText(cross(Action.Crosswalk(signals = true, road = "Flatbush Avenue", island = true)), t))
        assertEquals("Cross Ocean Avenue using the island halfway", voiceText(cross(Action.Crosswalk(signals = false, road = "Ocean Avenue", island = true)), t))
        assertEquals("Press the button to cross Atlantic Avenue", voiceText(cross(Action.Crosswalk(signals = true, road = "Atlantic Avenue", button = true)), t))
        assertEquals("Cross diagonally when all traffic stops", voiceText(cross(Action.Crosswalk(signals = true, diagonal = true)), t))
        assertEquals("Cruza con cuidado, no hay paso de peatones", voiceText(cross(Action.Crosswalk(signals = false, unmarked = true)), tEs))
        val turn = RichInstruction(
            Action.Turn(ManeuverKind.Left), ManeuverKind.Left, target = RoadLabel.Named("Clement Avenue"),
            crossing = StepCrossing(road = "Bay Street", signals = false, first = true, unmarked = true),
        )
        assertEquals("Carefully cross Bay Street, then turn left onto Clement Avenue", voiceText(turn, t))
    }

    @Test fun `doubling back to the light names the corner`() {
        val back = RichInstruction(
            Action.Turn(ManeuverKind.UTurn), ManeuverKind.UTurn, target = RoadLabel.Named("Sterling Place"),
            crossing = StepCrossing(signals = true, first = true, light = true, at = "Rogers Avenue"),
        )
        assertEquals("Cross at the light at Rogers Avenue, then head back along Sterling Place", voiceText(back, t))
    }

    @Test fun `Spanish counts lights with masculine ordinals and lanes with their own`() {
        val lanes = plan(listOf("through") to false, listOf("through") to false, listOf("right") to true, listOf("right", "through") to false)
        assertEquals(
            "En el segundo semáforo, usa el segundo carril por la derecha para girar a la derecha hacia Trade Street",
            voiceText(turnRight(city(lights(420.0, 596.0)), lanes = lanes), tEs),
        )
    }

    // Stairs

    private fun stairs(slope: Double, length: Double = 40.0) =
        walk(listOf(edge(600.0, 600.0 + length) { copy(roadClass = "steps", averageSlope = slope) }), right = unnamed)

    @Test fun `stairs say which way they go, keeping the side`() {
        assertEquals("Take the stairs up on your right", voiceText(step(stairs(10.0)), t))
        assertEquals("Take the stairs down on your right", voiceText(step(stairs(-25.0, 10.0)), t))
        assertEquals("Sube por las escaleras a tu derecha", voiceText(step(stairs(10.0)), tEs))
    }

    @Test fun `a rise too small for the elevation model to tell stays unsaid`() {
        assertEquals("Take the stairs on your right", voiceText(step(stairs(10.0, 5.0)), t))
    }

    @Test fun `indoor levels outrank the grade`() {
        val route = walk(
            listOf(
                edge(560.0, 600.0) { copy(roadClass = "footway", level = "1") },
                edge(600.0, 615.0) { copy(roadClass = "steps", averageSlope = 10.0) },
                edge(615.0, 700.0) { copy(roadClass = "footway", level = "0") },
            ),
            right = unnamed,
        )
        assertEquals("Take the stairs down to level 0", voiceText(step(route), t))
    }

    // Passages

    private fun through(build: RouteEdgeSegment.() -> RouteEdgeSegment) =
        walk(listOf(edge(500.0, 600.0) { copy(roadClass = "footway") }, edge(600.0, 700.0) { copy(roadClass = "footway").build() }), right = unnamed)

    @Test fun `a turn into a passage, an arcade or a building`() {
        assertEquals("Turn right into the passage", voiceText(step(through { copy(passage = "building") }), t))
        assertEquals("Turn right into the arcade", voiceText(step(through { copy(passage = "arcade") }), t))
        assertEquals("Turn right and go inside", voiceText(step(through { copy(passage = "indoor") }), t))
        assertEquals("Gira a la derecha y entra en el edificio", voiceText(step(through { copy(passage = "indoor") }), tEs))
    }

    @Test fun `a footway tunnel is an underpass`() {
        assertEquals("Turn right into the underpass", voiceText(step(through { copy(roadEnvironment = "tunnel") }), t))
    }

    @Test fun `already inside, a turn is a turn`() {
        val route = walk(listOf(edge(500.0, 700.0) { copy(roadClass = "footway", passage = "arcade") }), right = unnamed)
        assertEquals(Action.Turn(ManeuverKind.Right), step(route).action)
    }

    @Test fun `setting off inside, there is nothing to go into`() {
        val route = walk(listOf(edge(0.0, 100.0) { copy(roadClass = "footway", passage = "indoor") }))
        assertTrue(richInstruction(route, route.steps[0], InstructionContext(0.0, 1.4)).action !is Action.Passage)
    }

    // Bike lanes

    private fun ride(edges: List<RouteEdgeSegment>) = city(edges = edges, mode = "cycling")
    private fun turnLeft(route: NavRoute) = richInstruction(route, route.steps[2], InstructionContext(960.0, 5.0))
    private val track = edge(600.0, 1000.0) { copy(roadClass = "secondary", cycleway = "track", cyclewaySide = "right") }

    @Test fun `a bike lane on the far side of the road turned onto`() {
        val route = ride(listOf(edge(600.0, 1000.0) { copy(roadClass = "residential", cyclewaySide = "left", cycleway = "lane") }))
        assertEquals("Turn right onto Trade Street and use the bike lane on the left", voiceText(turnRight(route), t))
        assertEquals("Bike lane on the left", bannerCue(turnRight(route), t))
        assertEquals("Gira a la derecha hacia Trade Street y usa el carril bici de la izquierda", voiceText(turnRight(route), tEs))
    }

    @Test fun `says nothing of a lane on the near side, or one the rider is already in`() {
        assertNull(turnRight(ride(listOf(edge(600.0, 1000.0) { copy(cyclewaySide = "right") }))).bikeLane)
        assertNull(turnRight(ride(listOf(edge(0.0, 1000.0) { copy(cyclewaySide = "left") }))).bikeLane)
    }

    @Test fun `a left turn off a protected lane on a major road is made in two stages`() {
        assertEquals("Go straight across, then turn left onto College Street", voiceText(turnLeft(ride(listOf(track))), t))
        assertEquals("Two-stage turn", bannerCue(turnLeft(ride(listOf(track))), t))
        assertEquals("Cruza recto y luego gira a la izquierda hacia College Street", voiceText(turnLeft(ride(listOf(track))), tEs))
    }

    @Test fun `a painted lane, a side street or an unknown side is an ordinary turn`() {
        for (variant in listOf(track.copy(cycleway = "lane"), track.copy(roadClass = "residential"), track.copy(cyclewaySide = null))) {
            assertEquals(Action.Turn(ManeuverKind.Left), turnLeft(ride(listOf(variant))).action)
        }
    }
}
