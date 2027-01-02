package app.parchment.components.shell

import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.parchment.lib.layout.Hinge
import app.parchment.lib.layout.InputEnvironment
import app.parchment.lib.layout.LayoutMode
import app.parchment.lib.layout.ScreenLayout
import app.parchment.lib.layout.screenLayout
import app.parchment.services.platform.hasFinePointer
import app.parchment.services.platform.isChromeOs
import app.parchment.services.platform.isLaptop

/** The shell's layout for the window, read once at the root; views never measure the window themselves. */
val LocalLayoutMode = compositionLocalWithComputedDefaultOf { LocalScreenLayout.currentValue.mode }

/** The window's row of the screen matrix, with the hinge book and tabletop split at (24d). */
val LocalScreenLayout = compositionLocalOf { ScreenLayout(LayoutMode.Phone, 0f, 0f) }

/** The width the desktop sidebar and side panel take at the start edge, which floating map sheets sit past (24g). */
val LocalShellStart = compositionLocalOf { 0.dp }

/**
 * From the window's size, WindowManager's posture and the input environment, which recompose on fold, rotation, resize
 * and plugging in a mouse without recreating the activity. [forcedShell] is a debug launch's `desktop` or `touch`.
 */
@Composable
fun rememberScreenLayout(fakePosture: String? = null, forcedShell: String? = null): ScreenLayout {
    val info = currentWindowAdaptiveInfo()
    val size = currentWindowSize()
    val density = LocalDensity.current
    val posture = info.windowPosture
    val input = InputEnvironment.forced(forcedShell) ?: rememberInputEnvironment(size)
    val context = LocalContext.current
    val foldable = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) }
    return remember(fakePosture, size, density, posture, input, foldable) {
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
            screenLayout(width, height, hinges, posture.isTabletop, input, foldable)
        }
    }
}

/** The device's desktop signals, with the pointer followed as mice and touchpads connect and disconnect. */
@Composable
private fun rememberInputEnvironment(windowSize: IntSize): InputEnvironment {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val inputManager = remember(context) { context.getSystemService(InputManager::class.java) }
    var finePointer by remember(inputManager) { mutableStateOf(inputManager.hasFinePointer()) }
    DisposableEffect(inputManager) {
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { finePointer = inputManager.hasFinePointer() }
            override fun onInputDeviceRemoved(deviceId: Int) { finePointer = inputManager.hasFinePointer() }
            override fun onInputDeviceChanged(deviceId: Int) { finePointer = inputManager.hasFinePointer() }
        }
        inputManager.registerInputDeviceListener(listener, null)
        onDispose { inputManager.unregisterInputDeviceListener(listener) }
    }
    val captionBar = WindowInsets.captionBar.getTop(LocalDensity.current) > 0
    // Desktop windowing can draw the caption outside the app, so a window floating free of the display's edges counts too.
    val floating = activity != null && activity.isInMultiWindowMode && activity.windowManager.maximumWindowMetrics.bounds.let {
        windowSize.width < it.width() && windowSize.height < it.height()
    }
    return remember(context, finePointer, captionBar, floating) {
        InputEnvironment(finePointer = finePointer, pc = context.isLaptop(), chromeOs = context.isChromeOs(), desktopWindow = captionBar || floating)
    }
}

/** A debug launch's hinge across the middle of the window, as a 7.6" fold's. */
private fun fakeHinge(posture: String?, width: Float, height: Float): Hinge? = when (posture) {
    "book" -> Hinge(width / 2, 0f, width / 2, height, vertical = true, separating = true)
    "tabletop" -> Hinge(0f, height / 2, width, height / 2, vertical = false, separating = true)
    else -> null
}
