package app.parchment.components.shell

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import app.parchment.lib.layout.Hinge
import app.parchment.lib.layout.LayoutMode
import app.parchment.lib.layout.ScreenLayout
import app.parchment.lib.layout.screenLayout

/** The shell's layout for the window, read once at the root; views never measure the window themselves. */
val LocalLayoutMode = compositionLocalOf { LayoutMode.Phone }

/** The window's row of the screen matrix, with the hinge book and tabletop split at (24d). */
val LocalScreenLayout = compositionLocalOf { ScreenLayout(LayoutMode.Phone, 0f, 0f) }

/** From the window's size and WindowManager's posture, which recompose on fold, rotation and resize without recreating the activity. */
@Composable
fun rememberScreenLayout(fakePosture: String? = null): ScreenLayout {
    val info = currentWindowAdaptiveInfo()
    val size = currentWindowSize()
    val density = LocalDensity.current
    val posture = info.windowPosture
    return remember(fakePosture, size, density, posture) {
        with(density) {
            val width = size.width.toDp().value
            val height = size.height.toDp().value
            fakeHinge(fakePosture, width, height)?.let { return@remember screenLayout(width, height, listOf(it), tabletop = !it.vertical) }
            val hinges = posture.hingeList.map {
                Hinge(
                    left = it.bounds.left.toDp().value,
                    top = it.bounds.top.toDp().value,
                    right = it.bounds.right.toDp().value,
                    bottom = it.bounds.bottom.toDp().value,
                    vertical = it.isVertical,
                    separating = it.isSeparating,
                )
            }
            screenLayout(width, height, hinges, posture.isTabletop)
        }
    }
}

/** A debug launch's hinge across the middle of the window, as a 7.6" fold's. */
private fun fakeHinge(posture: String?, width: Float, height: Float): Hinge? = when (posture) {
    "book" -> Hinge(width / 2, 0f, width / 2, height, vertical = true, separating = true)
    "tabletop" -> Hinge(0f, height / 2, width, height / 2, vertical = false, separating = true)
    else -> null
}
