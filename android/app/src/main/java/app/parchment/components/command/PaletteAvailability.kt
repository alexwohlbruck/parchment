package app.parchment.components.command

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.layout.LayoutMode

/** A keyboard with keys is attached and not slid away. */
fun hasHardwareKeyboard(configuration: Configuration) =
    configuration.keyboard == Configuration.KEYBOARD_QWERTY && configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO

/** 24f's rule: a hardware keyboard, a medium or wider window, or ChromeOS. Phones without a keyboard get no palette. */
fun paletteAvailable(context: Context, configuration: Configuration = context.resources.configuration): Boolean =
    hasHardwareKeyboard(configuration) ||
        configuration.screenWidthDp >= LayoutMode.MEDIUM_MIN_DP ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PC)

@Composable
fun rememberPaletteAvailable(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration.keyboard, configuration.hardKeyboardHidden, configuration.screenWidthDp) { paletteAvailable(context, configuration) }
}
