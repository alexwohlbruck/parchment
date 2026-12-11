package app.parchment.components.shell.nav

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.components.dashboard.rememberTileStatuses
import app.parchment.components.identity.RecoveryWordsHint
import app.parchment.components.recents.RecentItemIcon
import app.parchment.components.recents.rememberOpenRecent
import app.parchment.components.recents.rememberRecentItems
import app.parchment.components.recents.title
import app.parchment.components.sync.SyncStatusChip
import app.parchment.components.ui.Avatar
import app.parchment.lib.layout.SidebarDestination
import app.parchment.lib.layout.sidebarDestination
import app.parchment.lib.layout.sidebarRoute
import app.parchment.lib.text.capitalize
import app.parchment.router.Route

private const val RECENTS_LIMIT = 30

private data class NavItem(val destination: SidebarDestination, val label: String, @DrawableRes val icon: Int)

/**
 * The web's `DesktopNavigation` in Material: a permanent navigation drawer with the destinations, recents, Settings and
 * the account, which the menu button collapses to a navigation rail of the same destinations, as Gmail does.
 */
@Composable
fun DesktopNavigation(
    expanded: Boolean,
    content: List<Route>,
    accountMenuOpen: Boolean,
    onToggle: () -> Unit,
    onSearch: () -> Unit,
    onDashboard: () -> Unit,
    onNavigate: (Route) -> Unit,
) {
    val selected = sidebarDestination(content)
    val askRoute = rememberTileStatuses().askRoute
    val items = navItems(rememberAskOffered())
    val open: (SidebarDestination) -> Unit = { destination ->
        when (destination) {
            SidebarDestination.Search -> onSearch()
            SidebarDestination.Dashboard -> onDashboard()
            else -> sidebarRoute(destination, askRoute)?.let(onNavigate)
        }
    }
    val me by LocalAppContainer.current.authStore.me.collectAsStateWithLifecycle()
    val toggleLabel = stringResource(R.string.navigation__toggle)
    val settings = stringResource(R.string.settings__title)
    val account = me?.name ?: stringResource(R.string.settings__account__title)
    val openSettings: () -> Unit = { open(SidebarDestination.Settings) }

    if (!expanded) {
        NavigationRail(
            header = {
                IconButton(onClick = onToggle) { Icon(painterResource(R.drawable.ic_menu), contentDescription = toggleLabel) }
                SyncStatusChip()
                RecoveryWordsHint()
            },
            windowInsets = WindowInsets.safeDrawing,
        ) {
            // A short window scrolls the destinations; Settings and the account stay at the foot.
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                items.forEach { item ->
                    NavigationRailItem(
                        selected = item.destination == selected,
                        onClick = { open(item.destination) },
                        icon = { Icon(painterResource(item.icon), contentDescription = null) },
                        label = { Text(item.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            NavigationRailItem(
                selected = selected == SidebarDestination.Settings,
                onClick = openSettings,
                icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                label = { Text(settings) },
            )
            AccountDropdown(48.dp, openSettings, initiallyOpen = accountMenuOpen) { openMenu ->
                NavigationRailItem(
                    selected = false,
                    onClick = openMenu,
                    icon = { Avatar(me?.picture, me?.initials, size = 24.dp) },
                    label = { Text(stringResource(R.string.settings__account__title)) },
                )
            }
        }
        return
    }

    PermanentDrawerSheet(Modifier.width(DrawerWidth), windowInsets = WindowInsets.safeDrawing) {
        Row(
            Modifier.fillMaxWidth().padding(NavigationDrawerItemDefaults.ItemPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onToggle) { Icon(painterResource(R.drawable.ic_menu_open), contentDescription = toggleLabel) }
            Spacer(Modifier.weight(1f))
            RecoveryWordsHint()
            SyncStatusChip()
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            items.forEach { item ->
                NavigationDrawerItem(
                    label = { Text(item.label) },
                    icon = { Icon(painterResource(item.icon), contentDescription = null) },
                    selected = item.destination == selected,
                    onClick = { open(item.destination) },
                    modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                )
            }
            DrawerRecents(onNavigate)
        }
        NavigationDrawerItem(
            label = { Text(settings) },
            icon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
            selected = selected == SidebarDestination.Settings,
            onClick = openSettings,
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
        AccountDropdown(48.dp, openSettings, initiallyOpen = accountMenuOpen) { openMenu ->
            NavigationDrawerItem(
                label = { Text(account, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { Avatar(me?.picture, me?.initials, size = 24.dp) },
                selected = false,
                onClick = openMenu,
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )
        }
    }
}

@Composable
private fun navItems(askOffered: Boolean): List<NavItem> = listOfNotNull(
    NavItem(SidebarDestination.Search, stringResource(R.string.palette__commands__search__name), R.drawable.ic_search),
    NavItem(SidebarDestination.Dashboard, stringResource(R.string.dashboard__title), R.drawable.ic_space_dashboard),
    NavItem(SidebarDestination.Directions, stringResource(R.string.directions__title), R.drawable.ic_navigation),
    NavItem(SidebarDestination.Ask, stringResource(R.string.ask__title), R.drawable.ic_contact_support).takeIf { askOffered },
    NavItem(SidebarDestination.Library, capitalize(stringResource(R.string.library__title)), R.drawable.ic_library_books),
    NavItem(SidebarDestination.Lookout, stringResource(R.string.palette__commands__goto__pages__lookout), R.drawable.ic_radar),
    NavItem(SidebarDestination.Timeline, stringResource(R.string.timeline__title), R.drawable.ic_history),
    NavItem(SidebarDestination.OfflineMaps, stringResource(R.string.offlineMaps__title), R.drawable.ic_cloud_download),
)

/** Recent places and searches below the destinations, as the web's `SidebarRecents`, under a drawer section headline. */
@Composable
private fun DrawerRecents(onNavigate: (Route) -> Unit) {
    val items = rememberRecentItems().take(RECENTS_LIMIT)
    if (items.isEmpty()) return
    val openRecent = rememberOpenRecent(onNavigate)
    Text(
        stringResource(R.string.general__recents),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
    )
    items.forEach { item ->
        NavigationDrawerItem(
            label = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            icon = { RecentItemIcon(item) },
            selected = false,
            onClick = { openRecent(item) },
            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
        )
    }
}

/** Narrower than the sheet's 360 dp default, as Gmail's and Files' drawers, so the map keeps its room. */
private val DrawerWidth = 256.dp
