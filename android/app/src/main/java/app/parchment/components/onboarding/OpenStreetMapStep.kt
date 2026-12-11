package app.parchment.components.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.t
import app.parchment.lib.onboarding.OnboardingAction
import app.parchment.lib.onboarding.OsmCallback
import app.parchment.stores.integrations.IntegrationsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** `OpenStreetMapStep.vue`: sign in to contribute, or skip. Connecting moves on by itself. */
@Composable
fun OpenStreetMapStep(snackbar: SnackbarHostState) {
    val container = LocalAppContainer.current
    val service = container.osmConnect
    val store = container.onboardingStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val callback by service.callbacks.collectAsStateWithLifecycle()
    val steps by store.steps.collectAsStateWithLifecycle()
    val current by store.current.collectAsStateWithLifecycle()
    val connectedName = IntegrationsStore.osmDisplayName(records)
    var connecting by remember { mutableStateOf(false) }
    val authError = t("settings.integrations.osm.authError")

    LaunchedEffect(server) { service.refresh(server) }
    LaunchedEffect(callback) {
        val result = callback ?: return@LaunchedEffect
        service.callbacks.value = null
        connecting = false
        when (result) {
            OsmCallback.Connected -> {
                service.refresh(server)
                store.advance()
            }
            is OsmCallback.Failed -> snackbar.showSnackbar(result.message ?: authError)
        }
    }

    OnboardingPage(actions = {
        if (connectedName == null && service.isOffered(server)) {
            OnboardingContinue()
            Button(
                enabled = !connecting,
                onClick = {
                    connecting = true
                    scope.launch {
                        try {
                            service.authorizeUrl(server)?.let { openInAppBrowser(context, it) } ?: snackbar.showSnackbar(authError)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            snackbar.showSnackbar(authError)
                        }
                        connecting = false
                    }
                },
            ) {
                if (connecting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else {
                    Text(t("onboarding.openstreetmap.connect"))
                    Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize))
                }
            }
        } else {
            OnboardingContinue(action = if (current == steps.last()) OnboardingAction.Finish else OnboardingAction.Next)
        }
    }) {
        OnboardingHeader(t("onboarding.openstreetmap.title"), t("onboarding.openstreetmap.description"), R.drawable.ic_map)
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Benefit(t("onboarding.openstreetmap.notesTitle"), R.drawable.ic_add_location_alt)
            Benefit(t("onboarding.openstreetmap.editsTitle"), R.drawable.ic_edit)
        }
        if (connectedName != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(t("onboarding.openstreetmap.connected"), style = MaterialTheme.typography.titleSmall)
                        if (connectedName.isNotEmpty()) Text(connectedName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Benefit(title: String, icon: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}
