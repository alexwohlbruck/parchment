package app.parchment.views.settings.pages

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.integrations.IntegrationEditor
import app.parchment.components.integrations.IntegrationTile
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.openInAppBrowser
import app.parchment.components.ui.t
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.identity.IdentityStatus
import app.parchment.lib.integrations.IntegrationCatalog
import app.parchment.lib.integrations.IntegrationEntry
import app.parchment.lib.integrations.IntegrationFilters
import app.parchment.lib.integrations.IntegrationStatus
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.settings.AdminAccess
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.IntegrationDefinition
import app.parchment.types.IntegrationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Settings → Integrations and System integrations, as `IntegrationCatalog.vue` at one [scope]: search, filters, sort,
 * each integration's status, and its editor. [capability] and [focus] are the route's `?capability=` and `?integration=`.
 */
@Composable
fun IntegrationCatalog(
    scope: IntegrationScope,
    onNavigate: (Route) -> Unit,
    onBack: () -> Unit,
    capability: String? = null,
    focus: String? = null,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val coroutines = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val degraded by container.integrationsStore.degraded.collectAsStateWithLifecycle()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val sheet = LocalLaunchOptions.current.settingsSheet
    var definitions by remember { mutableStateOf<List<IntegrationDefinition>?>(null) }
    var records by remember { mutableStateOf<List<ConfiguredIntegration>>(emptyList()) }
    var filters by remember { mutableStateOf(IntegrationFilters()) }
    var refreshing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<IntegrationEntry?>(null) }
    var needsSetup by remember { mutableStateOf(false) }

    val scoped = IntegrationCatalog.entries(definitions.orEmpty(), records).filter { it.scope == scope }
    val shown = IntegrationCatalog.apply(filters, scoped) { t("settings.integrations.descriptions.${it.id}") }
    val canConfigure = AdminAccess.canConfigure(scope, granted)

    suspend fun load() {
        try {
            coroutineScope {
                val available = async { container.integrationsService.available() }
                val configured = async { container.integrationsService.configured() }
                definitions = available.await()
                records = configured.await()
            }
            container.integrationsStore.update(records)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            coroutines.launch {
                if (snackbar.showSnackbar(t("auth.server.status.unreachable"), t("general.retry")) == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    fun open(entry: IntegrationEntry) {
        when {
            entry.integration.isOAuth && entry.record == null ->
                openInAppBrowser(context, ServerPreset.webOriginFor(server) + "/settings/integrations?integration=${entry.integration.id}")
            entry.integration.scheme == "user-e2ee" && identity.status != IdentityStatus.Ready -> needsSetup = true
            else -> editing = entry
        }
    }

    LaunchedEffect(Unit) {
        load()
        val loaded = definitions.orEmpty()
        if (capability != null) filters = filters.copy(capabilities = capability.split(','))
        if (focus != null) loaded.find { it.id == focus }?.let { filters = filters.copy(query = it.name) }
        sheet?.substringAfter("editor:", "")?.ifEmpty { null }?.let { id ->
            IntegrationCatalog.entries(loaded, records).find { it.scope == scope && it.integration.id == id }?.let { editing = it }
        }
    }

    val degradedNames = scoped.filter { it.record != null && it.integration.id in degraded }.map { it.integration.name }.distinct().sorted()

    SettingsPage(
        t(if (scope == IntegrationScope.SYSTEM) "settings.system-integrations.title" else "settings.integrations.title"), onBack,
        refresh = Refresh(refreshing) { coroutines.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
        actions = { SortMenu(filters) { filters = it } },
    ) {
        item {
            OutlinedTextField(
                value = filters.query,
                onValueChange = { filters = filters.copy(query = it) },
                placeholder = { Text(t("settings.integrations.searchPlaceholder")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (filters.query.isNotEmpty()) {
                    { IconButton(onClick = { filters = filters.copy(query = "") }) { Icon(painterResource(R.drawable.ic_close), t("general.clearSearch")) } }
                } else null,
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item { FilterChips(scoped, filters) { filters = it } }
        if (degradedNames.isNotEmpty()) item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = t.plural("settings.integrations.degraded.bannerTitle", degradedNames.size, mapOf("names" to degradedNames.joinToString(", "))),
                        supporting = t.plural("settings.integrations.degraded.bannerBody", degradedNames.size),
                        leading = { Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                when {
                    definitions == null -> listOf(SettingsRow(headline = "", loading = true))
                    shown.isEmpty() -> listOf(SettingsRow(headline = t(if (filters.isActive) "settings.integrations.noResults" else "settings.integrations.noAvailable")))
                    else -> shown.map { entry ->
                        val status = IntegrationCatalog.status(entry, degraded)
                        SettingsRow(
                            headline = entry.integration.name,
                            supporting = listOfNotNull(
                                t("settings.integrations.descriptions.${entry.integration.id}"),
                                t("settings.integrations.filter.paid").takeIf { entry.integration.paid == true },
                                t("settings.integrations.filter.cloud").takeIf { entry.integration.cloud == true },
                            ).joinToString(" · "),
                            leading = { IntegrationTile(entry.integration) },
                            trailing = { StatusText(status) },
                            onClick = if (canConfigure) ({ open(entry) }) else null,
                        )
                    }
                },
            )
        }
    }

    editing?.let { entry ->
        IntegrationEditor(entry, onDismiss = { editing = null }, onSaved = { message ->
            coroutines.launch {
                load()
                container.layersStore.refreshConfiguredIntegrations()
                snackbar.showSnackbar(message)
            }
        })
    }

    if (needsSetup) {
        AlertDialog(
            onDismissRequest = { needsSetup = false },
            text = { Text(t("settings.integrations.scheme.setupRequired")) },
            confirmButton = {
                TextButton(onClick = { needsSetup = false; onNavigate(Route.Account("identity")) }) { Text(t("settings.integrations.scheme.setupRequiredAction")) }
            },
            dismissButton = { TextButton(onClick = { needsSetup = false }) { Text(t("general.cancel")) } },
        )
    }
}

@Composable
private fun StatusText(status: IntegrationStatus) {
    val colors = MaterialTheme.colorScheme
    val (key, color) = when (status) {
        IntegrationStatus.NotConnected -> "settings.integrations.filter.notConnected" to colors.outline
        IntegrationStatus.Disabled -> "settings.integrations.filter.disabled" to colors.outline
        IntegrationStatus.Degraded -> "settings.integrations.degraded.label" to colors.error
        IntegrationStatus.Connected -> "settings.integrations.filter.connected" to colors.onSurfaceVariant
    }
    Text(t(key), style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The filter groups as chips, each opening its options, as Google apps filter a list. */
@Composable
private fun FilterChips(entries: List<IntegrationEntry>, filters: IntegrationFilters, onChange: (IntegrationFilters) -> Unit) {
    val t = rememberTranslate()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val capabilities = IntegrationCatalog.capabilities(entries) { t("settings.integrations.capabilities.$it") }
        FilterGroupChip(
            label = t("settings.integrations.capabilities.title"),
            selected = filters.capabilities.map { t("settings.integrations.capabilities.$it") },
            options = capabilities.map { it to t("settings.integrations.capabilities.$it") },
            isChecked = { it in filters.capabilities },
            onPick = { onChange(filters.toggleCapability(it)) },
        )
        IntegrationFilters.Group.entries.forEach { group ->
            val label = { value: String -> t("settings.integrations.filter.${optionKey(value)}") }
            FilterGroupChip(
                label = t("settings.integrations.filter.${group.key}"),
                selected = listOfNotNull(filters.single[group]?.let(label)),
                options = group.options.map { it to label(it) },
                isChecked = { filters.single[group] == it },
                onPick = { onChange(filters.toggle(group, it)) },
            )
        }
    }
}

@Composable
private fun FilterGroupChip(label: String, selected: List<String>, options: List<Pair<String, String>>, isChecked: (String) -> Boolean, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected.isNotEmpty(),
            onClick = { open = true },
            label = { Text(if (selected.isEmpty()) label else selected.joinToString(", "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null) },
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { (id, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    trailingIcon = if (isChecked(id)) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    onClick = { onPick(id) },
                )
            }
        }
    }
}

@Composable
private fun SortMenu(filters: IntegrationFilters, onChange: (IntegrationFilters) -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_swap_vert), contentDescription = t("settings.integrations.sort.label")) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            IntegrationFilters.SortField.entries.forEach { field ->
                DropdownMenuItem(
                    text = { Text(t("settings.integrations.sort.${field.key}")) },
                    trailingIcon = if (filters.sort == field) {
                        { Icon(painterResource(R.drawable.ic_arrow_upward), contentDescription = null, modifier = Modifier.rotate(if (filters.ascending) 0f else 180f)) }
                    } else null,
                    onClick = { onChange(filters.pickSort(field)) },
                )
            }
        }
    }
}

private fun optionKey(value: String) = when (value) {
    "server" -> "serverManaged"
    "e2ee" -> "endToEnd"
    else -> value
}
