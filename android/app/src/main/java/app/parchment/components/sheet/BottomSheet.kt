package app.parchment.components.sheet

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.parchment.R
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val DETENT_GAP = 24.dp

/** Space a bar takes under the status bar, such as guidance's return bar: sheets stop below it at full. */
val LocalTopBarInset = compositionLocalOf { 0.dp }

/** Pixels of the sheet's content below the screen's bottom edge at its current height, for a footer pinned to what shows. */
val LocalSheetHiddenBottom = compositionLocalOf<() -> Float> { { 0f } }
private val MAX_WIDTH = 640.dp

@Stable
class BottomSheetState(initial: SheetDetent) {
    internal val draggable = AnchoredDraggableState(initial)

    /** Detent offsets as last laid out, for anything positioned against the sheet. */
    var offsets by mutableStateOf(DetentOffsets(0f, 0f, 0f, 0f))
        internal set

    val detent: SheetDetent get() = draggable.settledValue

    /** The sheet's top edge, in pixels from the top of the screen. */
    val top: Float get() = draggable.offset.takeUnless { it.isNaN() } ?: offsets.of(detent)

    /** Waits for the sheet to lay out [detent] first, so it can be called before the sheet is shown. */
    suspend fun animateTo(detent: SheetDetent) {
        snapshotFlow { draggable.anchors.hasPositionFor(detent) }.first { it }
        draggable.animateTo(detent)
    }

    /** Moves to [detent] without animating, as a search view closes when it opens what was picked. */
    suspend fun snapTo(detent: SheetDetent) {
        snapshotFlow { draggable.anchors.hasPositionFor(detent) }.first { it }
        draggable.snapTo(detent)
    }
}

@Composable
fun rememberBottomSheetState(initial: SheetDetent = SheetDetent.Peek) =
    remember { BottomSheetState(initial) }

