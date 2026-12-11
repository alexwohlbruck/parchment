package app.parchment.lib.devices

import app.parchment.lib.devices.RequestFix.Accuracy
import app.parchment.lib.devices.RequestFix.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RequestFixTest {
    private val now = 1_800_000_000_000L

    private fun context(
        age: Long?, accuracy: Double = 20.0, speed: Double? = null, still: Boolean = false, moving: Boolean = false, saving: Boolean = false,
        budget: RequestFix.Budget = RequestFix.Budget(),
    ) = RequestFix.Context(now, age?.let { RequestFix.Cached(now - it, accuracy, speed) }, still, moving, saving, budget)

    private fun budget(count: Int, high: Int = 0) =
        (0 until count).fold(RequestFix.Budget()) { b, i -> b.record(if (i < high) Accuracy.High else Accuracy.Balanced, now - i * 60_000L) }

    private val balanced = Decision.Locate(Accuracy.Balanced, 8_000)
    private val high = Decision.Locate(Accuracy.High, 10_000)

    @Test
    fun aFixUnderAMinuteOldIsSentAsIs() = assertEquals(Decision.Cached, RequestFix.decide(context(59_000)))

    @Test
    fun aStillPhoneAnswersFromAGoodFixUnderFiveMinutes() {
        assertEquals(Decision.Cached, RequestFix.decide(context(4 * 60_000, still = true)))
        assertEquals(balanced, RequestFix.decide(context(4 * 60_000, accuracy = 150.0, still = true)))
        assertEquals(balanced, RequestFix.decide(context(6 * 60_000, still = true)))
        assertEquals(Decision.Cached, RequestFix.decide(context(14 * 60_000, still = true, saving = true)))
    }

    @Test
    fun accuracyFollowsMotion() {
        assertEquals(high, RequestFix.decide(context(600_000, moving = true)))
        assertEquals(high, RequestFix.decide(context(600_000, speed = 2.0)))
        assertEquals(balanced, RequestFix.decide(context(null)))
    }

    @Test
    fun theHourlyBudgetFallsBackToTheCache() {
        assertEquals(balanced, RequestFix.decide(context(600_000, moving = true, budget = budget(4, high = 4))))
        assertEquals(Decision.Cached, RequestFix.decide(context(20 * 60_000, budget = budget(12))))
        assertEquals(Decision.Nothing, RequestFix.decide(context(31 * 60_000, budget = budget(12))))
        assertEquals(Decision.Nothing, RequestFix.decide(context(null, budget = budget(12))))
    }

    @Test
    fun batterySaverTakesNoHighAccuracyFixAndHalvesTheBudget() {
        assertEquals(balanced, RequestFix.decide(context(600_000, moving = true, saving = true)))
        assertEquals(Decision.Cached, RequestFix.decide(context(20 * 60_000, saving = true, budget = budget(6))))
    }

    @Test
    fun fixesOlderThanAnHourLeaveTheBudget() {
        val b = RequestFix.Budget().record(Accuracy.High, now - 3_600_001)
        assertEquals(0, b.count(now))
        assertEquals(0, b.highCount(now))
    }

    @Test
    fun aTimeoutSendsTheBestFixElseARecentCache() {
        assertEquals(now - 1, RequestFix.fallback(now - 1, null, now))
        assertNotNull(RequestFix.fallback(null, now - 29 * 60_000, now))
        assertNull(RequestFix.fallback(null, now - 31 * 60_000, now))
    }
}
