package app.parchment.styles

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// The web's `.theme-parchment` tokens (styles/themes.css), mapped onto Material roles.
val ParchmentLightColors = lightColorScheme(
    primary = Color(0xFF896734),
    onPrimary = Color(0xFFFBF6EF),
    primaryContainer = Color(0xFFF0E3D1),
    onPrimaryContainer = Color(0xFF473315),
    secondary = Color(0xFF7A7671),
    secondaryContainer = Color(0xFFEBE9E5),
    onSecondaryContainer = Color(0xFF161512),
    background = Color(0xFFF9F8F6),
    onBackground = Color(0xFF161512),
    surface = Color(0xFFF9F8F6),
    onSurface = Color(0xFF161512),
    onSurfaceVariant = Color(0xFF7A7671),
    surfaceContainerLowest = Color(0xFFFDFDFC),
    surfaceContainerLow = Color(0xFFF7F5F3),
    surfaceContainer = Color(0xFFF3F1EF),
    surfaceContainerHigh = Color(0xFFEBE9E5),
    surfaceContainerHighest = Color(0xFFE4E1DD),
    outline = Color(0xFFB5B0A9),
    outlineVariant = Color(0xFFE4E1DD),
)

val ParchmentDarkColors = darkColorScheme(
    primary = Color(0xFFC69853),
    onPrimary = Color(0xFF2C2111),
    primaryContainer = Color(0xFF564225),
    onPrimaryContainer = Color(0xFFF3E4CE),
    secondary = Color(0xFFA7A4A0),
    secondaryContainer = Color(0xFF302C27),
    onSecondaryContainer = Color(0xFFFAFAF9),
    background = Color(0xFF110F0C),
    onBackground = Color(0xFFFAFAF9),
    surface = Color(0xFF110F0C),
    onSurface = Color(0xFFFAFAF9),
    onSurfaceVariant = Color(0xFFA7A4A0),
    surfaceContainerLowest = Color(0xFF0C0B09),
    surfaceContainerLow = Color(0xFF161410),
    surfaceContainer = Color(0xFF191613),
    surfaceContainerHigh = Color(0xFF28251F),
    surfaceContainerHighest = Color(0xFF302C27),
    outline = Color(0xFF55504A),
    outlineVariant = Color(0xFF2D2A25),
)
