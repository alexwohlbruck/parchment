package app.parchment.lib.moderation

import app.parchment.types.AttributedValue
import app.parchment.types.OsmNote
import app.parchment.types.OsmNoteComment
import app.parchment.types.Review
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportTargetTest {
    private val review = AttributedValue(Review("rev-1", "Great", authorName = " Sam ", url = "https://m.test/1"), "mangrove")

    @Test
    fun authorKeysMatchTheServer() {
        assertEquals("parchment:sam@peer.test", AuthorKey.parchment("Sam@Peer.test"))
        assertEquals("mangrove:Sam", AuthorKey.review(review))
        assertNull(AuthorKey.review(AttributedValue(Review("tip", "ok"), "foursquare")))
        val note = OsmNote(4, 0.0, 0.0, "open", listOf(OsmNoteComment("", uid = 7, user = "mapper", text = "Pothole")), "")
        assertEquals("osm:7", AuthorKey.note(note))
    }

    @Test
    fun aReviewReportCarriesWhatTheReporterSaw() {
        val target = ReportTarget.review(review, "osm/node/1", "Cafe")
        assertEquals("mangrove:rev-1", target.contentId)
        assertEquals(ReportContext("Great", " Sam ", "osm/node/1", "Cafe", "https://m.test/1"), target.context)
    }

    @Test
    fun anAskAnswerHasNoAuthorAndIncludesTheQuestion() {
        val target = ReportTarget.askAnswer("ask-1", "Try the park", "Where to walk?")
        assertNull(target.authorKey)
        assertEquals("Q: Where to walk?\n\nA: Try the park", target.context.text)
    }

    @Test
    fun reasonsAndTypesUseTheServersNames() {
        assertEquals("\"false-info\"", Json.encodeToString(ReportReason.serializer(), ReportReason.FalseInfo))
        assertEquals("\"ask-answer\"", Json.encodeToString(ReportContentType.serializer(), ReportContentType.AskAnswer))
    }

    @Test
    fun blockedRowsNameTheirService() {
        assertEquals("OpenStreetMap", AuthorKey.source("osm:4211"))
        assertEquals("Foursquare", AuthorKey.source("foursquare:Kim"))
    }
}
