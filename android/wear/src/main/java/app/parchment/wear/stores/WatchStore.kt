package app.parchment.wear.stores

import app.parchment.lib.watch.WatchCodec
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchGuidanceState
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRouteSteps
import app.parchment.services.storage.SecureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the phone last sent: the context (sealed on disk, so home shows at once) and the guidance it's mirroring. */
class WatchStore(private val secure: SecureStore?) {
    private val _context = MutableStateFlow(secure?.read(CONTEXT)?.let { WatchCodec.context(it.toByteArray()) })
    val context: StateFlow<WatchContext?> = _context.asStateFlow()

    private val _guidance = MutableStateFlow<Received?>(null)
    val guidance: StateFlow<Received?> = _guidance.asStateFlow()

    private val _steps = MutableStateFlow<WatchRouteSteps?>(null)
    /** The guided route's maneuvers, for the trip page's Steps. */
    val steps: StateFlow<WatchRouteSteps?> = _steps.asStateFlow()

    /** A guidance state and when this watch got it, for *Phone out of reach*. */
    data class Received(val state: WatchGuidanceState, val atMs: Long)

    fun setContext(context: WatchContext) {
        _context.value = context
        secure?.write(CONTEXT, WatchCodec.context(context).decodeToString())
    }

    fun setGuidance(state: WatchGuidanceState, nowMs: Long = System.currentTimeMillis()) {
        _guidance.value = if (state.active || state.arrived) Received(state, nowMs) else null
    }

    fun setSteps(steps: WatchRouteSteps) {
        _steps.value = steps
    }

    fun place(id: String): WatchPlace? = _context.value?.let { c -> (c.frequents + c.favourites).firstOrNull { it.id == id } }

    /** Sign-out on either device: nothing the phone sent stays on the watch. */
    fun clear() {
        _context.value = null
        _guidance.value = null
        _steps.value = null
        secure?.remove(CONTEXT)
    }

    private companion object {
        const val CONTEXT = "context"
    }
}
