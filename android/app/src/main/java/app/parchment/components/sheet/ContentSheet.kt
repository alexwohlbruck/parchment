package app.parchment.components.sheet

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.types.SheetMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val PREDICTIVE_BACK_SHRINK_X = 48.dp
private val PREDICTIVE_BACK_SHRINK_Y = 24.dp

/** How much of the handle's 22 dp lower padding a view with [SheetMeta.headerControls] overlaps with its header row. */
private val HANDLE_OVERLAP = 14.dp

/** The content sheet's back and close, for a view that draws them in its own header. */
class SheetControls(val canGoBack: Boolean, val onBack: () -> Unit, val onClose: () -> Unit)

val LocalSheetControls = staticCompositionLocalOf { SheetControls(false, {}, {}) }

/**
 * The sheet content views open in, over the dashboard sheet: a drag handle, the back and close
 * buttons, and the view. With [closeOnBack], a back gesture shrinks it as Material's
 * predictive back for sheets does, and closes it when committed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentSheet(
    state: BottomSheetState,
    meta: SheetMeta,
    hideable: Boolean,
    canGoBack: Boolean,
    closeOnBack: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** The view's own peek, measured from below the drag handle; null keeps the route's fixed peek. */
    contentPeek: Dp? = null,
    content: @Composable () -> Unit,
) {
    var handleHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val backProgress = remember { Animatable(0f) }

    PredictiveBackHandler(enabled = closeOnBack) { events ->
        try {
            events.collect { backProgress.snapTo(it.progress) }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { backProgress.animateTo(0f) }
            throw e
        }
    }
    LaunchedEffect(state.detent) {
        if (state.detent == SheetDetent.Hidden) backProgress.snapTo(0f)
    }

    BottomSheet(
        state = state,
        peekHeight = contentPeek?.let { it + handleHeight } ?: meta.peekDp.dp,
        halfRatio = meta.half,
        hideable = hideable,
        collapseOnBack = false,
        protectNavigationBar = contentPeek != null,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = backProgress.value
                scaleX = 1f - progress * PREDICTIVE_BACK_SHRINK_X.toPx() / size.width
                scaleY = 1f - progress * PREDICTIVE_BACK_SHRINK_Y.toPx() / size.height
                transformOrigin = TransformOrigin(0.5f, 1f)
            },
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                BottomSheetDefaults.DragHandle(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .onSizeChanged { handleHeight = with(density) { it.height.toDp() } }
                        .then(if (meta.headerControls) Modifier.trimBottom(HANDLE_OVERLAP) else Modifier),
                )
                CompositionLocalProvider(LocalSheetControls provides SheetControls(canGoBack, onBack, onClose), content = content)
            }
            if (!meta.headerControls) SheetActionButtons(
                canGoBack = canGoBack,
                onBack = onBack,
                onClose = onClose,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 12.dp),
            )
        }
    }
}

/** Lays the element out [amount] shorter, so what follows overlaps its bottom. */
private fun Modifier.trimBottom(amount: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - amount.roundToPx()).coerceAtLeast(0)) { placeable.place(0, 0) }
}
