package app.parchment.services.integrations

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.segment
import app.parchment.lib.integrations.LanguageModelOption
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.IntegrationCapability
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationDependent
import app.parchment.types.IntegrationScope
import app.parchment.types.IntegrationTestResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The integration catalog and editor's calls, as the web's `integrations.service.ts`. */
interface IntegrationsService {
    suspend fun available(): List<IntegrationDefinition>
    suspend fun configured(): List<ConfiguredIntegration>

    /** A server-key record with its full config, for the editor. */
    suspend fun detail(id: String): ConfiguredIntegration
    suspend fun create(request: IntegrationCreate): ConfiguredIntegration
    suspend fun update(id: String, config: Map<String, String>?, capabilities: List<IntegrationCapability>)
    suspend fun delete(id: String)
    suspend fun dependents(id: String): List<IntegrationDependent>
    suspend fun test(integrationId: String, config: Map<String, String>): IntegrationTestResult
    suspend fun openRouterModels(): List<LanguageModelOption>
}

@Serializable
data class IntegrationCreate(
    val integrationId: String,
    val config: Map<String, String>,
    val capabilities: List<IntegrationCapability>,
    val scheme: String? = null,
    val scope: IntegrationScope? = null,
)

class LiveIntegrationsService(private val api: ApiClient) : IntegrationsService {
    @Serializable
    private data class Update(val config: Map<String, String>? = null, val capabilities: List<IntegrationCapability>)

    @Serializable
    private data class Test(val integrationId: String, val config: Map<String, String>)

    override suspend fun available(): List<IntegrationDefinition> = api.get("integrations/available")
    override suspend fun configured(): List<ConfiguredIntegration> = api.get("integrations/configured")
    override suspend fun detail(id: String): ConfiguredIntegration = api.get("integrations/${segment(id)}")
    override suspend fun create(request: IntegrationCreate): ConfiguredIntegration =
        api.post("integrations", json.encodeToString(IntegrationCreate.serializer(), request))

    override suspend fun update(id: String, config: Map<String, String>?, capabilities: List<IntegrationCapability>) {
        api.send("PUT", "integrations/${segment(id)}", json.encodeToString(Update.serializer(), Update(config, capabilities)))
    }

    override suspend fun delete(id: String) {
        api.send("DELETE", "integrations/${segment(id)}")
    }

    override suspend fun dependents(id: String): List<IntegrationDependent> = api.get("integrations/${segment(id)}/dependents")

    override suspend fun test(integrationId: String, config: Map<String, String>): IntegrationTestResult =
        api.post("integrations/test", json.encodeToString(Test.serializer(), Test(integrationId, config)))

    override suspend fun openRouterModels(): List<LanguageModelOption> = api.get("integrations/openrouter/models")

    private companion object {
        val json = Json { explicitNulls = false }
    }
}
