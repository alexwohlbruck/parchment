package app.parchment.views.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.BuildConfig
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsChevron
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.AppInfo
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.identity.PermissionRule
import app.parchment.router.Route
import app.parchment.types.PermissionId

/** A page in the Settings tree, from the web's `lib/settings/settings-index.ts`. */
private class SettingsEntry(
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
    val color: ThemeColor,
    val route: Route,
    /** The page's first sections, which its row lists as a subtitle like the web's `subtitleFor`. */
    val sections: List<Int> = emptyList(),
    val admin: Boolean = false,
    val permissions: PermissionRule? = null,
)

private val settingsPages = listOfNotNull(
    SettingsEntry(R.string.account_title, R.drawable.ic_person, ThemeColor.Indigo, Route.Account,
        sections = listOf(R.string.settings_section_user, R.string.settings_section_identity, R.string.settings_section_encryption_keys),
    ),
    SettingsEntry(R.string.settings_behavior, R.drawable.ic_settings, ThemeColor.Parchment, Route.Behavior,
        sections = listOf(R.string.settings_section_language, R.string.settings_section_map_behavior, R.string.settings_section_location),
    ),
    SettingsEntry(R.string.settings_navigation, R.drawable.ic_route, ThemeColor.Teal, Route.NavigationSettings(),
        sections = listOf(R.string.settings_section_modes, R.string.settings_section_trip_order, R.string.settings_section_routing),
    ),
    SettingsEntry(R.string.settings_ask, R.drawable.ic_contact_support, ThemeColor.Violet, Route.AskSettings,
        sections = listOf(R.string.settings_ask, R.string.settings_section_ask_data, R.string.settings_section_ask_history),
    ),
    SettingsEntry(R.string.settings_connections, R.drawable.ic_cable, ThemeColor.Cobalt, Route.Connections,
        sections = listOf(R.string.settings_section_assistants, R.string.settings_section_api_keys, R.string.settings_section_developers),
    ),
    SettingsEntry(R.string.settings_appearance, R.drawable.ic_palette, ThemeColor.Magenta, Route.Appearance,
        sections = listOf(R.string.settings_section_app_theme, R.string.settings_section_map_configuration, R.string.settings_section_map_controls),
    ),
    SettingsEntry(
        R.string.settings_integrations, R.drawable.ic_widgets, ThemeColor.Amber, Route.Integrations,
        permissions = PermissionRule(all = listOf(PermissionId.INTEGRATIONS_READ_USER)),
    ),
    SettingsEntry(
        R.string.settings_system_integrations, R.drawable.ic_dns, ThemeColor.Amber, Route.SystemIntegrations, admin = true,
        permissions = PermissionRule(any = listOf(PermissionId.INTEGRATIONS_READ_SYSTEM, PermissionId.INTEGRATIONS_WRITE_SYSTEM)),
    ),
    SettingsEntry(
        R.string.settings_users, R.drawable.ic_contacts, ThemeColor.Sky, Route.Users, admin = true,
        sections = listOf(R.string.settings_section_users, R.string.settings_roles, R.string.settings_permissions),
        permissions = PermissionRule(any = listOf(PermissionId.USERS_READ, PermissionId.ROLES_READ, PermissionId.PERMISSIONS_READ)),
    ),
    if (BuildConfig.DEBUG) SettingsEntry(R.string.settings_developer, R.drawable.ic_code, ThemeColor.Iris, Route.Developer, admin = true,
        sections = listOf(R.string.settings_section_gpx_simulator, R.string.settings_section_impersonation, R.string.settings_section_building_lighting),
    ) else null,
)

/** The Settings root: the pages the user may open, with admin pages under their own heading. */
@Composable
fun SettingsScreen(onNavigate: (Route) -> Unit, onClose: () -> Unit) {
    val container = LocalAppContainer.current
    val granted by container.authStore.permissions.collectAsStateWithLifecycle()
    val (admin, personal) = settingsPages.filter { it.permissions?.allows(granted) ?: true }.partition { it.admin }
    val footer = "${AppInfo.NAME} ${AppInfo.VERSION}"

    @Composable
    fun rows(entries: List<SettingsEntry>) = entries.map { entry ->
        SettingsRow(
            headline = stringResource(entry.title),
            supporting = entry.sections.map { stringResource(it) }.joinToString(" · ").ifEmpty { null },
            leading = { ItemIcon(painterResource(entry.icon), color = entry.color, size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
            trailing = { SettingsChevron() },
            onClick = { onNavigate(entry.route) },
        )
    }

    val personalRows = rows(personal)
    val adminRows = rows(admin)
    SettingsPage(stringResource(R.string.settings_title), onClose, large = true) {
        item {
            SettingsSection(
                rows = personalRows,
                title = if (admin.isEmpty()) null else stringResource(R.string.settings_group_personal),
                footer = if (admin.isEmpty()) footer else null,
            )
        }
        if (admin.isNotEmpty()) item {
            SettingsSection(adminRows, title = stringResource(R.string.settings_group_admin), footer = footer)
        }
    }
}
