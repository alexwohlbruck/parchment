package app.parchment.components.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A full-screen page or dialog on the same base container as the sheets. */
@Composable
fun PageScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    modifier = modifier,
    topBar = topBar,
    bottomBar = bottomBar,
    snackbarHost = snackbarHost,
    containerColor = MaterialTheme.colorScheme.baseContainer,
    content = content,
)

/** A page's top app bar, the page's colour whether or not content scrolls under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun pageTopAppBarColors(): TopAppBarColors = MaterialTheme.colorScheme.baseContainer.let {
    TopAppBarDefaults.topAppBarColors(containerColor = it, scrolledContainerColor = it)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageTopAppBar(
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) = TopAppBar(title = title, navigationIcon = navigationIcon, actions = actions, colors = pageTopAppBarColors())
