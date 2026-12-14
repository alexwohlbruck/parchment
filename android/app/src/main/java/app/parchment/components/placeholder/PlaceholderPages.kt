package app.parchment.components.placeholder

import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.BuildConfig
import app.parchment.R
import app.parchment.components.settings.SettingsPage
import app.parchment.components.sheet.SheetHeader
import app.parchment.components.ui.ComingSoon
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route

/** A content view still to be built: its title, then "Coming soon". */
@Composable
fun SheetPlaceholder(title: String, route: Route) {
    Column {
        SheetHeader(title)
        ComingSoon(debugParams(route), Modifier.padding(horizontal = 16.dp))
    }
}

/** A Settings page still to be built. */
@Composable
fun SettingsPlaceholder(title: String, route: Route, onBack: () -> Unit) {
    SettingsPage(title, onBack) {
        item { ComingSoon(debugParams(route), Modifier.padding(horizontal = 16.dp)) }
    }
}

/** An immersive view still to be built: a floating card over the bare map, which back or close leaves. */
@Composable
fun ImmersivePlaceholder(title: String, route: Route) {
    val navigator = LocalAppNavigator.current
    Box(Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(12.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    ComingSoon(debugParams(route))
                }
                FilledTonalIconButton(onClick = navigator::back) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.general__close))
                }
            }
        }
    }
}

/** A full-screen page outside the map still to be built. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagePlaceholder(title: String, route: Route) {
    val navigator = LocalAppNavigator.current
    PageScaffold(
        topBar = {
            PageTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = navigator::home) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.general__close))
                    }
                },
            )
        },
    ) { padding ->
        ComingSoon(debugParams(route), Modifier.padding(padding).padding(16.dp))
    }
}

/** A debug build's look at the params a view will be built from, e.g. `type=node, id=1`. */
fun debugParams(route: Route): String? =
    if (BuildConfig.DEBUG) route.toString().substringAfter('(', "").removeSuffix(")").ifEmpty { null } else null
