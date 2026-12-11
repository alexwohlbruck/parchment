package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.CollectionShare
import app.parchment.lib.identity.SealedPair
import app.parchment.services.library.SharedCollectionKey
import app.parchment.services.library.SharedCollectionKeys
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.stores.friends.FriendKeyPinsStore
import app.parchment.stores.friends.FriendsStore
import app.parchment.types.Collection
import kotlinx.coroutines.CancellationException

/**
 * The web's collection-keys.store.ts with `openShareEnvelope`: keys to private collections others shared with this user,
 * opened from their envelopes with the sender's trusted keys. Reads the friend list as loaded and never fetches it.
 * Memory only: a key on disk would hand the collection to anyone with the device.
 */
class CollectionKeysStore(
    private val friends: FriendsStore,
    private val pins: FriendKeyPinsStore,
    private val encryptionPrivateKey: () -> ByteArray?,
) : SharedCollectionKeys, AccountScoped {
    private val keys = mutableMapOf<String, SharedCollectionKey>()

    /** Called when a collection's key version changes, so places decrypted under the old one are dropped. */
    var onVersionChange: (collectionId: String) -> Unit = {}

    override suspend fun open(account: AccountSession) {}

    override fun close() = synchronized(keys) { keys.clear() }

    override fun get(collectionId: String): SharedCollectionKey? = synchronized(keys) { keys[collectionId] }

    override fun forget(collectionId: String) {
        synchronized(keys) { keys.remove(collectionId) }
    }

    override suspend fun open(collection: Collection) {
        val envelope = collection.shareEnvelope ?: return
        val senderHandle = collection.senderHandle ?: return
        val recipientKey = encryptionPrivateKey() ?: return
        val sender = friends.byHandle(senderHandle) ?: return
        val trusted = pins.trustedKeys(sender) ?: return
        try {
            val grant = CollectionShare.open(SealedPair(envelope.encryptedData, envelope.nonce), recipientKey, Base64Text.decode(trusted.encryptionKey))
            val key = grant.key ?: return
            if (grant.collectionId != collection.id) return
            val version = grant.keyVersion ?: 1
            val changed = synchronized(keys) {
                val previous = keys[collection.id]?.version
                keys[collection.id] = SharedCollectionKey(key, version)
                previous != version
            }
            if (changed) onVersionChange(collection.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Log.w(TAG, "Couldn't open the share envelope of ${collection.id}")
        }
    }

    private companion object {
        const val TAG = "CollectionKeys"
    }
}
