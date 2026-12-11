package app.parchment.components.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade

/** Open, live and done: the palette's green, one of 00c's status colours that stay literal. */
val PositiveColor = Color(PaletteHue.Forest.shade(600))

/** Closed: the palette's coral. */
val NegativeColor = Color(PaletteHue.Coral.shade(500))

/** A caution mark or border on any surface. */
val WarningColor = Color(PaletteHue.Amber.shade(500))

private val isDark @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** The amber warning container and its content, for cards that warn. */
val WarningContainer: Color @Composable @ReadOnlyComposable get() = Color(PaletteHue.Amber.shade(if (isDark) 950 else 50))
val OnWarningContainer: Color @Composable @ReadOnlyComposable get() = Color(PaletteHue.Amber.shade(if (isDark) 100 else 900))
