package app.parchment.lib.library

import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionMetadata
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedPair
import app.parchment.lib.identity.ShareRecipient
import app.parchment.types.CollectionScheme
import app.parchment.types.EncryptedPoint
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CollectionRekeyTest {
    private val seed = ByteArray(32) { it.toByte() }
    private val owner = KeyDerivation.allKeys(seed)
    private val friendSeed = ByteArray(32) { (it + 100).toByte() }
    private val friend = KeyDerivation.allKeys(friendSeed).encryption
    private val userId = "owner-1"
    private val metadata = CollectionMetadata(name = "Coffee", icon = "Coffee", iconPack = "lucide", iconColor = "amber")
    private val place = CollectionPoint(mapOf("osm" to "node/1"), "Cafe", "1 Main St", 35.2, -80.8, "coffee", "maki", "#d97706")

    private fun privateCollection(version: Int = 3) = collection(id = "col-1", scheme = CollectionScheme.USER_E2EE).copy(
        userId = userId,
        metadataKeyVersion = version,
        updatedAt = "2026-12-01T10:00:00.000Z",
        metadataEncrypted = LibraryCrypto.sealCollectionMetadata(metadata, CollectionKeySource.Seed(seed), userId, "col-1", version),
    )

    private fun point(id: String, version: Int = 3) =
        EncryptedPoint(id, "col-1", userId, LibraryCrypto.sealCollectionPoint(place.copy(name = "Cafe $id"), id, CollectionKeySource.Seed(seed), userId, "col-1", version))

    private fun inputs(collection: app.parchment.types.Collection) =
        RekeyInputs(collection, userId, seed, owner.encryption.privateKey, listOf(ShareRecipient("friend@parchment.app", friend.publicKey)))

    private fun friendOpens(envelope: JsonObject) = CollectionShare.open(
        SealedPair(envelope.getValue("encryptedData").jsonPrimitive.content, envelope.getValue("nonce").jsonPrimitive.content),
        KeyDerivation.allKeys(friendSeed).encryption.privateKey,
        owner.encryption.publicKey,
    )

    @Test
    fun rotationResealsEveryPointUnderItsIdAtTheNextVersion() {
        val payload = CollectionRekey.rotation(inputs(privateCollection()), listOf(point("p1"), point("p2")), listOf("gone@parchment.app"))
        assertEquals(4, payload.getValue("newMetadataKeyVersion").jsonPrimitive.int)
        val points = payload.getValue("newEncryptedPoints").jsonArray.map { it.jsonObject }
        assertEquals(listOf("p1", "p2"), points.map { it.getValue("id").jsonPrimitive.content })
        points.forEach { row ->
            val id = row.getValue("id").jsonPrimitive.content
            val opened = LibraryCrypto.openCollectionPoint(row.getValue("encryptedData").jsonPrimitive.content, id, CollectionKeySource.Seed(seed), userId, "col-1", 4)
            assertEquals("Cafe $id", opened.name)
            assertThrows(Exception::class.java) {
                LibraryCrypto.openCollectionPoint(row.getValue("encryptedData").jsonPrimitive.content, id, CollectionKeySource.Seed(seed), userId, "col-1", 3)
            }
        }
        val reopened = LibraryCrypto.openCollectionMetadata(payload.getValue("newMetadataEncrypted").jsonPrimitive.content, CollectionKeySource.Seed(seed), userId, "col-1", 4)
        assertEquals("Coffee", reopened.name)
        assertEquals(listOf("gone@parchment.app"), payload.getValue("revokeRecipientHandles").jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun rotationSealsTheNewKeyForEachRemainingRecipient() {
        val payload = CollectionRekey.rotation(inputs(privateCollection()), listOf(point("p1")), listOf("gone@parchment.app"))
        val envelopes = payload.getValue("updatedShareEnvelopes").jsonArray.map { it.jsonObject }
        assertEquals(listOf("friend@parchment.app"), envelopes.map { it.getValue("recipientHandle").jsonPrimitive.content })
        val grant = friendOpens(envelopes.single())
        assertEquals("col-1", grant.collectionId)
        assertEquals(4, grant.keyVersion)
        assertEquals(KeyDerivation.collectionKey(seed, "col-1", 4).toList(), grant.key!!.toList())
    }

    @Test
    fun rotationAbortsWhenAPointWontOpen() {
        val stranger = EncryptedPoint("p9", "col-1", userId, LibraryCrypto.sealCollectionPoint(place, "p9", CollectionKeySource.Seed(friendSeed), userId, "col-1", 3))
        assertThrows(CollectionUnreadableException::class.java) {
            CollectionRekey.rotation(inputs(privateCollection()), listOf(point("p1"), stranger), emptyList())
        }
    }

    @Test
    fun goingPrivateSealsEachBookmarkUnderItsOwnIdWithTheGuard() {
        val shareable = collection(id = "col-1", name = "Coffee", scheme = CollectionScheme.SERVER_KEY).copy(userId = userId, metadataKeyVersion = 1, updatedAt = "2026-12-01T10:00:00.000Z")
        val payload = CollectionRekey.toPrivate(inputs(shareable), listOf(bookmark(id = "bm-1"), bookmark(id = "bm-2", name = "Bakery")))
        assertEquals(CollectionScheme.USER_E2EE, payload.getValue("targetScheme").jsonPrimitive.content)
        assertEquals(2, payload.getValue("newMetadataKeyVersion").jsonPrimitive.int)
        assertEquals("2026-12-01T10:00:00.000Z", payload.getValue("expectedUpdatedAt").jsonPrimitive.content)
        val rows = payload.getValue("newEncryptedPoints").jsonArray.map { it.jsonObject }
        assertEquals(listOf("bm-1", "bm-2"), rows.map { it.getValue("id").jsonPrimitive.content })
        val bakery = LibraryCrypto.openCollectionPoint(rows[1].getValue("encryptedData").jsonPrimitive.content, "bm-2", CollectionKeySource.Seed(seed), userId, "col-1", 2)
        assertEquals("Bakery", bakery.name)
        assertEquals(2, friendOpens(payload.getValue("updatedShareEnvelopes").jsonArray.single().jsonObject).keyVersion)
    }

    @Test
    fun goingShareableOpensEveryPointAndDropsTheKeyFromEnvelopes() {
        val collection = privateCollection().copy(name = "Coffee")
        val payload = CollectionRekey.toShareable(inputs(collection), listOf(point("p1")))
        assertEquals(4, payload.getValue("newMetadataKeyVersion").jsonPrimitive.int)
        val bookmark = payload.getValue("newBookmarks").jsonArray.single().jsonObject
        assertEquals("p1", bookmark.getValue("id").jsonPrimitive.content)
        assertEquals("Cafe p1", bookmark.getValue("name").jsonPrimitive.content)
        assertEquals("Coffee", payload.getValue("metadata").jsonObject.getValue("name").jsonPrimitive.content)
        val grant = friendOpens(payload.getValue("updatedShareEnvelopes").jsonArray.single().jsonObject)
        assertEquals(CollectionScheme.SERVER_KEY, grant.scheme)
        assertNull(grant.key)
    }

    @Test
    fun theGuardIsLeftOutWithoutATimestamp() {
        val payload = CollectionRekey.toShareable(inputs(privateCollection().copy(updatedAt = "")), emptyList())
        assertFalse("expectedUpdatedAt" in payload)
    }
}
