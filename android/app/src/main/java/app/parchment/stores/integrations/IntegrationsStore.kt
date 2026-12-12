package app.parchment.stores.integrations

import app.parchment.lib.integrations.DawarichConfig
import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The configured integrations as `integrations.store.ts` reads them for location history: which capabilities are
 * active, the Dawarich credentials opened in memory, and the integrations marked as needing attention.
 */
class IntegrationsStore(private val seed: () -> ByteArray?) : AccountScoped {
    private val _records = MutableStateFlow<List<ConfiguredIntegration>>(emptyList())
    val records: StateFlow<List<ConfiguredIntegration>> = _records.asStateFlow()

    private val _degraded = MutableStateFlow<Set<String>>(emptySet())
    val degraded: StateFlow<Set<String>> = _degraded.asStateFlow()

    private val _settled = MutableStateFlow(false)
    /** The list is an answer, from the server or the last one cached, rather than nothing loaded yet. */
    val settled: StateFlow<Boolean> = _settled.asStateFlow()

    private var account: AccountSession? = null
    private var opened: Opened? = null

    private class Opened(val envelope: String, val seed: ByteArray, val credentials: DawarichCredentials?)

    val isLocationHistoryActive: Boolean get() = isLocationHistoryActive(_records.value)

    /** Opened on each ask from the ciphertext, and kept only in memory; null while the identity isn't ready. */
    fun dawarichCredentials(): DawarichCredentials? {
        val envelope = dawarich(_records.value)?.encryptedConfig ?: return null
        val seed = seed() ?: return null
        val userId = account?.account?.userId ?: return null
        opened?.takeIf { it.envelope == envelope && it.seed.contentEquals(seed) }?.let { return it.credentials }
        return DawarichConfig.open(envelope, seed, userId).also { opened = Opened(envelope, seed, it) }
    }

    /** The configured list as the server last sent it; only the user's sealed configs reach the disk. */
    fun update(records: List<ConfiguredIntegration>) {
        _settled.value = true
        if (records == _records.value) return
        _records.value = records
        opened = null
        val account = account ?: return
        val text = json.encodeToString(ListSerializer(ConfiguredIntegration.serializer()), records)
        account.persist(CONFIGURATIONS) { account.documents.put(CONFIGURATIONS, text) }
    }

    /** The server was asked, or couldn't be; what's held is all there is until the next refresh. */
    fun settle() {
        _settled.value = true
    }

    fun markDegraded(integrationId: String) {
        if (integrationId in _degraded.value) return
        _degraded.value += integrationId
        persistDegraded()
    }

    fun clearDegraded(integrationId: String) {
        if (integrationId !in _degraded.value) return
        _degraded.value -= integrationId
        persistDegraded()
    }

    override suspend fun open(account: AccountSession) {
        this.account = account
        if (_records.value.isEmpty()) {
            account.documents.get(CONFIGURATIONS)?.let { text ->
                runCatching { json.decodeFromString(ListSerializer(ConfiguredIntegration.serializer()), text) }.getOrNull()?.let {
                    _records.value = it
                    _settled.value = true
                }
            }
        }
        _degraded.value = account.documents.get(DEGRADED)
            ?.let { runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty().toSet()
    }

    override fun close() {
        account = null
        _records.value = emptyList()
        _settled.value = false
        _degraded.value = emptySet()
        opened = null
    }

    private fun persistDegraded() {
        val account = account ?: return
        val text = json.encodeToString(ListSerializer(String.serializer()), _degraded.value.sorted())
        account.persist(DEGRADED) { account.documents.put(DEGRADED, text) }
    }

    companion object {
        private const val CONFIGURATIONS = "integrations:configurations"
        private const val DEGRADED = "integrations:degraded"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun dawarich(records: List<ConfiguredIntegration>) = records.firstOrNull { it.integrationId == DawarichConfig.INTEGRATION_ID }

        /** Some integration takes feedback (`isFeedbackActive`). */
        fun isFeedbackActive(records: List<ConfiguredIntegration>) = records.any { it.isActive("feedback") }

        const val OSM_ACCOUNT = "openstreetmap-account"

        /** The connected OpenStreetMap account's name, empty when it has none; null while none is connected (`osmProfile`). */
        fun osmDisplayName(records: List<ConfiguredIntegration>): String? {
            val record = records.firstOrNull { it.integrationId == OSM_ACCOUNT } ?: return null
            return (record.config?.get("osmDisplayName") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        }

        fun isLocationHistoryActive(records: List<ConfiguredIntegration>) = dawarich(records)?.isActive(DawarichConfig.CAPABILITY) == true
    }
}
