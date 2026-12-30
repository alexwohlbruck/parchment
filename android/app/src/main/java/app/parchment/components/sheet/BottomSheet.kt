package app.parchment.components.sheet

import app.parchment.components.ui.baseContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.predictiveBackSheet
import app.parchment.components.ui.rememberPredictiveBack
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.only
import androidx.compose.ui.platform.LocalLayoutDirection
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.shell.LocalScreenLayout
import app.parchment.components.shell.LocalShellStart
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle as paneTitleProperty
import androidx.compose.ui.semantics.semantics
import app.parchment.R
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val DETENT_GAP = 24.dp

/** Space a bar takes under the status bar, such as guidance's return bar: sheets stop below it at full. */
val LocalTopBarInset = compositionLocalOf { 0.dp }

/** Pixels of the sheet's content below the screen's bottom edge at its current height, for a footer pinned to what shows. */
val LocalSheetHiddenBottom = compositionLocalOf<() -> Float> { { 0f } }
private val MAX_WIDTH = 640.dp

/** The floating sheet's inset from the window's bottom, start and top edges. */
val FLOATING_MARGIN = 12.dp

/** The floating card's start edge and width, clear of a display cutout and any hinge; [mapStart] is where the map's clear area begins beside it. */
data class FloatingCard(val start: Dp, val width: Dp, val mapStart: Dp) {
    val end: Dp get() = start + width
}

@Composable
fun rememberFloatingCard(): FloatingCard {
    val screen = LocalScreenLayout.current
    val inset = LocalShellStart.current.takeIf { it > 0.dp }
        ?: WindowInsets.safeDrawing.only(WindowInsetsSides.Start).asPaddingValues().calculateStartPadding(LocalLayoutDirection.current)
    val margin = FLOATING_MARGIN.value
    return FloatingCard(inset + FLOATING_MARGIN, screen.cardWidth(margin, inset.value).dp, screen.cardEnd(margin, inset.value).dp)
}

@Stable
class BottomSheetState(initial: SheetDetent) {
    internal val draggable = AnchoredDraggableState(initial)

    /** Detent offsets as last laid out, for anything positioned against the sheet. */
    var offsets by mutableStateOf(DetentOffsets(0f, 0f, 0f, 0f))
        internal set

    val detent: SheetDetent get() = draggable.settledValue

    /** Where the sheet is headed while a drag or settle moves it, else [detent]. */
    val target: SheetDetent get() = draggable.targetValue

    internal val interactions = MutableInteractionSource()

    /** Settles in flight. Anchors that move under one leave the state animating for good, and it then takes every touch. */
    internal var settles by mutableIntStateOf(0)

    internal val atRest: Boolean
        get() {
            val offset = draggable.offset
            if (offset.isNaN()) return true
            val anchors = draggable.anchors
            return anchors.closestAnchor(offset)?.let { abs(anchors.positionOf(it) - offset) < 0.5f } ?: true
        }

    /** The sheet's top edge, in pixels from the top of the screen. */
    val top: Float get() = draggable.offset.takeUnless { it.isNaN() } ?: offsets.of(detent)

    /** Waits for the sheet to lay out [detent] first, so it can be called before the sheet is shown. */
    suspend fun animateTo(detent: SheetDetent) {
        snapshotFlow { draggable.anchors.hasPositionFor(detent) }.first { it }
        draggable.animateTo(detent)
    }

