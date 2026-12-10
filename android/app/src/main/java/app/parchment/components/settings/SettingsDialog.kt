package app.parchment.components.settings

import androidx.compose.ui.Modifier
import app.parchment.components.ui.BackCommit
import app.parchment.components.ui.predictiveBackPage
import app.parchment.components.ui.rememberPredictiveBack
import app.parchment.components.ui.rememberSharedAxisX
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import app.parchment.styles.LocalDarkTheme

/**
 * Settings as a Material full-screen dialog over everything, its pages stacked inside with
 * predictive back between them. Back from the first page tracks the finger, then dismisses it.
 */
@Composable
fun <T : Any> SettingsDialog(
    pages: List<T>,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable (T) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SystemBarAppearance()
        val shown = remember { MutableTransitionState(false).apply { targetState = true } }
        val dismissBack = rememberPredictiveBack(enabled = pages.size == 1, commit = BackCommit.Exit, onBack = onDismiss)
        AnimatedVisibility(shown, Modifier.predictiveBackPage(dismissBack), enter = slideInVertically { it / 10 } + fadeIn()) {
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
    }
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
