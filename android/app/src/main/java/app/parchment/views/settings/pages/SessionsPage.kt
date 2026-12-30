package app.parchment.views.settings.pages

import app.parchment.components.ui.networkErrorMessage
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.time.mediumDate
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ConfirmDialog
import app.parchment.lib.identity.SessionDevice
import app.parchment.lib.identity.sessionDevice
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.SettingsPreview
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
                val result = snackbar.showSnackbar(resources.getString(R.string.auth__server__status__unreachable), resources.getString(R.string.general__retry))
                if (result == SnackbarResult.ActionPerformed) load()
            }
        }
    }

    LaunchedEffect(Unit) {
        load()
        if (preview == SettingsPreview.SessionsConfirm) deleting = sessions?.firstOrNull { !it.current }
    }

    SettingsPage(
        title = stringResource(R.string.settings__account__sessions__title),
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
                        headline = stringResource(R.string.settings__auth__sessions__signOutOtherDevices),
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
        val browser = device.client ?: stringResource(R.string.settings__auth__sessions__thisBrowser)
        val os = device.os ?: stringResource(R.string.settings__auth__sessions__thisDeviceFallback)
        ConfirmDialog(
            title = if (session.current) stringResource(R.string.settings__auth__sessions__deleteCurrentTitle)
            else t(R.string.settings__auth__sessions__deleteOtherTitle, mapOf("browser" to browser, "osName" to os)),
            text = if (session.current) stringResource(R.string.settings__auth__sessions__deleteCurrentDescription)
            else t(R.string.settings__auth__sessions__deleteOtherDescription, mapOf("browser" to browser, "osName" to os)),
            confirmLabel = stringResource(R.string.settings__auth__sessions__signOutAction),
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
                        snackbar.showSnackbar(networkErrorMessage(resources))
                    }
                }
            },
            onDismiss = { deleting = null },
        )
    }

    if (confirmOthers) {
        ConfirmDialog(
            title = stringResource(R.string.settings__auth__sessions__signOutOthersTitle),
            text = stringResource(R.string.settings__auth__sessions__signOutOthersDescription),
            confirmLabel = stringResource(R.string.settings__auth__sessions__signOutAction),
            destructive = true,
            onConfirm = {
                signingOutOthers = true
                scope.launch {
                    val message = try {
                        service.signOutOtherDevices(container.deviceIdStore.deviceId())
                        load()
                        R.string.settings__auth__sessions__signOutOthersSuccess
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        R.string.settings__auth__sessions__signOutOthersFailed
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
    val unknown = stringResource(R.string.settings__auth__sessions__unknownDevice)
    val signedIn = stringResource(R.string.settings__auth__sessions__columns__signedIn)
    val thisDevice = stringResource(R.string.settings__auth__sessions__thisDevice)
    val canReadPrivate = stringResource(R.string.settings__auth__sessions__canReadPrivate)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return sessions.map { session ->
        val device: SessionDevice = sessionDevice(session.userAgent)
        SettingsRow(
            headline = device.label ?: unknown,
            supporting = listOfNotNull(
                thisDevice.takeIf { session.current }, mediumDate(session.createdAt)?.let { "$signedIn $it" },
                canReadPrivate.takeIf { session.keyScope == "watch-read" },
            ).joinToString(" · "),
            trailing = {
                IconButton(onClick = { onDelete(session) }) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.settings__auth__sessions__signOutThisSession),
                        tint = muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
    }
}

