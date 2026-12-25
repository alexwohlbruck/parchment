package app.parchment.stores.moderation

import app.parchment.lib.api.ApiClient
import app.parchment.lib.moderation.ReportTarget
import app.parchment.services.moderation.ModerationService
import app.parchment.services.moderation.UserBlock
import app.parchment.types.AttributedValue
import app.parchment.types.Review
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocksStoreTest {
    private val store = BlocksStore(ModerationService(ApiClient("http://localhost")))
    private val review = ReportTarget.review(AttributedValue(Review("rev-1", "Meh", authorName = "Sam"), "mangrove"), null, null)

    @Test
    fun contentKeysMatchTheServer() {
        assertEquals("review:mangrove:rev-1", review.contentKey)
        assertEquals("ask-answer:ask-1", ReportTarget.askAnswer("ask-1", "Hi", null).contentKey)
    }

    @Test
    fun hidesWhatTheUserReportedOrWhoTheyBlocked() {
        assertFalse(store.isHidden(review, emptyList(), emptySet()))
        assertTrue(store.isHidden(review, emptyList(), setOf("review:mangrove:rev-1")))
        assertTrue(store.isHidden(review, listOf(UserBlock("b1", "mangrove:Sam", "Sam")), emptySet()))
        assertFalse(store.isHidden(ReportTarget.user("kim@parchment.app"), emptyList(), setOf("review:mangrove:rev-1")))
    }
}
