package app.parchment.lib.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CollectionPersistenceTest {
    private val base = collection(name = "Hideouts").copy(
        description = "Quiet corners",
        icon = "cafe",
        iconColor = "rose",
        metadataEncrypted = "sealed",
    )

    @Test fun `drops a private collection's decrypted metadata, keeping the envelope`() {
        val stored = persistableCollection(base.copy(scheme = "user-e2ee"))
        assertNull(stored.name)
        assertNull(stored.description)
        assertEquals("sealed", stored.metadataEncrypted)
    }

    @Test fun `keeps a shareable collection as it is`() {
        val shareable = base.copy(scheme = "server-key")
        assertEquals(shareable, persistableCollection(shareable))
    }
}
