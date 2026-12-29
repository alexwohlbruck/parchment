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
import app.parchment.lib.watch.GuidanceOwner
import app.parchment.lib.watch.TimedPosition
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.navInputs
import app.parchment.lib.watch.recentPositions
import app.parchment.lib.watch.routeGeometry
import app.parchment.lib.watch.stayedPut
import app.parchment.lib.watch.watchCue
import app.parchment.lib.guidance.navSegmentInput
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import app.parchment.lib.watch.WatchPaths
import app.parchment.lib.watch.WatchReply
import app.parchment.lib.watch.WatchSession
import app.parchment.lib.watch.buildWatchContext
import app.parchment.lib.watch.FriendFix
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.lib.watch.WatchStep
import app.parchment.lib.watch.thinLine
import app.parchment.lib.watch.watchFriends
import app.parchment.lib.watch.watchOfflineAreas
import app.parchment.lib.watch.watchRecents
import app.parchment.lib.guidance.stepText
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.widgets.LeaveByKind
import app.parchment.stores.ColorSchemePreference
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
    private val markedLocations = WatchMarkedLocations(
        collections = { container.collectionsStore.collections.value },
        create = container.collectionsStore::createQuietly,
        write = { collection, point -> container.savedPlaces.writePoint(collection, point) },
        prefs = handed,
        t = { container.strings.t(it) },
    )
    private val notifications by lazy { GuidanceNotification(context, container.strings, container.appStore.unitSystem.value) }

    private val _watches = MutableStateFlow<Set<Node>>(emptySet())
    val watches: StateFlow<Set<Node>> = _watches

    private val cue = MutableStateFlow<WatchCue?>(null)
    private val watchActive = MutableStateFlow(false)
    private var cueCount = 0
    private var fixture: WatchContext? = null
    private val sentAvatars = mutableMapOf<String, Long>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<WatchReply>>()
    private var positions = emptyList<TimedPosition>()
    /** The phone guided a trip being shared (31o), so its end is the phone's to report. */
    private var arrivalOnPhone = false

    private val _watchGuiding = MutableStateFlow(false)
    /** The watch owns guidance (31k): the phone shows *Guiding on your watch* with *Continue here*. */
    val watchGuiding: StateFlow<Boolean> = _watchGuiding

    private val _offlineToWatch = MutableStateFlow(handed.getBoolean(OFFLINE_TO_WATCH, true))
    /** *Save on my watch too* (31l): the phone's offline areas go to the watch, which fetches its own packs. On by default. */
    val offlineToWatch: StateFlow<Boolean> = _offlineToWatch

    fun setOfflineToWatch(on: Boolean) {
        handed.edit().putBoolean(OFFLINE_TO_WATCH, on).apply()
        _offlineToWatch.value = on
    }

    /** A watch with Parchment is connected: the phone's own guidance and countdown notifications stay off it (31h). */
    val hasWatch: Boolean get() = watches.value.isNotEmpty()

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
            val inputs: List<Flow<Any?>> = listOf(
                container.platformSnapshot.snapshot, container.authStore.me, container.appStore.unitSystem, watches, throttledFriends(),
                container.recentsStore.places.entries, container.recentsStore.searches.entries, container.themeStore.colorScheme,
                container.navigationPreferencesStore.guidance, container.offlineStore.regions, offlineToWatch,
                container.mapEngineStore.engine, container.mapStore.settings, container.serverStore.selected,
            )
            combine(inputs) { if (watches.value.isEmpty()) null else fixture ?: buildContext() }
                .debounce(CONTEXT_DEBOUNCE_MS).distinctUntilChanged { a, b -> a?.copy(sentAt = 0) == b?.copy(sentAt = 0) }
                .collect { it?.let { context -> putContext(context); sendAvatars(context) } }
        }
        scope.launch { mirrorRoute() }
        container.watchKeys.start()
        scope.launch {
            container.guidanceStore.state.collect { state ->
                val at = state.progress?.puck?.position ?: return@collect
                positions = recentPositions(positions, TimedPosition(System.currentTimeMillis(), at))
            }
        }
        scope.launch { container.guidanceStore.state.collect { if (it.isActive) _watchGuiding.value = false } }
        container.guidanceStore.onAnnounced = { announcement -> watchCue(announcement, "${System.currentTimeMillis()}-${cueCount++}")?.let { cue.value = it } }
        scope.launch { mirrorGuidance() }
    }

    /** Debug launches (`--es watch-fixture home`): a fixed context in place of the Library's. */
    fun useFixture(context: WatchContext) {
        fixture = context
        scope.launch { putContext(context) }
    }

    /** Friends' positions at most every 30 s while the watch app is in front, else every 5 minutes (31f). */
    private fun throttledFriends(): Flow<Any?> = flow {
        container.friendLocationsStore.positions.collect {
            emit(it)
            delay(if (watchActive.value) FRIENDS_ACTIVE_MS else FRIENDS_IDLE_MS)
        }
    }.conflate()

    private fun buildContext(): WatchContext {
        val positions = container.friendLocationsStore.positions.value.values.map { p ->
            FriendFix(p.friendHandle, p.displayName, p.location.lat, p.location.lng, p.location.accuracy, p.updatedAt, hasPicture = avatarFile(p.friendHandle) != null)
        }
        val cache = container.widgetStore.cache()
        val settings = container.mapStore.settings.value
        val scene = if (container.mapEngineStore.engine.value == app.parchment.lib.map.MapEngineId.Ressel) {
            app.parchment.lib.watch.WatchMapScene(
                container.serverStore.selected.value, settings.mapStyle, settings.terrain3d, settings.buildings3d,
                settings.objects3d, settings.shadowMode != app.parchment.lib.map.ShadowMode.Off,
                settings.labels.placeLabels, settings.labels.roadLabels, settings.labels.poi, settings.labels.transit, settings.indoorMaps,
            )
        } else null
        return buildWatchContext(
            container.platformSnapshot.snapshot.value, container.authStore.me.value,
            container.appStore.unitSystem.value == UnitSystem.Metric, Locale.getDefault().toLanguageTag(),
            friends = watchFriends(positions, cache.friends),
            recents = watchRecents(container.recentsStore.places.entries.value, container.recentsStore.searches.entries.value),
            appearance = when (container.themeStore.colorScheme.value) {
                ColorSchemePreference.Light -> "light"
                ColorSchemePreference.Dark -> "dark"
                ColorSchemePreference.Auto -> "system"
            },
            haptics = container.navigationPreferencesStore.guidance.value.watchHaptics,
            upcomingTrips = cache.leaveBy?.destinations.orEmpty().filter { it.kind == LeaveByKind.Trip },
            modeTo = ::lastMode,
        ).copy(mapScene = scene, offlineAreas = if (offlineToWatch.value) watchOfflineAreas(container.offlineStore.regionsNow()) else emptyList())
    }

    private fun avatarFile(handle: String): File? =
        container.widgetStore.cache().friends.firstOrNull { it.handle == handle }?.avatar?.let(container.widgetStore::picture)?.takeIf { it.exists() }

    /** Friends' pictures, each sent once until the widgets save a newer one. */
    private suspend fun sendAvatars(context: WatchContext) {
        context.friends.forEach { friend ->
            val key = friend.avatarImage ?: return@forEach
            val file = avatarFile(friend.handle) ?: return@forEach
            if (sentAvatars[key] == file.lastModified()) return@forEach
            if (putImage(key, file.readBytes())) sentAvatars[key] = file.lastModified()
        }
    }

    /** The guided route's steps and line once per route; the watch draws its own map along it (31i). */
    private suspend fun mirrorRoute() {
        var routeSent: Any? = null
        container.guidanceStore.state.collect { state ->
            val route = state.route ?: return@collect
            if (watches.value.isEmpty() || route === routeSent) return@collect
            routeSent = route
            val steps = route.steps.map { WatchStep(it.kind.id, stepText(it.instruction, container.strings), it.instruction.distance) }
            val base = WatchRouteSteps("${System.identityHashCode(route)}", steps, thinLine(route.points.map { listOf(it.lng, it.lat) }), state.trip?.id)
            val message = base.copy(geometry = routeGeometry(state.segments.map(::navSegmentInput), { base.copy(geometry = it).let(WatchCodec::steps) }, segments = state.segments))
            runCatching { data.putDataItem(PutDataRequest.create(WatchPaths.ROUTE).setData(WatchCodec.steps(message)).setUrgent()).await() }
        }
    }

    private suspend fun putImage(key: String, png: ByteArray): Boolean {
        val request = PutDataMapRequest.create(WatchPaths.IMAGES + key).apply {
            dataMap.putAsset(WatchPaths.IMAGE_ASSET, Asset.createFromBytes(png))
            dataMap.putLong("at", System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        return runCatching { data.putDataItem(request).await() }.onFailure { Log.i(TAG, "Image not sent: ${it.message}") }.isSuccess
    }

    private fun lastMode(place: app.parchment.lib.platform.SnapshotPlace): String? =
        container.widgetStore.cache().tripMemory.modeTo(Coordinates(place.lat, place.lng))

    /** At most one state a second while the watch app is in front, else one a minute, and at once for a cue or a new maneuver. */
    private suspend fun mirrorGuidance() {
        var sent: WatchGuidanceState? = null
        var sentAtMs = 0L
        combine(container.guidanceStore.state, cue, watches) { state, cue, nodes -> Triple(state, cue, nodes) }.conflate().collect { (state, latestCue, nodes) ->
            val now = System.currentTimeMillis()
            val muted = container.guidanceStore.isMuted
            val built = if (state.isActive) watchGuidanceState(state, notifications.content(state, muted), muted, container.strings, latestCue, now) else null
            container.arrivalShare.trip.value?.let { trip ->
                if (built != null) {
                    arrivalOnPhone = true
                    container.arrivalShare.guidanceUpdated(built.arrivesAt ?: trip.arrivesAt, built.arrived, active = true)
                } else if (arrivalOnPhone && !_watchGuiding.value) {
                    arrivalOnPhone = false
                    container.arrivalShare.guidanceUpdated(trip.arrivesAt, arrived = false, active = false)
                }
            }
            if (nodes.isEmpty() || (!state.isActive && sent?.active != true)) return@collect
            val next = built ?: WatchGuidanceState(active = false, headline = "", sentAt = now)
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
        container.watchKeys.forget()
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
        is WatchCommand.AddRecent -> WatchReply(true).also { addRecent(command.recent) }
        is WatchCommand.AddMarkedLocation -> markedLocations.save(command.location)
        is WatchCommand.Handoff -> takeOver(command)
        is WatchCommand.Ownership -> ownership(command.owner)
        is WatchCommand.ShareArrival -> if (command.arrival.isStale(System.currentTimeMillis())) WatchReply(false, WatchError.failed)
        else WatchReply(true).also { scope.launch { container.arrivalShare.apply(command.arrival) } }
    }

    /** The watch hands its trip over: plan to where it was going, in its mode, from here. */
    private suspend fun takeOver(handoff: WatchCommand.Handoff): WatchReply {
        val inputs = navInputs(handoff.route.geometry)
        val end = inputs.lastOrNull()?.geometry?.lastOrNull() ?: return WatchReply(false, WatchError.failed)
        val mode = inputs.firstOrNull { it.mode != "walking" }?.mode ?: inputs.first().mode
        val reply = startGuidance(WatchDestination("", end.lat, end.lng), mode)
        if (reply.ok) {
            _watchGuiding.value = false
            if (handoff.muted != container.guidanceStore.isMuted) container.guidanceStore.toggleMute()
        }
        return reply
    }

    /** The watch says who guides now: it keeps a trip the phone was left behind on, and ends with *End* on either. */
    private fun ownership(owner: GuidanceOwner): WatchReply = when (owner) {
        GuidanceOwner.watch -> {
            val guiding = container.guidanceStore.state.value.isActive
            val yields = !guiding || stayedPut(positions, System.currentTimeMillis())
            if (yields) {
                _watchGuiding.value = true
                if (guiding) container.guidanceStore.stop()
            }
            WatchReply(yields)
        }
        GuidanceOwner.none -> WatchReply(true).also { _watchGuiding.value = false }
        GuidanceOwner.phone -> WatchReply(false)
    }

    /** *Continue here* on the banner: the watch answers with its trip as a hand-off. */
    fun continueHere() {
        scope.launch { sendToWatch(WatchCommand.Ownership(GuidanceOwner.phone)) }
    }

    /** End on the banner: ends on the watch too. */
    fun endOnWatch() {
        _watchGuiding.value = false
        scope.launch { sendToWatch(WatchCommand.Ownership(GuidanceOwner.none)) }
    }

    private suspend fun sendToWatch(command: WatchCommand): WatchReply? {
        val node = watches.value.firstOrNull { it.isNearby } ?: watches.value.firstOrNull() ?: return null
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<WatchReply>()
        pending[id] = reply
        return try {
            val message = WatchCodec.command(id, command)
            messages.sendMessage(node.id, message.path, message.bytes).await()
            withTimeoutOrNull(REPLY_TIMEOUT_MS) { reply.await() }
        } catch (e: Exception) {
            Log.i(TAG, "${command.name} not sent: ${e.message}")
            null
        } finally {
            pending.remove(id)
        }
    }

    /** A watch's answer to [sendToWatch], routed here by [WatchCommandService]. */
    fun deliver(path: String, bytes: ByteArray) {
        val (id, reply) = WatchCodec.reply(path, bytes) ?: return
        pending.remove(id)?.complete(reply)
    }

    /** A search or place opened on the watch joins 13d's encrypted recents, so it syncs everywhere. */
    private fun addRecent(recent: WatchRecent) {
        val now = System.currentTimeMillis()
        if (recent.kind == "search") {
            container.recentsStore.recordSearch(RecentSearchEntry(query = recent.query ?: recent.title, at = now))
        } else {
            val id = recent.path?.removePrefix("/place/") ?: return
            container.recentsStore.recordEntry(RecentPlaceEntry(id = id, title = recent.title, subtitle = recent.subtitle, lat = recent.lat, lng = recent.lng, at = now))
        }
    }

    private suspend fun requestSession(nodeId: String, command: WatchCommand.RequestSession): WatchReply {
        if (!container.authStore.signedIn.value) return WatchReply(false, WatchError.signedOut)
        val node = watches.value.firstOrNull { it.id == nodeId } ?: NodeStub(nodeId, command.model)
        return if (handOff(node, command.deviceId, command.model)) WatchReply(true) else WatchReply(false, WatchError.failed)
    }

    private suspend fun refreshContext() {
        val context = fixture ?: buildContext()
        putContext(context)
        sendAvatars(context)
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
        if (title.isBlank()) return trip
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
        private const val OFFLINE_TO_WATCH = "offline-to-watch"
        private const val MODEL_MAX = 64
        private const val CONTEXT_DEBOUNCE_MS = 2_000L
        private const val MIN_GAP_MS = 1_000L
        private const val IDLE_GAP_MS = 60_000L
        private const val FRIENDS_ACTIVE_MS = 30_000L
        private const val FRIENDS_IDLE_MS = 5 * 60_000L
        private const val REPLY_TIMEOUT_MS = 15_000L
    }
}
