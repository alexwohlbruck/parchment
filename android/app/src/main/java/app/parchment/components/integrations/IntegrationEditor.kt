package app.parchment.components.integrations

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.EditorDialog
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.Avatar
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.api.ApiException
import app.parchment.lib.api.segment
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.stringId
import app.parchment.lib.i18n.t
import app.parchment.lib.integrations.IntegrationEntry
import app.parchment.lib.integrations.IntegrationField
import app.parchment.lib.integrations.IntegrationForm
import app.parchment.lib.integrations.IntegrationSchemas
import app.parchment.lib.integrations.LanguageModelOption
import app.parchment.lib.integrations.ModelPicker
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.services.integrations.IntegrationCreate
import app.parchment.types.IntegrationDependent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Configure or edit one integration, as `IntegrationForm.vue` in its dialog (or `OsmConnectedAccount.vue` for an OAuth
 * account): fields, test, capabilities, save and disconnect. [onSaved] gets the confirmation to show.
 */
@Composable
fun IntegrationEditor(entry: IntegrationEntry, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val integration = entry.integration
    val record = entry.record
    val e2ee = integration.scheme == "user-e2ee"
    var form by remember { mutableStateOf<IntegrationForm?>(null) }
    var testing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var dependents by remember { mutableStateOf<List<IntegrationDependent>?>(null) }

    LaunchedEffect(entry.key) {
        val active = record?.capabilities.orEmpty().associate { it.id to (it.active == true) }
        val values = when {
            record == null -> IntegrationSchemas.defaults(integration.configSchema, container.serverStore.selected.value)
            e2ee -> container.integrationsStore.dawarichCredentials()?.let { mapOf("url" to it.url, "apiToken" to it.apiToken) }.orEmpty()
            else -> strings((record.id?.let { runCatching { container.integrationsService.detail(it) }.getOrNull() } ?: record).config)
        }
        form = IntegrationForm.create(integration.configSchema, values, integration.capabilities, active, isConfigured = record != null)
    }

    suspend fun seal(config: Map<String, String>) {
        val userId = container.authStore.me.value?.id ?: error("signed out")
        container.personalBlobService.save(
            container.serverStore.selected.value, userId, container.identityStore.seedForWriting(),
            "integration-config:${integration.id}", JsonObject(config.mapValues { JsonPrimitive(it.value) }),
        )
    }

    fun save(current: IntegrationForm) {
        saving = true
        scope.launch {
            try {
                if (record?.id != null) {
                    if (e2ee && current.hasChanges) seal(current.payload)
                    container.integrationsService.update(record.id, if (e2ee || integration.isOAuth) null else current.payload, current.capabilities)
                } else {
                    val created = container.integrationsService.create(
                        IntegrationCreate(integration.id, if (e2ee) emptyMap() else current.payload, current.capabilities,
                            scheme = if (e2ee) "user-e2ee" else null, scope = if (e2ee) null else entry.scope),
                    )
                    if (e2ee) {
                        try {
                            seal(current.payload)
                        } catch (e: Exception) {
                            created.id?.let { runCatching { container.integrationsService.delete(it) } }
                            throw e
                        }
                    }
                }
                container.integrationsStore.clearDegraded(integration.id)
                onSaved(t(if (record == null) "settings.integrations.created" else "settings.integrations.updated", mapOf("name" to integration.name)))
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = (e as? ApiException)?.serverMessage ?: t("settings.integrations.error")
            }
            saving = false
        }
    }

    val current = form
    EditorDialog(
        title = t(if (record == null) "settings.integrations.configure" else "settings.integrations.edit", mapOf("name" to integration.name)),
        onDismiss = onDismiss,
        action = t("general.save") to { current?.let(::save) },
        actionEnabled = current?.canSave == true,
        busy = saving,
    ) {
        SettingsSection(
            footer = if (e2ee) t("settings.integrations.scheme.endToEnd.formNote") else null,
            rows = listOf(
                SettingsRow(headline = integration.name, supporting = t("settings.integrations.descriptions.${integration.id}"), leading = { IntegrationTile(integration) }),
                SettingsRow(
                    headline = t("settings.integrations.viewDocs"),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_open_in_new)) },
                    onClick = { openInAppBrowser(context, "https://docs.parchment.app/usage/integrations/${integration.id}") },
                ),
            ),
        )
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        if (current == null) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            return@EditorDialog
        }
        if (integration.isOAuth) {
            OsmAccount(record)
        } else {
            IntegrationSchemas.visibleFields(integration.configSchema, current.values).forEach { field ->
                FieldInput(field, current) { form = current.set(field.key, it) }
            }
            SettingsSection(
                rows = listOf(
                    SettingsRow(
                        headline = t("settings.integrations.test.title"),
                        supporting = t("settings.integrations.test.description"),
                        trailing = {
                            if (testing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else FilledTonalButton(onClick = {
                                testing = true
                                scope.launch {
                                    try {
                                        val result = container.integrationsService.test(integration.id, current.payload)
                                        form = form?.tested(result.success)
                                        if (result.success) container.integrationsStore.clearDegraded(integration.id)
                                        message = if (result.success) null else result.message ?: t("settings.integrations.test.failure")
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        form = form?.tested(false)
                                        message = (e as? ApiException)?.serverMessage ?: t("settings.integrations.test.error")
                                    }
                                    testing = false
                                }
                            }, enabled = current.isFieldValid) { Text(t("settings.integrations.test.button")) }
                        },
                    ),
                ),
            )
        }
        if (current.capabilities.isNotEmpty()) {
            val locked = !integration.isOAuth && current.capabilitiesLocked
            SettingsSection(
                title = t("settings.integrations.capabilities.title"),
                rows = listOfNotNull(
                    if (integration.isOAuth) null else capabilityRow(t("general.enabled"), current.isEnabled, locked) { form = current.setAll(it) },
                ) + current.capabilities.map { capability ->
                    capabilityRow(t("settings.integrations.capabilities.${capability.id}"), capability.active == true, locked) {
                        form = current.setCapability(capability.id, it)
                    }
                },
            )
        }
        if (record != null) {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = t("settings.integrations.osm.disconnect"),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_delete)) },
                        destructive = true,
                        onClick = { scope.launch { dependents = record.id?.let { runCatching { container.integrationsService.dependents(it) }.getOrNull() }.orEmpty() } },
                    ),
                ),
            )
        }
    }

    dependents?.let { found ->
        val names = found.map { it.name }.distinct().sorted().joinToString(", ")
        ConfirmDialog(
            title = t("settings.integrations.disconnect.title"),
            text = t("settings.integrations.disconnect.description", mapOf("name" to integration.name)) +
                if (found.isEmpty()) "" else "\n\n" + t("settings.integrations.disconnect.dependentsWarning", mapOf("count" to found.size.toString(), "names" to names)),
            confirmLabel = t("settings.integrations.osm.disconnect"),
            destructive = true,
            onConfirm = {
                scope.launch {
                    try {
                        record?.id?.let { container.integrationsService.delete(it) }
                        onSaved(t("settings.integrations.disconnect.success", mapOf("name" to integration.name)))
                        onDismiss()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = (e as? ApiException)?.serverMessage ?: t("settings.integrations.error")
                    }
                }
            },
            onDismiss = { dependents = null },
        )
    }
}

