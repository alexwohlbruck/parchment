package app.parchment.services.watch

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import app.parchment.AppContainer
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchKeyBundle
import app.parchment.lib.watch.WatchKeyEnvelope
import app.parchment.lib.watch.WatchKeys
import app.parchment.lib.watch.WatchLinkKey
import app.parchment.lib.watch.WatchPaths
import app.parchment.stores.identity.IdentityStatus
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json

/**
 * 31m: the watch's read keys, sealed to the link key it put in the Data Layer and put back as `/parchment/keys`, whenever
 * what they open changes: a collection created, rotated or shared, a friend's keys, a key rotation. On by default;
 * turning it off puts a revocation, which wipes the watch.
 */
class WatchKeySync(context: Context, private val container: AppContainer, private val scope: CoroutineScope) {
    private val data = Wearable.getDataClient(context)
    private val prefs = context.getSharedPreferences("watch-keys", Context.MODE_PRIVATE)
    private val lock = Mutex()

    private val _enabled = MutableStateFlow(prefs.getBoolean(ENABLED, true))
    /** *Friends and private places on your watch*. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(on: Boolean) {
        prefs.edit { putBoolean(ENABLED, on) }
        _enabled.value = on
        scope.launch { if (on) sync() else revoke() }
    }

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            runCatching {
                data.dataItems.await().use { items ->
                    items.filter { it.uri.path == WatchPaths.LINK_KEY }.mapNotNull { it.data?.let(WatchCodec::linkKey) }.lastOrNull()
                }
            }.getOrNull()?.let { received(it) }
        }
        scope.launch {
            combine(container.collectionsStore.collections, container.friendsStore.friends, container.identityStore.state) { _, _, _ -> }
                .debounce(SYNC_DEBOUNCE_MS)
                .collect { sync() }
        }
    }

    /** The watch's link key; a new one (after a wipe) gets a fresh bundle. */
    fun received(key: WatchLinkKey) {
        if (prefs.getString(RECEIVER, null) == key.publicKey && prefs.getString(DEVICE, null) == key.deviceId) return
        prefs.edit {
            putString(RECEIVER, key.publicKey)
            putString(DEVICE, key.deviceId)
            remove(SENT)
        }
        scope.launch { sync() }
    }

    /** Puts a bundle when it differs from the last one put. */
    suspend fun sync() = lock.withLock {
        if (!_enabled.value) return@withLock
        val receiver = prefs.getString(RECEIVER, null)?.let(Base64Text::decode) ?: return@withLock
        val deviceId = prefs.getString(DEVICE, null) ?: return@withLock
        val bundle = bundle() ?: return@withLock
        val fingerprint = fingerprint(bundle, receiver)
        if (fingerprint == prefs.getString(SENT, null)) return@withLock
        val signing = runCatching { container.identityStore.keysForWriting().signing.privateKey }.getOrNull() ?: return@withLock
        if (put(WatchKeys.seal(bundle, receiver, deviceId, signing))) prefs.edit { putString(SENT, fingerprint) }
    }

    suspend fun revoke() = lock.withLock {
        prefs.edit { remove(SENT) }
        put(WatchKeyEnvelope(revoked = true))
    }

    /** Signed out: the watch wipes on its own; the next account starts again. */
    fun forget() {
        prefs.edit {
            remove(RECEIVER)
            remove(DEVICE)
            remove(SENT)
        }
        scope.launch { runCatching { data.deleteDataItems(android.net.Uri.Builder().scheme("wear").path(WatchPaths.KEYS).build()).await() } }
    }

    private suspend fun put(envelope: WatchKeyEnvelope): Boolean =
        runCatching { data.putDataItem(PutDataRequest.create(WatchPaths.KEYS).setData(WatchCodec.keys(envelope)).setUrgent()).await() }
            .onFailure { Log.i(TAG, "Keys not sent: ${it.message}") }
            .isSuccess

    private suspend fun bundle(): WatchKeyBundle? {
        val identity = container.identityStore.state.value
        if (identity.status != IdentityStatus.Ready) return null
        val seed = container.identityStore.seedForReading() ?: return null
        val handle = identity.handle ?: return null
        val userId = container.authStore.me.value?.id ?: return null
        val collectionKeys = container.collectionsStore.collections.value.filter { it.isPrivate && it.archivedAt == null }.mapNotNull { collection ->
            container.collectionsService.collectionKey(userId, collection)?.let {
                WatchKeyBundle.CollectionKey(collection.id, collection.metadataKeyVersion, Base64Text.encode(it), collection.userId.ifEmpty { userId })
            }
        }
        val friendKeys = container.friendsStore.friends.value.mapNotNull { friend ->
            container.friendKeyPinsStore.trustedKeys(friend)?.let { WatchKeyBundle.FriendKey(friend.friendHandle, friend.friendName, it.signingKey) }
        }
        return WatchKeyBundle.fromSeed(seed, userId, handle, collectionKeys, friendKeys, identity.identity?.kmVersion ?: 1)
    }

    private fun fingerprint(bundle: WatchKeyBundle, receiver: ByteArray): String =
        Base64Text.encode(MessageDigest.getInstance("SHA-256").digest(Json.encodeToString(WatchKeyBundle.serializer(), bundle).toByteArray() + receiver))

    private companion object {
        const val TAG = "WatchKeySync"
        const val ENABLED = "enabled"
        const val RECEIVER = "receiver"
        const val DEVICE = "device"
        const val SENT = "sent"
        const val SYNC_DEBOUNCE_MS = 2_000L
    }
}
