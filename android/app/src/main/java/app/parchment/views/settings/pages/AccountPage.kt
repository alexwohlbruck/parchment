package app.parchment.views.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.SignOutDialog
import app.parchment.components.identity.IdentitySettings
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.Avatar
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.color.ThemeColor
import app.parchment.router.Route

@Composable
fun AccountPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    val me by LocalAppContainer.current.authStore.me.collectAsStateWithLifecycle()
    var confirmSignOut by remember { mutableStateOf(false) }

    var recoveryWords by remember { mutableStateOf<RecoveryWordsMode?>(null) }

    SettingsPage(stringResource(R.string.account_title), onBack) {
        item {
            SettingsSection(
                listOf(
                    SettingsRow(
                        headline = me?.name.orEmpty(),
                        supporting = me?.email,
                        leading = { Avatar(me?.picture, me?.initials) },
                        loading = me == null,
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.passkeys_title),
                        leading = { ItemIcon(painterResource(R.drawable.ic_passkey), color = ThemeColor.Cobalt, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
                        trailing = { SettingsChevron() },
                        onClick = { onNavigate(Route.Passkeys) },
                    ),
                    SettingsRow(
                        headline = stringResource(R.string.sign_out),
                        onClick = { confirmSignOut = true },
                        destructive = true,
                    ),
                ),
            )
        }
        item { IdentitySettings { recoveryWords = it } }
    }

    if (confirmSignOut) SignOutDialog { confirmSignOut = false }
    recoveryWords?.let { mode -> RecoveryWordsDialog(mode) { recoveryWords = null } }
}