    /** Ctrl+Alt+S: up from the peek to half (full when there's no half), else back down to the peek. */
    suspend fun toggleRaised() {
        val anchors = draggable.anchors
        val raised = if (anchors.hasPositionFor(SheetDetent.Half)) SheetDetent.Half else SheetDetent.Full
        draggable.animateTo(if (detent == SheetDetent.Peek || detent == SheetDetent.Hidden) raised else SheetDetent.Peek)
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
    /** What TalkBack announces as the sheet appears: its view's title. */
    paneTitle: String? = null,
    /** A card of fixed width at the bottom-start corner, inset on every side, as Maps' sheet on iPad: wide layouts. */
    floating: Boolean = LocalLayoutMode.current.floating,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val card = rememberFloatingCard()
    // Tabletop: the sheet fills the half below the hinge at one height; the hinge is its boundary, so it doesn't drag.
    val tabletopTop = LocalScreenLayout.current.sheetTop?.let { with(density) { it.dp.toPx() } }
    val scope = rememberCoroutineScope()
    val margin = if (floating) with(density) { FLOATING_MARGIN.roundToPx() } else 0
    val topInset = WindowInsets.safeDrawing.getTop(density) + with(density) { LocalTopBarInset.current.roundToPx() } + margin
    val bottomInset = WindowInsets.navigationBars.getBottom(density) + margin
    val expandLabel = stringResource(R.string.general__expand)
    val collapseLabel = stringResource(R.string.general__collapse)

    // The sheet shrinks toward its bottom edge as the back gesture tracks the finger, then settles at its peek.
    val back = rememberPredictiveBack(enabled = collapseOnBack && tabletopTop == null && state.detent != SheetDetent.Peek) {
        scope.launch { state.animateTo(SheetDetent.Peek) }
    }

    BoxWithConstraints(modifier, contentAlignment = if (floating) Alignment.TopStart else Alignment.TopCenter) {
        val containerHeight = constraints.maxHeight.toFloat()
        val offsets = tabletopTop?.let { DetentOffsets(peek = it, half = it, full = it, hidden = containerHeight) } ?: with(density) {
            resolveDetentOffsets(
                containerHeight = containerHeight,
                topInset = maxOf(topInset.toFloat(), fullRatio?.let { containerHeight * (1 - it) } ?: 0f),
                peekHeight = peekHeight.toPx() + bottomInset,
                minGap = DETENT_GAP.toPx(),
                halfRatio = halfRatio ?: DEFAULT_HALF_RATIO,
                halfHeight = halfHeight?.let { it.toPx() + bottomInset },
            )
        }
        val dragged by state.interactions.collectIsDraggedAsState()
        val settled by remember(state) { derivedStateOf { state.settles == 0 && state.atRest } }
        val anchorsFree = !dragged && settled
        SideEffect {
            state.offsets = offsets
            if (!anchorsFree) return@SideEffect
            val anchors = DraggableAnchors {
                if (hideable) SheetDetent.Hidden at offsets.hidden
                SheetDetent.Peek at offsets.peek
                if (halfRatio != null || tabletopTop != null) SheetDetent.Half at offsets.half
                SheetDetent.Full at offsets.full
            }
            val draggable = state.draggable
            draggable.updateAnchors(anchors, retainedDetent(draggable.targetValue, anchors::hasPositionFor) { draggable.offset.takeUnless { it.isNaN() }?.let(anchors::closestAnchor) })
        }

        val snapFling = AnchoredDraggableDefaults.flingBehavior(state.draggable)
        val flingBehavior = remember(state, snapFling) { CountedFling(snapFling, state) }
        val wheel = remember { WheelScroll() }
        val nestedScroll = remember(state, flingBehavior) {
            SheetNestedScrollConnection(state.draggable, flingBehavior, wheel::active)
        }
        val placement = if (floating) {
            // The card's foot stays above the margin, so it grows upward from its peek rather than sliding off the screen.
            Modifier
                .padding(start = card.start)
                .offset { IntOffset(0, state.top.roundToInt()) }
                .width(card.width)
                .layout { measurable, constraints ->
                    val height = (containerHeight - state.top - bottomInset).roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
        } else {
            Modifier
                .offset { IntOffset(0, state.top.roundToInt()) }
                .widthIn(max = if (tabletopTop != null) Dp.Infinity else MAX_WIDTH)
                .fillMaxWidth()
                .height(with(density) { (containerHeight - offsets.full).toDp() })
        }
        Surface(
            modifier = placement
                .semantics {
                    paneTitle?.let { paneTitleProperty = it }
                    isTraversalGroup = true
                    if (tabletopTop == null && state.detent != SheetDetent.Full) expand(expandLabel) {
                        scope.launch { state.animateTo(SheetDetent.Full) }
                        true
                    }
                    if (tabletopTop == null && state.detent != SheetDetent.Peek) collapse(collapseLabel) {
                        scope.launch { state.animateTo(SheetDetent.Peek) }
                        true
                    }
                }
                .predictiveBackSheet(back)
                .then(wheel.modifier)
                .then(if (tabletopTop == null) Modifier.nestedScroll(nestedScroll) else Modifier)
                .anchoredDraggable(
                    state.draggable,
                    Orientation.Vertical,
                    enabled = tabletopTop == null,
                    interactionSource = state.interactions,
                    flingBehavior = flingBehavior,
                ),
            shape = if (floating) MaterialTheme.shapes.extraLarge else BottomSheetDefaults.ExpandedShape,
            color = MaterialTheme.colorScheme.baseContainer,
            shadowElevation = 6.dp,
        ) {
            Box {
                val hiddenBottom = { if (floating) 0f else (state.top - offsets.full).coerceAtLeast(0f) }
                CompositionLocalProvider(LocalSheetHiddenBottom provides hiddenBottom) { Column(content = content) }
                if (protectNavigationBar && !floating) Box(
                    Modifier
                        .offset { IntOffset(0, (containerHeight - state.top - bottomInset).roundToInt()) }
                        .fillMaxWidth()
                        .height(with(density) { bottomInset.toDp() })
                        .background(MaterialTheme.colorScheme.baseContainer),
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
    private val wheelScrolling: () -> Boolean,
) : NestedScrollConnection {
    private val expanded get() = state.requireOffset() <= state.anchors.minPosition()

    /** A finger's scroll; a mouse wheel's scrolls the list and never resizes the sheet. */
    private fun drags(source: NestedScrollSource) = source == NestedScrollSource.UserInput && !wheelScrolling()

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val delta = available.y
        return if (delta < 0 && drags(source)) Offset(0f, state.dispatchRawDelta(delta)) else Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (drags(source)) Offset(0f, state.dispatchRawDelta(available.y)) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (available.y >= 0 || expanded || wheelScrolling()) return Velocity.Zero
        state.animateTo(SheetDetent.Full)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (wheelScrolling()) return Velocity.Zero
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

/** [base], counted in [BottomSheetState.settles] while it runs. */
private class CountedFling(private val base: FlingBehavior, private val state: BottomSheetState) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        state.settles++
        try {
            return with(base) { performFling(initialVelocity) }
        } finally {
            state.settles--
        }
    }
}

/** Whether the scroll in flight came from a mouse wheel: the sheet's nested scroll can't tell from its source. */
private class WheelScroll {
    var active = false
        private set

    val modifier = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Scroll -> active = true
                    PointerEventType.Press, PointerEventType.Move -> if (event.changes.any { it.pressed }) active = false
                }
            }
        }
    }
}
