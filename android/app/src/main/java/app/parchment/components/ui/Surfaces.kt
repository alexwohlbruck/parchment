package app.parchment.components.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Sheets, full-screen pages, side panels and their pinned headers. See docs/native/design/android.md. */
val ColorScheme.baseContainer: Color get() = surfaceContainerLow

/** A card or grouped block of rows sitting on [baseContainer]. */
val ColorScheme.groupedContainer: Color get() = surfaceContainerHigh

/** A field, track, placeholder or badge inside a [groupedContainer] or on [baseContainer]. */
val ColorScheme.insetContainer: Color get() = surfaceContainerHighest

/** Controls floating over the map: map buttons, the compass, the weather pill. */
val ColorScheme.floatingContainer: Color get() = primaryContainer
val ColorScheme.onFloatingContainer: Color get() = onPrimaryContainer
