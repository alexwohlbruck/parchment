package app.parchment.lib.recents

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSubtitleTest {
    private val fromNow: (Long) -> String = { "${it}ms ago" }

    @Test fun `appends how long ago, skipping whatever is missing`() {
        assertEquals("Main St · 5ms ago", recentSubtitle("Main St", 5, fromNow))
        assertEquals("5ms ago", recentSubtitle(null, 5, fromNow))
        assertEquals("Main St", recentSubtitle("Main St", 0, fromNow))
    }
}
