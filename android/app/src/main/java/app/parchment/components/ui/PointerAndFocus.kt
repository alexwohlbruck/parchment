package app.parchment.components.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val OUTLINE_WIDTH = 3.dp
private val OUTLINE_GAP = 2.dp

/**
 * 24c's keyboard focus ring for surfaces over the map, where M3's focus state layer is too faint: a 3 dp `secondary`
 * outline 2 dp outside [shape], drawn only while focus moves by keyboard. [gap] negative draws it inside, as on the map.
 * Goes before the clickable it rings.
 */
fun Modifier.focusOutline(shape: Shape = RoundedCornerShape(12.dp), gap: Dp = OUTLINE_GAP): Modifier = composed {
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val color = MaterialTheme.colorScheme.secondary
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused || it.hasFocus }.drawWithContent {
        drawContent()
        if (!focused || !keyboard) return@drawWithContent
        val stroke = OUTLINE_WIDTH.toPx()
        val inset = gap.toPx() + stroke / 2
        val ring = Size(size.width + inset * 2, size.height + inset * 2)
        translate(-inset, -inset) {
            drawOutline(shape.createOutline(ring, layoutDirection, this), color, style = Stroke(stroke))
        }
    }
}

/** An icon-only control's name on hover and long-press, as the web's `title`: to its start, or [below] it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoverTooltip(label: String, below: Boolean = false, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(if (below) TooltipAnchorPosition.Below else TooltipAnchorPosition.Start),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/**
 * Opens a row's menu on a mouse's secondary click, at the pointer, before the click reaches the row. Long-press stays
 * with the row's own `combinedClickable`.
 */
fun Modifier.contextClick(onContextClick: (Offset) -> Unit): Modifier = pointerInput(onContextClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                event.changes.forEach { it.consume() }
                onContextClick(event.changes.first().position)
            }
        }
    }
}