/** A capability's switch, which can't be flipped until the connection has been tested. */
private fun capabilityRow(headline: String, checked: Boolean, locked: Boolean, onChange: (Boolean) -> Unit) = SettingsRow(
    headline = headline,
    trailing = { Switch(checked = checked, onCheckedChange = null, enabled = !locked) },
    onClick = if (locked) null else ({ onChange(!checked) }),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldInput(field: IntegrationField, form: IntegrationForm, onChange: (String) -> Unit) {
    val t = rememberTranslate()
    val value = form.values[field.key] ?: field.defaultValue.orEmpty()
    val label = t("${field.copyKey}.label")
    val resources = LocalResources.current
    val description = resources.stringId("${field.copyKey}.description")?.let { resources.t(it) }
    val error = form.errors[field.key]?.takeIf { form.values.containsKey(field.key) }
    val supporting = error?.let { t(it.copyKey) } ?: description ?: if (!field.required) t("general.optional") else null
    if (field.kind == IntegrationField.Kind.Choice) {
        var open by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(open, { open = it }) {
            OutlinedTextField(
                value = t("${field.copyKey}.values.$value"), onValueChange = {}, readOnly = true, label = { Text(label) },
                supportingText = description?.let { { Text(it) } },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            DropdownMenu(open, onDismissRequest = { open = false }) {
                field.options.forEach { option ->
                    DropdownMenuItem(text = { Text(t("${field.copyKey}.values.$option")) }, onClick = { open = false; onChange(option) })
                }
            }
        }
        return
    }
    if (field.kind == IntegrationField.Kind.Model) {
        ModelField(label, value, onChange)
        return
    }
    var revealed by remember { mutableStateOf(false) }
    val secret = field.kind == IntegrationField.Kind.Secret
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                field.kind == IntegrationField.Kind.Url -> KeyboardType.Uri
                secret -> KeyboardType.Password
                else -> KeyboardType.Text
            },
            autoCorrectEnabled = false,
        ),
        trailingIcon = if (secret) {
            {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        painterResource(if (revealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                        contentDescription = t(if (revealed) "general.hidePassword" else "general.showPassword"),
                    )
                }
            }
        } else null,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Ask's model, picked from OpenRouter's list once the field is opened. */
@Composable
private fun ModelField(label: String, value: String, onChange: (String) -> Unit) {
    val container = LocalAppContainer.current
    var picking by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<LanguageModelOption>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(picking) {
        if (!picking || models.isNotEmpty()) return@LaunchedEffect
        loading = true
        models = runCatching { container.integrationsService.openRouterModels() }.getOrDefault(emptyList())
        loading = false
    }
    Box {
        OutlinedTextField(
            ModelPicker.current(value, models)?.name.orEmpty(), {},
            Modifier.fillMaxWidth(),
            label = { Text(label) },
            placeholder = { Text(ModelPicker.recommended.first().name) },
            readOnly = true,
            singleLine = true,
            trailingIcon = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
        )
        Box(Modifier.matchParentSize().clickable { picking = true })
    }
    if (picking) ModelPickerDialog(value, models, loading, onSelect = onChange, onDismiss = { picking = false })
}

@Composable
private fun OsmAccount(record: ConfiguredIntegration?) {
    val t = rememberTranslate()
    val context = LocalContext.current
    val config = strings(record?.config)
    val name = config["osmDisplayName"].orEmpty()
    SettingsSection(
        listOf(
            SettingsRow(headline = name, leading = { Avatar(config["osmProfileImageUrl"], name.take(1).uppercase(), size = 40.dp) }),
            SettingsRow(
                headline = t("settings.integrations.osm.viewProfile"),
                leading = { SettingsIcon(painterResource(R.drawable.ic_open_in_new)) },
                onClick = { openInAppBrowser(context, "https://www.openstreetmap.org/user/${segment(name)}") },
            ),
        ),
    )
}

private fun strings(config: JsonObject?): Map<String, String> =
    config.orEmpty().mapNotNull { (key, value) -> runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()?.let { key to it } }.toMap()
