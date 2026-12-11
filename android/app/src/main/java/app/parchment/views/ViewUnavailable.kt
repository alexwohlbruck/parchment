package app.parchment.views

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.EmptyState
import app.parchment.lib.router.RoutePath
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.connectivity.ConnectivityStatus

/** `ViewUnavailable.vue`: a view that couldn't open. Offline it says so with Retry; coming back online opens it. */
@Composable
fun ViewUnavailable(route: Route.Offline) {
    val navigator = LocalAppNavigator.current
    val status by LocalAppContainer.current.connectivityStore.status.collectAsStateWithLifecycle()
    val offline = status != ConnectivityStatus.Online
    var wasOffline by remember { mutableStateOf(offline) }
    val open = { navigator.replace(RoutePath.parse(viewUnavailableTarget(route.from))) }

    LaunchedEffect(offline) {
        if (wasOffline && !offline) open()
        wasOffline = offline
    }

    Box(Modifier.fillMaxSize().padding(top = 48.dp), contentAlignment = Alignment.TopCenter) {
        EmptyState(
            title = stringResource(if (offline) R.string.offline__emptyState__title else R.string.offline__viewUnavailable__title),
            description = stringResource(if (offline) R.string.offline__emptyState__description else R.string.offline__viewUnavailable__description),
            action = if (offline) stringResource(R.string.offline__retry) to open else null,
        ) {
            Icon(painterResource(if (offline) R.drawable.ic_wifi_off else R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp))
        }
    }
}

/** Where Retry goes: the `from` path, only when it's a path in the app. */
fun viewUnavailableTarget(from: String?): String =
    from?.takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/"
