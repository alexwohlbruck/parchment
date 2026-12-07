package app.parchment.lib.library

import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.SavedCanvas
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasEnvelopeTest {
    private val seed = ByteArray(32) { (it * 7).toByte() }
    private val user = "u1"
    private val body = Json.parseToJsonElement("""{"layers":[{"id":"l0"},{"id":"l1"}],"annotations":[]}""").jsonObject

    private fun private(id: String, sealSeed: ByteArray = seed) = SavedCanvas(
        id, user, scheme = "user-e2ee",
        metadataEncrypted = LibraryCrypto.sealRecord(SealedRecordKind.CanvasMetadata, canvasMetadata("Apartment hunt", null, "House", "coral"), sealSeed, user, id),
        bodyEncrypted = LibraryCrypto.sealRecord(SealedRecordKind.CanvasBody, body, sealSeed, user, id),
    )

    @Test
    fun shareablePassesThroughWithAnEmptyBodyWhenNone() {
        val canvas = SavedCanvas("c1", user, name = "Walks", body = body)
        assertEquals(canvas, hydrateCanvas(canvas, null, user))
        assertEquals(emptyCanvasBody(), hydrateCanvas(canvas.copy(body = null), seed, user).body)
    }

    @Test
    fun privateOpensBothEnvelopes() {
        val hydrated = hydrateCanvas(private("c2"), seed, user)
        assertFalse(hydrated.undecryptable)
        assertEquals("Apartment hunt", hydrated.name)
        assertEquals("coral", hydrated.iconColor)
        assertEquals(2, canvasLayerCount(hydrated))
    }

    @Test
    fun privateWithoutTheIdentityOrWithAnotherIsUndecryptable() {
        assertTrue(hydrateCanvas(private("c3"), null, user).undecryptable)
        val other = hydrateCanvas(private("c4", ByteArray(32)), seed, user)
        assertTrue(other.undecryptable)
        assertNull(other.name)
        assertEquals(emptyCanvasBody(), other.body)
    }

    @Test
    fun persistenceKeepsOnlyThePrivateEnvelopes() {
        val stored = persistableCanvas(hydrateCanvas(private("c5"), seed, user))
        assertNull(stored.name)
        assertNull(stored.body)
        assertEquals(SavedCanvas("c6", name = "Walks", body = body), persistableCanvas(SavedCanvas("c6", name = "Walks", body = body)))
    }

    @Test
    fun metadataLeavesOutWhatIsAbsent() {
        assertEquals(buildJsonObject { put("name", "N"); put("icon", "Map") }, canvasMetadata("N", "", "Map", null))
    }
}
