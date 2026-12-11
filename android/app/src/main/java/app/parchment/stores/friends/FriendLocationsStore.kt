package app.parchment.stores.friends

import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import app.parchment.lib.friends.LocationRequest
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.FriendShare
import app.parchment.lib.identity.FriendShareBinding
import app.parchment.lib.identity.Handle
import app.parchment.lib.time.parseIsoMillis
import app.parchment.services.friends.LocationShareService
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.IdentityStore
import app.parchment.types.EncryptedLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/** One friend's latest decrypted position; [updatedAt] is the server's receive time in epoch ms. */
data class FriendPosition(
    val friendHandle: String,
    val friendName: String?,
    val friendPicture: String?,
    val location: LocationData,
    val updatedAt: Long,
) {
    val displayName get() = friendName?.takeIf { it.isNotEmpty() } ?: Handle.alias(friendHandle)

    fun isStale(now: Long) = FriendLocation.isStale(updatedAt, now)
}

/**
 * The web's useFriendLocations: friends' decrypted positions, keyed by lowercased handle, in memory only. Every row
 * passes the pin check before it's opened, and nothing about any of it is logged.
 */
class FriendLocationsStore(
    private val scope: CoroutineScope,
    private val service: LocationShareService,
    private val friends: FriendsStore,
    private val identity: IdentityStore,
    private val pins: FriendKeyPinsStore,
    private val canReadSocial: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) : AccountScoped, RealtimeOwner {
    private var session: AccountSession? = null
    private var fetching: Deferred<Unit>? = null
    private var lastKeyResync = 0L
    private var hydrateRequested = false
    private val appliedAt = mutableMapOf<String, Long>()

    private val _positions = MutableStateFlow<Map<String, FriendPosition>>(emptyMap())
    val positions: StateFlow<Map<String, FriendPosition>> = _positions.asStateFlow()

    /** The friend whose page is open, the only on-request friend drawn on the map. */
    private val _revealed = MutableStateFlow<String?>(null)

    /** Positions the map and the People layer may draw: on-request friends only while their page is open (20h-d). */
    val mapPositions: StateFlow<Map<String, FriendPosition>> = combine(_positions, friends.friends, _revealed) { positions, list, revealed ->
        positions.filter { (_, p) ->
            LocationRequest.isOnMap(p.friendHandle, list.firstOrNull { Handle.same(it.friendHandle, p.friendHandle) }?.locationOnRequest == true, revealed)
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun reveal(handle: String) {
        _revealed.value = handle
    }

    /** The page closed: an on-request friend's fix is dropped from memory. */
    fun conceal(handle: String) {
        if (_revealed.value?.let { Handle.same(it, handle) } != true) return
        _revealed.value = null
        if (fixture == null && friends.friends.value.any { Handle.same(it.friendHandle, handle) && it.locationOnRequest }) remove(handle)
    }

    private val _hydrated = MutableStateFlow(false)
    val hydrated: StateFlow<Boolean> = _hydrated.asStateFlow()

    /** Debug fixture: positions shown without a server. */
    var fixture: Map<String, FriendPosition>? = null
        set(value) {
            field = value
            value?.let { _positions.value = it }
        }

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        fetching?.cancel()
        fetching = null
        appliedAt.clear()
        hydrateRequested = false
        _hydrated.value = false
        _positions.value = fixture ?: emptyMap()
    }

    fun position(handle: String): FriendPosition? = _positions.value[Handle.canonical(handle)]

    /** `hydrate`: fresh keys first, then everyone's latest position. */
    suspend fun hydrate() {
        if (!canReadSocial()) return
        friends.syncKeys()
        fetch()
        _hydrated.value = true
    }

    /** A canvas People layer draws positions even with the Friends layer off, so the first ask hydrates. */
    fun hydrateOnce() {
        if (_hydrated.value || hydrateRequested || fixture != null) return
        hydrateRequested = true
        scope.launch { hydrate() }
    }

    /** One fetch at a time. An entry the answer left out goes, unless a push landed after the fetch began. */
    suspend fun fetch() {
        fetching?.takeIf { it.isActive }?.let { return it.await() }
        val session = session ?: return
        if (fixture != null || !canReadSocial() || identity.state.value.status != IdentityStatus.Ready) return
        val task = scope.async {
            val startedAt = clock()
            val rows = try {
                service.friendLocations(session.server)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@async
            }
            val seen = rows.mapNotNull { it.senderHandle?.let(Handle::canonical) }.toSet()
            rows.forEach { apply(it) }
            _positions.value.keys.filter { it !in seen && (appliedAt[it] ?: 0) <= startedAt }.forEach(::remove)
        }
        fetching = task
        task.await()
    }

    /** One row from a fetch or a `location:updated` push. */
    suspend fun apply(row: EncryptedLocation) {
        val me = identity.state.value.handle ?: return
        val privateKey = identity.encryptionPrivateKey() ?: return
        val sender = row.senderHandle ?: return
        val friend = friends.byHandle(sender) ?: return
        val updatedAt = parseIsoMillis(row.updatedAt) ?: return
        val key = Handle.canonical(sender)
        if (!FriendLocation.isNewerSample(_positions.value[key]?.updatedAt, updatedAt)) return
        val trusted = pins.trustedKeys(friend) ?: return
        val text = try {
            FriendShare.decrypt(row.encryptedLocation, privateKey, Base64Text.decode(trusted.signingKey), FriendShareBinding(friend.friendHandle, me, row.nonce))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return resyncKeysSoon()
        }
        val location = LocationData.parse(text) ?: return
        if (!FriendLocation.isNewerSample(_positions.value[key]?.updatedAt, updatedAt)) return
        _positions.update { it + (key to FriendPosition(friend.friendHandle, friend.friendName, friend.friendPicture, location, updatedAt)) }
        appliedAt[key] = clock()
    }

    fun remove(handle: String) {
        val key = Handle.canonical(handle)
        _positions.update { it - key }
        appliedAt.remove(key)
    }

    private fun resyncKeysSoon() {
        val now = clock()
        if (now - lastKeyResync < KEY_RESYNC_MS) return
        lastKeyResync = now
        scope.launch { friends.syncKeys() }
    }

    // Realtime (`friend-locations-realtime.ts`)

    override val owner = "friend-locations"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "location:updated" to { payload ->
            val row = runCatching { json.decodeFromJsonElement<EncryptedLocation>(payload) }.getOrNull()
            if (row != null) scope.launch { apply(row) }
        },
        "location:cleared" to { payload ->
            ((payload as? JsonObject)?.get("senderHandle") as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::remove)
        },
        RealtimeEvents.RECONNECTED to { _ -> scope.launch { fetch() } },
    )

    private companion object {
        const val KEY_RESYNC_MS = 5 * 60_000L
        val json = Json { ignoreUnknownKeys = true }
    }
}
