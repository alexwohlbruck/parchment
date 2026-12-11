package app.parchment.lib.time

import app.parchment.lib.i18n.Translate
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeAgoTest {
    private val now = Instant.parse("2026-06-15T12:00:00Z")
    private val t = Translate { key, args, _ -> key + args.values.joinToString("") }

    @Test fun `buckets elapsed time`() {
        assertEquals("general.timeAgo.justNow", formatTimeAgo(now.minusSeconds(59), t, now))
        assertEquals("general.timeAgo.minutesAgo5", formatTimeAgo(now.minusSeconds(5 * 60), t, now))
        assertEquals("general.timeAgo.hoursAgo3", formatTimeAgo(now.minusSeconds(3 * 3600), t, now))
        assertEquals("general.timeAgo.daysAgo6", formatTimeAgo(now.minusSeconds(6 * 86400), t, now))
        assertEquals("general.timeAgo.justNow", formatTimeAgo(now.plusSeconds(30), t, now))
    }

    @Test fun `falls back to a date after a week`() {
        assertEquals("6/8/26", formatTimeAgo(now.minusSeconds(7 * 86400), t, now, locale = Locale.US))
    }
}
