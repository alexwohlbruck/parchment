package app.parchment.stores.map

import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.resolveMapEngine
import app.parchment.stores.MapStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Ressel is available to everyone on builds that include it. A failed start returns to MapLibre. */
class MapEngineStore(
    scope: CoroutineScope,
    private val mapStore: MapStore,
    built: Boolean,
    private val onFailed: () -> Unit,
) {
    private val failed = MutableStateFlow(false)

    /** Whether Ressel may be chosen; without it the choice of engine isn't shown at all. */
    val offered: StateFlow<Boolean> = MutableStateFlow(built)

    val engine: StateFlow<MapEngineId> = combine(mapStore.settings, failed) { settings, failed ->
        resolveMapEngine(settings.mapEngine, built, failed)
    }.stateIn(scope, SharingStarted.Eagerly, resolveMapEngine(mapStore.settings.value.mapEngine, built, false))

    fun choose(engine: MapEngineId) {
        if (engine == MapEngineId.Ressel) {
            if (!offered.value) return
            failed.value = false
        }
        save(engine)
    }

    /** Ressel did not start, or stopped: back to MapLibre, and the user is told. */
    fun resselFailed() {
        if (failed.value) return
        failed.value = true
        save(MapEngineId.MapLibre)
        onFailed()
    }

    private fun save(engine: MapEngineId) = mapStore.update { it.copy(engine = engine.id) }
}
