package app.parchment.stores.friends

import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.Federation
import app.parchment.lib.identity.FederationMessage
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.SignedFederationEnvelope
import app.parchment.services.friends.FriendsService
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.IndexedColumn
import app.parchment.services.storage.RowTableSpec
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.IdentityStore
import app.parchment.types.FriendInvitation
import app.parchment.types.Friendship
import app.parchment.types.RemoteUserInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

/** Why a handle lookup came back empty: nobody by that handle, or the lookup itself failed. */
enum class LookupFailure { NotFound, Failed }

class NoIdentityException : IllegalStateException("No identity on this device")

/**
 * The web's friends.store.ts: the friend list and both invitation lists, cached in the account's tables so an offline
 * start shows them, and the actions on them. Friends are cached without their keys (`cacheableFriend`).
 */
class FriendsStore(
    private val scope: CoroutineScope,
    private val service: FriendsService,
    private val identity: IdentityStore,
    private val pins: FriendKeyPinsStore,
    private val canReadSocial: () -> Boolean,
) : AccountScoped, RealtimeOwner {
    private var session: AccountSession? = null
    private var loading: Deferred<Unit>? = null
    private val resolved = mutableMapOf<String, RemoteUserInfo>()

    private val _friends = MutableStateFlow<List<Friendship>>(emptyList())
    val friends: StateFlow<List<Friendship>> = _friends.asStateFlow()

    private val _invitations = MutableStateFlow<List<FriendInvitation>>(emptyList())
    val invitations: StateFlow<List<FriendInvitation>> = _invitations.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _syncingKeys = MutableStateFlow(false)
    val syncingKeys: StateFlow<Boolean> = _syncingKeys.asStateFlow()

    /** Debug fixture: lists shown without a server, and every load leaves them be. */
    var fixture: Pair<List<Friendship>, List<FriendInvitation>>? = null
        set(value) {
            field = value
            value?.let(::applyFixture)
        }

    /** Called after a key sync, so friends' locations are fetched again. */
    var afterKeySync: suspend () -> Unit = {}

    override suspend fun open(account: AccountSession) {
        session = account
        fixture?.let { return applyFixture(it) }
        val friendRows = runCatching { account.table(FRIENDS).load() }.getOrDefault(emptyList())
        val invitationRows = runCatching { account.table(INVITATIONS).load() }.getOrDefault(emptyList())
        if (session !== account) return
        _friends.value = friendRows.mapNotNull { decode<Friendship>(it) }
        _invitations.value = invitationRows.mapNotNull { decode<FriendInvitation>(it) }
    }

    override fun close() {
        session = null
        loading?.cancel()
        loading = null
        resolved.clear()
        _friends.value = emptyList()
        _invitations.value = emptyList()
        _loaded.value = false
        _loading.value = false
        fixture?.let(::applyFixture)
    }

    val incoming get() = _invitations.value.filter { it.isIncoming }
    val outgoing get() = _invitations.value.filter { !it.isIncoming }

    fun byHandle(handle: String): Friendship? = _friends.value.firstOrNull { Handle.same(it.friendHandle, handle) }

    // Loading

    /** One request at a time; a failure keeps the list it had. */
    suspend fun refresh() {
        loading?.takeIf { it.isActive }?.let { return it.await() }
        val session = session ?: return
        if (fixture != null || !canReadSocial()) return
        val task = scope.async {
            val fresh = quietly { service.friends(session.server) } ?: return@async
            if (session !== this@FriendsStore.session) return@async
            setFriends(session, fresh)
            _loaded.value = true
        }
        loading = task
        task.await()
    }

    suspend fun ensureLoaded() {
        if (!_loaded.value) refresh()
    }

    suspend fun loadInvitations() {
        val session = session ?: return
        if (fixture != null || !canReadSocial()) return
        val (incoming, outgoing) = coroutineScope {
            val incoming = async { quietly { service.invitations(session.server, FriendInvitation.INCOMING) } }
            val outgoing = async { quietly { service.invitations(session.server, FriendInvitation.OUTGOING) } }
            incoming.await() to outgoing.await()
        }
        if (incoming == null || outgoing == null || session !== this.session) return
        setInvitations(session, incoming + outgoing)
    }

    suspend fun loadAll() {
        _loading.value = true
        try {
            coroutineScope {
                launch { refresh() }
                launch { loadInvitations() }
            }
        } finally {
            _loading.value = false
        }
    }

    /** Quiet: true when any friend's keys changed, after which the list is read again. */
    suspend fun syncKeys(): Boolean {
        val session = session ?: return false
        if (fixture != null || !canReadSocial()) return false
        val updated = quietly { service.syncKeys(session.server) } ?: return false
        if (updated) reload(session)
        return updated
    }

    /** The Sync keys action: one at a time, then friends' locations again. False when it failed. */
    suspend fun syncKeysAction(): Boolean {
        val session = session ?: return false
        if (_syncingKeys.value) return false
        _syncingKeys.value = true
        try {
            if (fixture == null && service.syncKeys(session.server)) reload(session)
            afterKeySync()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        } finally {
            _syncingKeys.value = false
        }
    }

    private suspend fun reload(session: AccountSession) {
        val fresh = quietly { service.friends(session.server) } ?: return
        if (session === this.session) setFriends(session, fresh)
    }

    // Actions

    /** Cached per handle for the session; 404 or a user without keys is [LookupFailure.NotFound]. */
    suspend fun resolve(handle: String): Result<RemoteUserInfo> {
        resolved[handle]?.let { return Result.success(it) }
        val session = session ?: return Result.failure(LookupException(LookupFailure.Failed))
        return try {
            val info = service.resolve(session.server, handle)
            if (info.signingKey.isEmpty() || info.encryptionKey.isEmpty()) return Result.failure(LookupException(LookupFailure.NotFound))
            resolved[handle] = info
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            Result.failure(LookupException(if (e.status == 404) LookupFailure.NotFound else LookupFailure.Failed))
        } catch (_: Exception) {
            Result.failure(LookupException(LookupFailure.Failed))
        }
    }

    suspend fun invite(handle: String) {
        val session = session ?: throw NoIdentityException()
        val invitation = service.invite(session.server, handle, envelope(FederationMessage.FRIEND_INVITE, handle))
        setInvitations(session, _invitations.value + invitation)
    }

    suspend fun accept(invitation: FriendInvitation) {
        val session = session ?: return
        service.accept(session.server, invitation.id, envelope(FederationMessage.FRIEND_ACCEPT, invitation.fromHandle))
        setInvitations(session, _invitations.value.filter { it.id != invitation.id })
        refresh()
    }

    suspend fun reject(invitation: FriendInvitation) {
        val session = session ?: return
        val signed = if (identity.state.value.handle == null) null else runCatching { envelope(FederationMessage.FRIEND_REJECT, invitation.fromHandle) }.getOrNull()
        service.reject(session.server, invitation.id, signed)
        setInvitations(session, _invitations.value.filter { it.id != invitation.id })
    }

    suspend fun cancel(invitation: FriendInvitation) {
        val session = session ?: return
        service.cancel(session.server, invitation.id)
        setInvitations(session, _invitations.value.filter { it.id != invitation.id })
    }

    /** Drops the pin only after the server confirms, so a friend hidden by the server can't reset trust. */
    suspend fun remove(friend: Friendship) {
        val session = session ?: return
        val revoke = runCatching { envelope(FederationMessage.RELATIONSHIP_REVOKE, friend.friendHandle) }.getOrNull()
        service.remove(session.server, friend.friendHandle, revoke)
        setFriends(session, _friends.value.filter { it.id != friend.id })
        pins.forget(friend.friendHandle)
    }

    private fun envelope(type: String, to: String): SignedFederationEnvelope {
        val me = identity.state.value.handle ?: throw NoIdentityException()
        if (identity.state.value.status != IdentityStatus.Ready) throw NoIdentityException()
        return Federation.sign(type, me, to, signingPrivateKey = identity.keysForWriting().signing.privateKey)
    }

    // Cache

    private fun setFriends(session: AccountSession, fresh: List<Friendship>) {
        _friends.value = fresh
        val rows = fresh.map { json.encodeToJsonElement(cacheableFriend(it)).jsonObject }
        session.persist("friends") { session.table(FRIENDS).replaceAll(rows) }
    }

    private fun setInvitations(session: AccountSession, fresh: List<FriendInvitation>) {
        _invitations.value = fresh
        val rows = fresh.map { json.encodeToJsonElement(it).jsonObject }
        session.persist("friend invitations") { session.table(INVITATIONS).replaceAll(rows) }
    }

    private fun applyFixture(fixture: Pair<List<Friendship>, List<FriendInvitation>>) {
        _friends.value = fixture.first
        _invitations.value = fixture.second
        _loaded.value = true
    }

    private suspend fun <T> quietly(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // Realtime (`friends-realtime.ts`)

    override val owner = "friends"

    override fun handlers(): Map<String, RealtimeHandler> {
        fun run(work: suspend () -> Unit): RealtimeHandler = { _ -> if (canReadSocial()) scope.launch { work() } }
        return mapOf(
            "friendship:created" to run { loadAll() },
            "friendship:removed" to run { refresh() },
            "friend-invitation:created" to run { loadInvitations() },
            "friend-invitation:rejected" to run { loadInvitations() },
            "friend-invitation:cancelled" to run { loadInvitations() },
            "user:profile-updated" to run { refresh() },
            "location-settings:changed" to { payload ->
                val o = payload as? JsonObject
                val sender = (o?.get("senderHandle") as? JsonPrimitive)?.contentOrNull
                val onRequest = (o?.get("locationOnRequest") as? JsonPrimitive)?.booleanOrNull
                if (sender != null && onRequest != null) setOnRequest(sender, onRequest)
            },
            RealtimeEvents.RECONNECTED to run { loadAll() },
        )
    }

    /** A friend turned "Let me know when friends check my location" on or off; on, their marker goes at once. */
    var onOnRequest: (handle: String) -> Unit = {}

    fun setOnRequest(handle: String, onRequest: Boolean) {
        _friends.value = _friends.value.map { if (Handle.same(it.friendHandle, handle)) it.copy(locationOnRequest = onRequest) else it }
        if (onRequest) onOnRequest(handle)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val FRIENDS = RowTableSpec("friends", listOf(IndexedColumn("handle", "friendHandle", nullable = false)))
        private val INVITATIONS = RowTableSpec("friend_invitations", listOf(IndexedColumn("direction", "direction", nullable = false)))

        /** Offline, keys come only from the pin store. */
        fun cacheableFriend(friend: Friendship) = friend.copy(friendSigningKey = null, friendEncryptionKey = null)

        private inline fun <reified T> decode(row: JsonObject): T? = runCatching { json.decodeFromJsonElement<T>(row) }.getOrNull()
    }
}

class LookupException(val failure: LookupFailure) : Exception(failure.name)
