package app.parchment.styles

import android.app.Activity
import android.app.UiModeManager
import android.os.Build
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.getSystemService
import java.util.concurrent.Executors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalDarkTheme = staticCompositionLocalOf { false }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ParchmentTheme(
    darkTheme: Boolean,
    accent: AccentChoice = AccentChoice.DEFAULT,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (accent) {
        AccentChoice.Wallpaper -> wallpaperColorScheme(darkTheme)
        is AccentChoice.Accent -> {
            val contrast = rememberSystemContrast()
            remember(accent, darkTheme, contrast) { accentColorScheme(accent.color, darkTheme).atContrast(contrast) }
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/** The system's contrast level on API 34+ (0 standard, 0.5 medium, 1 high), following changes; 0 before. */
@Composable
fun rememberSystemContrast(): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return 0f
    val manager = LocalContext.current.getSystemService<UiModeManager>() ?: return 0f
    var contrast by remember(manager) { mutableFloatStateOf(manager.contrast) }
    DisposableEffect(manager) {
        val listener = UiModeManager.ContrastChangeListener { contrast = it }
        manager.addContrastChangeListener(Executors.newSingleThreadExecutor(), listener)
        onDispose { manager.removeContrastChangeListener(listener) }
    }
    return contrast
}

/** Material You: read on each composition, so a wallpaper change (which recreates the activity) recolours the app. */
@Composable
fun wallpaperColorScheme(dark: Boolean): ColorScheme {
    val context = LocalContext.current
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}
