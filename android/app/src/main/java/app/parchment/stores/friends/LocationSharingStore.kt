package app.parchment.stores.friends

import app.parchment.lib.friends.LocationData
import app.parchment.services.system.lastKnownLocation
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.ShareDuration
import app.parchment.lib.identity.Base64Text
import app.parchment.lib.identity.Handle
import app.parchment.lib.time.isoString
import app.parchment.lib.time.parseIsoMillis
import app.parchment.services.friends.LocationBroadcaster
import app.parchment.services.friends.LocationShareService
import app.parchment.services.locationhistory.BackgroundLocationService
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.IdentityStore
import app.parchment.types.Friendship
import app.parchment.types.ShareConfig
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Whether the device lets Parchment share at all, only while it runs, or after it's closed too. */
enum class SharingPermission { Denied, WhileUsing, Always }

/**
 * The web's useLocationShare and the broadcaster's lifecycle (20e): which friends see the user's location and for how
 * long, and whether sharing keeps going once the app is closed. The active configs are cached in the account's
 * `location-broadcast:configs` document so a boot or a sticky restart can share without the UI.
 */
class LocationSharingStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val accounts: AccountScope,
    private val service: LocationShareService,
    private val friends: FriendsStore,
    private val identity: IdentityStore,
    private val pins: FriendKeyPinsStore,
    private val canReadSocial: () -> Boolean,
    private val onError: (Throwable) -> Unit,
) : AccountScoped, RealtimeOwner {
    val broadcaster = LocationBroadcaster(context, scope)

    private var session: AccountSession? = null
    private var clocks: Job? = null
    private var watching: Job? = null

    private val _configs = MutableStateFlow<List<ShareConfig>>(emptyList())
    val configs: StateFlow<List<ShareConfig>> = _configs.asStateFlow()

    private val _saving = MutableStateFlow<Set<String>>(emptySet())
    val saving: StateFlow<Set<String>> = _saving.asStateFlow()

    /** Location is refused outright, so nothing can be shared. */
    private val _locationDenied = MutableStateFlow(false)
    val locationDenied: StateFlow<Boolean> = _locationDenied.asStateFlow()

    private val _permission = MutableStateFlow(SharingPermission.Denied)
    val permission: StateFlow<SharingPermission> = _permission.asStateFlow()

    /** "Let me know when friends check my location" (20h-d): no broadcasts, only answers to requests. */
    private val _notifyOnLook = MutableStateFlow(false)
    val notifyOnLook: StateFlow<Boolean> = _notifyOnLook.asStateFlow()

    private val _notificationsOff = MutableStateFlow(false)
    val notificationsOff: StateFlow<Boolean> = _notificationsOff.asStateFlow()

    /** Only the primary broadcasts; set by the container from the devices store. */
    var isPrimary: () -> Boolean = { true }

    /** Asks for notifications as the setting turns on; true when they're allowed. */
    var requestNotifications: suspend () -> Boolean = { true }

    /** A 30 s clock for time-left labels, staleness and expiry. */
    private val _tick = MutableStateFlow(System.currentTimeMillis())
    val tick: StateFlow<Long> = _tick.asStateFlow()

    /** Debug fixture: configs shown without a server; nothing is sent. */
    var fixture: List<ShareConfig>? = null
        set(value) {
            field = value
            value?.let {
                _configs.value = it
                _permission.value = SharingPermission.Always
            }
        }

    init {
        broadcaster.sender = {
            val state = identity.state.value
            val handle = state.handle
            if (handle == null || state.status != IdentityStatus.Ready) null
            else LocationBroadcaster.Sender(handle, identity.keysForWriting().signing.privateKey)
        }
        broadcaster.recipients = ::recipients
        broadcaster.send = { rows -> session?.let { service.update(it.server, rows) }.orEmpty() }
    }

    fun active(now: Long = _tick.value): List<ShareConfig> = _configs.value.filter { isActive(it, now) }

    fun config(handle: String): ShareConfig? = active().firstOrNull { Handle.same(it.friendHandle, handle) }

    val keepsSharingWhenClosed get() = _permission.value == SharingPermission.Always

    override suspend fun open(account: AccountSession) {
        session = account
        if (fixture != null) return
        _configs.value = account.documents.get(CONFIGS)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
        readPermission()
        startClocks()
        watching?.cancel()
        watching = scope.launch {
            identity.state.map { it.status == IdentityStatus.Ready }.distinctUntilChanged().collect { apply() }
        }
        apply()
        refresh()
    }

    override fun close() {
        broadcaster.stop()
        BackgroundLocationService.stopSharing(context)
        clocks?.cancel()
        watching?.cancel()
        clocks = null
        watching = null
        session = null
        _configs.value = fixture.orEmpty()
        _saving.value = emptySet()
        _locationDenied.value = false
        _notifyOnLook.value = false
        _notificationsOff.value = false
    }

    /** On every foreground: the permission may have changed in Settings. */
    fun foregrounded() {
        broadcaster.setVisible(true)
        readPermission()
        _locationDenied.value = _permission.value == SharingPermission.Denied && active().isNotEmpty()
        apply()
    }

    fun backgrounded() {
        broadcaster.setVisible(false)
    }

    /** `loadFriendsWithSharing`: the server's configs, then the cache and the broadcaster follow. */
    suspend fun refresh() {
        val session = session ?: return
        if (fixture != null || !canReadSocial()) return
        val fresh = try {
            service.configs(session.server)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        if (session !== this.session) return
        runCatching { service.settings(session.server) }.getOrNull()?.let { _notifyOnLook.value = it.notifyOnLook }
        setConfigs(fresh.filter { isActive(it) })
    }

    // Primary and on-request (20h)

    /** Asks a friend's primary for a fresh fix. */
    suspend fun request(handle: String, reason: String): app.parchment.lib.friends.RequestAnswer {
        val session = session ?: throw IllegalStateException("No account")
        return service.request(session.server, handle, reason)
    }

    /** The primary moved to or away from this device. */
    fun primaryChanged() = apply()

    /** This device just became primary: friends get a fix at once. Background location is the caller's next ask. */
    fun becamePrimary() {
        apply()
        broadcaster.broadcastNow()
    }

    suspend fun setNotifyOnLook(on: Boolean) {
        val session = session
        val previous = _notifyOnLook.value
        _notifyOnLook.value = on
        apply()
        if (fixture != null || session == null) return
        try {
            _notifyOnLook.value = service.setNotifyOnLook(session.server, on).notifyOnLook
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _notifyOnLook.value = previous
            apply()
            return onError(e)
        }
        if (on) _notificationsOff.value = !requestNotifications()
        apply()
    }

    /**
     * Answers a request: one fix to every active share, or only to the viewers while the user lets friends check on
     * request, each item naming the request.
     */
    suspend fun answer(fix: app.parchment.lib.friends.LocationData, viewers: List<String>, requestId: String) {
        var targets = recipients()
        if (_notifyOnLook.value) targets = targets.filter { target -> viewers.any { Handle.same(it, target.handle) } }
        if (targets.isNotEmpty()) runCatching { broadcaster.sendOnce(fix, targets, requestId) }
    }

    /**
     * Saves a share once location is allowed. Returns false when it wasn't saved. Asking for Always is the caller's
     * next step, after this returns, so it never holds sharing up.
     */
    suspend fun share(friend: Friendship, duration: ShareDuration): Boolean = share(friend, duration.expiry()?.toEpochMilli())

    /** [expiresAtMs] null shares until turned off. */
    suspend fun share(friend: Friendship, expiresAtMs: Long?): Boolean {
        readPermission()
        if (_permission.value == SharingPermission.Denied) {
            _locationDenied.value = true
            return false
        }
        _locationDenied.value = false
        val session = session ?: return false
        if (fixture != null) {
            fixture = fixture.orEmpty().filterNot { Handle.same(it.friendHandle, friend.friendHandle) } +
                ShareConfig(friend.friendHandle, true, expiresAtMs?.let(::isoString))
            return true
        }
        val key = Handle.canonical(friend.friendHandle)
        _saving.update { it + key }
        try {
            service.share(session.server, friend.friendHandle, expiresAtMs?.let(::isoString))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
            return false
        } finally {
            _saving.update { it - key }
        }
        refreshAndBroadcast()
        return true
    }

    suspend fun stop(handle: String) {
        val session = session ?: return
        if (fixture != null) {
            fixture = fixture.orEmpty().filterNot { Handle.same(it.friendHandle, handle) }
            return
        }
        val key = Handle.canonical(handle)
        _saving.update { it + key }
        try {
            service.stop(session.server, handle)
            setConfigs(_configs.value.filterNot { Handle.same(it.friendHandle, handle) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        } finally {
            _saving.update { it - key }
        }
        refreshAndBroadcast()
    }

    /** Stops sharing with everyone, as Lookout and the notification offer. */
    suspend fun stopAll() = active().forEach { stop(it.friendHandle) }

    /** After a permission flow ends, so the lines and the service follow it. */
    fun permissionChanged() {
        readPermission()
        _locationDenied.value = _permission.value == SharingPermission.Denied && active().isNotEmpty()
        apply()
    }

    /** After trusting new keys, so the friend gets a fresh position at once. */
    fun broadcastNow() = broadcaster.broadcastNow()

    /**
     * The latest fix to these friends now, whether or not the broadcaster runs: Share arrival sends even when friends
     * otherwise see the user only on request.
     */
    suspend fun send(handles: List<String>) {
        val fix = broadcaster.latest ?: lastKnownLocation(context)?.let { LocationData(it.latitude, it.longitude, it.accuracy.toDouble(), timestamp = it.time.toDouble()) }
            ?: return
        val chosen = handles.map(Handle::canonical).toSet()
        val targets = recipients().filter { Handle.canonical(it.handle) in chosen }
        if (targets.isNotEmpty()) runCatching { broadcaster.sendOnce(fix, targets) }
    }

    /** A boot or a sticky restart: waits for the account, then shares if a cached share is still on. True when it does. */
    suspend fun resumeInBackground(): Boolean {
        withTimeoutOrNull(ACCOUNT_WAIT_MS) { accounts.current.first { it != null } } ?: return false
        withTimeoutOrNull(ACCOUNT_WAIT_MS) { identity.state.first { it.status != IdentityStatus.Loading } }
        readPermission()
        broadcaster.setVisible(false)
        apply()
        return broadcaster.running
    }

    private suspend fun refreshAndBroadcast() {
        refresh()
        broadcaster.broadcastNow()
    }

    private fun apply() {
        val run = fixture == null && session != null && identity.state.value.status == IdentityStatus.Ready &&
            active().isNotEmpty() && _permission.value != SharingPermission.Denied && isPrimary() && !_notifyOnLook.value
        if (run) {
            broadcaster.start()
            BackgroundLocationService.startSharing(context, active().size, sticky = _permission.value == SharingPermission.Always)
        } else {
            broadcaster.stop()
            BackgroundLocationService.stopSharing(context)
        }
    }

    private fun readPermission() {
        if (fixture != null) return
        fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        _permission.value = when {
            !granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION) -> SharingPermission.Denied
            granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> SharingPermission.Always
            else -> SharingPermission.WhileUsing
        }
    }

    /** Friends with an active share whose keys pass the pin check; cached friends fall back to their pins. */
    private suspend fun recipients(): List<LocationBroadcaster.Recipient> {
        val shared = active().map { Handle.canonical(it.friendHandle) }.toSet()
        return friends.friends.value.filter { Handle.canonical(it.friendHandle) in shared }.mapNotNull { friend ->
            val keys = pins.trustedKeys(friend) ?: return@mapNotNull null
            runCatching { LocationBroadcaster.Recipient(friend.friendHandle, Base64Text.decode(keys.encryptionKey)) }.getOrNull()
        }
    }

    private fun setConfigs(next: List<ShareConfig>) {
        _configs.value = next
        session?.let { session ->
            val active = next.filter { isActive(it) }
            session.persist(CONFIGS) {
                if (active.isEmpty()) session.documents.remove(CONFIGS) else session.documents.put(CONFIGS, json.encodeToString(serializer, active))
            }
        }
        apply()
    }

    private fun startClocks() {
        clocks?.cancel()
        clocks = scope.launch {
            launch {
                while (isActive) {
                    delay(TICK_MS)
                    _tick.value = System.currentTimeMillis()
                    if (_configs.value.any { !isActive(it) }) setConfigs(active())
                }
            }
            launch {
                while (isActive) {
                    delay(FriendLocation.STATIONARY_REFRESH_MS)
                    refresh()
                }
            }
        }
    }

    // Realtime (`location-broadcast-realtime.ts`)

    override val owner = "location-broadcast"

    override fun handlers(): Map<String, RealtimeHandler> {
        val refresh: RealtimeHandler = { _ -> scope.launch { refresh() } }
        return mapOf(
            "friendship:created" to refresh,
            "friendship:removed" to refresh,
            "location-share:changed" to refresh,
            "location-settings:changed" to { payload ->
                ((payload as? JsonObject)?.get("notifyOnLook") as? JsonPrimitive)?.booleanOrNull?.let {
                    _notifyOnLook.value = it
                    apply()
                }
            },
            RealtimeEvents.RECONNECTED to refresh,
        )
    }

    companion object {
        const val CONFIGS = "location-broadcast:configs"
        private const val TICK_MS = 30_000L
        private const val ACCOUNT_WAIT_MS = 20_000L
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val serializer = ListSerializer(ShareConfig.serializer())

        fun isActive(config: ShareConfig, now: Long = System.currentTimeMillis()) =
            ShareDuration.isActive(config.enabled, parseIsoMillis(config.expiresAt)?.let(Instant::ofEpochMilli), Instant.ofEpochMilli(now))
    }
}
