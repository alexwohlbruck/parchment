package app.parchment.components.shell.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.dashboard.rememberAskOffered
import app.parchment.lib.layout.RailDestination
import app.parchment.lib.layout.railDestinationOf
import app.parchment.router.LibraryKind
import app.parchment.router.Route

private class RailItem(val destination: RailDestination, @StringRes val label: Int, @DrawableRes val icon: Int, val route: Route?)

private val railItems = listOf(
    RailItem(RailDestination.Search, R.string.palette__commands__search__name, R.drawable.ic_search, null),
    RailItem(RailDestination.Directions, R.string.directions__title, R.drawable.ic_navigation, Route.Directions()),
    RailItem(RailDestination.Ask, R.string.ask__title, R.drawable.ic_contact_support, Route.Ask()),
    RailItem(RailDestination.Library, R.string.library__title, R.drawable.ic_folder, Route.Library(LibraryKind.Collections)),
    RailItem(RailDestination.Lookout, R.string.palette__commands__goto__pages__lookout, R.drawable.ic_radar, Route.Lookout),
    RailItem(RailDestination.Timeline, R.string.timeline__title, R.drawable.ic_history, Route.Timeline()),
    RailItem(RailDestination.OfflineMaps, R.string.offlineMaps__title, R.drawable.ic_cloud_download, Route.OfflineMaps),
)

private val settingsItem = RailItem(RailDestination.Settings, R.string.settings__title, R.drawable.ic_settings, Route.Settings)

/** The web's `DesktopNavigation` as a Material rail on expanded windows: the account at the top, Settings at the foot. */
@Composable
fun AppNavigationRail(current: Route, onNavigate: (Route) -> Unit, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val askOffered = rememberAskOffered()
    val selected = railDestinationOf(current.name)
    NavigationRail(
        modifier = modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surface,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
        header = { AccountDropdown(48.dp, { onNavigate(Route.Settings) }, Modifier.padding(vertical = 8.dp)) },
    ) {
        railItems.filter { it.destination != RailDestination.Ask || askOffered }.forEach { item ->
            RailEntry(item, selected == item.destination) {
                if (item.route != null) onNavigate(item.route)
                else {
                    onNavigate(Route.Map)
                    container.searchRequested.value = true
                }
            }
        }
        Spacer(Modifier.weight(1f))
        RailEntry(settingsItem, selected == RailDestination.Settings) { onNavigate(Route.Settings) }
    }
}

@Composable
private fun RailEntry(item: RailItem, selected: Boolean, onClick: () -> Unit) {
    val label = stringResource(item.label)
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(painterResource(item.icon), contentDescription = null) },
        label = { Text(label, maxLines = 1) },
    )
}
