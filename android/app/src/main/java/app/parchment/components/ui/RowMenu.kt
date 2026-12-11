package app.parchment.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpOffset

/**
 * A row's ⋯ menu, opened from its button, a long-press on the row, or a secondary click at the pointer (24c). The menu's
 * `DropdownMenu` stays anchored at the button; a pointer opening offsets it there from the button.
 */
@Stable
class RowMenuState {
    val open: MutableState<Boolean> = mutableStateOf(false)
    var offset by mutableStateOf(DpOffset.Zero)
        private set
    internal var row: LayoutCoordinates? = null
    internal var anchor: LayoutCoordinates? = null

    /** From the ⋯ button or a long-press: below the button. */
    fun show() {
        offset = DpOffset.Zero
        open.value = true
    }

    /** At [pointer], in the row's own coordinates. */
    internal fun showAt(pointer: Offset, density: Density) {
        val row = row?.takeIf { it.isAttached }
        val anchor = anchor?.takeIf { it.isAttached }
        if (row == null || anchor == null) return show()
        val at = row.localToWindow(pointer)
        val button = anchor.boundsInWindow()
        offset = with(density) { DpOffset((at.x - button.left).toDp(), (at.y - button.bottom).toDp()) }
        open.value = true
    }
}

@Composable
fun rememberRowMenuState() = remember { RowMenuState() }

/** On the row: a secondary click opens [menu] at the pointer. */
fun Modifier.rowMenuTrigger(menu: RowMenuState): Modifier = composed {
    val density = LocalDensity.current
    onGloballyPositioned { menu.row = it }.contextClick { menu.showAt(it, density) }
}

/** On the box holding the ⋯ button and its `DropdownMenu`. */
fun Modifier.rowMenuAnchor(menu: RowMenuState): Modifier = onGloballyPositioned { menu.anchor = it }
