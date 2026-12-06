package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.time.mediumDate
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsBadge
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ConfirmDialog
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.identity.SessionDevice
import app.parchment.lib.identity.sessionDevice
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.SettingsPreview
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.SessionSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The account's signed-in sessions, like the web's `SessionList`, as a page of its own. */
@Composable
fun SessionsPage(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val service = container.authService
    val resources = LocalResources.current
    val preview = LocalLaunchOptions.current.settingsPreview
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var sessions by remember { mutableStateOf<List<SessionSummary>?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SessionSummary?>(null) }
    var confirmOthers by remember { mutableStateOf(false) }
    var signingOutOthers by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            sessions = service.sessions()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            scope.launch {
                val result = snackbar.showSnackbar(resources.getString(R.string.server_unreachable), resources.getString(R.string.retry))
                if (result == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    LaunchedEffect(Unit) {
        load()
        if (preview == SettingsPreview.SessionsConfirm) deleting = sessions?.firstOrNull { !it.current }
    }

    SettingsPage(
        title = stringResource(R.string.settings_account_sessions_title),
        onBack = onBack,
        refresh = Refresh(refreshing) {
            scope.launch {
                refreshing = true
                load()
                refreshing = false
            }
        },
        snackbarHostState = snackbar,
    ) {
        item { SettingsSection(sessionRows(sessions, onDelete = { deleting = it })) }
        if (sessions.orEmpty().any { !it.current }) item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings_auth_sessions_signOutOtherDevices),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_logout)) },
                        destructive = true,
                        onClick = { if (!signingOutOthers) confirmOthers = true },
                    ),
                ),
            )
        }
    }

    deleting?.let { session ->
        val device = sessionDevice(session.userAgent)
        val browser = device.client ?: stringResource(R.string.settings_auth_sessions_thisBrowser)
        val os = device.os ?: stringResource(R.string.settings_auth_sessions_thisDeviceFallback)
        ConfirmDialog(
            title = if (session.current) stringResource(R.string.settings_auth_sessions_deleteCurrentTitle)
            else stringResource(R.string.settings_auth_sessions_deleteOtherTitle, browser, os),
            text = if (session.current) stringResource(R.string.settings_auth_sessions_deleteCurrentDescription)
            else stringResource(R.string.settings_auth_sessions_deleteOtherDescription, browser, os),
            confirmLabel = stringResource(R.string.settings_auth_sessions_signOutAction),
            destructive = true,
            onConfirm = {
                scope.launch {
                    try {
                        service.deleteSession(session.id)
                        if (session.current) container.authStore.endCurrentSession()
                        else sessions = sessions?.filter { it.id != session.id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        snackbar.showSnackbar(resources.getString(R.string.error_network))
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }

    if (confirmOthers) {
        ConfirmDialog(
            title = stringResource(R.string.settings_auth_sessions_signOutOthersTitle),
            text = stringResource(R.string.settings_auth_sessions_signOutOthersDescription),
            confirmLabel = stringResource(R.string.settings_auth_sessions_signOutAction),
            destructive = true,
            onConfirm = {
                signingOutOthers = true
                scope.launch {
                    val message = try {
                        service.signOutOtherDevices(container.deviceIdStore.deviceId())
                        load()
                        R.string.settings_auth_sessions_signOutOthersSuccess
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        R.string.settings_auth_sessions_signOutOthersFailed
                    }
                    signingOutOthers = false
                    snackbar.showSnackbar(resources.getString(message))
                }
            },
            onDismiss = { confirmOthers = false },
        )
    }
}

@Composable
private fun sessionRows(sessions: List<SessionSummary>?, onDelete: (SessionSummary) -> Unit): List<SettingsRow> {
    if (sessions == null) return listOf(SettingsRow(headline = "", loading = true))
    val unknown = stringResource(R.string.settings_auth_sessions_unknownDevice)
    val signedIn = stringResource(R.string.settings_auth_sessions_columns_signedIn)
    val thisDevice = stringResource(R.string.settings_auth_sessions_thisDevice)
    val (tagColor, tagText) = successColors()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return sessions.map { session ->
        val device: SessionDevice = sessionDevice(session.userAgent)
        SettingsRow(
            headline = device.label ?: unknown,
            supporting = mediumDate(session.createdAt)?.let { "$signedIn $it" },
            badge = if (session.current) { { SettingsBadge(thisDevice, tagColor, tagText) } } else null,
            trailing = {
                IconButton(onClick = { onDelete(session) }) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.settings_auth_sessions_signOutThisSession),
                        tint = muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
    }
}

/** The web's `success` badge: forest 100 / 900, or 900 at 30 % / 200 in the dark. */
@Composable
private fun successColors(): Pair<Color, Color> =
    if (LocalDarkTheme.current) Color(PaletteHue.Forest.shade(900)).copy(alpha = 0.3f) to Color(PaletteHue.Forest.shade(200))
    else Color(PaletteHue.Forest.shade(100)) to Color(PaletteHue.Forest.shade(900))
