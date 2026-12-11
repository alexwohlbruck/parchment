package app.parchment.components.directions.trip

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.styles.LocalDarkTheme

// The timeline's shared geometry: a rail column on the left, each leg's card starting just right of it.

/** The rail column: the rail runs down its centre, and every node sits on it. */
val RAIL_COLUMN = 28.dp

/** Where a leg's card starts, clear of the rail. */
val CARD_START = 36.dp

/** Where a row's text starts, inside a card. */
val CONTENT_START = 48.dp

/** Space under each row, which the rail runs through. */
val ROW_GAP = 12.dp

private val RAIL_WIDTH = 2.dp

/**
 * Draws the rail through this row: [above] from the top down to the node at [node], then [below] to the bottom. A null
 * colour leaves that stretch out.
 */
fun Modifier.rail(above: Color?, below: Color?, node: Dp): Modifier = drawBehind {
    val x = RAIL_COLUMN.toPx() / 2
    val y = node.toPx()
    val width = RAIL_WIDTH.toPx()
    above?.let { drawLine(it, Offset(x, 0f), Offset(x, y), width) }
    below?.let { drawLine(it, Offset(x, y), Offset(x, size.height), width) }
}

/** A leg's card surface, from just right of the rail to the edge, leaving [ROW_GAP] below it. */
fun Modifier.legCard(color: Color): Modifier = drawBehind {
    val left = CARD_START.toPx()
    drawRoundRect(color, Offset(left, 0f), Size(size.width - left, size.height - ROW_GAP.toPx()), CornerRadius(16.dp.toPx()))
}

/** Holds [onPress] true while the finger is down, the touch stand-in for the web's hover; a row has no tap action. */
fun Modifier.whilePressed(key: Any, onPress: (Boolean) -> Unit): Modifier = pointerInput(key) {
    detectTapGestures(onPress = {
        onPress(true)
        try {
            tryAwaitRelease()
        } finally {
            onPress(false)
        }
    })
}

/** Warnings are amber in both themes, as on the web; Material has no warning role. */
data class WarningColors(val ink: Color, val container: Color)

@Composable
@ReadOnlyComposable
fun warningColors(): WarningColors = if (LocalDarkTheme.current) {
    WarningColors(Color(0xFFFCD34D), Color(0xFFF59E0B).copy(alpha = 0.16f))
} else {
    WarningColors(Color(0xFF92400E), Color(0xFFF59E0B).copy(alpha = 0.14f))
}

/** The empty rail, before the first leg. */
@Composable
@ReadOnlyComposable
fun emptyRail(): Color = MaterialTheme.colorScheme.outlineVariant
