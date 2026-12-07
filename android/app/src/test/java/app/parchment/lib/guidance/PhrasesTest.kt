package app.parchment.lib.guidance

import app.parchment.lib.directions.webTranslate
import org.junit.Assert.assertEquals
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
}
