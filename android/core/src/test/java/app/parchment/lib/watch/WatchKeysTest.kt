package app.parchment.lib.watch

import app.parchment.lib.friends.LocationData
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CollectionKeySource
import app.parchment.lib.identity.CollectionMetadata
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.identity.CryptoEnvelope
import app.parchment.lib.identity.FriendShare
import app.parchment.lib.identity.FriendShareBinding
import app.parchment.lib.identity.KeyDerivation
import app.parchment.lib.identity.LibraryCrypto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

private val seed = ByteArray(32) { it.toByte() }
private const val USER_ID = "user-me"
private const val ME = "me@parchment.test"
private const val DEVICE = "watch-1"

private class MemorySecrets : WatchSecrets {
    val items = mutableMapOf<String, String>()
    override fun read(key: String) = items[key]
    override fun write(key: String, value: String) { items[key] = value }
    override fun remove(key: String) { items.remove(key) }
}

private fun bundle(
    collectionKeys: List<WatchKeyBundle.CollectionKey> = emptyList(),
    friendKeys: List<WatchKeyBundle.FriendKey> = emptyList(),
    kmVersion: Int = 1,
) = WatchKeyBundle.fromSeed(seed, USER_ID, ME, collectionKeys, friendKeys, kmVersion)

/** Seals on the phone's side and stores on the watch's, as the paired link carries it. */
private fun deliver(sent: WatchKeyBundle, vault: WatchKeyVault, signingKey: ByteArray? = null, device: String = DEVICE): WatchKeyBundle {
    val keys = KeyDerivation.allKeys(seed)
    val envelope = WatchKeys.seal(sent, vault.linkPublicKey()!!, device, signingKey ?: keys.signing.privateKey)
    return vault.store(envelope, DEVICE, keys.signing.publicKey, keys.encryption.publicKey)
}

private fun reason(block: () -> Unit) = assertThrows(WatchKeysException::class.java, block).reason

class WatchKeysTest {
    @Test fun opensOnTheWatchWhatThePhoneSealed() {
        val vault = WatchKeyVault(MemorySecrets(), { true })
        val sent = bundle(collectionKeys = listOf(WatchKeyBundle.CollectionKey("c1", 2, Base64Text.encode(ByteArray(32) { 7 }), USER_ID)))
        assertEquals(sent, deliver(sent, vault))
        assertEquals(sent, vault.bundle)
        assertEquals(Base64Text.encode(KeyDerivation.personalKey(seed)), sent.personalKey)
    }

    @Test fun carriesNoSeedAndNoSigningKey() {
        val text = Json.encodeToString(WatchKeyBundle.serializer(), bundle())
        assertFalse(Base64Text.encode(seed) in text)
        assertFalse(Base64Text.encode(KeyDerivation.signingKeyPair(seed).privateKey) in text)
        assertEquals(
            setOf("userId", "handle", "encryptionPrivateKey", "personalKey", "metadataKey", "collectionKeys", "friendKeys", "kmVersion"),
            Json.parseToJsonElement(Json { encodeDefaults = true }.encodeToString(WatchKeyBundle.serializer(), bundle())).jsonObject.keys,
        )
    }

    @Test fun refusesABundleSignedByAnotherKey() {
        val vault = WatchKeyVault(MemorySecrets(), { true })
        val stranger = KeyDerivation.signingKeyPair(ByteArray(32) { 9 }).privateKey
        assertEquals(WatchKeysException.Reason.badSignature, reason { deliver(bundle(), vault, signingKey = stranger) })
        assertNull(vault.bundle)
    }

    @Test fun refusesABundleSealedForAnotherWatch() {
        assertEquals(WatchKeysException.Reason.badSignature, reason { deliver(bundle(), WatchKeyVault(MemorySecrets(), { true }), device = "watch-2") })
    }

    @Test fun refusesKeysThatArentThePublishedIdentitys() {
        val vault = WatchKeyVault(MemorySecrets(), { true })
        val other = WatchKeyBundle.fromSeed(ByteArray(32) { 3 }, USER_ID, ME, emptyList(), emptyList(), 1)
        assertEquals(WatchKeysException.Reason.wrongIdentity, reason { deliver(other, vault) })
        assertNull(vault.bundle)
    }

