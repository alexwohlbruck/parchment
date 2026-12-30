package app.parchment.views.auth

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.onboarding.ParchmentTile
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.openExternally
import app.parchment.lib.i18n.t
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.auth.AuthorizationRequest
import app.parchment.services.auth.OAuthService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** `OAuthConsent.vue`: what a third-party app may do with the account, chosen scope by scope. */
@Composable
fun OAuthConsent(route: Route.OAuthConsent) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val me by container.authStore.me.collectAsStateWithLifecycle()
    val service = remember { OAuthService(container.api) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var request by remember { mutableStateOf<AuthorizationRequest?>(null) }
    var failed by remember { mutableStateOf(false) }
    var scopes by remember { mutableStateOf(emptyList<String>()) }
    var approving by remember { mutableStateOf(false) }
    val failedText = t("oauthConsent.failed")

    LaunchedEffect(route.query) {
        try {
            request = service.describe(route.query).also { scopes = it.scopes }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
            val loaded = request
            when {
                failed -> EmptyState(t("oauthConsent.invalidTitle"), t("oauthConsent.invalidDescription"), Modifier.padding(top = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp))
                }
                loaded == null -> CircularProgressIndicator(Modifier.padding(top = 96.dp))
                else -> Column(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ParchmentTile(64.dp)
                        Text(
                            t("oauthConsent.title", mapOf("name" to loaded.client.name)),
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                        )
                        loaded.client.verifiedHost?.let { host ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, modifier = Modifier.size(16.dp))
                                Text(t("oauthConsent.verifiedHost", mapOf("host" to host)), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        me?.email?.let {
                            Text(t("oauthConsent.signedInAs", mapOf("email" to it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            t("oauthConsent.canDo"),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                        )
                        loaded.scopes.forEach { id ->
                            val on = id in scopes
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(on, role = Role.Checkbox) { scopes = OAuthService.toggle(id, it, scopes, loaded.scopes) }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Checkbox(on, onCheckedChange = null)
                                Column {
                                    Text(t("settings.auth.scopes.$id.title"), style = MaterialTheme.typography.bodyLarge)
                                    Text(t("settings.auth.scopes.$id.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    openExternally(context, loaded.denyUrl)
                                    navigator.replace(Route.Map)
                                },
                                enabled = !approving,
                                modifier = Modifier.weight(1f),
                            ) { Text(t("oauthConsent.cancel")) }
                            Button(
                                onClick = {
                                    approving = true
                                    scope.launch {
                                        try {
                                            openExternally(context, service.approve(route.query, scopes))
                                            navigator.replace(Route.Map)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            approving = false
                                            snackbar.showSnackbar(failedText)
                                        }
                                    }
                                },
                                enabled = scopes.isNotEmpty() && !approving,
                                modifier = Modifier.weight(1f),
                            ) { Text(t("oauthConsent.allow")) }
                        }
                        Text(
                            t("oauthConsent.returnsTo", mapOf("host" to loaded.client.redirectHost)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
