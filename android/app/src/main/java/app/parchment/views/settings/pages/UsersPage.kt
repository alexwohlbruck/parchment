package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ComingSoon
import app.parchment.router.Route

/** Users, with the roles and permissions pages the web lists as this page's sections. */
@Composable
fun UsersPage(onNavigate: (Route) -> Unit, onBack: () -> Unit) {
    SettingsPage(stringResource(R.string.settings__users__title), onBack) {
        item { ComingSoon(details = null, Modifier.padding(horizontal = 16.dp)) }
        item {
            SettingsSection(
                listOf(
                    SettingsRow(stringResource(R.string.settings__roles__title), trailing = { SettingsChevron() }, onClick = { onNavigate(Route.Roles) }),
                    SettingsRow(stringResource(R.string.settings__permissions__title), trailing = { SettingsChevron() }, onClick = { onNavigate(Route.Permissions) }),
                ),
            )
        }
    }
}
