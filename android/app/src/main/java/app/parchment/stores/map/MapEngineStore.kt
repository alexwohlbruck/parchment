package app.parchment.stores.map

import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.resolveMapEngine
import app.parchment.stores.MapStore
import app.parchment.types.PermissionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Which engine draws the map, by the web's rules (`map.service.ts`): MapLibre, unless the user chose Ressel, their
 * account has its permission and this build carries it ([built]). A failed start goes back to MapLibre and is not
 * tried again until Ressel is chosen again.
 */
class MapEngineStore(
    scope: CoroutineScope,
    private val mapStore: MapStore,
    private val permissions: StateFlow<Set<String>>,
    private val built: Boolean,
    private val onGuidance: () -> Unit = {},
    private val onFailed: () -> Unit,
) {
    private val failed = MutableStateFlow(false)

    /** Whether Ressel may be chosen; without it the choice of engine isn't shown at all. */
    val offered: StateFlow<Boolean> = permissions
        .map { built && PermissionId.MAP_RESSEL_ENGINE.id in it }
        .stateIn(scope, SharingStarted.Eagerly, false)

    val engine: StateFlow<MapEngineId> = combine(mapStore.settings, offered, failed) { settings, offered, failed ->
        resolveMapEngine(settings.mapEngine, offered, failed)
    }.stateIn(scope, SharingStarted.Eagerly, MapEngineId.MapLibre)

    /** Returns once [engine] follows from the stored settings and the last known permissions. */
    suspend fun awaitKnown() {
        mapStore.awaitLoaded()
        engine.first {
            it == resolveMapEngine(mapStore.settings.value.mapEngine, built && PermissionId.MAP_RESSEL_ENGINE.id in permissions.value, failed.value)
        }
    }

    init {
        // Permissions load after launch, so only losing the engine resets the choice, not starting without it.
        scope.launch {
            offered.drop(1).collect { if (!it && mapStore.settings.value.mapEngine == MapEngineId.Ressel) save(MapEngineId.MapLibre) }
        }
    }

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

    /** Guidance opened, which Ressel can't draw yet: the user is told why the map changes. */
    fun guidanceStarted() {
        if (engine.value == MapEngineId.Ressel) onGuidance()
    }

    private fun save(engine: MapEngineId) = mapStore.update { it.copy(engine = engine.id) }
}
