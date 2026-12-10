package app.parchment.lib.ask

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `ask-quota.test.ts`: the day an allowance refills, in UTC. */
@RunWith(RobolectricTestRunner::class)
class AskResetDayTest {
    @Test
    fun `names the UTC day the allowance refills`() {
        assertEquals("December 1", formatResetDay("2026-12-01T00:00:00.000Z", Locale.US))
        assertEquals("1 de enero", formatResetDay("2027-01-01T00:00:00.000Z", Locale.forLanguageTag("es-ES")))
        assertEquals("soon", formatResetDay("soon", Locale.US))
    }
}
