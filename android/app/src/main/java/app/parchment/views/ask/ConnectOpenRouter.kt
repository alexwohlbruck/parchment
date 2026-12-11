package app.parchment.views.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.t
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.ask.OpenRouterConnectService
import kotlinx.coroutines.CancellationException

/**
 * `ConnectOpenRouter.vue`. Opened from a locked state it sends the user to OpenRouter's sign-in in a Custom Tab and
 * returns; the App Link back carries the code, which this view trades for the user's key before returning to the question.
 * Closing the tab leaves the locked state as it was.
 */
@Composable
fun ConnectOpenRouter(route: Route.ConnectOpenRouter) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    var failed by rememberSaveable(route) { mutableStateOf(false) }

    LaunchedEffect(route) {
        val connect = container.openRouterConnect
        if (route.code == null && route.state == null) {
            if (!connect.isOffered(container.serverStore.selected.value)) return@LaunchedEffect run { failed = true }
            val returnTo = navigator.backStack.dropLast(1).lastOrNull { it is Route.Ask } ?: Route.Ask()
            navigator.back()
            openInAppBrowser(context, connect.start(returnTo))
            return@LaunchedEffect
        }
        try {
            navigator.replace(connect.complete(route.code, route.state))
        } catch (e: CancellationException) {
            throw e
        } catch (_: OpenRouterConnectService.Failure) {
            failed = true
        }
    }

    Column(Modifier.fillMaxSize()) {
        SheetHeader(t("ask.connect.action"))
        Box(Modifier.fillMaxSize().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) {
            if (failed) {
                EmptyState(t("ask.connect.failed"), null, action = t("ask.locked.addKey") to { navigator.replace(Route.Integrations(focus = "openrouter")) }) {
                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp))
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text(t("ask.connect.connecting"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
