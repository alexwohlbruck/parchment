package app.parchment.stores

import app.parchment.lib.maptime.TemporalLayer
import app.parchment.lib.maptime.activeTemporalLayerIds
import app.parchment.lib.maptime.dateAtDaySlot
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The terminator moves slower than this; anything faster is wasted redrawing. */
private const val TICK_MS = 60_000L

/**
 * The time every temporal layer draws. Session only: a fixed time restored on the next
 * launch would quietly show last Tuesday's map.
 */
class MapTimeStore(
    private val scope: CoroutineScope,
    layers: LayersStore,
    appearances: LayerAppearanceStore,
    private val clock: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private sealed interface Mode {
        data object Live : Mode
        data class Fixed(val day: Int, val minutes: Int) : Mode
    }

    private val mode = MutableStateFlow<Mode>(Mode.Live)
    private val now = MutableStateFlow(clock())
    private val temporalLayers = MutableStateFlow(emptyList<TemporalLayer>())

    val activeLayerIds: StateFlow<List<String>> =
        combine(temporalLayers, layers.library, appearances.catalog, appearances.chosen) { temporal, library, _, _ ->
            activeTemporalLayerIds(
                temporal,
                isVisible = { id -> library.group(id)?.visible == true },
                appearanceOf = { id -> appearances.appearanceOf(id)?.id },
            )
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val active: StateFlow<Boolean> = activeLayerIds.map { it.isNotEmpty() }.stateIn(scope, SharingStarted.Eagerly, false)

    /** Also anchors a fixed time's calendar week. */
    val time: StateFlow<ZonedDateTime> = combine(mode, now) { mode, now ->
        when (mode) {
            Mode.Live -> now
            is Mode.Fixed -> dateAtDaySlot(mode.day, mode.minutes, now)
        }
    }.stateIn(scope, SharingStarted.Eagerly, now.value)

    val isLive: StateFlow<Boolean> = mode.map { it == Mode.Live }.stateIn(scope, SharingStarted.Eagerly, true)

    private var ticker: Job? = null

    init {
        scope.launch {
            combine(active, mode) { on, mode -> on && mode == Mode.Live }.collect { ticking ->
                ticker?.cancel()
                ticker = if (ticking) scope.launch { tick() } else null
            }
        }
    }

    /** From the style export's `controls.json`. */
    fun useTemporalLayers(layers: List<TemporalLayer>) {
        temporalLayers.value = layers
    }

    fun setFixedTime(day: Int, minutes: Int) {
        mode.value = Mode.Fixed(day, minutes)
    }

    fun goLive() {
        now.value = clock()
        mode.value = Mode.Live
    }

    private suspend fun tick() {
        while (true) {
            now.value = clock()
            delay(TICK_MS)
        }
    }
}
