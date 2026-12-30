package app.parchment.components.guidance.layouts

import app.parchment.components.ui.baseContainer
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.lib.guidance.GuidanceDash

/** A fling past this many dp per second opens or closes the card. */
private const val FLING_DP = 300f

/**
 * Guidance on medium and expanded windows (`GuidanceDashLayout.vue`): a start column with the banner on top and the
 * guidance sheet as a floating card at its foot, the speed panel above the card, the map buttons at the bottom end and
 * the road-name pill centred in the map beside the column. [onColumnEnd] reports the column's end edge in pixels.
 */
@Composable
fun GuidanceDashLayout(
    expanded: Boolean,
    mapPanel: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onColumnEnd: (Int) -> Unit,
    banner: @Composable () -> Unit,
    speed: @Composable (roomy: Boolean) -> Unit,
    buttons: @Composable (roomy: Boolean) -> Unit,
    road: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    cardModifier: Modifier = Modifier,
    sheet: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    BoxWithConstraints(modifier.fillMaxSize()) {
        val safeStart = with(density) { insets.getLeft(this, direction).toDp() }
        val safeEnd = with(density) { insets.getRight(this, direction).toDp() }
        val safeTop = with(density) { insets.getTop(this).toDp() }
        val safeBottom = with(density) { insets.getBottom(this).toDp() }
        val inset = GuidanceDash.INSET.dp
        val column = GuidanceDash.columnWidth(maxWidth.value)
        val width = GuidanceDash.contentWidth(maxWidth.value, safeStart.value).dp
        val windowHeight = maxHeight.value
        val roomy = GuidanceDash.isRoomy(windowHeight)
        var ceiling by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(column, density) { onColumnEnd(with(density) { column.dp.roundToPx() }) }

        Column(
            Modifier.padding(start = safeStart + inset, top = safeTop + inset).width(width)
                .onGloballyPositioned { ceiling = with(density) { it.boundsInRoot().bottom.toDp().value } },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { banner() }

        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = column.dp, bottom = safeBottom + 24.dp), contentAlignment = Alignment.BottomCenter) {
            road()
        }

        Box(Modifier.align(Alignment.BottomEnd).padding(end = safeEnd + inset, bottom = safeBottom + inset)) { buttons(roomy) }

        Column(
            Modifier.align(Alignment.BottomStart).padding(start = safeStart + inset, bottom = safeBottom + inset).width(width),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!expanded) speed(roomy)
            val open = GuidanceDash.expandedHeight(windowHeight, ceiling, safeBottom.value, mapPanel).dp
            val fling = with(density) { FLING_DP.dp.toPx() }
            Surface(
                cardModifier.fillMaxWidth()
                    .animateContentSize(spring(stiffness = 500f))
                    .then(if (expanded) Modifier.height(open) else Modifier)
                    .draggable(rememberDraggableState { }, Orientation.Vertical, onDragStopped = { velocity ->
                        if (velocity < -fling && !expanded) onExpandedChange(true)
                        if (velocity > fling && expanded) onExpandedChange(false)
                    })
                    .semantics {
                        if (expanded) collapse { onExpandedChange(false); true } else expand { onExpandedChange(true); true }
                    },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.baseContainer,
                tonalElevation = 1.dp,
                shadowElevation = 3.dp,
            ) { sheet() }
        }
    }
}
