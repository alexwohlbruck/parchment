package app.parchment.lib.friends

import app.parchment.lib.time.isoString
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationRequestTest {
    private val now = 1_800_000_000_000L

    private fun answer(status: String, requestedAgo: Long = 0) =
        RequestAnswer(status, "r", isoString(now - requestedAgo), isoString(now - requestedAgo + LocationRequest.TIMEOUT_MS))

    @Test
    fun opensAskOnlyWhenTheFixIsAMinuteOld() {
        assertTrue(LocationRequest.shouldRequest(null, now))
        assertFalse(LocationRequest.shouldRequest(now - 59_000, now))
        assertTrue(LocationRequest.shouldRequest(now - 60_000, now))
    }

    @Test
    fun onlyWaitingAnswersShowUpdating() {
        assertTrue(LocationRequest.isWaiting("requested") && LocationRequest.isWaiting("pending"))
        listOf("fresh", "throttled", "unavailable").forEach { assertFalse(LocationRequest.isWaiting(it)) }
    }

    @Test
    fun updatingEndsOnANewerFixOrAfterTwentySeconds() {
        val pending = answer("requested", 5_000)
        assertTrue(LocationRequest.isUpdating(pending, now - 600_000, now))
        assertFalse(LocationRequest.isUpdating(pending, now - 1_000, now))
        assertFalse(LocationRequest.isUpdating(answer("requested", 20_000), null, now))
        assertFalse(LocationRequest.isUpdating(null, null, now))
    }

    @Test
    fun liveModeStopsFiveMinutesAfterTheLastInteraction() {
        assertTrue(LocationRequest.isLiveActive(now - 299_000, now))
        assertFalse(LocationRequest.isLiveActive(now - 300_000, now))
    }

    @Test
    fun onRequestFriendsAreDrawnOnlyWhileTheirPageIsOpen() {
        assertTrue(LocationRequest.isOnMap("a@x", onRequest = false, revealed = null))
        assertFalse(LocationRequest.isOnMap("a@x", onRequest = true, revealed = null))
        assertFalse(LocationRequest.isOnMap("a@x", onRequest = true, revealed = "b@x"))
        assertTrue(LocationRequest.isOnMap("a@x", onRequest = true, revealed = "A@X"))
    }
}
