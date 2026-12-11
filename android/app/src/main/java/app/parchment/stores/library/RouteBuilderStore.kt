package app.parchment.stores.library

import app.parchment.lib.map.interaction.PlacementMode
import android.util.Log
import app.parchment.lib.directions.TripPath
import app.parchment.lib.library.RoutePreferences
import app.parchment.lib.library.SNAP
import app.parchment.lib.library.STRAIGHT
import app.parchment.lib.library.insertWaypoint
import app.parchment.lib.library.isClosedLoop
import app.parchment.lib.library.outAndBack
import app.parchment.lib.library.removeWaypoint
import app.parchment.lib.library.reverseWaypoints
import app.parchment.lib.library.routeTurnarounds
import app.parchment.lib.library.startLoopAt
import app.parchment.lib.library.withPathMode
import app.parchment.services.directions.RouteSnappingService
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.RouteWaypoint
import app.parchment.types.SavedRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the user drew: journaled. */
data class BuilderIntent(val waypoints: List<RouteWaypoint> = emptyList(), val mode: String = "walking", val preferences: RoutePreferences = RoutePreferences())

data class RouteBuilderState(
    val active: Boolean = false,
    /** The page the session belongs to, so returning to it keeps the drawing. */
    val session: String? = null,
    val editingRouteId: String? = null,
    val scheme: String = "server-key",
    val intent: BuilderIntent = BuilderIntent(),
    /** How new legs are drawn: a drawing setting, kept out of history. */
    val followRoads: Boolean = true,
    /** How a new point goes down: under the crosshair with Add point for touch, where the mouse clicks otherwise. */
    val placement: PlacementMode = PlacementMode.Crosshair,
    /** The name a saved or imported route brings, offered when saving. */
    val draftName: String = "",
    val path: TripPath? = null,
    val routing: Boolean = false,
    /** A key under `library.routeBuilder.errors`. */
    val error: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
) {
    val waypoints get() = intent.waypoints
    val mode get() = intent.mode
    val canRoute get() = waypoints.size >= 2
    val closedLoop get() = isClosedLoop(waypoints)
    val turnarounds get() = routeTurnarounds(waypoints)
    /** The drawn line: the path once one lands, else straight through the points. */
    val geometry get() = path?.geometry ?: waypoints.map { listOf(it.lng, it.lat) }
}

/**
 * `route-builder.store.ts` with `route-builder.service.ts`: the route being drawn, its history, and the path the
 * engine snaps through it. Only intent is journaled; the path is derived.
 */
