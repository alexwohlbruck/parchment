package app.parchment.lib.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** `FeedbackDialog.test.ts` and `FeedbackScreenshots.vue`. */
class FeedbackScreenshotTest {
    @Test
    fun feedbackNeedsABoardAndASummary() {
        assertFalse(FeedbackScreenshot.canSubmit(null, "Broken"))
        assertFalse(FeedbackScreenshot.canSubmit("bugs", "   "))
        assertTrue(FeedbackScreenshot.canSubmit("bugs", "Broken"))
    }

    @Test
    fun screenshotsAreCheckedAndCapped() {
        val png = FeedbackScreenshot(byteArrayOf(1), "image/png")
        val gif = FeedbackScreenshot(byteArrayOf(1), "image/gif")
        val huge = FeedbackScreenshot(ByteArray(FeedbackScreenshot.MAX_BYTES + 1), "image/jpeg")
        val (first, problems) = FeedbackScreenshot.add(listOf(png, gif, huge), emptyList())
        assertEquals(listOf(png), first)
        assertEquals(listOf(FeedbackScreenshot.Problem.Type, FeedbackScreenshot.Problem.TooLarge), problems)
        val three = List(3) { FeedbackScreenshot(byteArrayOf(2), "image/webp") }
        val (capped, limit) = FeedbackScreenshot.add(three, first + png)
        assertEquals(FeedbackScreenshot.LIMIT, capped.size)
        assertEquals(listOf(FeedbackScreenshot.Problem.Limit), limit)
    }
}
