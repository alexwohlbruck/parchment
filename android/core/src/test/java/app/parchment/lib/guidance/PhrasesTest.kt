package app.parchment.lib.guidance

import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.transit.BoardingTarget
import app.parchment.lib.directions.ManeuverKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhrasesTest {
    private val t = webTranslate()
    private val mile = 1609.344

    @Test fun `miles in the fractions people say`() {
        assertEquals(
            listOf("a quarter mile", "half a mile", "three quarters of a mile", "1 mile", "a mile and a half", "2 and a half miles", "12 miles"),
            listOf(0.25, 0.6, 0.8, 1.0, 1.4, 2.6, 12.3).map { spokenDistance(it * mile, false, t) },
        )
        assertEquals("media milla", spokenDistance(0.6 * mile, false, webTranslate("es-ES")))
    }

    @Test fun `kilometres to the half, and feet and metres as the banner shows them`() {
        assertEquals(
            listOf("1 kilometer", "a kilometer and a half", "3 and a half kilometers", "4 kilometers"),
            listOf(1000.0, 1600.0, 3300.0, 4100.0).map { spokenDistance(it, true, t) },
        )
        assertEquals("650 feet", spokenDistance(200.0, false, t))
        assertEquals("400 meters", spokenDistance(420.0, true, t))
    }

    @Test fun `the handoff card names what's next and where it goes`() {
        val handoff = Handoff(from = 0, kind = HandoffKind.Park, nextMode = "walking", nextDuration = 180.0, nextEnd = "Cafe")
        assertEquals("Park, then walk 3 min to Cafe", handoffText(handoff, t))
        assertEquals("Park, then walk 3 min", announcementText(Announcement.Handoff(handoff.copy(nextEnd = null)), false, t))
    }

    private fun board(headsign: String? = null, direction: String? = null, boarding: BoardingCue? = null) =
        announcementText(Announcement.Transit(TransitEvent.Wait, "A", headsign, direction, "42 St", boarding), false, t)

    @Test fun `say the signed direction where the platform has one`() {
        assertEquals("Board the A, Uptown & The Bronx", board(headsign = "Inwood-207 St", direction = "Uptown & The Bronx"))
    }

    @Test fun `fall back to the terminal, then the line alone`() {
        assertEquals("Board the A toward Inwood-207 St", board(headsign = "Inwood-207 St"))
        assertEquals("Board the A", board())
    }

    @Test fun `say where to stand and what it lines the rider up with`() {
        val cue = BoardingCue("front", BoardingTarget("exit", "Canal St"), null)
        assertEquals("Board the A toward Far Rockaway. Board near the front for the Canal St exit", board(headsign = "Far Rockaway", boarding = cue))
        assertEquals("Board the A. Board near the front for the 7", board(boarding = cue.copy(target = BoardingTarget("transfer", "7"))))
        assertEquals("Board the A. Board near the front", board(boarding = cue.copy(target = null)))
    }

    @Test fun `with minutes to spare, send the rider along the platform first`() {
        val cue = BoardingCue("back", BoardingTarget("exit", "Canal St"), 270.0)
        assertEquals("Board the A. You have 4 min, walk to the back of the platform for the Canal St exit", board(boarding = cue))
        assertEquals("Board the A. You have 4 min, walk to the back of the platform", board(boarding = cue.copy(target = null)))
    }

    @Test fun `say the ride's other events with its line and stop`() {
        assertEquals("Get off at the next stop, 42 St", announcementText(Announcement.Transit(TransitEvent.AlightNext, "A", stop = "42 St"), false, t))
        assertEquals("Which bus are you on?", announcementText(Announcement.VehicleQuestion("bus"), false, t))
    }

    private fun say(text: String, said: String?, own: String = text, kind: ManeuverKind = ManeuverKind.Left) = unrepeated(text, own, said, kind, t)

    @Test fun `a turn already announced is only cued`() {
        assertEquals("Turn left", say("Turn left onto Lincoln Place", "In 110 feet, turn left onto Lincoln Place"))
        assertEquals("Turn left", say("At the light, turn left onto Lincoln Place", "At the light, turn left onto Lincoln Place"))
    }

    @Test fun `says nothing where even the cue was said`() {
        assertNull(say("Turn left", "In 110 feet, turn left"))
        assertNull(say("Cross at the light", "Cross at the light", kind = ManeuverKind.Straight))
    }

    @Test fun `keeps the maneuver chained after it`() {
        val text = "Turn left onto Lincoln Place, then turn right onto Rogers Avenue"
        assertEquals("Turn left, then turn right onto Rogers Avenue", say(text, "In 110 feet, turn left onto Lincoln Place", "Turn left onto Lincoln Place"))
    }

    @Test fun `anything new is said in full`() {
        assertEquals("Turn left onto Lincoln Place", say("Turn left onto Lincoln Place", null))
        assertEquals("Turn left onto Lincoln Place", say("Turn left onto Lincoln Place", "In 110 feet, turn left onto Sterling Place"))
    }
}
