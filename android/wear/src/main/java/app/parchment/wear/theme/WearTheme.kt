package app.parchment.wear.theme

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme

/**
 * Wear Material 3 in the watch's dynamic colours on Wear OS 6 and later, else Parchment's own; [light] when the phone's
 * appearance setting asks for it, which dynamic colour can't give.
 */
@Composable
fun WearTheme(light: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = if (!light && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) dynamicColorScheme(context) else null
    MaterialTheme(colorScheme = dynamic ?: parchmentColorScheme(light), content = content)
}

/** The phone's Parchment accent tokens (`AccentColor.Parchment`) in Wear's colour roles. */
fun parchmentColorScheme(light: Boolean): ColorScheme = if (light) LightParchment else DarkParchment

private val DarkParchment = ColorScheme(
    primary = Color(0xFFC69853),
    primaryDim = Color(0xFFA67E43),
    primaryContainer = Color(0xFF4A3920),
    onPrimary = Color(0xFF211B12),
    onPrimaryContainer = Color(0xFFF3E2C6),
    secondary = Color(0xFFD8C7AE),
    secondaryDim = Color(0xFFB6A790),
    secondaryContainer = Color(0xFF3A342B),
    onSecondary = Color(0xFF211B12),
    onSecondaryContainer = Color(0xFFEDE3D4),
    tertiary = Color(0xFFB7C9A8),
    tertiaryDim = Color(0xFF99AA8C),
    tertiaryContainer = Color(0xFF34402B),
    onTertiary = Color(0xFF172012),
    onTertiaryContainer = Color(0xFFD9E7CC),
    surfaceContainerLow = Color(0xFF191613),
    surfaceContainer = Color(0xFF28251F),
    surfaceContainerHigh = Color(0xFF2D2A25),
    onSurface = Color(0xFFFAFAF9),
    onSurfaceVariant = Color(0xFFA7A4A0),
    outline = Color(0xFF6B655C),
    outlineVariant = Color(0xFF2D2A25),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFAFAF9),
    error = Color(0xFFF2B8B5),
    errorDim = Color(0xFFDC2626),
    errorContainer = Color(0xFF5C1A1A),
    onError = Color(0xFF410E0B),
    onErrorContainer = Color(0xFFF9DEDC),
)

private val LightParchment = ColorScheme(
    primary = Color(0xFF896734),
    primaryDim = Color(0xFF6F532A),
    primaryContainer = Color(0xFFF3E4CC),
    onPrimary = Color(0xFFFBF6EF),
    onPrimaryContainer = Color(0xFF3A2A12),
    secondary = Color(0xFF6E6152),
    secondaryDim = Color(0xFF5A4F43),
    secondaryContainer = Color(0xFFEDE6DC),
    onSecondary = Color(0xFFFBF6EF),
    onSecondaryContainer = Color(0xFF211F1C),
    tertiary = Color(0xFF55684A),
    tertiaryDim = Color(0xFF45563C),
    tertiaryContainer = Color(0xFFDCE8D0),
    onTertiary = Color(0xFFFFFFFF),
    onTertiaryContainer = Color(0xFF1B2614),
    surfaceContainerLow = Color(0xFFFDFDFC),
    surfaceContainer = Color(0xFFF3F1EF),
    surfaceContainerHigh = Color(0xFFE4E1DD),
    onSurface = Color(0xFF161512),
    onSurfaceVariant = Color(0xFF6A665F),
    outline = Color(0xFF9C968E),
    outlineVariant = Color(0xFFE4E1DD),
    background = Color(0xFFF9F8F6),
    onBackground = Color(0xFF161512),
    error = Color(0xFFB91C1C),
    errorDim = Color(0xFF991B1B),
    errorContainer = Color(0xFFFEE2E2),
    onError = Color(0xFFFFFFFF),
    onErrorContainer = Color(0xFF450A0A),
)
