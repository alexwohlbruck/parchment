package app.parchment.components.shell.nav

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.dashboard.DashboardHome
import app.parchment.components.search.SearchSession
import app.parchment.components.search.SearchSuggestionList
import app.parchment.components.search.rememberSearchRoutes
import app.parchment.components.search.rememberSearchSuggestions
import app.parchment.router.Route
import kotlinx.coroutines.launch

/**
 * The list pane's root: Material's docked search bar, its suggestions dropping below it, over the dashboard as the
 * web's desktop shows it (library and recents; the navigation drawer holds the rest).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesktopDashboard(search: SearchSession, onNavigate: (Route) -> Unit, scrollState: ScrollState) {
    val focusManager = LocalFocusManager.current
    val routes = rememberSearchRoutes()
    val scope = rememberCoroutineScope()
    val open = { route: Route ->
        focusManager.clearFocus()
        search.end()
        onNavigate(route)
    }
    val setActive = { active: Boolean ->
        if (active) search.active = true else {
            focusManager.clearFocus()
            search.end()
        }
    }
    LaunchedEffect(search) { snapshotFlow { search.query.text.isNotEmpty() }.collect { if (it) search.active = true } }
    Column {
        DockedSearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    state = search.query,
                    onSearch = { text -> if (text.isNotBlank()) open(routes.query(text)) },
                    expanded = search.active,
                    onExpandedChange = { if (!it || !search.focusQuietly) setActive(it) },
                    modifier = Modifier
                        .focusRequester(search.focus)
                        .onFocusChanged {
                            search.hasFocus = it.isFocused
                            if (it.isFocused) search.focusQuietly = false
                        },
                    placeholder = { Text(stringResource(R.string.palette__placeholder__default)) },
                    leadingIcon = {
                        if (search.active) {
                            IconButton(onClick = { setActive(false) }) {
                                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back))
                            }
                        } else {
                            Icon(painterResource(R.drawable.ic_search), contentDescription = null)
                        }
                    },
                    trailingIcon = if (search.query.text.isNotEmpty()) {
                        {
                            IconButton(onClick = { search.query.clearText() }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__clearSearch))
                            }
                        }
                    } else null,
                )
            },
            expanded = search.active,
            onExpandedChange = setActive,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SearchSuggestionList(rememberSearchSuggestions(search), onOpen = { scope.launch { open(routes.suggestion(it)) } })
        }
        if (!search.active) DashboardHome(
            scrollState = scrollState,
            libraryAlpha = { 1f },
            restAlpha = { 1f },
            onLibraryBottom = {},
            search = search,
            onSearchFocus = {},
            onSearchOpen = open,
            onNavigate = onNavigate,
            account = null,
            showNavigation = false,
            showSearch = false,
        )
    }
}
