package app.parchment.wear.stores

import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.services.storage.SecureStore
import app.parchment.wear.lib.library.PrivateData
import app.parchment.wear.lib.library.ServerLibrary
import app.parchment.wear.lib.library.mergeContexts
import app.parchment.wear.lib.library.withRecent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * What the watch knows, sealed on disk so home shows at once: what it fetched from the server, what the phone last sent,
 * and its own recents (31j). [context] merges the three; the guidance it's mirroring stays in memory.
 */
class WatchStore(private val secure: SecureStore?) {
    private val _phone = MutableStateFlow(secure?.read(CONTEXT)?.let { WatchCodec.context(it.toByteArray()) })
    /** The phone's last context: friends, encrypted places and synced recents come only from here. */
    val phone: StateFlow<WatchContext?> = _phone.asStateFlow()

    private val _server = MutableStateFlow(secure?.read(SERVER)?.let { runCatching { json.decodeFromString(ServerLibrary.serializer(), it) }.getOrNull() })
    val server: StateFlow<ServerLibrary?> = _server.asStateFlow()

    private val _recents = MutableStateFlow(secure?.read(RECENTS)?.let { runCatching { json.decodeFromString(recentsSerializer, it) }.getOrNull() }.orEmpty())

    private var opened = PrivateData()

    private val _context = MutableStateFlow(merged())
    val context: StateFlow<WatchContext?> = _context.asStateFlow()

    private val _guidance = MutableStateFlow<Received?>(null)
    val guidance: StateFlow<Received?> = _guidance.asStateFlow()

    private val _steps = MutableStateFlow<WatchRouteSteps?>(null)
    /** The guided route's maneuvers, for the trip page's Steps. */
    val steps: StateFlow<WatchRouteSteps?> = _steps.asStateFlow()

    /** A guidance state and when this watch got it, for *Phone out of reach*. */
    data class Received(val state: WatchGuidanceState, val atMs: Long)

    fun setPhoneContext(context: WatchContext) {
        _phone.value = context
        secure?.write(CONTEXT, WatchCodec.context(context).decodeToString())
        remerge()
    }

    fun setServer(library: ServerLibrary) {
        _server.value = library
        secure?.write(SERVER, json.encodeToString(ServerLibrary.serializer(), library))
        remerge()
    }

    /** What 31m's keys opened, kept in memory only. */
    fun setPrivate(data: PrivateData) {
        opened = data
        remerge()
    }

    /** A place or search opened on this watch, kept here whether or not the phone hears of it. */
    fun addRecent(recent: WatchRecent) {
        _recents.value = withRecent(_recents.value, recent)
        secure?.write(RECENTS, json.encodeToString(recentsSerializer, _recents.value))
        remerge()
    }

    fun setGuidance(state: WatchGuidanceState, nowMs: Long = System.currentTimeMillis()) {
        _guidance.value = if (state.active || state.arrived) Received(state, nowMs) else null
    }

    /** The watch guides now: the phone's last state is no longer what's happening. */
    fun clearGuidance() {
        _guidance.value = null
    }

    fun setSteps(steps: WatchRouteSteps) {
        _steps.value = steps
    }

    fun place(id: String): WatchPlace? = _context.value?.let { c -> (c.frequents + c.favourites).firstOrNull { it.id == id } }

    /** Sign-out on either device: nothing stays on the watch. */
    fun clear() {
        _phone.value = null
        _server.value = null
        _recents.value = emptyList()
        _guidance.value = null
        _steps.value = null
        opened = PrivateData()
        listOf(CONTEXT, SERVER, RECENTS).forEach { secure?.remove(it) }
        remerge()
    }

    private fun merged() = mergeContexts(_phone.value, _server.value, _recents.value, opened)

    private fun remerge() {
        _context.value = merged()
    }

    private companion object {
        const val CONTEXT = "context"
        const val SERVER = "server"
        const val RECENTS = "recents"
        val json = Json { ignoreUnknownKeys = true }
        val recentsSerializer = ListSerializer(WatchRecent.serializer())
    }
}
