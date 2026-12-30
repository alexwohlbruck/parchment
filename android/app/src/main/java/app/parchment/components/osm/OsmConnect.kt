package app.parchment.components.osm

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.t
import app.parchment.lib.onboarding.OsmCallback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Whether the user's OpenStreetMap account is connected, recomposing when the configured integrations change. */
@Composable
fun rememberOsmConnected(): Boolean {
    val container = LocalAppContainer.current
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    return container.osmAccount.isConnected(records)
}

/**
 * `ConnectPrompt.vue`, connecting in place through [OsmConnectButton]; the view asking re-renders connected.
 */
@Composable
fun OsmConnectPrompt(modifier: Modifier = Modifier) {
    val account = LocalAppContainer.current.osmAccount
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(
            title = t("quickEdit.connectTitle"),
            description = t(if (account.isConnectOffered) "quickEdit.connectHereDescription" else "quickEdit.connectDescription"),
        ) { Icon(painterResource(R.drawable.ic_link), contentDescription = null, modifier = Modifier.size(32.dp)) }
        if (account.isConnectOffered) OsmConnectButton(prominent = true)
    }
}

/**
 * The Connect account button: opens OpenStreetMap's sign-in from the shared `OsmConnectService`, then finishes when the
 * `/oauth/osm.html` App Link comes back to the view showing it.
 */
@Composable
fun OsmConnectButton(prominent: Boolean, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val service = container.osmConnect
    val context = LocalContext.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val callback by service.callbacks.collectAsStateWithLifecycle()
    var opening by remember { mutableStateOf(false) }
    val authError = translate("settings.integrations.osm.authError")
    LaunchedEffect(callback) {
        val result = callback ?: return@LaunchedEffect
        service.callbacks.value = null
        when (result) {
            OsmCallback.Connected -> {
                service.refresh(server)
                container.notesStore.clear()
                container.historyStore.show(translate("settings.integrations.osm.connected"))
            }
            is OsmCallback.Failed -> container.historyStore.error(result.message ?: authError)
        }
    }
    val connect: () -> Unit = {
        opening = true
        scope.launch {
            try {
                service.authorizeUrl(server)?.let { openInAppBrowser(context, it) } ?: container.historyStore.error(authError)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                container.historyStore.error(authError)
            } finally {
                opening = false
            }
        }
    }
    val label: @Composable () -> Unit = {
        if (opening) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(t("quickEdit.connectAction"))
    }
    if (prominent) Button(connect, modifier, enabled = !opening) { label() } else FilledTonalButton(connect, modifier, enabled = !opening) { label() }
}
