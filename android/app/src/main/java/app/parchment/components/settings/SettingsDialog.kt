package app.parchment.components.settings

import app.parchment.components.ui.baseContainer
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.ui.Alignment
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.parchment.R
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.ui.BackCommit
import app.parchment.components.ui.predictiveBackPage
import app.parchment.components.ui.predictiveBackPanel
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.lib.layout.settingsDialogSize
import app.parchment.styles.LocalDarkTheme

/**
 * Settings over everything, its pages stacked with predictive back between them. Phones get Material's full-screen
 * dialog; wide windows a large dialog holding the list and the open page, side by side when there's room.
 * [firstPage] fills the page pane while only the list is open.
 */
@Composable
fun <T : Any> SettingsDialog(
    pages: List<T>,
    firstPage: T,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable (T) -> Unit,
) {
    val wide = LocalLayoutMode.current.wide
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SystemBarAppearance()
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        val dismissBack = rememberPredictiveBack(enabled = pages.size == 1, commit = BackCommit.Exit, onBack = onDismiss)
        val title = stringResource(R.string.settings__title)
        AnimatedVisibility(shown, Modifier.predictiveBackPage(dismissBack).semantics { paneTitle = title }, enter = slideInVertically { it / 10 } + fadeIn()) {
            if (wide) WideSettings(pages, firstPage, onBack, content)
            else SettingsStack(pages, onBack, content)
        }
    }
}

@Composable
private fun <T : Any> SettingsStack(pages: List<T>, onBack: () -> Unit, content: @Composable (T) -> Unit) {
    val axis = rememberSharedAxisX()
    NavDisplay(
        backStack = pages,
        onBack = onBack,
        transitionSpec = { axis.forward() },
        popTransitionSpec = { axis.backward() },
        predictivePopTransitionSpec = { axis.backward() },
        entryProvider = { page -> NavEntry(page) { content(page) } },
    )
}

/**
 * A large dialog: the list and the open page in Material's list-detail scaffold where two panes fit, else the pages
 * stacked one at a time, as on phones.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun <T : Any> WideSettings(pages: List<T>, firstPage: T, onBack: () -> Unit, content: @Composable (T) -> Unit) {
    val directive = calculatePaneScaffoldDirective(currentWindowAdaptiveInfo())
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val (width, height) = settingsDialogSize(maxWidth.value, maxHeight.value)
        Surface(Modifier.size(width.dp, height.dp), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.baseContainer) {
            if (directive.maxHorizontalPartitions == 1) SettingsStack(pages, onBack, content)
            else SettingsListDetail(pages, firstPage, directive, onBack, content)
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun <T : Any> SettingsListDetail(
    pages: List<T>,
    firstPage: T,
    directive: PaneScaffoldDirective,
    onBack: () -> Unit,
    content: @Composable (T) -> Unit,
) {
    val scaffold = rememberListDetailPaneScaffoldNavigator<Nothing>(scaffoldDirective = directive)
    // Back from the first open page returns the page pane to [firstPage].
    val pageBack = rememberPredictiveBack(enabled = pages.size == 2, onBack = onBack)
    val detail = pages.drop(1).ifEmpty { listOf(firstPage) }
    ListDetailPaneScaffold(
        directive = scaffold.scaffoldDirective,
        value = scaffold.scaffoldValue,
        listPane = { AnimatedPane { content(pages.first()) } },
        detailPane = {
            AnimatedPane(Modifier.predictiveBackPanel(pageBack)) {
                val axis = rememberSharedAxisX()
                NavDisplay(
                    backStack = detail,
                    onBack = onBack,
                    transitionSpec = { axis.forward() },
                    popTransitionSpec = { axis.backward() },
                    predictivePopTransitionSpec = { axis.backward() },
                    entryProvider = { page ->
                        NavEntry(page) {
                            CompositionLocalProvider(LocalSettingsPaneRoot provides (page == detail.first())) { content(page) }
                        }
                    },
                )
            }
        },
    )
}

/** A dialog window keeps the platform's light bars, so match them to the theme. */
@Composable
private fun SystemBarAppearance() {
    val view = LocalView.current
    val dark = LocalDarkTheme.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}
