package app.parchment.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Already-large glanceable chrome (route bullets, the guidance banner) stops growing at 150 %. */
const val MAX_CHROME_FONT_SCALE = 1.5f

/** Lays [content] out with the font scale capped at [max]; such elements keep their full name for screen readers. */
@Composable
fun CappedFontScale(max: Float = MAX_CHROME_FONT_SCALE, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
}