/**
 * A standard (non-modal) sheet with up to three resting heights, like the web's mobile sheet.
 * [peekHeight] is the content shown collapsed; the navigation bar inset is added below it.
 * [halfRatio] null leaves out the middle height. [hideable] lets it rest at, or be swiped to,
 * [SheetDetent.Hidden]. [collapseOnBack] drops it to its peek on back before anything else.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(
    state: BottomSheetState,
    peekHeight: Dp,
    modifier: Modifier = Modifier,
    halfRatio: Float? = DEFAULT_HALF_RATIO,
    /** Content shown at half, measured from the sheet's top; overrides [halfRatio]. */
    halfHeight: Dp? = null,
    hideable: Boolean = false,
    collapseOnBack: Boolean = true,
    /** Keeps content out of the navigation bar's band, so the peek ends where its content does. */
    protectNavigationBar: Boolean = false,
    /** The share of the container it covers at full; null reaches up to the status bar. */
    fullRatio: Float? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.getTop(density) + with(density) { LocalTopBarInset.current.roundToPx() }
    val bottomInset = WindowInsets.navigationBars.getBottom(density)
    val expandLabel = stringResource(R.string.general__expand)
    val collapseLabel = stringResource(R.string.general__collapse)

    // The sheet shrinks toward its bottom edge as the back gesture tracks the finger, then settles at its peek.
    val backProgress = remember { Animatable(0f) }
    PredictiveBackHandler(enabled = collapseOnBack && state.detent != SheetDetent.Peek) { events ->
        try {
            events.collect { backProgress.snapTo(it.progress) }
            scope.launch { state.animateTo(SheetDetent.Peek) }
            backProgress.animateTo(0f)
        } catch (e: CancellationException) {
            scope.launch { backProgress.animateTo(0f) }
            throw e
        }
    }

    BoxWithConstraints(modifier, contentAlignment = Alignment.TopCenter) {
        val containerHeight = constraints.maxHeight.toFloat()
        val offsets = with(density) {
            resolveDetentOffsets(
                containerHeight = containerHeight,
                topInset = maxOf(topInset.toFloat(), fullRatio?.let { containerHeight * (1 - it) } ?: 0f),
                peekHeight = peekHeight.toPx() + bottomInset,
                minGap = DETENT_GAP.toPx(),
                halfRatio = halfRatio ?: DEFAULT_HALF_RATIO,
                halfHeight = halfHeight?.let { it.toPx() + bottomInset },
            )
        }
        SideEffect {
            state.offsets = offsets
            state.draggable.updateAnchors(
                DraggableAnchors {
                    if (hideable) SheetDetent.Hidden at offsets.hidden
                    SheetDetent.Peek at offsets.peek
                    if (halfRatio != null) SheetDetent.Half at offsets.half
                    SheetDetent.Full at offsets.full
                },
            )
        }

        val flingBehavior = AnchoredDraggableDefaults.flingBehavior(state.draggable)
        val nestedScroll = remember(state, flingBehavior) {
            SheetNestedScrollConnection(state.draggable, flingBehavior)
        }
        Surface(
            modifier = Modifier
                .offset { IntOffset(0, state.top.roundToInt()) }
                .widthIn(max = MAX_WIDTH)
                .fillMaxWidth()
                .height(with(density) { (containerHeight - offsets.full).toDp() })
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(expandLabel) {
                            scope.launch { state.animateTo(SheetDetent.Full) }
                            true
                        },
                        CustomAccessibilityAction(collapseLabel) {
                            scope.launch { state.animateTo(SheetDetent.Peek) }
                            true
                        },
                    )
                }
                .graphicsLayer {
                    val progress = backProgress.value
                    scaleX = 1f - progress * PREDICTIVE_BACK_SHRINK_X.toPx() / size.width
                    scaleY = 1f - progress * PREDICTIVE_BACK_SHRINK_Y.toPx() / size.height
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .nestedScroll(nestedScroll)
                .anchoredDraggable(state.draggable, Orientation.Vertical, flingBehavior = flingBehavior),
            shape = BottomSheetDefaults.ExpandedShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 6.dp,
        ) {
            Box {
                CompositionLocalProvider(LocalSheetHiddenBottom provides { (state.top - offsets.full).coerceAtLeast(0f) }) { Column(content = content) }
                if (protectNavigationBar) Box(
                    Modifier
                        .offset { IntOffset(0, (containerHeight - state.top - bottomInset).roundToInt()) }
                        .fillMaxWidth()
                        .height(with(density) { bottomInset.toDp() })
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
        }
    }
}

/**
 * Scrolling inside a sheet moves the sheet first: scrolling up grows it to its full detent before the content scrolls,
 * and scrolling down from the top of the content shrinks it. An upward flick always settles at full; a downward one
 * settles where its speed carries the sheet.
 */
private class SheetNestedScrollConnection(
    private val state: AnchoredDraggableState<SheetDetent>,
    private val flingBehavior: FlingBehavior,
) : NestedScrollConnection {
    private val expanded get() = state.requireOffset() <= state.anchors.minPosition()

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        return if (delta < 0 && source == NestedScrollSource.UserInput) Offset(0f, state.dispatchRawDelta(delta)) else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput) Offset(0f, state.dispatchRawDelta(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (available.y >= 0 || expanded) return Velocity.Zero
        state.animateTo(SheetDetent.Full)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (state.anchors.closestAnchor(state.requireOffset())?.let { state.anchors.positionOf(it) } == state.requireOffset()) return Velocity.Zero
        if (available.y < 0) state.animateTo(SheetDetent.Full) else fling(available.y)
        return available
    }

    private suspend fun fling(velocity: Float) = state.anchoredDrag {
        val scope = object : ScrollScope {
            override fun scrollBy(pixels: Float): Float {
                val before = state.requireOffset()
                dragTo(before + pixels)
                return state.requireOffset() - before
            }
        }
        with(flingBehavior) { scope.performFling(velocity) }
    }
}

internal val PREDICTIVE_BACK_SHRINK_X = 48.dp
internal val PREDICTIVE_BACK_SHRINK_Y = 24.dp
