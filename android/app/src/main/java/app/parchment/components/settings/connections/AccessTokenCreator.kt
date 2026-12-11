package app.parchment.components.settings.connections

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.admin.checklistRow
import app.parchment.components.settings.EditorDialog
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.components.ui.copyText
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.AccessTokenFormat
import app.parchment.services.auth.AccessTokenCreate
import app.parchment.types.AccessTokenScopes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** New API key, as `CreateAccessTokenDialog.vue`: name, scopes, lifetime and, for some, no rate limit; then the secret once. */
@Composable
fun AccessTokenCreator(canMakeUnlimited: Boolean, onCreated: () -> Unit, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var scopes by remember { mutableStateOf(AccessTokenScopes.defaults) }
    var lifetime by remember { mutableStateOf<Int?>(AccessTokenScopes.DEFAULT_LIFETIME) }
    var unlimited by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var secret by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }

    val created = secret
    if (created != null) {
        EditorDialog(title = t("settings.auth.tokens.dialog.createdTitle"), onDismiss = onDismiss, action = t("general.done") to onDismiss) {
            SettingsSection(
                footer = t("settings.auth.tokens.dialog.createdDescription"),
                rows = listOf(
                    SettingsRow(
                        headline = created,
                        trailing = { SettingsIcon(painterResource(R.drawable.ic_content_copy)) },
                        onClick = { copyText(context, created, t("settings.auth.tokens.dialog.copied")) },
                    ),
                ),
            )
        }
        return
    }

    EditorDialog(
        title = t("settings.auth.tokens.dialog.title"),
        onDismiss = onDismiss,
        action = t("settings.auth.tokens.dialog.submit") to {
            submitting = true
            scope.launch {
                try {
                    val token = container.accessTokenService.create(
                        AccessTokenCreate(name.trim(), AccessTokenScopes.all.filter { it in scopes }, lifetime, unlimited),
                    )
                    secret = token.secret
                    onCreated()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    failed = true
                }
                submitting = false
            }
        },
        actionEnabled = AccessTokenFormat.canSubmit(name, scopes),
        busy = submitting,
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text(t("settings.auth.tokens.dialog.name")) },
            placeholder = { Text(t("settings.auth.tokens.dialog.namePlaceholder")) },
            singleLine = true,
            isError = failed,
            supportingText = if (failed) ({ Text(t("settings.auth.tokens.dialog.failed")) }) else null,
            modifier = Modifier.fillMaxWidth(),
        )
        SettingsSection(
            title = t("settings.auth.tokens.dialog.scopes"),
            rows = AccessTokenScopes.all.map { id ->
                checklistRow(
                    t("settings.auth.scopes.$id.title"), t("settings.auth.scopes.$id.description"), id in scopes, locked = false,
                    onToggle = { scopes = if (id in scopes) scopes - id else scopes + id },
                )
            },
        )
        SettingsSection(
            rows = listOfNotNull(
                menuRow(
                    t("settings.auth.tokens.dialog.lifetime"), { SettingsIcon(painterResource(R.drawable.ic_lock)) },
                    options = AccessTokenScopes.lifetimes.map { (it?.toString() ?: "never") to t("settings.auth.tokens.dialog.lifetimes.${it ?: "never"}") },
                    selected = lifetime?.toString() ?: "never",
                    onSelect = { lifetime = it.toIntOrNull() },
                ),
                if (canMakeUnlimited) switchRow(t("settings.auth.tokens.dialog.unlimited"), { SettingsIcon(painterResource(R.drawable.ic_speed)) }, unlimited) {
                    unlimited = it
                } else null,
            ),
        )
    }
}
