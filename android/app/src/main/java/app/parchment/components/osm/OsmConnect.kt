package app.parchment.components.osm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import app.parchment.services.osm.OsmAccountService
import kotlinx.coroutines.launch

/** Whether the user's OpenStreetMap account is connected, recomposing when the configured integrations change. */
@Composable
fun rememberOsmConnected(): Boolean {
    val container = LocalAppContainer.current
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    return container.osmAccount.isConnected(records)
}

/**
 * `ConnectPrompt.vue`, connecting in place: OpenStreetMap's sign-in in a Custom Tab; the App Link back finishes it in
 * `AppContainer.completeOsmConnect`, and the view asking re-renders connected.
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

/** The Connect account button: asks the server for OpenStreetMap's sign-in page and opens it. */
@Composable
fun OsmConnectButton(prominent: Boolean, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val translate = rememberTranslate()
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    val connect: () -> Unit = {
        opening = true
        scope.launch {
            try {
                openInAppBrowser(context, container.osmAccount.authorizationUrl())
            } catch (e: OsmAccountService.Failure) {
                container.historyStore.error(translate("settings.integrations.osm.authError"))
            } catch (e: java.io.IOException) {
                container.historyStore.error(translate("settings.integrations.osm.authError"))
            } finally {
                opening = false
            }
        }
    }
    val label: @Composable () -> Unit = {
        if (opening) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(t("quickEdit.connectAction"))
    }
    if (prominent) Button(connect, modifier, enabled = !opening) { label() } else OutlinedButton(connect, modifier, enabled = !opening) { label() }
}
