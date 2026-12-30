package app.parchment.lib.connectivity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultNetworkTest {
    private val network = DefaultNetwork<String>()

    @Test
    fun `a validated network is usable and fresh the first time`() {
        assertEquals(DefaultNetwork.Change(usable = true, fresh = true), network.capabilities("wifi", validated = true))
        assertEquals(DefaultNetwork.Change(usable = true, fresh = false), network.capabilities("wifi", validated = true))
    }

    @Test
    fun `a blocked network is unusable until unblocked, which is fresh`() {
        network.capabilities("cell", validated = true)
        assertEquals(DefaultNetwork.Change(usable = false, fresh = false), network.blocked("cell", blocked = true))
        assertEquals(DefaultNetwork.Change(usable = true, fresh = true), network.blocked("cell", blocked = false))
    }

    @Test
    fun `switching networks is fresh even while usable throughout`() {
        network.capabilities("wifi", validated = true)
        assertEquals(DefaultNetwork.Change(usable = true, fresh = true), network.capabilities("cell", validated = true))
    }

    @Test
    fun `an unvalidated network is unusable`() {
        assertEquals(DefaultNetwork.Change(usable = false, fresh = false), network.capabilities("car-wifi", validated = false))
    }

    @Test
    fun `losing an old network after a switch changes nothing`() {
        network.capabilities("wifi", validated = true)
        network.capabilities("cell", validated = true)
        assertNull(network.lost("wifi"))
        assertEquals(DefaultNetwork.Change(usable = false, fresh = false), network.lost("cell"))
    }
}
