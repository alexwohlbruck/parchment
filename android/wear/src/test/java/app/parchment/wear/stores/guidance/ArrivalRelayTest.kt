package app.parchment.wear.stores.guidance

import app.parchment.lib.watch.WatchArrival
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.services.link.PhoneChannel
import com.google.android.gms.wearable.Node
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalRelayTest {
    private class Phone(var inReach: Boolean) : PhoneChannel {
        override val phone = MutableStateFlow<Node?>(null)
        val sent = mutableListOf<WatchArrival>()

        override suspend fun send(command: WatchCommand): WatchReply? {
            if (!inReach) return null
            sent += (command as WatchCommand.ShareArrival).arrival
            return WatchReply(true)
        }
    }

    private var now = 1_000_000L
    private fun state(arrivesAt: Long, arrived: Boolean = false, active: Boolean = true) =
        WatchGuidanceState(active = active, destinationName = "Work", headline = "", arrivesAt = arrivesAt, arrived = arrived, sentAt = now)

    @Test fun `the phone shares the trip, follows its arrival time and says when it arrives`() = runTest {
        val phone = Phone(inReach = true)
        val relay = ArrivalRelay(phone) { now }
        relay.share(listOf("maya@parchment.test"), state(now + 900_000))
        relay.guidanceChanged(state(now + 960_000))
        relay.guidanceChanged(state(now + 1_200_000))
        relay.guidanceChanged(state(now + 1_200_000, arrived = true))
        assertEquals(listOf(WatchArrival.State.onTheWay, WatchArrival.State.onTheWay, WatchArrival.State.arrived), phone.sent.map { it.state })
        assertEquals(now + 1_200_000, phone.sent[1].arrivesAt)
    }

    @Test fun `with the phone away the latest request waits, then goes when it's back`() = runTest {
        val phone = Phone(inReach = false)
        val relay = ArrivalRelay(phone) { now }
        relay.share(listOf("maya@parchment.test"), state(now + 900_000))
        relay.guidanceChanged(state(now + 900_000, arrived = true))
        assertTrue(relay.queued.value)
        phone.inReach = true
        relay.flush()
        assertEquals(listOf(WatchArrival.State.arrived), phone.sent.map { it.state })
        assertFalse(relay.queued.value)
    }

    @Test fun `a request gone stale while the phone was away is dropped`() = runTest {
        val phone = Phone(inReach = false)
        val relay = ArrivalRelay(phone) { now }
        relay.share(listOf("maya@parchment.test"), state(now + 900_000))
        now += 900_000
        phone.inReach = true
        relay.flush()
        assertTrue(phone.sent.isEmpty())
        assertFalse(relay.queued.value)
    }

    @Test fun `the trip ending without arrival cancels it`() = runTest {
        val phone = Phone(inReach = true)
        val relay = ArrivalRelay(phone) { now }
        relay.share(listOf("maya@parchment.test"), state(now + 900_000))
        relay.guidanceChanged(null)
        assertEquals(WatchArrival.State.cancelled, phone.sent.last().state)
    }
}
