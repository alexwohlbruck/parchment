package app.parchment.views.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.SignOutDialog
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SettingsValue
import app.parchment.components.ui.Avatar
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
    val me by container.authStore.me.collectAsStateWithLifecycle()
    var confirmSignOut by remember { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.settings_title), onBack, large = true) {
        item {
            SettingsSection(
                title = stringResource(R.string.account_title),
                rows = listOf(
                    SettingsRow(
                        headline = me?.name.orEmpty(),
                        supporting = me?.email,
                        leading = { Avatar(me?.picture, me?.initials) },
                        loading = me == null,
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.passkeys_title),
                        leading = { ItemIcon(R.drawable.ic_passkey, ThemeColor.Cobalt, variant = ItemIconVariant.Solid) },
                        trailing = { Value() },
                        onClick = { onNavigate(AppRoute.PASSKEYS) },
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.sign_out),
                        onClick = { confirmSignOut = true },
                        destructive = true,
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                rows = listOf(
                    SettingsRow(
                        headline = stringResource(R.string.settings_appearance),
                        leading = { ItemIcon(R.drawable.ic_palette, ThemeColor.Magenta, variant = ItemIconVariant.Solid) },
                        trailing = { Value { SettingsValue(colorScheme.label()) } },
                        onClick = { onNavigate(AppRoute.APPEARANCE) },
                    ),
                ),
                footer = "${AppInfo.NAME} ${AppInfo.VERSION}",
            )
        }
    }

    if (confirmSignOut) SignOutDialog { confirmSignOut = false }
}

@Composable
private fun Value(content: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        content()
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
    }
}
