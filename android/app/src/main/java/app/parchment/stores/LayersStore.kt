package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.DefaultStateRow
import app.parchment.lib.layers.DefaultTemplates
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.LayerSources
import app.parchment.lib.layers.UserLayer
import app.parchment.lib.layers.UserLayerGroup
import app.parchment.services.library.TypedRowRepository
import app.parchment.services.storage.RowTables
import app.parchment.lib.layers.buildLayerLibrary
import app.parchment.lib.layers.groupVisibilityChange
import app.parchment.services.layers.LayersService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.ServerDocumentCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A server's public documents, tagged with that server, since their tile URLs name it. */
private data class ServerLayers(
    val server: String? = null,
    val templates: DefaultTemplates = DefaultTemplates(),
    val integrations: Set<String> = emptySet(),
    val configs: Map<String, JsonObject> = emptyMap(),
)

private fun List<ConfiguredIntegration>.configs() = mapNotNull { i -> i.config?.let { i.integrationId to it } }.toMap()

/**
 * The default layer templates merged with the user's state and this device's visibility, like the
 * web's layers store. Templates and configured integrations are per-server caches in the device
 * database; the user's default state belongs to the account. Each paints from disk, then refetches:
 * signed in from the bootstrap, signed out whenever the server changes.
 */
class LayersStore(
    private val storage: PreferenceStorage,
    private val service: LayersService,
    private val cache: ServerDocumentCache,
    private val signedIn: StateFlow<Boolean>,
    private val servers: ServerStore,
    private val onConfigured: (List<ConfiguredIntegration>) -> Unit = {},
    private val onConfiguredSettled: () -> Unit = {},
) : AccountScoped {
    private val serverLayers = MutableStateFlow(ServerLayers())
    private val defaultState = MutableStateFlow(emptyList<DefaultStateRow>())
    private val _userLayers = MutableStateFlow(emptyList<UserLayer>())
    private val _userGroups = MutableStateFlow(emptyList<UserLayerGroup>())
    private var layerRows: TypedRowRepository<UserLayer>? = null
    private var groupRows: TypedRowRepository<UserLayerGroup>? = null
    private val layerOverrides = storage.json(LAYER_VISIBILITY, emptyMap<String, Boolean>())
    private val groupOverrides = storage.json(GROUP_VISIBILITY, emptyMap<String, Boolean>())
    private val previewLayers = MutableStateFlow(emptyMap<String, Boolean>())
    private val previewGroups = MutableStateFlow(emptyMap<String, Boolean>())
    private var account: AccountSession? = null

    private val _library = MutableStateFlow(LayerLibrary())
    val library: StateFlow<LayerLibrary> = _library.asStateFlow()

    init {
        storage.scope.launch {
            combine(serverLayers, defaultState, layerOverrides.flow, groupOverrides.flow, servers.selected) { _, _, _, _, _ -> recompute() }
                .collect {}
        }
        storage.scope.launch {
            combine(_userLayers, _userGroups) { _, _ -> recompute() }.collect {}
        }
        storage.scope.launch {
            storage.awaitLoaded()
            combine(servers.selected, signedIn) { server, isSignedIn -> server to isSignedIn }
                .distinctUntilChanged()
                .collect { (server, isSignedIn) ->
                    paintCached(server)
                    if (!isSignedIn) refresh(server, signedIn = false)
                }
        }
    }

    /** The overrides switches wrote for layers and filters, by id. */
    val layerVisibility: StateFlow<Map<String, Boolean>> = layerOverrides.flow

    /** The overrides group switches wrote, including virtual groups such as saved places. */
    val groupVisibility: StateFlow<Map<String, Boolean>> = groupOverrides.flow

    override suspend fun open(account: AccountSession) {
        this.account = account
        defaultState.value = account.documents.get(DEFAULT_STATE)?.let { decode<List<DefaultStateRow>>(it) }.orEmpty()
        layerRows = TypedRowRepository(account, RowTables.userLayers, UserLayer.serializer()).also { _userLayers.value = it.load() }
        groupRows = TypedRowRepository(account, RowTables.userLayerGroups, UserLayerGroup.serializer()).also { _userGroups.value = it.load() }
    }

    override fun close() {
        account = null
        layerRows = null
        groupRows = null
        defaultState.value = emptyList()
        _userLayers.value = emptyList()
        _userGroups.value = emptyList()
    }

    /** The templates this server offers, for the layer store. */
    val templates: DefaultTemplates get() = serverLayers.value.templates

    /** The integrations configured here, lower-cased, which decide which bundles the store offers. */
    val configuredIntegrations: Set<String> get() = serverLayers.value.integrations.map { it.lowercase() }.toSet()

    val stateRows: List<DefaultStateRow> get() = defaultState.value
    val userLayers: List<UserLayer> get() = _userLayers.value
    val userLayersFlow: StateFlow<List<UserLayer>> = _userLayers.asStateFlow()
    val userGroups: List<UserLayerGroup> get() = _userGroups.value

    /** The open account's server, for the edits; null signed out. */
    val accountServer: String? get() = account?.server

    /** Applies [patch] to the template's sidecar row locally (`upsertLocalState`), as the server will. */
    fun upsertState(templateId: String, type: String, patch: (DefaultStateRow) -> DefaultStateRow) {
        val rows = defaultState.value
        val index = rows.indexOfFirst { it.templateId == templateId && it.type == type }
        val next = patch(rows.getOrNull(index) ?: DefaultStateRow(templateId, type))
        defaultState.value = if (index < 0) rows + next else rows.toMutableList().also { it[index] = next }
        persistState()
    }

    fun setUserLayers(layers: List<UserLayer>) {
        _userLayers.value = layers
        account?.persist("user layers") { layerRows?.replaceAll(layers) }
    }

    fun setUserGroups(groups: List<UserLayerGroup>) {
        _userGroups.value = groups
        account?.persist("user layer groups") { groupRows?.replaceAll(groups) }
    }

    private fun persistState() {
        val account = account ?: return
        val text = lenient.encodeToString(defaultState.value)
        account.persist(DEFAULT_STATE) { account.documents.put(DEFAULT_STATE, text) }
    }

    /** The bootstrap's step: everything, with the user's state. */
    suspend fun refreshSignedIn() {
        val account = account ?: return
        refresh(account.server, signedIn = true)
    }

    /** `integration:updated` and reconnects: the configured integrations decide which layers show. */
    suspend fun refreshConfiguredIntegrations() {
        val server = servers.selected.value
        val text = service.configuredIntegrations(server)
        val configured = decode<List<ConfiguredIntegration>>(text) ?: return
        cache.put(server, INTEGRATIONS_DOCUMENT, text)
        if (signedIn.value) onConfigured(configured)
        serverLayers.value.takeIf { it.server == server }?.let {
            serverLayers.value = it.copy(integrations = configured.map { i -> i.integrationId }.toSet(), configs = configured.configs())
        }
    }

    /** A configured integration's public config value (`getIntegrationConfigValue`), for this server only. */
    fun integrationConfigValue(integrationId: String, key: String): String? =
        serverLayers.value.takeIf { it.server == servers.selected.value }?.configs?.get(integrationId)?.get(key)
            ?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

    /** Writes the group, every descendant group, and every layer inside them, as the web cascades. */
    fun setGroupVisible(groupId: String, visible: Boolean) {
        val change = groupVisibilityChange(groupId, _library.value)
        groupOverrides.value += change.groupIds.associateWith { visible }
        layerOverrides.value += change.layerIds.associateWith { visible }
        recompute()
    }

    /** [setGroupVisible] for this session only, over the saved overrides, for a debug launch's `overlays`. */
    fun previewGroupVisible(groupId: String, visible: Boolean) {
        val change = groupVisibilityChange(groupId, _library.value)
        previewGroups.value += change.groupIds.associateWith { visible }
        previewLayers.value += change.layerIds.associateWith { visible }
        recompute()
    }

    fun isPreviewed(groupId: String) = groupId in previewGroups.value

    /** A single layer, or a filter keyed in the same map such as `portolan:class:rail`. */
    fun setLayerVisible(id: String, visible: Boolean) {
        layerOverrides.value += (id to visible)
        recompute()
    }

    /** Layers from another server name that server's tiles, so nothing shows until this one's load. */
    private fun recompute() {
        val layers = serverLayers.value
        if (layers.server != servers.selected.value) {
            _library.value = LayerLibrary()
            return
        }
        _library.value = buildLayerLibrary(
            LayerSources(
                templates = layers.templates,
                state = defaultState.value,
                layerOverrides = layerOverrides.value + previewLayers.value,
                groupOverrides = groupOverrides.value + previewGroups.value,
                configuredIntegrations = layers.integrations,
                userLayers = _userLayers.value,
                userGroups = _userGroups.value,
            ),
        )
    }

    private suspend fun paintCached(server: String) {
        if (serverLayers.value.server == server) return
        val templates = cache.get(server, TEMPLATES_DOCUMENT, maxAgeMs = null)?.let { decode<DefaultTemplates>(it.row) }
        val integrations = cache.get(server, INTEGRATIONS_DOCUMENT, maxAgeMs = null)?.let { decode<List<ConfiguredIntegration>>(it.row) }
        if (server != servers.selected.value) return
        serverLayers.value = if (templates == null) ServerLayers() else ServerLayers(server, templates, integrations.orEmpty().map { it.integrationId }.toSet(), integrations.orEmpty().configs())
    }

    /**
     * Integrations first, as `loadLayers` loads them; a failure keeps the cache. Signed out there's no
     * state, and the defaults hold only the imagery templates.
     */
    private suspend fun refresh(server: String, signedIn: Boolean) {
        val account = account.takeIf { signedIn }
        try {
            val integrationsText = service.configuredIntegrations(server)
            if (signedIn && this.account === account) decode<List<ConfiguredIntegration>>(integrationsText)?.let(onConfigured)
            val (templatesText, stateText) = coroutineScope {
                val templates = async { service.defaultTemplates(server) }
                val state = async { if (account != null) service.defaultState(server) else null }
                templates.await() to state.await()
            }
            val templates = decode<DefaultTemplates>(templatesText) ?: return
            val configured = decode<List<ConfiguredIntegration>>(integrationsText).orEmpty()
            val integrations = configured.map { it.integrationId }.toSet()
            val state = stateText?.let { decode<List<DefaultStateRow>>(it) }
            if (server != servers.selected.value || signedIn != this.signedIn.value || (signedIn && this.account !== account)) return
            serverLayers.value = ServerLayers(server, templates, integrations, configured.configs())
            if (state != null) defaultState.value = state
            cache.put(server, TEMPLATES_DOCUMENT, templatesText)
            cache.put(server, INTEGRATIONS_DOCUMENT, integrationsText)
            if (account != null && stateText != null) account.persist(DEFAULT_STATE) { account.documents.put(DEFAULT_STATE, stateText) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        if (this.account === account) onConfiguredSettled()
        if (account != null) refreshOwned(server, account)
    }

    /** The user's own layers and groups; a failure keeps what's painted. */
    private suspend fun refreshOwned(server: String, account: AccountSession) {
        try {
            val (layers, groups) = coroutineScope {
                val layers = async { service.userLayers(server) }
                val groups = async { service.userGroups(server) }
                layers.await() to groups.await()
            }
            if (this.account !== account) return
            setUserLayers(layers)
            setUserGroups(groups)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private inline fun <reified T> decode(text: String): T? = runCatching { lenient.decodeFromString<T>(text) }.getOrNull()

    private companion object {
        val LAYER_VISIBILITY = stringPreferencesKey("parchment-layer-visibility")
        val GROUP_VISIBILITY = stringPreferencesKey("parchment-group-visibility")
        const val TEMPLATES_DOCUMENT = "layers:defaults"
        const val INTEGRATIONS_DOCUMENT = "integrations:configured"
        const val DEFAULT_STATE = "layers:default-state"
        val lenient = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
