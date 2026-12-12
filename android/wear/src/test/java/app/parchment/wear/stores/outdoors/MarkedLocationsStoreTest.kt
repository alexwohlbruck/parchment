package app.parchment.wear.stores.outdoors

import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchReply
import app.parchment.wear.services.link.PhoneChannel
import com.google.android.gms.wearable.Node
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkedLocationsStoreTest {
    private class Phone(var accepts: Boolean) : PhoneChannel {
        override val phone = MutableStateFlow<Node?>(null)
        val sent = mutableListOf<WatchCommand.AddMarkedLocation>()

        override suspend fun send(command: WatchCommand): WatchReply {
            if (accepts) sent += command as WatchCommand.AddMarkedLocation
            return WatchReply(accepts)
        }
    }

    @Test fun `marks wait on the watch until the phone takes them, oldest first`() = runTest {
        val phone = Phone(accepts = false)
        val store = MarkedLocationsStore(null, phone)
        val first = store.mark(35.25, -80.81, 214.0, nowMs = 1)
        val second = store.mark(35.26, -80.80, null, nowMs = 2)
        store.flush()
        assertEquals(emptyList<WatchCommand>(), phone.sent)
        phone.accepts = true
        store.flush()
        assertEquals(listOf(first, second), phone.sent.map { it.location })
        store.flush()
        assertEquals(2, phone.sent.size)
    }

    @Test fun `a mark deleted before the phone saw it is never sent`() = runTest {
        val phone = Phone(accepts = true)
        val store = MarkedLocationsStore(null, phone)
        store.delete(store.mark(35.25, -80.81, null).id)
        store.flush()
        assertEquals(emptyList<WatchCommand>(), phone.sent)
        assertEquals(emptyList<Any>(), store.locations.value)
    }
}
