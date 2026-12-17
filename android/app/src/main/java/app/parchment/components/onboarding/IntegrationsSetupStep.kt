package app.parchment.components.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.integrations.IntegrationEditor
import app.parchment.components.integrations.integrationRow
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.integrations.IntegrationCatalog
import app.parchment.lib.integrations.IntegrationEntry
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.IntegrationCapability
import app.parchment.lib.onboarding.OnboardingIntegrations
import app.parchment.services.integrations.IntegrationCreate
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationScope
import kotlinx.coroutines.launch

/** `IntegrationsSetupStep.vue`: the user's integrations under onboarding's header, the free ones set up and listed first. */
@Composable
fun IntegrationsSetupStep() {
    val container = LocalAppContainer.current
    val service = container.integrationsService
    val context = LocalContext.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val degraded by container.integrationsStore.degraded.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    var definitions by remember { mutableStateOf<List<IntegrationDefinition>?>(null) }
    var records by remember { mutableStateOf<List<ConfiguredIntegration>>(emptyList()) }
    var editing by remember { mutableStateOf<IntegrationEntry?>(null) }

    suspend fun load() {
        runCatching {
            definitions = service.available()
            records = service.configured()
            container.integrationsStore.update(records)
        }
    }

    LaunchedEffect(Unit) {
        runCatching {
            OnboardingIntegrations.toConfigure(service.available(), service.configured()).forEach { integration ->
                runCatching {
                    service.create(IntegrationCreate(
                        integration.id, OnboardingIntegrations.DEFAULT_CONFIGS[integration.id].orEmpty(),
                        integration.capabilities.map { IntegrationCapability(it, active = true) },
                    ))
                }
            }
        }
        load()
    }

    val entries = IntegrationCatalog.entries(definitions.orEmpty(), records).filter { it.scope == IntegrationScope.USER }
        .sortedWith(compareBy<IntegrationEntry> { !OnboardingIntegrations.isFree(it.integration.id) }.thenBy { it.integration.name })

    fun open(entry: IntegrationEntry) {
        when {
            entry.integration.isOAuth && entry.record == null ->
                openInAppBrowser(context, ServerPreset.webOriginFor(server) + "/settings/integrations?integration=${entry.integration.id}")
            entry.integration.scheme == "user-e2ee" && identity.status != IdentityStatus.Ready -> Unit
            else -> editing = entry
        }
    }

    OnboardingPage {
        OnboardingHeader(t("onboarding.integrations.title"), t("onboarding.integrations.description"), R.drawable.ic_widgets)
        SettingsSection(
            if (definitions == null) listOf(SettingsRow(headline = "", loading = true))
            else entries.map { entry -> integrationRow(entry, degraded, t) { open(entry) } },
        )
    }

    editing?.let { entry ->
        IntegrationEditor(entry, onDismiss = { editing = null }, onSaved = { scope.launch { load() } })
    }
}
