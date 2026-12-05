package app.parchment.views.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.ServerStatusLabel
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SettingsValue
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.AppInfo
import app.parchment.lib.color.ThemeColor
import app.parchment.router.AppRoute
import app.parchment.views.settings.pages.label

@Composable
fun SettingsScreen(onNavigate: (AppRoute) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val colorScheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val status by container.serverStore.status.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { container.serverStore.checkStatus() }

    SettingsPage(stringResource(R.string.settings_title), onBack, large = true) {
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings_appearance),
                        leading = { ItemIcon(R.drawable.ic_palette, ThemeColor.Magenta, variant = ItemIconVariant.Solid) },
                        trailing = { Value { SettingsValue(colorScheme.label()) } },
                        onClick = { onNavigate(AppRoute.APPEARANCE) },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                rows = listOf(
                    SettingsRow(
                        headline = stringResource(R.string.server_title),
                        leading = { ItemIcon(R.drawable.ic_dns, ThemeColor.Amber, variant = ItemIconVariant.Solid) },
                        trailing = { Value { ServerStatusLabel(status) } },
                        onClick = { onNavigate(AppRoute.SERVER) },
                    ),
                ),
                footer = "${AppInfo.NAME} ${AppInfo.VERSION}",
            )
        }
    }
}

@Composable
private fun Value(content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        content()
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
    }
}

