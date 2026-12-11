package app.parchment.services.watch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.parchment.AppContainer
import app.parchment.lib.AppInfo
import app.parchment.lib.directions.TripRequestInputs
import app.parchment.lib.directions.tripRequest
import app.parchment.lib.directions.tripRequestId
import app.parchment.lib.directions.tripsResponse
import app.parchment.lib.preferences.forMode
import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchCue
import app.parchment.lib.watch.WatchDestination
import app.parchment.lib.watch.WatchError
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchPaths
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchSession
import app.parchment.lib.watch.buildWatchContext
import app.parchment.lib.watch.watchDeviceId
import app.parchment.services.guidance.GuidanceNotification
import app.parchment.services.system.lastKnownLocation
import app.parchment.stores.UnitSystem
import app.parchment.types.Coordinates
import app.parchment.types.TripOption
import app.parchment.types.Waypoint
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Everything that crosses to a paired Wear OS watch (31a): its session, the context, guidance and its commands. */
class WatchLinkService(private val context: Context, private val container: AppContainer, private val scope: CoroutineScope) {
    private val capabilities = Wearable.getCapabilityClient(context)
    private val messages = Wearable.getMessageClient(context)
    private val data = Wearable.getDataClient(context)
    private val handed = context.getSharedPreferences("watch-link", Context.MODE_PRIVATE)
    private val notifications by lazy { GuidanceNotification(context, container.strings, container.appStore.unitSystem.value) }

    private val _watches = MutableStateFlow<Set<Node>>(emptySet())
    val watches: StateFlow<Set<Node>> = _watches

    private val cue = MutableStateFlow<WatchCue?>(null)
    private val watchActive = MutableStateFlow(false)
    private var cueCount = 0
    private var fixture: WatchContext? = null

