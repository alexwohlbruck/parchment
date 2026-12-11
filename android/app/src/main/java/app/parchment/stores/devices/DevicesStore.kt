package app.parchment.stores.devices

import android.content.Context
import android.os.Build
import android.provider.Settings
import app.parchment.lib.AppInfo
import app.parchment.lib.devices.DeviceView
import app.parchment.lib.devices.DeviceWire
import app.parchment.lib.devices.Devices
import app.parchment.lib.friends.LocationData
import app.parchment.lib.friends.LocationRequest
import app.parchment.lib.friends.RequestAnswer
import app.parchment.lib.identity.DeviceEncryption
import app.parchment.lib.time.isoString
import app.parchment.services.devices.DeviceLocator
import app.parchment.services.devices.DevicesService
import app.parchment.services.devices.withBattery
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.stores.DeviceIdStore
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.IdentityStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * The web's devices.store.ts plus this device's own half (20h-a): registering, choosing the primary and sending its
 * sealed reports. The list is opened with the seed; nothing here is logged.
 */
class DevicesStore(
    private val context: Context,
    private val scope: CoroutineScope,
    private val service: DevicesService,
    private val identity: IdentityStore,
    private val deviceIds: DeviceIdStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : AccountScoped, RealtimeOwner {
    private var session: AccountSession? = null
    private var watching: Job? = null
    private var lastReportAt: Long? = null
    private var lastNonce: String? = null
    private var registeredWithInfo = false

    private val _devices = MutableStateFlow<List<DeviceView>>(emptyList())
    val devices: StateFlow<List<DeviceView>> = _devices.asStateFlow()

    private val _push = MutableStateFlow(DevicesService.Push())
    val push: StateFlow<DevicesService.Push> = _push.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** Devices with a locate in flight, until their report lands or 20 s pass. */
    private val _locating = MutableStateFlow<Map<String, RequestAnswer>>(emptyMap())
    val locating: StateFlow<Map<String, RequestAnswer>> = _locating.asStateFlow()

    private val _primaryId = MutableStateFlow<String?>(null)
    private var primaryKnown = false

    /** This device holds the `locate` capability with a working push route. */
    private val _pushRoute = MutableStateFlow(false)
    val pushRoute: StateFlow<Boolean> = _pushRoute.asStateFlow()

    /** The Devices tab is open, so every device is on the map. */
    val listOpen = MutableStateFlow(false)

    /** The device whose page is open, drawn even with the Friends layer off. */
    val openDeviceId = MutableStateFlow<String?>(null)

    private val _switching = MutableStateFlow(false)
    val switching: StateFlow<Boolean> = _switching.asStateFlow()

    /** The primary moved to or away from this device. */
    var onPrimaryChanged: () -> Unit = {}

    /** This device just became primary: ask for background location when sharing, then broadcast. */
    var onBecamePrimary: suspend () -> Unit = {}

    /** A `location:requested` arrived over realtime. */
    var onRequested: (String) -> Unit = {}

    /** Debug fixture: devices shown without a server. */
    var fixture: List<DeviceView>? = null
        set(value) {
            field = value
            value?.let {
                _devices.value = it
                _loaded.value = true
                primaryKnown = true
                _primaryId.value = it.firstOrNull { d -> d.isPrimary }?.id
            }
        }

    val currentId: String? get() = deviceIds.current

    /** Unknown counts as primary, so a cold start broadcasts until the server says otherwise. */
    val isThisPrimary: Boolean get() = !primaryKnown || _primaryId.value == currentId

    fun device(id: String) = _devices.value.firstOrNull { it.id == id }

    override suspend fun open(account: AccountSession) {
        session = account
        if (fixture != null) return
        deviceIds.deviceId()
        register()
        watching?.cancel()
        watching = scope.launch {
            identity.state.map { it.status == IdentityStatus.Ready }.distinctUntilChanged().drop(1).collect { ready ->
                if (ready && !registeredWithInfo) {
                    register()
                    reportNow()
                }
            }
        }
        load()
    }

    override fun close() {
        watching?.cancel()
        watching = null
        session = null
        _devices.value = fixture.orEmpty()
        _loaded.value = fixture != null
        _locating.value = emptyMap()
        listOpen.value = false
        openDeviceId.value = null
        if (fixture == null) {
            _primaryId.value = null
            primaryKnown = false
        }
        _pushRoute.value = false
        lastReportAt = null
        lastNonce = null
        registeredWithInfo = false
    }

    /** `POST /devices`: on launch, and again once the identity is set up or restored so the name can be sealed. */
    suspend fun register() {
        val session = session ?: return
        val id = deviceIds.deviceId()
        val seed = identity.seedForReading()
        val sealed = seed?.let { runCatching { DeviceEncryption.sealInfo(localInfo(), it, session.account.userId, id) }.getOrNull() }
        val registration = DevicesService.Registration(id, formFactor = formFactor(), appVersion = AppInfo.VERSION,
            osVersion = Build.VERSION.RELEASE, encryptedInfo = sealed)
        val registered = attempt { service.register(session.server, registration) } ?: return
        if (session !== this.session) return
        registeredWithInfo = sealed != null
        setPrimary(registered.primaryDeviceId)
        upsert(registered.device)
    }

    suspend fun load() {
        val session = session ?: return
        if (fixture != null) return
        val listing = attempt { service.list(session.server) } ?: return
        if (session !== this.session) return
        _devices.value = listing.devices.map(::open)
        _push.value = listing.push
        setPrimary(listing.primaryDeviceId)
        _loaded.value = true
    }

    /** Before sign-out: the row and its push tokens go, so friends stop being sent this device. */
    suspend fun signOut(server: String) {
        attempt { service.removeCurrent(server) }
    }

    /** "Use this phone as my location", offered only on the device itself. */
    suspend fun makePrimary(onError: (Throwable) -> Unit) {
        val session = session ?: return
        _switching.value = true
        try {
            service.makePrimary(session.server)
            setPrimary(currentId)
            onBecamePrimary()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        } finally {
            _switching.value = false
        }
    }

    suspend fun remove(id: String, onError: (Throwable) -> Unit) {
        val session = session ?: return
        try {
            service.remove(session.server, id)
            forget(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        }
    }

    suspend fun locate(id: String) {
        if (id == currentId) return reportNow()
        val session = session ?: return
        val answer = attempt { service.locate(session.server, id) } ?: return
        if (!LocationRequest.isWaiting(answer.status)) return
        _locating.update { it + (id to answer) }
        scope.launch {
            delay(LocationRequest.TIMEOUT_MS)
            _locating.update { if (it[id] == answer) it - id else it }
        }
    }

    fun isUpdating(id: String, now: Long = clock()) = LocationRequest.isUpdating(_locating.value[id], device(id)?.locationUpdatedAt, now)

    fun setPushRoute(on: Boolean) {
        _pushRoute.value = on
    }

    /** The server refused a friend update as `not-primary`: another device took over and this one missed the event. */
    fun refusedNotPrimary() {
        if (_primaryId.value == currentId || !primaryKnown) setPrimary(null)
        scope.launch { load() }
    }

    // Reports

    /** A report riding on another fix: one a minute while moving, one per stationary refresh while still. */
    fun report(location: LocationData, still: Boolean) {
        if (!Devices.isReportDue(lastReportAt, clock(), still, _pushRoute.value)) return
        scope.launch { send(location) }
    }

    /** The app came to or left the foreground, or someone asked: the latest fix goes now. */
    suspend fun reportNow() {
        DeviceLocator.last(context)?.let { send(DeviceLocator.data(it)) }
    }

    suspend fun send(location: LocationData) {
        val session = session ?: return
        val seed = identity.seedForReading() ?: return
        val id = currentId ?: return
        var nonce = isoString(clock())
        lastNonce?.let { if (nonce <= it) nonce = isoString(clock() + 1) }
        val sealed = runCatching { DeviceEncryption.sealLocation(withBattery(context, location), seed, session.account.userId, id, nonce) }.getOrNull()
            ?: return
        lastReportAt = clock()
        lastNonce = nonce
        attempt { service.report(session.server, sealed, nonce) }
    }

    // Store

    private fun open(wire: DeviceWire): DeviceView {
        val seed = identity.seedForReading()
        val userId = session?.account?.userId
        return Devices.open(
            wire,
            { w -> DeviceEncryption.openInfo(checkNotNull(w.encryptedInfo), checkNotNull(seed), checkNotNull(userId), w.id) },
            { w ->
                DeviceEncryption.openLocation(checkNotNull(w.encryptedLocation), checkNotNull(seed), checkNotNull(userId), w.id, checkNotNull(w.locationNonce))
            },
        )
    }

    fun upsert(wire: DeviceWire) {
        val view = open(wire)
        _devices.update { list ->
            list.filter { it.id != view.id }.map { if (view.isPrimary && it.isPrimary) it.copy(isPrimary = false) else it } + view
        }
        if (view.isPrimary) setPrimary(view.id)
        val pending = _locating.value[view.id]
        if (pending != null && !LocationRequest.isUpdating(pending, view.locationUpdatedAt, clock())) _locating.update { it - view.id }
    }

    fun forget(id: String) {
        _devices.update { list -> list.filter { it.id != id } }
        if (id == _primaryId.value) setPrimary(null)
    }

    fun setPrimary(id: String?) {
        val was = isThisPrimary
        _primaryId.value = id
        primaryKnown = true
        _devices.update { list -> list.map { if (it.isPrimary == (it.id == id)) it else it.copy(isPrimary = it.id == id) } }
        if (was != isThisPrimary) onPrimaryChanged()
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // This device

    fun formFactor() = if (context.resources.configuration.smallestScreenWidthDp >= TABLET_WIDTH_DP) "tablet" else "phone"

    /** The user's own device name ("Sam's Pixel"), falling back to the model. */
    fun localInfo(): DeviceEncryption.Info {
        val model = Devices.model(Build.MANUFACTURER, Build.MODEL)
        val name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() } ?: model
        return DeviceEncryption.Info(name, model)
    }

    // Realtime (`devices-realtime.ts`)

    override val owner = "devices"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "device:updated" to { payload -> runCatching { json.decodeFromJsonElement<DeviceWire>(payload) }.getOrNull()?.let(::upsert) },
        "device:removed" to { payload -> ((payload as? JsonObject)?.get("deviceId") as? JsonPrimitive)?.contentOrNull?.let(::forget) },
        "device:primary-changed" to { payload -> setPrimary(((payload as? JsonObject)?.get("primaryDeviceId") as? JsonPrimitive)?.contentOrNull) },
        "location:requested" to { payload -> ((payload as? JsonObject)?.get("requestId") as? JsonPrimitive)?.contentOrNull?.let(onRequested) },
        RealtimeEvents.RECONNECTED to { _ -> scope.launch { load() } },
    )

    companion object {
        private const val TABLET_WIDTH_DP = 600
        private val json = Json { ignoreUnknownKeys = true }
    }
}
