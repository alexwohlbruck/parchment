package app.parchment.views.settings.pages

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.connections.AccessTokenCreator
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.copyText
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.AccessTokenFormat
import app.parchment.lib.time.formatTimeAgo
import app.parchment.lib.time.mediumDate
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.AccessTokenSummary
import app.parchment.types.PermissionId
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Settings → Connections (`ConnectionsPage.vue`): AI assistants, connected apps, API keys and the developer links. */
@Composable
fun ConnectionsPage(route: Route.Connections, onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val askPreferences by container.askPreferencesStore.preferences.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val sheet = LocalLaunchOptions.current.settingsSheet
    var tokens by remember { mutableStateOf<List<AccessTokenSummary>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var revoking by remember { mutableStateOf<AccessTokenSummary?>(null) }
    val connectorUrl = server.trimEnd('/') + "/mcp"

    suspend fun load() {
        try {
            tokens = container.accessTokenService.list()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scope.launch {
                if (snackbar.showSnackbar(t("auth.server.status.unreachable"), t("general.retry")) == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    LaunchedEffect(Unit) {
        load()
        if (sheet == "new-key") creating = true
    }

    val apps = tokens.orEmpty().filter { it.kind == AccessTokenSummary.Kind.OAUTH }
    val personal = tokens.orEmpty().filter { it.kind == AccessTokenSummary.Kind.PERSONAL }
    val sections = listOfNotNull("assistants", "connected-apps".takeIf { apps.isNotEmpty() }, "access-tokens", "developers")
    val target = route.section

    SettingsPage(
        t("settings.connections.title"), onBack,
        refresh = Refresh(refreshing) { scope.launch { refreshing = true; load(); refreshing = false } },
        snackbarHostState = snackbar,
        scrollToItem = sections.indexOf(target).takeIf { it >= 0 },
    ) {
        item {
            SettingsSection(
                title = t("settings.connections.assistants.title"),
                footer = t("settings.connections.assistants.description"),
                flash = target == "assistants",
                rows = listOfNotNull(
                    SettingsRow(
                        headline = t("settings.connections.assistants.url.title"),
                        supporting = connectorUrl,
                        leading = { SettingsIcon(painterResource(R.drawable.ic_link)) },
                        trailing = {
                            FilledTonalButton(onClick = { copyText(context, connectorUrl, t("settings.connections.assistants.url.copied")) }) {
                                Text(t("settings.auth.tokens.dialog.copy"))
                            }
                        },
                    ),
                    when {
                        PermissionId.PREMIUM_ASK.id !in granted -> SettingsRow(
                            headline = t("settings.connections.assistants.needsPremium.title"),
                            supporting = t("settings.connections.assistants.needsPremium.description"),
                            leading = { SettingsIcon(painterResource(R.drawable.ic_contact_support)) },
                        )
                        !askPreferences.enabled -> SettingsRow(
                            headline = t("settings.connections.assistants.askOff.title"),
                            supporting = t("settings.connections.assistants.askOff.description"),
                            leading = { SettingsIcon(painterResource(R.drawable.ic_contact_support)) },
                            trailing = {
                                FilledTonalButton(onClick = { onNavigate(Route.AskSettings()) }) { Text(t("settings.connections.assistants.askOff.action")) }
                            },
                        )
                        else -> null
                    },
                ),
            )
        }
        if (apps.isNotEmpty()) item {
            SettingsSection(
                title = t("settings.auth.apps.title"),
                flash = target == "connected-apps",
                rows = apps.map { tokenRow(it, t, { LucideIcon("Plug", 20.dp) }) { revoking = it } },
            )
        }
        item {
            SettingsSection(
                title = t("settings.auth.tokens.title"),
                footer = t("settings.auth.tokens.description"),
                flash = target == "access-tokens",
                rows = buildList {
                    when {
                        tokens == null -> add(SettingsRow(headline = "", loading = true))
                        personal.isEmpty() -> add(SettingsRow(headline = t("settings.auth.tokens.empty")))
                        else -> personal.forEach { token -> add(tokenRow(token, t, { SettingsIcon(painterResource(R.drawable.ic_key)) }) { revoking = it }) }
                    }
                    add(SettingsRow(headline = t("settings.auth.tokens.create"), leading = { SettingsIcon(painterResource(R.drawable.ic_add)) }, onClick = { creating = true }))
                },
            )
        }
        item {
            SettingsSection(
                title = t("settings.connections.developers.title"),
                flash = target == "developers",
                rows = listOf(
                    SettingsRow(
                        headline = t("settings.connections.developers.docs.title"),
                        supporting = t("settings.connections.developers.docs.description"),
                        leading = { LucideIcon("BookOpen", 20.dp) },
                        trailing = { SettingsIcon(painterResource(R.drawable.ic_open_in_new)) },
                        onClick = { openInAppBrowser(context, server.trimEnd('/') + "/docs") },
                    ),
                    SettingsRow(
                        headline = t("settings.connections.developers.limits.title"),
                        supporting = t("settings.connections.developers.limits.description", mapOf("count" to "600")),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_speed)) },
                    ),
                ),
            )
        }
    }

    if (creating) {
        AccessTokenCreator(
            canMakeUnlimited = PermissionId.ACCESS_TOKENS_UNLIMITED.id in granted,
            onCreated = { scope.launch { load() } },
            onDismiss = { creating = false },
        )
    }

    revoking?.let { token ->
        val app = token.kind == AccessTokenSummary.Kind.OAUTH
        ConfirmDialog(
            title = t(if (app) "settings.auth.apps.disconnectTitle" else "settings.auth.tokens.revokeTitle", mapOf("name" to token.name)),
            text = t(if (app) "settings.auth.apps.disconnectDescription" else "settings.auth.tokens.revokeDescription"),
            confirmLabel = t(if (app) "settings.auth.apps.disconnect" else "settings.auth.tokens.revoke"),
            destructive = true,
            onConfirm = {
                scope.launch {
                    try {
                        container.accessTokenService.revoke(token.id)
                        tokens = tokens?.filter { it.id != token.id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar.showSnackbar(t("settings.auth.tokens.revokeFailed"))
                    }
                }
            },
            onDismiss = { revoking = null },
        )
    }
}

private fun tokenRow(token: AccessTokenSummary, t: Translate, leading: @Composable () -> Unit, onRevoke: (AccessTokenSummary) -> Unit) = SettingsRow(
    headline = token.name,
    supporting = AccessTokenFormat.usage(
        token,
        translate = { key, args -> t(key, args.mapValues { it.value.toString() }) },
        relative = { iso -> runCatching { formatTimeAgo(Instant.parse(iso), t) }.getOrNull() },
        date = ::mediumDate,
    ),
    leading = leading,
    trailing = { RevokeButton(token, t, onRevoke) },
)

@Composable
private fun RevokeButton(token: AccessTokenSummary, t: Translate, onRevoke: (AccessTokenSummary) -> Unit) {
    val app = token.kind == AccessTokenSummary.Kind.OAUTH
    IconButton(onClick = { onRevoke(token) }) {
        Icon(
            painterResource(R.drawable.ic_delete),
            contentDescription = t(if (app) "settings.auth.apps.disconnect" else "settings.auth.tokens.revoke"),
        )
    }
}
