package app.parchment.stores.map

import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.lib.isochrone.contourDurations
import app.parchment.lib.isochrone.maxMinutesForMode
import app.parchment.services.isochrone.IsochroneResult
import app.parchment.types.Coordinates
import app.parchment.types.IsochroneMeta
import app.parchment.types.IsochroneMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The web's stores/directions/isochrone.store.ts.

/** Control changes wait this long, so a slider drag is one request. */
const val ISOCHRONE_DEBOUNCE_MS = 350L

enum class IsochroneStatus { Empty, Loading, Ready, Error }

/** Why travel time failed: nothing reachable, or anything else. */
enum class IsochroneError { Unreachable, Generic }

data class IsochroneState(
    val origin: Coordinates? = null,
    val mode: IsochroneMode = IsochroneMode.Walk,
    val maxMinutes: Int = 15,
    val bandCount: Int = 3,
    val arriveBy: Boolean = false,
    val bands: List<IsochroneBand> = emptyList(),
    val meta: IsochroneMeta? = null,
    val status: IsochroneStatus = IsochroneStatus.Empty,
    val error: IsochroneError? = null,
) {
    val durations get() = contourDurations(maxMinutes, bandCount)
}

/** Travel time's inputs, for the app session, and the bands for them; a newer request always wins. */
class IsochroneStore(
    private val scope: CoroutineScope,
    private val fetch: suspend (Coordinates, IsochroneMode, List<Long>, Boolean) -> IsochroneResult,
) {
    private val _state = MutableStateFlow(IsochroneState())
    val state: StateFlow<IsochroneState> = _state.asStateFlow()
    private var requestId = 0
    private var job: Job? = null

    fun setOrigin(origin: Coordinates?) {
        _state.update { it.copy(origin = origin) }
        if (origin == null) reset() else request()
    }

    fun setMode(mode: IsochroneMode) {
        _state.update { it.copy(mode = mode, maxMinutes = minOf(it.maxMinutes, maxMinutesForMode(mode))) }
        schedule()
    }

    fun setMaxMinutes(minutes: Int) {
        _state.update { it.copy(maxMinutes = minOf(minutes, maxMinutesForMode(it.mode))) }
        schedule()
    }

    fun setBandCount(count: Int) {
        _state.update { it.copy(bandCount = count) }
        schedule()
    }

    fun setArriveBy(arriveBy: Boolean) {
        _state.update { it.copy(arriveBy = arriveBy) }
        schedule()
    }

    fun retry() {
        if (_state.value.origin != null) request()
    }

    /** Drops the origin and its result, keeping the inputs. */
    fun clear() {
        _state.update { it.copy(origin = null) }
        reset()
    }

    private fun reset() {
        job?.cancel()
        requestId++
        _state.update { it.copy(bands = emptyList(), meta = null, status = IsochroneStatus.Empty, error = null) }
    }

    /** Shows the pending state at once: the bands on screen no longer match the controls. */
    private fun schedule() {
        if (_state.value.origin == null) return
        _state.update { it.copy(status = IsochroneStatus.Loading, error = null) }
        launchRequest(ISOCHRONE_DEBOUNCE_MS)
    }

    private fun request() = launchRequest(0)

    private fun launchRequest(delayMs: Long) {
        job?.cancel()
        val id = ++requestId
        job = scope.launch {
            if (delayMs > 0) delay(delayMs)
            val s = _state.value
            val origin = s.origin ?: return@launch
            _state.update { it.copy(status = IsochroneStatus.Loading, error = null) }
            try {
                val result = fetch(origin, s.mode, s.durations, s.arriveBy)
                if (id != requestId) return@launch
                _state.update {
                    it.copy(
                        bands = result.bands,
                        meta = result.meta,
                        status = if (result.bands.isEmpty()) IsochroneStatus.Error else IsochroneStatus.Ready,
                        error = if (result.bands.isEmpty()) IsochroneError.Unreachable else null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (id != requestId) return@launch
                _state.update { it.copy(bands = emptyList(), meta = null, status = IsochroneStatus.Error, error = IsochroneError.Generic) }
            }
        }
    }
}
