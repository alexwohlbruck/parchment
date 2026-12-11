package app.parchment.lib.identity.rotation

import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionMetadata
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.CollectionShareGrant
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedPair
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import app.parchment.types.EncryptedPoint
import app.parchment.types.IncomingShare
import app.parchment.types.OutgoingShare
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RotationPlanTest {
    private val userId = "u1"
    private val oldSeed = ByteArray(32) { 1 }
    private val newSeed = ByteArray(32) { 2 }
    private val friendSeed = ByteArray(32) { 3 }
    private val friend = KeyDerivation.allKeys(friendSeed).encryption
    private val old = KeyDerivation.allKeys(oldSeed)
    private val new = KeyDerivation.allKeys(newSeed)

    private val collection = Collection(
        id = "col", userId = userId, scheme = CollectionScheme.USER_E2EE, metadataKeyVersion = 2,
        metadataEncrypted = LibraryCrypto.sealCollectionMetadata(CollectionMetadata(name = "Coffee"), CollectionKeySource.Seed(oldSeed), userId, "col", 2),
    )
    private val point = EncryptedPoint("p1", "col", userId, LibraryCrypto.sealCollectionPoint(CollectionPoint(name = "Cafe", lat = 1.0, lng = 2.0), "p1", CollectionKeySource.Seed(oldSeed), userId, "col", 2))
    private val route = SealedRow("r1", LibraryCrypto.sealRecord(SealedRecordKind.RouteMetadata, JsonObject(mapOf("name" to JsonPrimitive("Loop"))), oldSeed, userId, "r1"), null)
    private val blob = "recents" to CryptoEnvelope.sealString("""{"a":1}""", KeyDerivation.personalKey(oldSeed), LibraryCrypto.personalBlobAad(userId, "recents"))
    private val outgoing = OutgoingShare("s1", recipientHandle = "Ana@x.app", recipientUserId = "ana", resourceType = "collection", resourceId = "col", status = "accepted")
    private val incoming = CollectionShare.seal(CollectionShareGrant("theirs", CollectionScheme.SERVER_KEY), friend.privateKey, old.encryption.publicKey).let {
        IncomingShare("i1", senderHandle = "ana@x.app", resourceType = "collection", encryptedData = it.ciphertext, nonce = it.nonce, status = "accepted")
    }

    private fun source(
        points: List<EncryptedPoint> = listOf(point),
        outgoing: List<OutgoingShare> = listOf(this.outgoing),
        friendKeys: Map<String, ByteArray> = mapOf("ana@x.app" to friend.publicKey),
    ) = RotationSource(userId, oldSeed, newSeed, listOf(blob), listOf(collection), mapOf("col" to points), listOf(route), emptyList(), emptyList(), outgoing, listOf(incoming), friendKeys)

    @Test
    fun resealsEveryRecordUnderTheNewSeedKeepingVersionsAndIds() {
        val plan = RotationPlan.prepare(source())
        val blobOut = plan.getValue("blobs").jsonArray.single().jsonObject
        assertEquals("""{"a":1}""", CryptoEnvelope.openString(blobOut.text("encryptedBlob"), KeyDerivation.personalKey(newSeed), LibraryCrypto.personalBlobAad(userId, "recents")))
        val col = plan.getValue("collections").jsonArray.single().jsonObject
        assertEquals("Coffee", LibraryCrypto.openCollectionMetadata(col.text("metadataEncrypted"), CollectionKeySource.Seed(newSeed), userId, "col", 2).name)
        val p = col.getValue("points").jsonArray.single().jsonObject
        assertEquals("p1", p.text("id"))
        assertEquals("Cafe", LibraryCrypto.openCollectionPoint(p.text("encryptedData"), "p1", CollectionKeySource.Seed(newSeed), userId, "col", 2).name)
        val r = plan.getValue("routes").jsonArray.single().jsonObject
        assertEquals("Loop", LibraryCrypto.openRecord(SealedRecordKind.RouteMetadata, r.text("metadataEncrypted"), newSeed, userId, "r1").jsonObject.text("name"))
    }

    @Test
    fun resealsSharesToTheRightKeys() {
        val plan = RotationPlan.prepare(source())
        val out = plan.getValue("shares").jsonArray.single().jsonObject
        val grant = CollectionShare.open(SealedPair(out.text("encryptedData"), out.text("nonce")), friend.privateKey, new.encryption.publicKey)
        assertEquals(2, grant.keyVersion)
        assertEquals(KeyDerivation.collectionKey(newSeed, "col", 2).toList(), grant.key!!.toList())
        val inc = plan.getValue("incomingShares").jsonArray.single().jsonObject
        assertEquals("theirs", CollectionShare.open(SealedPair(inc.text("encryptedData"), inc.text("nonce")), new.encryption.privateKey, friend.publicKey).collectionId)
    }

    @Test
    fun abortsOnARecordTheOldSeedCantOpen() {
        val stranger = point.copy(encryptedData = LibraryCrypto.sealCollectionPoint(CollectionPoint(lat = 0.0, lng = 0.0), "p1", CollectionKeySource.Seed(friendSeed), userId, "col", 2))
        val error = assertThrows(RotationAbortedException.Unreadable::class.java) { RotationPlan.prepare(source(points = listOf(stranger))) }
        assertEquals(UnreadableRecord.SavedPlace, error.record)
    }

    @Test
    fun abortsForRemoteRecipientsAndUnknownKeys() {
        assertThrows(RotationAbortedException.RemoteRecipients::class.java) { RotationPlan.prepare(source(outgoing = listOf(outgoing.copy(recipientUserId = null)))) }
        assertThrows(RotationAbortedException.MissingFriendKey::class.java) { RotationPlan.prepare(source(friendKeys = emptyMap())) }
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
}
