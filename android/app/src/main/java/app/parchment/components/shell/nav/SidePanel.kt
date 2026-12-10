package app.parchment.components.shell.nav

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R

/** The panel collapsed: the search row or a view's title row, above the handle. */
val SIDE_PANEL_COLLAPSED = 112.dp
private val HANDLE_HEIGHT = 24.dp
private const val DRAG_THRESHOLD = 24f

/**
 * Google Maps' floating panel on tablets: the dashboard and content views beside the map instead of in bottom sheets.
 * Two heights, [expanded] and collapsed to its top row; the handle at its foot toggles them on a tap or a drag.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SidePanel(
    title: String,
    width: Dp,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val expandLabel = stringResource(R.string.general__expand)
    val collapseLabel = stringResource(R.string.general__collapse)
    BoxWithConstraints(modifier) {
        val height by animateDpAsState(if (expanded) maxHeight else SIDE_PANEL_COLLAPSED.coerceAtMost(maxHeight), label = "panelHeight")
        Surface(
            modifier = Modifier
                .width(width)
                .height(height)
                .semantics {
                    paneTitle = title
                    isTraversalGroup = true
                    if (expanded) collapse(collapseLabel) { onExpandedChange(false); true }
                    else expand(expandLabel) { onExpandedChange(true); true }
                },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 1.dp,
            shadowElevation = 3.dp,
        ) {
            Column {
                Box(Modifier.weight(1f)) { content() }
                PanelHandle(expanded, onExpandedChange)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelHandle(expanded: Boolean, onExpandedChange: (Boolean) -> Unit) {
    val drag = rememberDraggableState { delta ->
        if (delta > DRAG_THRESHOLD && !expanded) onExpandedChange(true)
        if (delta < -DRAG_THRESHOLD && expanded) onExpandedChange(false)
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(HANDLE_HEIGHT)
            .draggable(drag, Orientation.Vertical)
            .clickable(onClickLabel = stringResource(if (expanded) R.string.general__collapse else R.string.general__expand)) { onExpandedChange(!expanded) },
        contentAlignment = Alignment.Center,
    ) {
        BottomSheetDefaults.DragHandle()
    }
}
