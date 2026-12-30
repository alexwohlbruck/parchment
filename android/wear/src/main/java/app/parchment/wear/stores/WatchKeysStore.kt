package app.parchment.wear.stores

import android.util.Log
import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.watch.EncryptedFriendLocation
import app.parchment.lib.watch.EncryptedPointRow
import app.parchment.lib.watch.SealedCollectionRow
import app.parchment.lib.watch.WatchCollection
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchKeyBundle
import app.parchment.lib.watch.WatchKeyEnvelope
import app.parchment.lib.watch.WatchKeyVault
import app.parchment.lib.watch.WatchKeyWipe
import app.parchment.lib.watch.WatchKeys
import app.parchment.lib.watch.WatchPrivateData
import app.parchment.lib.watch.WatchRecent
import app.parchment.types.PersonalBlobEnvelope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/**
 * 31m on the watch: the read keys the phone sent, and what they open with the watch's own session: friends' locations,
 * private collections and synced recents. What they open stays in memory; the keys stay sealed until a wipe.
 */
class WatchKeysStore(
    private val vault: WatchKeyVault,
    private val api: ApiClient,
    private val hasSession: () -> Boolean,
    private val deviceId: () -> String,
    /** Puts the link key for the phone, after start and after every wipe. */
    private val announce: suspend () -> Unit,
) {
    private val _keys = MutableStateFlow(vault.bundle)
    val keys: StateFlow<WatchKeyBundle?> = _keys.asStateFlow()

    private val _friends = MutableStateFlow<List<WatchFriend>?>(null)
    /** Null until the first poll answers, so the phone's last list shows meanwhile. */
    val friends: StateFlow<List<WatchFriend>?> = _friends.asStateFlow()

    private val _collections = MutableStateFlow<List<WatchCollection>>(emptyList())
    val collections: StateFlow<List<WatchCollection>> = _collections.asStateFlow()

    private val _recents = MutableStateFlow<List<WatchRecent>>(emptyList())
    val recents: StateFlow<List<WatchRecent>> = _recents.asStateFlow()

    /** A bundle that arrived before the watch had a session to check it against. */
    private var pending: WatchKeyEnvelope? = null

    val linkPublicKey: String? get() = vault.linkPublicKey()?.let(Base64Text::encode)

    suspend fun receive(envelope: WatchKeyEnvelope) {
        if (envelope.revoked) return wipe(WatchKeyWipe.turnedOff)
        if (!hasSession()) {
            pending = envelope
            return
        }
        pending = null
        val bundle = runCatching {
            val identity = api.get<Identity>("/users/me/identity")
            val stored = vault.store(envelope, deviceId(), Base64Text.decode(identity.signingKey!!), Base64Text.decode(identity.encryptionKey!!))
            if (!WatchKeys.isCurrent(stored, identity.kmVersion)) null else stored
        }.onFailure { Log.i(TAG, "Keys refused: ${it.message}") }.getOrNull()
        if (bundle == null) {
            if (vault.bundle != null && _keys.value == null) wipe(WatchKeyWipe.keysRotated)
            return
        }
        _keys.value = bundle
        runCatching { api.send("PUT", "/auth/sessions/current/key-scope", """{"scope":"watch-read"}""") }
        refreshLibrary()
    }

    /** A session arrived: a bundle that came first is checked now. */
    suspend fun signedIn() {
        pending?.let { receive(it) }
    }

    suspend fun wipe(reason: WatchKeyWipe) {
        val had = _keys.value != null
        vault.wipe()
        pending = null
        _keys.value = null
        _friends.value = null
        _collections.value = emptyList()
        _recents.value = emptyList()
        if (had && reason in setOf(WatchKeyWipe.turnedOff, WatchKeyWipe.keysRotated, WatchKeyWipe.unpaired)) {
            runCatching { api.send("PUT", "/auth/sessions/current/key-scope", """{"scope":null}""") }
        }
        if (reason != WatchKeyWipe.signedOut && reason != WatchKeyWipe.sessionRevoked) announce()
    }

    suspend fun refreshFriends() {
        val keys = _keys.value ?: return
        if (!hasSession()) return
        val rows = runCatching { api.get<FriendsResponse>("/location/e2ee/friends").locations }.getOrNull() ?: return
        if (_keys.value == keys) _friends.value = WatchPrivateData.friends(rows, keys)
    }

    /** Private collections with their places, 13d's synced recents and friends' latest locations, on open. */
    suspend fun refreshLibrary() = coroutineScope {
        val keys = _keys.value ?: return@coroutineScope
        if (!hasSession()) return@coroutineScope
        val identity = runCatching { api.get<Identity>("/users/me/identity") }.getOrNull()
        if (identity != null && !WatchKeys.isCurrent(keys, identity.kmVersion)) return@coroutineScope wipe(WatchKeyWipe.keysRotated)
        val owned = async { runCatching { api.get<List<SealedCollectionRow>>("/library/collections") }.getOrDefault(emptyList()) }
        val shared = async { runCatching { api.get<List<SealedCollectionRow>>("/library/collections/shared-with-me") }.getOrDefault(emptyList()) }
        launch { refreshFriends() }
        val blob = async { runCatching { api.get<PersonalBlobEnvelope>("/users/me/blobs/${WatchPrivateData.PLACES_BLOB}") }.getOrNull() }
        val readable = (owned.await() + shared.await())
            .filter { it.isPrivate && it.archivedAt == null && keys.collectionKey(it.id, it.metadataKeyVersion) != null }
        val points = readable.map { row ->
            async { row.id to runCatching { api.get<PointsResponse>("/library/collections/${row.id}/encrypted-points").points }.getOrDefault(emptyList()) }
        }.awaitAll().toMap()
        if (_keys.value != keys) return@coroutineScope
        _collections.value = WatchPrivateData.collections(readable, points, keys)
        _recents.value = WatchPrivateData.recents(blob.await()?.let { WatchPrivateData.blob(it.encryptedBlob, WatchPrivateData.PLACES_BLOB, keys) })
    }

    @Serializable
    private data class Identity(val signingKey: String? = null, val encryptionKey: String? = null, val kmVersion: Int? = null)

    @Serializable
    private data class FriendsResponse(val locations: List<EncryptedFriendLocation> = emptyList())

    @Serializable
    private data class PointsResponse(val points: List<EncryptedPointRow> = emptyList())

    private companion object {
        const val TAG = "WatchKeys"
    }
}

/** Friends are polled this often while their screen is open, never in the background. */
const val FRIENDS_POLL_MS = 60_000L
