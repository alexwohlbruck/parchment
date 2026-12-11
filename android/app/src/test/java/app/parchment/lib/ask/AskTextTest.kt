package app.parchment.lib.ask

import app.parchment.lib.search.SuggestionGroup
import app.parchment.lib.search.SuggestionSection
import app.parchment.lib.search.withAskRow
import app.parchment.types.AskAccess
import app.parchment.types.AskCitation
import app.parchment.types.AskExchange
import app.parchment.types.AskQuota
import app.parchment.types.AskStatus
import app.parchment.types.AskStep
import app.parchment.types.Place
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `mentions.test.ts`, `ask-access.test.ts`, `ask-skills.test.ts`, the reveal's words, the lone web place and usage. */
class AskTextTest {
    @Test
    fun `marks the first mention of each cited place, longest first`() {
        assertEquals(
            listOf(
                AnswerPart.Text("Try "), AnswerPart.Mention("Joe's Pizza", 0), AnswerPart.Text(", or "),
                AnswerPart.Mention("Joe's Pizza Express", 1), AnswerPart.Text(" nearby."),
            ),
            splitMentions("Try Joe's Pizza, or Joe's Pizza Express nearby.", listOf("Joe's Pizza", "Joe's Pizza Express")),
        )
        assertEquals(listOf(AnswerPart.Text("Nothing fits.")), splitMentions("Nothing fits.", listOf("Cafe Lalo")))
        assertEquals(listOf(AnswerPart.Text("Go to Ox now")), splitMentions("Go to Ox now", listOf("Ox")))
    }

    @Test
    fun `offers Ask unless it isn't set up or is turned off`() {
        assertTrue(isAskOffered(AskAccess.System(null)))
        assertTrue(isAskOffered(AskAccess.Own))
        assertTrue(isAskOffered(AskAccess.NotPermitted))
        assertTrue(isAskOffered(AskAccess.QuotaExceeded(5, "2027-01-01T00:00:00Z")))
        assertFalse(isAskOffered(AskAccess.NotConfigured))
        assertFalse(isAskOffered(AskAccess.TurnedOff))
        assertFalse(isAskOffered(null))
    }

    @Test
    fun `decodes access`() {
        fun decode(json: String) = decodeAskAccess(Json.parseToJsonElement(json).jsonObject)
        assertEquals(AskAccess.Own, decode("""{"allowed":true,"keySource":"own"}"""))
        assertEquals(AskAccess.System(null), decode("""{"allowed":true,"keySource":"system","quota":null}"""))
        assertEquals(AskAccess.System(AskQuota(2, 5, 3, "x")), decode("""{"allowed":true,"keySource":"system","quota":{"used":2,"limit":5,"remaining":3,"resetsAt":"x"}}"""))
        assertEquals(AskAccess.QuotaExceeded(5, "x"), decode("""{"allowed":false,"reason":"quota-exceeded","limit":5,"resetsAt":"x"}"""))
        assertEquals(AskAccess.TurnedOff, decode("""{"allowed":false,"reason":"turned-off"}"""))
        assertEquals(AskAccess.NotConfigured, decode("""{"allowed":false,"reason":"not-configured"}"""))
    }

    @Test
    fun `reads a find-on-the-web question back as its prompt`() {
        assertEquals("Find \"Lupa\" on the web", turnQuestion("Lupa", FIND_ON_WEB_SKILL))
        assertEquals("Lupa", turnQuestion("Lupa", null))
    }

    @Test
    fun `reveals words that join back into the text`() {
        val text = "  Two quiet cafés,\nboth open late. "
        val words = revealWords(text)
        assertEquals(6, words.size)
        assertEquals(text, words.joinToString(""))
    }

    @Test
    fun `opens the one place a web lookup found`() {
        fun exchange(places: Int, tool: String = "find_place_on_web", status: AskStatus = AskStatus.Done) = AskExchange(
            question = "Fixture Bakery", startedAt = 0, skill = FIND_ON_WEB_SKILL,
            steps = listOf(AskStep("1", tool, "Reading", status = AskStep.DONE)),
            places = (0 until places).map { AskCitation(Place("web/$it")) },
            status = status,
        )
        assertEquals("web/0", loneWebPlace(exchange(1))?.id)
        assertNull(loneWebPlace(exchange(2)))
        assertNull(loneWebPlace(exchange(1, tool = "find_places")))
        assertNull(loneWebPlace(exchange(1, status = AskStatus.Running)))
    }

    @Test
    fun `reads usage only with a limit, or past it`() {
        assertEquals(true, askUsage(AskAccess.System(AskQuota(45, 50, 5, "x")))?.isNearLimit)
        assertEquals(false, askUsage(AskAccess.System(AskQuota(44, 50, 6, "x")))?.isNearLimit)
        assertNull(askUsage(AskAccess.System(AskQuota(1, 0, 0, "x"))))
        assertNull(askUsage(AskAccess.Own))
        assertEquals(5, askUsage(AskAccess.QuotaExceeded(5, "x"))?.used)
    }

    @Test
    fun `names a source by its host`() {
        assertEquals("fillmore.com", siteName("https://www.fillmore.com/events"))
        assertNull(webUrl("javascript:alert(1)"))
        assertEquals("http://a.test/x", webUrl("http://a.test/x"))
    }

    @Test
    fun `puts the Ask row after Browse for a question, else last`() {
        val browse = SuggestionSection(SuggestionGroup.Browse, emptyList())
        val places = SuggestionSection(SuggestionGroup.Places, emptyList())
        assertEquals(
            listOf(SuggestionGroup.Browse, SuggestionGroup.Ask, SuggestionGroup.Places),
            withAskRow(listOf(browse, places), "ramen near me", asksFirst = true).map { it.group },
        )
        assertEquals(listOf(SuggestionGroup.Places, SuggestionGroup.AskLast), withAskRow(listOf(places), "starbucks", asksFirst = false).map { it.group })
        assertEquals(listOf(SuggestionGroup.Ask), withAskRow(emptyList(), "q", asksFirst = true).map { it.group })
    }
}

/** Framing, and Return on a question. */
class AskFrameTest {
    @Test
    fun `frames the places and the reach's outer rings, not its holes`() {
        val place = Place("osm/node/1", geometry = app.parchment.types.AttributedValue(app.parchment.types.PlaceGeometry("point", app.parchment.types.Coordinates(1.0, 2.0)), "osm"))
        val reach = app.parchment.types.IsochroneGeometry(
            "MultiPolygon",
            Json.parseToJsonElement("[[[[10,20],[11,21],[10,20]],[[50,50],[51,51],[50,50]]],[[[30,40],[31,41],[30,40]]]]"),
        )
        val points = askFramePoints(listOf(place), reach)
        assertEquals(7, points.size)
        assertEquals(app.parchment.types.Coordinates(20.0, 10.0), points[1])
        assertTrue(points.none { it.lat == 50.0 })
    }

    @Test
    fun `a question opens Ask only when offered`() {
        val response = app.parchment.types.SearchResponse(query = "quiet cafe", intent = app.parchment.types.QueryIntent(app.parchment.types.QueryIntent.ASK))
        assertEquals(app.parchment.router.Route.Ask(question = "quiet cafe"), app.parchment.lib.search.searchMatchRoute(response, "quiet cafe", offerAsk = true))
        assertNull(app.parchment.lib.search.searchMatchRoute(response, "quiet cafe", offerAsk = false))
    }
}