    @Test fun keepsNothingWithoutASecureLockScreen() {
        val secrets = MemorySecrets()
        val vault = WatchKeyVault(secrets, { false })
        assertNull(vault.linkPublicKey())
        assertTrue(secrets.items.isEmpty())
    }

    @Test fun aWipeDropsTheKeysAndTheLinkKey() {
        val vault = WatchKeyVault(MemorySecrets(), { true })
        val keys = KeyDerivation.allKeys(seed)
        val oldLink = vault.linkPublicKey()!!
        val early = WatchKeys.seal(bundle(), oldLink, DEVICE, keys.signing.privateKey)
        deliver(bundle(), vault)

        vault.wipe()

        assertNull(vault.bundle)
        assertEquals(WatchKeysException.Reason.unreadable, reason { vault.store(early, DEVICE, keys.signing.publicKey, keys.encryption.publicKey) })
        assertFalse(oldLink.contentEquals(vault.linkPublicKey()!!))
        assertEquals(WatchKeysException.Reason.badSignature, reason { vault.store(early, DEVICE, keys.signing.publicKey, keys.encryption.publicKey) })
    }

    @Test fun keysFromBeforeARotationAreStale() {
        val sent = bundle(kmVersion = 2)
        assertTrue(WatchKeys.isCurrent(sent, 2))
        assertFalse(WatchKeys.isCurrent(sent, 3))
        assertFalse(WatchKeys.isCurrent(sent, null))
    }

    @Test fun crossesTheLinkAsJson() {
        val envelope = WatchKeys.seal(bundle(), WatchKeyVault(MemorySecrets(), { true }).linkPublicKey()!!, DEVICE, KeyDerivation.signingKeyPair(seed).privateKey)
        assertEquals(envelope, WatchCodec.keys(WatchCodec.keys(envelope)))
        assertEquals(true, WatchCodec.keys(WatchCodec.keys(WatchKeyEnvelope(revoked = true)))?.revoked)
    }
}

class WatchPrivateDataTest {
    private val maya = KeyDerivation.allKeys(ByteArray(32) { 1 })
    private val sentAt = "2026-12-13T09:00:00.000Z"

    private fun row(blob: String, sender: String = "maya@parchment.test") =
        EncryptedFriendLocation("1", "u", sender, blob, sentAt, sentAt)

    private fun sealedBy(signingKey: ByteArray, location: LocationData) = FriendShare.encrypt(
        location.toJsonText(), signingKey, KeyDerivation.encryptionKeyPair(seed).publicKey, FriendShareBinding("maya@parchment.test", ME, sentAt),
    )

    @Test fun decryptsFriendsWithThePinnedKeysOnly() {
        val keys = bundle(friendKeys = listOf(WatchKeyBundle.FriendKey("maya@parchment.test", "Maya", Base64Text.encode(maya.signing.publicKey))))
        val blob = sealedBy(maya.signing.privateKey, LocationData(35.2, -80.8, accuracy = 12.0, timestamp = 1.0, battery = 0.5))

        val friends = WatchPrivateData.friends(listOf(row(blob), row(blob, sender = "sam@parchment.test")), keys)

        assertEquals(1, friends.size)
        assertEquals("Maya", friends[0].name)
        assertEquals(35.2, friends[0].lat, 0.0)
        assertEquals(50, friends[0].battery)
    }

    @Test fun dropsALocationSignedByAnotherKey() {
        val keys = bundle(friendKeys = listOf(WatchKeyBundle.FriendKey("maya@parchment.test", "Maya", Base64Text.encode(maya.signing.publicKey))))
        val impostor = KeyDerivation.signingKeyPair(ByteArray(32) { 2 }).privateKey
        assertTrue(WatchPrivateData.friends(listOf(row(sealedBy(impostor, LocationData(1.0, 1.0, timestamp = 1.0)))), keys).isEmpty())
    }

