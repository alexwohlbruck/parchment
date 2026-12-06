package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.layers.DefaultStateRow
import app.parchment.lib.layers.DefaultTemplates
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.LayerSources
import app.parchment.lib.layers.buildLayerLibrary
import app.parchment.lib.layers.groupVisibilityChange
import app.parchment.services.layers.LayersService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The default layer templates merged with the user's state and this device's visibility, like the
 * web's layers store. The three responses are cached and served first, refreshed at launch and once the user
 * loads, and dropped on sign-out (then fetched again signed out) or when the server changes, since their tile
 * URLs name it.
 */
class LayersStore(
    private val storage: PreferenceStorage,
    private val service: LayersService,
    private val auth: AuthStore,
    private val servers: ServerStore,
) {
    private val templates = storage.json(TEMPLATES, DefaultTemplates())
    private val defaultState = storage.json(DEFAULT_STATE, emptyList<DefaultStateRow>())
    private val integrations = storage.json(INTEGRATIONS, emptyList<String>())
    private val cachedServer = storage.json<String?>(CACHED_SERVER, null)
    private val layerOverrides = storage.json(LAYER_VISIBILITY, emptyMap<String, Boolean>())
    private val groupOverrides = storage.json(GROUP_VISIBILITY, emptyMap<String, Boolean>())

    private val _library = MutableStateFlow(LayerLibrary())
    val library: StateFlow<LayerLibrary> = _library.asStateFlow()

    init {
        storage.scope.launch {
            combine(
                templates.flow, defaultState.flow, integrations.flow, cachedServer.flow,
                layerOverrides.flow, groupOverrides.flow, servers.selected,
            ) { recompute() }.collect {}
        }
        storage.scope.launch {
            var previous: Pair<String, Boolean>? = null
            combine(servers.selected, auth.signedIn, auth.me) { server, signedIn, me -> Triple(server, signedIn, me != null) }
                .collect { (server, signedIn, userLoaded) ->
                    if (previous == server to true && !signedIn) clearCache()
                    previous = server to signedIn
                    when {
                        signedIn && userLoaded -> refresh(server, signedIn = true)
                        // Until the user loads, the public defaults stand in, unless this server's are cached.
                        !signedIn || cachedServer.value != server -> refresh(server, signedIn = false)
                    }
                }
        }
    }

    /** The overrides switches wrote for layers and filters, by id. */
    val layerVisibility: StateFlow<Map<String, Boolean>> = layerOverrides.flow

    /** Writes the group, every descendant group, and every layer inside them, as the web cascades. */
    fun setGroupVisible(groupId: String, visible: Boolean) {
        val change = groupVisibilityChange(groupId, _library.value)
        groupOverrides.value += change.groupIds.associateWith { visible }
        layerOverrides.value += change.layerIds.associateWith { visible }
        recompute()
    }

    /** A single layer, or a filter keyed in the same map such as `portolan:class:rail`. */
    fun setLayerVisible(id: String, visible: Boolean) {
        layerOverrides.value += (id to visible)
        recompute()
    }

    /** A cache from another server names that server's tiles, so it shows nothing until this one answers. */
    private fun recompute() {
        if (cachedServer.value != servers.selected.value) {
            _library.value = LayerLibrary()
            return
        }
        _library.value = buildLayerLibrary(
            LayerSources(
                templates = templates.value,
                state = defaultState.value,
                layerOverrides = layerOverrides.value,
                groupOverrides = groupOverrides.value,
                configuredIntegrations = integrations.value.toSet(),
            ),
        )
    }

    /**
     * Integrations first, as `loadLayers` loads them; a failure keeps the cache. Signed out there's no
     * state, and the defaults hold only the imagery templates.
     */
    private suspend fun refresh(server: String, signedIn: Boolean) {
        try {
            val available = service.configuredIntegrations(server).map { it.integrationId }
            val (fetched, state) = coroutineScope {
                val fetched = async { service.defaultTemplates(server) }
                val state = async { if (signedIn) service.defaultState(server) else emptyList() }
                fetched.await() to state.await()
            }
            if (server != servers.selected.value) return
            integrations.value = available
            templates.value = fetched
            defaultState.value = state
            cachedServer.value = server
            recompute()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun clearCache() {
        templates.value = DefaultTemplates()
        defaultState.value = emptyList()
        integrations.value = emptyList()
        cachedServer.value = null
        recompute()
    }

    private companion object {
        val TEMPLATES = stringPreferencesKey("parchment-default-templates")
        val DEFAULT_STATE = stringPreferencesKey("parchment-default-state")
        val INTEGRATIONS = stringPreferencesKey("configured-integrations")
        val CACHED_SERVER = stringPreferencesKey("parchment-layers-server")
        val LAYER_VISIBILITY = stringPreferencesKey("parchment-layer-visibility")
        val GROUP_VISIBILITY = stringPreferencesKey("parchment-group-visibility")
    }
}
