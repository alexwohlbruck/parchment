package app.parchment.lib.guidance

import app.parchment.lib.directions.webTranslate
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.VoiceFixtures.cityDrive
import app.parchment.lib.guidance.VoiceFixtures.gridWalk
import app.parchment.lib.guidance.VoiceFixtures.instruction
import app.parchment.lib.guidance.VoiceFixtures.polyline
import app.parchment.lib.guidance.VoiceFixtures.puckAt
import app.parchment.lib.guidance.VoiceFixtures.withStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementsTest {
    private val t = webTranslate()

    private data class Heard(val s: Double, val a: Announcement)

    /** Drive the whole route at a steady speed, collecting every prompt. */
    private fun drive(route: NavRoute, speed: Double, step: Double = 2.0): List<Heard> {
        val announcer = Announcer(route, null)
        val heard = mutableListOf<Heard>()
        var s = 0.0
        while (s <= route.length) {
            announcer.update(puckAt(route, s, speed)).forEach { heard += Heard(s, it) }
            s += step
        }
        return heard
    }

    private fun List<Announcement>.maneuver() = filterIsInstance<Announcement.Maneuver>().firstOrNull()

    private fun twoStreets(mode: String, first: Double, second: Double, startStreet: String? = null): NavRoute {
        val geometry = polyline(0.0 to first, 90.0 to second)
        val turnAt = (first / 10).toInt()
        return buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = mode,
                    geometry = geometry,
                    instructions = listOf(
                        instruction("start", geometry[0], first, streetName = startStreet),
                        instruction("turn", geometry[turnAt], second, modifier = "right"),
                        instruction("destination", geometry.last()),
                    ),
                ),
            ),
        )
    }

    @Test fun `lead distances grow with speed and never drop below the mode floor`() {
        assertTrue(leadDistances("driving", 30.0).approach > leadDistances("driving", 10.0).approach)
        assertEquals(leadDistances("driving", 13.9).approach, leadDistances("driving", 0.0).approach, 0.0)
        assertNull(leadDistances("walking", 1.4).prepare)
    }

    @Test fun `announces each turn once, approach before now, then arrival`() {
        val heard = drive(buildNavRoute(listOf(cityDrive())), 12.0)
        val turns = heard.map { it.a }.filterIsInstance<Announcement.Maneuver>()
        for (index in listOf(1, 2)) {
            val phases = turns.filter { it.step.index == index }.map { it.phase }
            assertEquals(listOf(AnnouncementPhase.Approach, AnnouncementPhase.Now), phases.takeLast(2))
            assertEquals(phases.size, phases.toSet().size)
        }
        assertEquals(1, heard.count { it.a is Announcement.Arrived })
    }

    @Test fun `speaks the turn-now prompt shortly before the turn`() {
        val now = drive(buildNavRoute(listOf(cityDrive())), 12.0)
            .first { (it.a as? Announcement.Maneuver)?.let { m -> m.phase == AnnouncementPhase.Now && m.step.index == 1 } == true }
        assertTrue(600 - now.s > 10)
        assertTrue(600 - now.s < 110)
    }

    @Test fun `a long straight gets a continue prompt`() {
        val heard = drive(twoStreets("driving", 6000.0, 500.0, "I 85"), 30.0, 5.0)
        assertEquals(AnnouncementPhase.Continue, (heard[0].a as Announcement.Maneuver).phase)
        assertTrue(heard.any { (it.a as? Announcement.Maneuver)?.phase == AnnouncementPhase.Prepare })
    }

    @Test fun `a long block on foot gets a continue prompt`() {
        fun continues(route: NavRoute) = drive(route, 1.4).count { (it.a as? Announcement.Maneuver)?.phase == AnnouncementPhase.Continue }
        assertEquals(1, continues(gridWalk()))
        assertEquals(0, continues(twoStreets("walking", 300.0, 300.0)))
    }

    @Test fun `tells left from right of the final heading`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 300.0))))
        val end = pointAt(route, route.length)
        assertEquals(RoadSide.Right, destinationSide(route, projectLatLng(end, 15.0, 90.0, 1.0)))
        assertEquals(RoadSide.Left, destinationSide(route, projectLatLng(end, 15.0, 270.0, 1.0)))
        assertNull(destinationSide(route, projectLatLng(end, 15.0, 0.0, 1.0)))
    }

    private val city = buildNavRoute(listOf(cityDrive()))
    private val right = city.steps[1]
    private val left = city.steps[2]

    @Test fun `says the distance and the action mid-sentence`() {
        val step = right.copy(instruction = right.instruction.copy(streetName = "Market St"))
        assertEquals("In 500 feet, turn right onto Market St", announcementText(Announcement.Maneuver(AnnouncementPhase.Approach, step, 160.0), false, t))
    }

    @Test fun `chains a close follow-up turn`() {
        assertEquals("Turn right, then turn left", announcementText(Announcement.Maneuver(AnnouncementPhase.Now, right, 20.0, then = left), false, t))
    }

    @Test fun `uses singular units and the destination side`() {
        assertEquals("In 1 mile, your destination is on the left", announcementText(Announcement.Arrive(1609.0, RoadSide.Left), false, t))
    }

    @Test fun `gives the route heading immediately without a position update, once per route`() {
        val route = buildNavRoute(listOf(cityDrive(startStreet = "Main Street")))
        val announcer = Announcer(route, null)
        val initial = announcer.start() as Announcement.Start
        assertEquals(Cardinal.North, initial.heading)
        assertEquals("Main Street", initial.road)
        assertEquals("Head north on Main Street", announcementText(initial, true, t))
        assertNull(announcer.start())
        assertEquals(emptyList<Announcement>(), announcer.update(puckAt(route, 0.0, 0.0)))
        announcer.setRoute(route)
        assertTrue(announcer.start() is Announcement.Start)
    }

    @Test fun `gives a heading without inventing a street when instructions are absent`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "walking", geometry = polyline(90.0 to 500.0))))
        assertEquals("Head east", announcementText(Announcer(route, null).start()!!, true, t))
    }

    @Test fun `speaks an immediate opening turn instead of telling the traveller to go straight`() {
        val input = cityDrive()
        val opening = input.instructions[0].copy(type = "turn", modifier = "right", streetName = "Main Street")
        val route = buildNavRoute(listOf(input.copy(instructions = listOf(opening) + input.instructions.drop(1))))
        assertEquals("Turn right onto Main Street", announcementText(Announcer(route, null).start()!!, true, t))
    }

    @Test fun `does not repeat a long-straight continuation immediately after the opening instruction`() {
        val route = twoStreets("driving", 6000.0, 500.0, "I 85")
        val announcer = Announcer(route, null)
        assertEquals("Head north on I 85", announcementText(announcer.start()!!, true, t))
        assertEquals(emptyList<Announcement>(), announcer.update(puckAt(route, 0.0, 0.0)))
        assertNotNull(announcer.update(puckAt(route, 5000.0, 20.0)).maneuver())
    }

    @Test fun `does not speak an opening direction for an empty route`() {
        assertNull(Announcer(buildNavRoute(emptyList()), null).start())
    }

    @Test fun `combines turns at a slow chosen rate and spends their separate prompts`() {
        val route = city.withStep(2) { it.copy(startDistance = 750.0) }
        val slow = Announcer(route, null, { _, _ -> 8 / 0.75 })
        val fast = Announcer(route, null, { _, _ -> 8 / 1.5 })
        assertNull(Announcer(route, null, { _, _ -> 8 / 0.75 }).update(puckAt(route, 580.0, 1.4)).maneuver()!!.then)
        val walkingRoute = buildNavRoute(listOf(cityDrive(mode = "walking"))).withStep(2) { it.copy(startDistance = 750.0) }
        assertNull(Announcer(walkingRoute, null, { _, _ -> 8 / 0.75 }).update(puckAt(walkingRoute, 590.0, 1.4)).maneuver()!!.then)
        val combined = slow.update(puckAt(route, 440.0, 20.0)).maneuver()!!
        assertEquals(AnnouncementPhase.Now, combined.phase)
        assertEquals(2, combined.then?.index)
        assertNull(fast.update(puckAt(route, 440.0, 20.0)).maneuver()!!.then)
        var s = 442.0
        while (s < 750) {
            assertTrue(slow.update(puckAt(route, s, 20.0)).filterIsInstance<Announcement.Maneuver>().none { it.step.index == 2 })
            s += 2
        }
        slow.setRoute(route)
        assertTrue(slow.update(puckAt(route, 650.0, 20.0)).filterIsInstance<Announcement.Maneuver>().any { it.step.index == 2 })
    }

    @Test fun `combines the opening direction with an imminent turn in one localized phrase`() {
        val route = city.withStep(1) { it.copy(startDistance = 120.0) }
        val announcer = Announcer(route, null, { a, _ -> speechDuration(announcementText(a, true, t), 1.0) })
        val opening = announcer.start() as Announcement.Start
        assertEquals(1, opening.then?.index)
        assertTrue(Regex("Head north, then in .*turn right").containsMatchIn(announcementText(opening, true, t)))
        assertNull(announcer.update(puckAt(route, 30.0, 13.9)).maneuver())
    }

    @Test fun `keeps distant turns and different route segments separate`() {
        assertNull((Announcer(city, null).start() as Announcement.Start).then)
        val route = city.withStep(2) { it.copy(startDistance = 650.0, segmentIndex = 1) }
        assertNull(Announcer(route, null).update(puckAt(route, 440.0, 20.0)).maneuver()!!.then)
    }
}