class RouteBuilderStore(
    private val scope: CoroutineScope,
    private val snapping: RouteSnappingService,
    private val reverseGeocode: suspend (Coordinates) -> Place?,
    private val placeName: (Place) -> String,
    private val routes: RoutesStore,
) {
    private val _state = MutableStateFlow(RouteBuilderState())
    val state: StateFlow<RouteBuilderState> = _state.asStateFlow()

    private val past = ArrayDeque<BuilderIntent>()
    private val future = ArrayDeque<BuilderIntent>()
    private var routingJob: Job? = null
    private var lastKey = ""

    /** A route read from a file, waiting for the builder to open it. */
    var pendingImport: Pair<String, List<RouteWaypoint>>? = null

    fun start(session: String) {
        reset()
        _state.value = RouteBuilderState(active = true, session = session)
    }

    /** Opens a saved route, or a new one from a file ([routeId] null). */
    fun startEditing(session: String, routeId: String?, mode: String, scheme: String, body: JsonObject, name: String) {
        reset()
        val parsed = runCatching { json.decodeFromJsonElement(app.parchment.types.RouteBody.serializer(), body) }.getOrNull()
        val legacyStraight = (body["pathMode"] as? JsonPrimitive)?.content == STRAIGHT
        val waypoints = parsed?.waypoints.orEmpty().mapIndexed { i, w -> if (legacyStraight && i > 0 && w.pathMode == null) w.withPathMode(STRAIGHT) else w }
        val intent = BuilderIntent(waypoints, mode, RoutePreferences.from(body["preferences"]))
        val geometry = parsed?.geometry.orEmpty()
        val path = if (geometry.size > 1) TripPath(geometry, parsed?.elevation, (body["segments"] as? JsonArray).orEmpty(),
            parsed?.stats.let { app.parchment.lib.directions.PathStats(it?.distance ?: 0.0, it?.duration ?: 0.0, it?.elevationGain, it?.elevationLoss) }) else null
        _state.value = RouteBuilderState(active = true, session = session, editingRouteId = routeId, scheme = scheme, intent = intent, draftName = name, path = path)
        if (path != null) lastKey = key(intent)
        connectDots()
    }

    fun reset() {
        routingJob?.cancel()
        routingJob = null
        lastKey = ""
        past.clear()
        future.clear()
        _state.value = RouteBuilderState()
    }

    fun setFollowRoads(on: Boolean) = _state.update { it.copy(followRoads = on) }

    fun setPlacement(mode: PlacementMode) = _state.update { if (it.placement == mode) it else it.copy(placement = mode) }

    // History

    private fun apply(intent: BuilderIntent) {
        _state.update { it.copy(intent = intent, canUndo = past.isNotEmpty(), canRedo = future.isNotEmpty()) }
        connectDots()
    }

    /** Records the state before a change and applies it; a change that changes nothing records nothing. */
    private fun change(edit: (BuilderIntent) -> BuilderIntent) {
        val current = _state.value.intent
        val next = edit(current)
        if (next == current) return
        past.addLast(current)
        while (past.size > MAX_HISTORY) past.removeFirst()
        future.clear()
        apply(next)
    }

    fun undo() {
        val previous = past.removeLastOrNull() ?: return
        future.addLast(_state.value.intent)
        apply(previous)
    }

    fun redo() {
        val next = future.removeLastOrNull() ?: return
        past.addLast(_state.value.intent)
        apply(next)
    }

    // Edits

    fun add(point: Coordinates) {
        val straight = !_state.value.followRoads && _state.value.waypoints.isNotEmpty()
        change { it.copy(waypoints = it.waypoints + RouteWaypoint(point.lat, point.lng, pathMode = if (straight) STRAIGHT else null)) }
        label(_state.value.waypoints.lastIndex)
    }

    fun insert(point: Coordinates, index: Int) {
        change { it.copy(waypoints = insertWaypoint(it.waypoints, index, RouteWaypoint(point.lat, point.lng))) }
        label(index)
    }

    /** On a closed loop the first and last points are one anchor, so moving either moves both. */
    fun move(index: Int, point: Coordinates) {
        val waypoints = _state.value.waypoints
        if (index !in waypoints.indices) return
        val loop = isClosedLoop(waypoints)
        change { intent ->
            val out = intent.waypoints.toMutableList()
            fun moved(i: Int) = RouteWaypoint(point.lat, point.lng, pathMode = out[i].pathMode)
            out[index] = moved(index)
            if (loop && (index == 0 || index == out.lastIndex)) {
                val other = if (index == 0) out.lastIndex else 0
                out[other] = moved(other)
            }
            intent.copy(waypoints = out)
        }
        label(index)
    }

    fun remove(index: Int) = change { it.copy(waypoints = removeWaypoint(it.waypoints, index)) }

    fun setLegStraight(index: Int, straight: Boolean) {
        if (index < 1 || index !in _state.value.waypoints.indices) return
        change { intent -> intent.copy(waypoints = intent.waypoints.mapIndexed { i, w -> if (i == index) w.withPathMode(if (straight) STRAIGHT else SNAP) else w }) }
    }

    fun startLoop(index: Int) = change { it.copy(waypoints = startLoopAt(it.waypoints, index)) }

    fun setPreferences(edit: (RoutePreferences) -> RoutePreferences) = change { it.copy(preferences = edit(it.preferences)) }

    fun setMode(mode: String) = change { it.copy(mode = mode) }

    fun removeLast() = change { it.copy(waypoints = it.waypoints.dropLast(1)) }

    fun clear() = change { it.copy(waypoints = emptyList()) }

    fun reverse() {
        if (_state.value.canRoute) change { it.copy(waypoints = reverseWaypoints(it.waypoints)) }
    }

    fun outAndBack() {
        if (_state.value.canRoute) change { it.copy(waypoints = outAndBack(it.waypoints)) }
    }

    fun closeLoop() {
        val waypoints = _state.value.waypoints
        if (waypoints.size < 2 || (waypoints.first().lat == waypoints.last().lat && waypoints.first().lng == waypoints.last().lng)) return
        val pathMode = if (_state.value.followRoads) null else STRAIGHT
        change { it.copy(waypoints = it.waypoints + it.waypoints.first().withPathMode(pathMode)) }
    }

    /** Names a placed point from reverse geocoding, unless it moved meanwhile. */
    private fun label(index: Int) {
        val point = _state.value.waypoints.getOrNull(index) ?: return
        scope.launch {
            val place = runCatching { reverseGeocode(Coordinates(point.lat, point.lng)) }.getOrNull() ?: return@launch
            _state.update { state ->
                val current = state.waypoints.getOrNull(index)
                if (current == null || current.lat != point.lat || current.lng != point.lng) return@update state
                state.copy(intent = state.intent.copy(waypoints = state.waypoints.mapIndexed { i, w -> if (i == index) w.copy(name = placeName(place)) else w }))
            }
        }
    }

    // Routing

    private fun key(intent: BuilderIntent) = listOf(
        intent.mode,
        intent.preferences.routing(intent.mode).toString(),
        intent.waypoints.joinToString(";") { "%.6f,%.6f".format(java.util.Locale.ROOT, it.lat, it.lng) + if (it.pathMode == STRAIGHT) "~" else "" },
    ).joinToString("|")

    /** Snaps the points into a path; a newer change cancels the request in flight. */
    private fun connectDots() {
        val state = _state.value
        if (!state.active) return
        if (!state.canRoute) {
            routingJob?.cancel()
            lastKey = ""
            _state.update { it.copy(path = null, routing = false) }
            return
        }
        val intent = state.intent
        val key = key(intent)
        if (key == lastKey) return
        lastKey = key
        routingJob?.cancel()
        _state.update { it.copy(routing = true, error = null) }
        routingJob = scope.launch {
            try {
                val found = snapping.path(intent.waypoints, intent.mode, intent.preferences)
                _state.update { if (found != null) it.copy(path = found, routing = false) else it.copy(error = "noRoute", routing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't snap the route", e)
                lastKey = ""
                _state.update { it.copy(error = "failed", routing = false) }
            }
        }
    }

    // Saving

    /** `buildBody`. */
    fun body(): JsonObject {
        val state = _state.value
        val path = state.path
        return buildJsonObject {
            put("waypoints", JsonArray(state.waypoints.map { json.encodeToJsonElement(RouteWaypoint.serializer(), it) }))
            put("geometry", JsonArray(state.geometry.map { p -> JsonArray(p.map(::JsonPrimitive)) }))
            path?.elevation?.takeIf { it.isNotEmpty() }?.let { e -> put("elevation", JsonArray(e.map(::JsonPrimitive))) }
            put("segments", JsonArray(path?.segments.orEmpty()))
            put("pathMode", if (state.waypoints.drop(1).all { it.pathMode == STRAIGHT }) STRAIGHT else SNAP)
            state.intent.preferences.saved(state.mode)?.let { put("preferences", it) }
            path?.stats?.let { put("stats", it.toJson()) }
        }
    }

    /** The name the save dialog offers: the draft's, else the first or last point's label. */
    fun suggestedName(): String {
        val state = _state.value
        return state.draftName.ifEmpty { state.waypoints.firstOrNull()?.name?.takeIf { it.isNotEmpty() } ?: state.waypoints.lastOrNull()?.name.orEmpty() }
    }

    suspend fun save(name: String, description: String?, private: Boolean): SavedRoute {
        val state = _state.value
        val metadata = buildJsonObject {
            put("name", name)
            description?.let { put("description", it) }
            put("icon", "Route")
            put("iconColor", "cobalt")
        }
        val existing = state.editingRouteId?.let(routes::get)
        return if (existing != null) routes.update(existing, state.mode, metadata, body())
        else routes.create(state.mode, if (private) "user-e2ee" else state.scheme, metadata, body())
    }

    private companion object {
        const val TAG = "RouteBuilder"
        const val MAX_HISTORY = 100
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
