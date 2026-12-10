package app.parchment.components.shell

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import app.parchment.lib.layout.LayoutMode

/** The shell's layout for the window, read once at the root; views never measure the window themselves. */
val LocalLayoutMode = compositionLocalOf { LayoutMode.Phone }

@Composable
fun rememberLayoutMode(): LayoutMode = LayoutMode.forWidth(currentWindowAdaptiveInfo().windowSizeClass.minWidthDp.toFloat())
