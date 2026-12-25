package app.parchment.components.settings

import app.parchment.components.ui.baseContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R

class Refresh(val refreshing: Boolean, val onRefresh: () -> Unit)

/** True for the page shown beside the Settings list, which has nothing to go back to. */
val LocalSettingsPaneRoot = compositionLocalOf { false }

/**
 * A full-screen settings page with a collapsing title. [large] is for the Settings root,
 * whose title is the page's headline and whose navigation icon closes the dialog; subpages
 * use the medium bar and go back.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    large: Boolean = false,
    refresh: Refresh? = null,
    snackbarHostState: SnackbarHostState? = null,
    scrollToItem: Int? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(scrollToItem) { scrollToItem?.let { listState.animateScrollToItem(it) } }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val layoutDirection = LocalLayoutDirection.current
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = MaterialTheme.colorScheme.baseContainer,
        scrolledContainerColor = MaterialTheme.colorScheme.baseContainer,
    )
    val hideBack = LocalSettingsPaneRoot.current && !large
    val navigationIcon = @Composable {
        if (!hideBack) IconButton(onClick = onBack) {
            if (large) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__close))
            } else {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.general__back))
            }
        }
    }
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.baseContainer,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        topBar = {
            if (large) {
                LargeFlexibleTopAppBar(
                    title = { Text(title) },
                    navigationIcon = navigationIcon,
                    actions = actions,
                    colors = colors,
                    scrollBehavior = scrollBehavior,
                )
            } else {
                MediumFlexibleTopAppBar(
                    title = { Text(title) },
                    navigationIcon = navigationIcon,
                    actions = actions,
                    colors = colors,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { padding ->
        val list = @Composable {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = padding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = padding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                content = content,
            )
        }
        val listModifier = Modifier.padding(top = padding.calculateTopPadding())
        if (refresh != null) {
            PullToRefreshBox(refresh.refreshing, refresh.onRefresh, listModifier) { list() }
        } else {
            Box(listModifier) { list() }
        }
    }
}
