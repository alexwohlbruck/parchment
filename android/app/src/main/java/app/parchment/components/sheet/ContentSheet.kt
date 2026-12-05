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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.parchment.types.SheetMeta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val PREDICTIVE_BACK_SHRINK_X = 48.dp
private val PREDICTIVE_BACK_SHRINK_Y = 24.dp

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
    content: @Composable () -> Unit,
) {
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
        peekHeight = meta.peekDp.dp,
        halfRatio = meta.half,
        hideable = hideable,
        collapseOnBack = false,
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
                BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                content()
            }
            SheetActionButtons(
                canGoBack = canGoBack,
                onBack = onBack,
                onClose = onClose,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 12.dp),
            )
        }
    }
}
