package app.parchment.lib.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountIdTest {
    @Test
    fun `matches the spec's vectors`() {
        assertEquals("89c44f17fc36e49e120efc2949c0fc96", accountId("HTTPS://API.parchment.app/", "65f0c0ffee0123456789abcd"))
        assertEquals("d135be2d3953a3a1839a5ad06bda3d28", accountId("http://localhost:5000", "65f0c0ffee0123456789abcd"))
    }
}