    private val listener = CapabilityClient.OnCapabilityChangedListener { info: CapabilityInfo -> _watches.value = info.nodes }

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            runCatching {
                capabilities.addListener(listener, WatchPaths.WATCH_CAPABILITY).await()
                _watches.value = capabilities.getCapability(WatchPaths.WATCH_CAPABILITY, CapabilityClient.FILTER_ALL).await().nodes
            }.onFailure { Log.i(TAG, "No Wear OS link: ${it.message}") }
        }
        scope.launch {
            combine(container.authStore.signedIn, watches) { signedIn, nodes -> if (signedIn) nodes else emptySet() }
                .collect { nodes -> nodes.filter { it.id !in handedNodes() }.forEach { handOff(it) } }
        }
        scope.launch {
            container.authStore.signedIn.drop(1).filter { !it }.collect { signOutWatches() }
        }
        scope.launch {
            combine(container.platformSnapshot.snapshot, container.authStore.me, container.appStore.unitSystem, watches) { snapshot, me, units, nodes ->
                if (nodes.isEmpty()) null else fixture ?: buildWatchContext(snapshot, me, units == UnitSystem.Metric, Locale.getDefault().toLanguageTag(), modeTo = ::lastMode)
            }.debounce(CONTEXT_DEBOUNCE_MS).distinctUntilChanged { a, b -> a?.copy(sentAt = 0) == b?.copy(sentAt = 0) }
                .collect { it?.let { context -> putContext(context) } }
        }
        container.guidanceStore.onAnnounced = { announcement -> watchCue(announcement, "${System.currentTimeMillis()}-${cueCount++}")?.let { cue.value = it } }
        scope.launch { mirrorGuidance() }
    }

    /** Debug launches (`--es watch-fixture home`): a fixed context in place of the Library's. */
    fun useFixture(context: WatchContext) {
        fixture = context
        scope.launch { putContext(context) }
    }

    private fun lastMode(place: app.parchment.lib.platform.SnapshotPlace): String? =
        container.widgetStore.cache().tripMemory.modeTo(Coordinates(place.lat, place.lng))

    /** At most one state a second while the watch app is in front, else one a minute, and at once for a cue or a new maneuver. */
    private suspend fun mirrorGuidance() {
        var sent: WatchGuidanceState? = null
        var sentAtMs = 0L
        combine(container.guidanceStore.state, cue, watches) { state, cue, nodes -> Triple(state, cue, nodes) }.conflate().collect { (state, latestCue, nodes) ->
            if (nodes.isEmpty() || (!state.isActive && sent?.active != true)) return@collect
            val now = System.currentTimeMillis()
            val muted = container.guidanceStore.isMuted
            val next = if (state.isActive) watchGuidanceState(state, notifications.content(state, muted), muted, container.strings, latestCue, now)
            else WatchGuidanceState(active = false, headline = "", sentAt = now)
            val changed = sent == null || next.active != sent?.active || next.cue != sent?.cue || next.maneuverIcon != sent?.maneuverIcon ||
                next.headline != sent?.headline || next.muted != sent?.muted || next.transit?.stage != sent?.transit?.stage
            val gap = if (watchActive.value) MIN_GAP_MS else IDLE_GAP_MS
            if (!changed && now - sentAtMs < gap) return@collect
            sent = next
            sentAtMs = now
            runCatching {
                data.putDataItem(PutDataRequest.create(WatchPaths.GUIDANCE).setData(WatchCodec.guidance(next)).setUrgent()).await()
            }
            delay(MIN_GAP_MS)
        }
    }

    private suspend fun putContext(watchContext: WatchContext) {
        runCatching { data.putDataItem(PutDataRequest.create(WatchPaths.CONTEXT).setData(WatchCodec.context(watchContext))).await() }
            .onFailure { Log.i(TAG, "Context not sent: ${it.message}") }
    }

    /** Signs a watch in with its own session, a child of this phone's (`POST /auth/sessions/companion`). */
    private suspend fun handOff(node: Node, deviceId: String = watchDeviceId(node.id), model: String = node.displayName): Boolean {
        val server = container.serverStore.selected.value
        val grant = runCatching {
            val body = buildJsonObject {
                put("deviceId", deviceId)
                put("platform", "wearos")
                put("model", model.take(MODEL_MAX).ifBlank { "Wear OS" })
                put("appVersion", AppInfo.VERSION)
            }
            container.api.post<CompanionGrant>("/auth/sessions/companion", body.toString())
        }.getOrElse {
            Log.w(TAG, "Companion session refused", it)
            return false
        }
        val me = container.authStore.me.value
        val session = WatchSession(server, grant.token, grant.expiresAt, grant.sessionId, me?.alias ?: me?.email)
        val sent = runCatching { messages.sendMessage(node.id, WatchPaths.SESSION, WatchCodec.session(session)).await() }.isSuccess ||
            runCatching { data.putDataItem(PutDataRequest.create(WatchPaths.SESSION).setData(WatchCodec.session(session)).setUrgent()).await() }.isSuccess
        if (sent) handed.edit { putStringSet(HANDED, handedNodes() + node.id) }
        return sent
    }

    private suspend fun signOutWatches() {
        handed.edit { remove(HANDED) }
        watches.value.forEach { node -> runCatching { messages.sendMessage(node.id, WatchPaths.SIGN_OUT, ByteArray(0)).await() } }
        listOf(WatchPaths.CONTEXT, WatchPaths.GUIDANCE, WatchPaths.SESSION).forEach { path ->
            runCatching { data.deleteDataItems(android.net.Uri.Builder().scheme("wear").path(path).build()).await() }
        }
    }

    private fun handedNodes(): Set<String> = handed.getStringSet(HANDED, emptySet()).orEmpty()

    /** Answers a watch's command; called by [WatchCommandService], which may have woken the app for it. */
    suspend fun handle(nodeId: String, command: WatchCommand): WatchReply = when (command) {
        is WatchCommand.RequestSession -> requestSession(nodeId, command)
        is WatchCommand.StartGuidance -> startGuidance(command.destination, command.mode)
        WatchCommand.EndGuidance -> WatchReply(true).also { container.guidanceStore.end() }
        is WatchCommand.SetMuted -> WatchReply(true).also { if (container.guidanceStore.isMuted != command.muted) container.guidanceStore.toggleMute() }
        WatchCommand.RefreshContext -> WatchReply(true).also { refreshContext() }
        is WatchCommand.WatchActive -> WatchReply(true).also { watchActive.value = command.active }
    }

    private suspend fun requestSession(nodeId: String, command: WatchCommand.RequestSession): WatchReply {
        if (!container.authStore.signedIn.value) return WatchReply(false, WatchError.signedOut)
        val node = watches.value.firstOrNull { it.id == nodeId } ?: NodeStub(nodeId, command.model)
        return if (handOff(node, command.deviceId, command.model)) WatchReply(true) else WatchReply(false, WatchError.failed)
    }

    private suspend fun refreshContext() {
        val context = fixture ?: buildWatchContext(
            container.platformSnapshot.snapshot.value, container.authStore.me.value,
            container.appStore.unitSystem.value == UnitSystem.Metric, Locale.getDefault().toLanguageTag(), modeTo = ::lastMode,
        )
        putContext(context)
    }

    /** Plans from here in [mode] and starts guidance in the background, as the car does; needs location already granted. */
    private suspend fun startGuidance(destination: WatchDestination, mode: String): WatchReply {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val here = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }
        if (!granted || here == null) return WatchReply(false, WatchError.needsPhone)
        val stops = listOf(Waypoint(point = here), Waypoint(point = Coordinates(destination.lat, destination.lng)))
        val request = tripRequest(stops, TripRequestInputs(
            selectedMode = mode, sort = "balanced", excludedModes = emptyList(),
            routingPreferences = container.navigationPreferencesStore.routing.value.forMode(mode),
            departureTime = null, requestId = tripRequestId(),
        ))
        val trip = runCatching { tripsResponse(container.directionsService.plan(request), stops).trips.firstOrNull() }.getOrNull()
            ?: return WatchReply(false, WatchError.failed)
        container.discardResumableGuidance()
        container.guidanceStore.start(labelled(trip, destination.name), 0)
        if (container.guidanceStore.state.value.backgroundUnavailable) return WatchReply(false, WatchError.needsPhone)
        return WatchReply(true)
    }

    private fun labelled(trip: TripOption, title: String): TripOption {
        val last = trip.segments.lastOrNull() ?: return trip
        if (last.end?.get("label") != null) return trip
        val end = JsonObject((last.end ?: JsonObject(emptyMap())) + ("label" to JsonPrimitive(title)))
        return trip.copy(segments = trip.segments.dropLast(1) + last.copy(end = end))
    }

    @Serializable
    private data class CompanionGrant(val token: String, val expiresAt: String, val sessionId: String)

    private class NodeStub(private val nodeId: String, private val name: String) : Node {
        override fun getId() = nodeId
        override fun getDisplayName() = name
        override fun isNearby() = true
    }

    companion object {
        private const val TAG = "WatchLink"
        private const val HANDED = "handed"
        private const val MODEL_MAX = 64
        private const val CONTEXT_DEBOUNCE_MS = 2_000L
        private const val MIN_GAP_MS = 1_000L
        private const val IDLE_GAP_MS = 60_000L
    }
}
