package app.parchment.views.settings

import androidx.compose.runtime.getValue
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.BuildConfig
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsRowStyle
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.AppInfo
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.i18n.stringId
import app.parchment.lib.i18n.t
import app.parchment.lib.identity.PermissionRule
import app.parchment.lib.router.RoutePath
import app.parchment.lib.settings.SettingsIndex
import app.parchment.lib.settings.SettingsSearchEntry
import app.parchment.router.LocalLaunchOptions
import app.parchment.router.Route
import app.parchment.types.PermissionId

/** A page in the Settings tree, from the web's `lib/settings/settings-index.ts`. */
private class SettingsEntry(
    val pageId: String,
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    val color: ThemeColor,
    val route: Route,
    val admin: Boolean = false,
    val permissions: PermissionRule? = null,
)

private val settingsPages = listOfNotNull(
    SettingsEntry("account", R.string.settings__account__title, R.drawable.ic_person, ThemeColor.Indigo, Route.Account()),
    SettingsEntry("behavior", R.string.settings__behavior__title, R.drawable.ic_settings, ThemeColor.Parchment, Route.Behavior()),
    SettingsEntry("navigation", R.string.settings__navigation__title, R.drawable.ic_route, ThemeColor.Teal, Route.NavigationSettings()),
    SettingsEntry("ask", R.string.settings__ask__title, R.drawable.ic_contact_support, ThemeColor.Violet, Route.AskSettings()),
    SettingsEntry("connections", R.string.settings__connections__title, R.drawable.ic_cable, ThemeColor.Cobalt, Route.Connections()),
    SettingsEntry("appearance", R.string.settings__appearance__title, R.drawable.ic_palette, ThemeColor.Magenta, Route.Appearance()),
    SettingsEntry(
        "integrations", R.string.settings__integrations__title, R.drawable.ic_widgets, ThemeColor.Amber, Route.Integrations(),
        permissions = PermissionRule(all = listOf(PermissionId.INTEGRATIONS_READ_USER)),
    ),
    SettingsEntry(
        "system-integrations", R.string.settings__system_integrations__title, R.drawable.ic_dns, ThemeColor.Amber, Route.SystemIntegrations, admin = true,
        permissions = PermissionRule(any = listOf(PermissionId.INTEGRATIONS_READ_SYSTEM, PermissionId.INTEGRATIONS_WRITE_SYSTEM)),
    ),
    SettingsEntry(
        "users", R.string.settings__users__title, R.drawable.ic_contacts, ThemeColor.Sky, Route.Users, admin = true,
        permissions = PermissionRule(any = listOf(PermissionId.USERS_READ, PermissionId.ROLES_READ, PermissionId.PERMISSIONS_READ)),
    ),
    SettingsEntry(
        "reports", R.string.settings__reports__title, R.drawable.ic_flag, ThemeColor.Coral, Route.Reports, admin = true,
        permissions = PermissionRule(all = listOf(PermissionId.MODERATION_MANAGE)),
    ),
    if (BuildConfig.LAUNCH_OPTIONS) SettingsEntry("developer", R.string.settings__developer__title, R.drawable.ic_code, ThemeColor.Iris, Route.Developer, admin = true) else null,
)

/** The Settings root: search, then the pages the user may open, with admin pages under their own heading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onNavigate: (Route) -> Unit, onClose: () -> Unit) {
    val container = LocalAppContainer.current
    val focus = LocalFocusManager.current
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val query = rememberTextFieldState(LocalLaunchOptions.current.settingsSearch.orEmpty())
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    val translate = remember(resources, configuration) { { key: String -> resources.stringId(key)?.let { resources.t(it) } } }
    val entries = remember(granted, translate) { SettingsIndex.searchEntries(container.settingsIndex, granted, translate) }
    val searching = query.text.isNotBlank()
    val results = remember(entries, query.text) { SettingsIndex.search(entries, query.text.toString()) }

    SettingsPage(stringResource(R.string.settings__title), onClose, large = true) {
        item { SettingsSearchField(query) }
        if (searching) {
            item {
                if (results.isEmpty()) {
                    Text(
                        stringResource(R.string.settings__search__noResults),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                } else {
                    SettingsSection(
                        results.map { result ->
                            resultRow(result) {
                                focus.clearFocus()
                                query.clearText()
                                onNavigate(RoutePath.parse("/settings/${result.pageId}#${result.sectionId}"))
                            }
                        },
                    )
                }
            }
        } else {
            pageList(granted, translate, onNavigate)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSearchField(query: TextFieldState) {
    val state = rememberSearchBarState()
    SearchBar(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        inputField = {
            SearchBarDefaults.InputField(
                textFieldState = query,
                searchBarState = state,
                onSearch = {},
                placeholder = { Text(stringResource(R.string.settings__search__placeholder)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (query.text.isNotEmpty()) {
                    {
                        IconButton(onClick = { query.clearText() }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.settings__search__clear))
                        }
                    }
                } else null,
            )
        },
    )
}

private fun androidx.compose.foundation.lazy.LazyListScope.pageList(
    granted: Set<String>,
    translate: (String) -> String?,
    onNavigate: (Route) -> Unit,
) {
    val (admin, personal) = settingsPages.filter { it.permissions?.allows(granted) ?: true }.partition { it.admin }
    val footer = "${AppInfo.NAME} ${AppInfo.VERSION}"
    item {
        SettingsSection(
            rows = pageRows(personal, translate, onNavigate),
            title = if (admin.isEmpty()) null else stringResource(R.string.settings__groups__personal),
            footer = if (admin.isEmpty()) footer else null,
        )
    }
    if (admin.isNotEmpty()) item {
        SettingsSection(pageRows(admin, translate, onNavigate), title = stringResource(R.string.settings__groups__admin), footer = footer)
    }
}

@Composable
private fun pageRows(entries: List<SettingsEntry>, translate: (String) -> String?, onNavigate: (Route) -> Unit): List<SettingsRow> {
    val index = LocalAppContainer.current.settingsIndex
    return entries.map { entry ->
        SettingsRow(
            headline = stringResource(entry.title),
            supporting = index.find { it.pageId == entry.pageId }?.let { SettingsIndex.subtitleFor(it, translate) }?.ifEmpty { null },
            leading = { ItemIcon(painterResource(entry.icon), color = entry.color, size = ItemIconSize.Md, variant = ItemIconVariant.Ghost, shape = ItemIconShape.Circle) },
            trailing = { SettingsChevron() },
            onClick = { onNavigate(entry.route) },
            style = SettingsRowStyle.Root,
        )
    }
}

private fun resultRow(result: SettingsSearchEntry, onClick: () -> Unit) = SettingsRow(
    headline = result.title,
    supporting = result.subtitle,
    onClick = onClick,
    style = SettingsRowStyle.Result,
)