    @Test fun opensAPrivateCollectionWithItsKey() {
        val id = "c-date"
        val key = KeyDerivation.collectionKey(seed, id, 2)
        val keys = bundle(collectionKeys = listOf(WatchKeyBundle.CollectionKey(id, 2, Base64Text.encode(key), USER_ID)))
        val source = CollectionKeySource.Seed(seed)
        val metadata = LibraryCrypto.sealCollectionMetadata(CollectionMetadata(name = "Date night"), source, USER_ID, id, 2)
        val point = LibraryCrypto.sealCollectionPoint(CollectionPoint(mapOf("osm" to "node/7"), "Haberdish", lat = 35.24, lng = -80.8), "p1", source, USER_ID, id, 2)
        val rows = listOf(
            SealedCollectionRow(id, "user-e2ee", USER_ID, metadata, 2),
            SealedCollectionRow("c-other", "user-e2ee", USER_ID, metadata, 1),
        )

        val collections = WatchPrivateData.collections(rows, mapOf(id to listOf(EncryptedPointRow("p1", point))), keys)

        assertEquals(listOf("Date night"), collections.map { it.name })
        assertEquals(listOf("Haberdish"), collections[0].places.map { it.name })
        assertEquals("/place/osm/node/7", collections[0].places[0].path)
    }

    @Test fun readsSyncedRecentsNewestFirst() {
        val keys = bundle()
        val value = """{"entries":[{"id":"a","title":"Older","lat":1,"lng":2,"at":1},{"id":"transit-route/x","title":"Line","lat":1,"lng":2,"at":3},{"id":"b","title":"Newer","lat":3,"lng":4,"at":2}]}"""
        val envelope = CryptoEnvelope.sealString(value, KeyDerivation.personalKey(seed), LibraryCrypto.personalBlobAad(USER_ID, WatchPrivateData.PLACES_BLOB))
        assertEquals(listOf("Newer", "Older"), WatchPrivateData.recents(WatchPrivateData.blob(envelope, WatchPrivateData.PLACES_BLOB, keys)).map { it.title })
        assertNull(WatchPrivateData.blob(envelope, "search-history", keys))
    }
}

class WatchArrivalTest {
    private val start = 1_000_000_000L
    private fun trip(state: WatchArrival.State = WatchArrival.State.onTheWay) =
        WatchArrival(listOf("maya@parchment.test"), "Work", start + 900_000, state, start)

    @Test fun aQueuedRequestGoesStaleWhenItWouldMislead() {
        assertFalse(trip().isStale(start + 600_000))
        assertTrue(trip().isStale(start + 900_000))
        assertFalse(trip(WatchArrival.State.arrived).isStale(start + 14 * 60_000))
        assertTrue(trip(WatchArrival.State.arrived).isStale(start + 16 * 60_000))
    }

    @Test fun followsTheTrip() {
        val shared = trip()
        assertNull(shared.next(shared.arrivesAt + 60_000, arrived = false, active = true, nowMs = start))
        assertEquals(shared.arrivesAt + 180_000, shared.next(shared.arrivesAt + 180_000, arrived = false, active = true, nowMs = start)?.arrivesAt)
        assertEquals(WatchArrival.State.arrived, shared.next(shared.arrivesAt, arrived = true, active = true, nowMs = start)?.state)
        assertEquals(WatchArrival.State.cancelled, shared.next(shared.arrivesAt, arrived = false, active = false, nowMs = start)?.state)
        assertNull(trip(WatchArrival.State.arrived).next(start, arrived = false, active = false, nowMs = start))
    }

    @Test fun aSharedLocationCarriesTheArrival() {
        val arrival = SharedArrival("Work", 1_765_620_000_000, arrived = false)
        val text = LocationData(1.0, 2.0, timestamp = 3.0, arrival = arrival).toJsonText()
        assertTrue(text.endsWith(""","arrival":{"name":"Work","at":1765620000000,"arrived":false}}"""))
        assertEquals(arrival, LocationData.parse(text)?.arrival)
        assertNull(LocationData.parse(LocationData(1.0, 2.0, timestamp = 3.0).toJsonText())?.arrival)
    }

    @Test fun readsForTheFriendOnlyWhileItsCurrent() {
        val t = app.parchment.lib.i18n.Translate { key, _, _ -> key }
        val clock = { _: Long -> "9:14" }
        val onTheWay = SharedArrival("Work", start, arrived = false)
        assertNotNull(FriendArrival.text(onTheWay, "Maya", start - 600_000, t, clock))
        assertNull(FriendArrival.text(onTheWay, "Maya", start + 16 * 60_000, t, clock))
        val arrived = SharedArrival("Work", start, arrived = true)
        assertNotNull(FriendArrival.text(arrived, "Maya", start + 5 * 60_000, t, clock))
        assertNull(FriendArrival.text(arrived, "Maya", start + 11 * 60_000, t, clock))
    }
}
