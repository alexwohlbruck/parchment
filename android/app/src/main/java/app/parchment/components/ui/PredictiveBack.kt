package app.parchment.components.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A back gesture in flight: how far it has gone ([progress] 0 → 1), the edge it started from, and how far the touch has
 * moved vertically. [exit] runs 0 → 1 after a full-screen page commits, and [left] stays set until its owner moves on.
 */
@Stable
class PredictiveBack internal constructor(internal val reduced: Boolean) {
    internal val progressAnim = Animatable(0f)
    internal val exitAnim = Animatable(0f)
    val progress: Float get() = progressAnim.value
    val exit: Float get() = exitAnim.value
    var fromLeft by mutableStateOf(true)
        internal set
    var touchDy by mutableFloatStateOf(0f)
        internal set

    /** True from the gesture's first event until it's cancelled or its commit has acted. */
    var active by mutableStateOf(false)
        internal set

    /** True once a page has animated out and is waiting for its owner to remove it. */
    var left by mutableStateOf(false)
        internal set

    internal var startY = 0f

    internal fun track(event: BackEventCompat, first: Boolean) {
        if (first) {
            fromLeft = event.swipeEdge == BackEventCompat.EDGE_LEFT
            startY = event.touchY
        }
        touchDy = event.touchY - startY
    }

    /** Puts a page that left back to rest, for when it's shown again. */
    suspend fun reset() {
        left = false
        progressAnim.snapTo(0f)
        exitAnim.snapTo(0f)
    }
}

/** What a committed gesture does with the surface it moved. */
enum class BackCommit {
    /** Sheets and panels: act, then spring back to rest as the content changes. */
    Settle,

    /** Full-screen pages: carry on out (shrink and fade), then act; the page stays gone until [PredictiveBack.reset]. */
    Exit,
}

/**
 * The one predictive back handler (23a): tracks the finger while [enabled], springs back on cancel and calls [onBack] on
 * commit, as [commit] says. Read [PredictiveBack.progress] only inside a `graphicsLayer`, so a gesture never recomposes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberPredictiveBack(enabled: Boolean, commit: BackCommit = BackCommit.Settle, onBack: () -> Unit): PredictiveBack {
    val reduced = rememberReduceMotion()
    val state = remember(reduced) { PredictiveBack(reduced) }
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.motionScheme
    val spatial: FiniteAnimationSpec<Float> = scheme.fastSpatialSpec()
    val effects: FiniteAnimationSpec<Float> = scheme.fastEffectsSpec()
    val act by rememberUpdatedState(onBack)
    PredictiveBackHandler(enabled = enabled && !state.left) { events ->
        var first = true
        try {
            events.collect { event ->
                state.track(event, first)
                first = false
                state.active = true
                state.progressAnim.snapTo(event.progress)
            }
            when (commit) {
                BackCommit.Settle -> {
                    act()
                    state.active = false
                    scope.launch { state.progressAnim.animateTo(0f, spatial) }
                }
                BackCommit.Exit -> {
                    state.exitAnim.animateTo(1f, effects)
                    state.left = true
                    act()
                    state.active = false
                }
            }
        } catch (e: CancellationException) {
            state.active = false
            scope.launch { state.progressAnim.animateTo(0f, spatial) }
            throw e
        }
    }
    return state
}

private val SHEET_SHRINK_X = 48.dp
private val SHEET_SHRINK_Y = 24.dp
private const val PAGE_SCALE = 0.1f
private const val PAGE_EXIT_SCALE = 0.1f
private val PAGE_MARGIN = 8.dp
private val PAGE_CORNER = 28.dp
private const val REDUCED_ALPHA = 0.5f

/** M3's bottom sheet: shrinks by up to 48 × 24 dp toward its bottom edge. Reduce Motion fades instead. */
fun Modifier.predictiveBackSheet(back: PredictiveBack): Modifier = graphicsLayer {
    val p = back.progress
    if (back.reduced) {
        alpha = 1f - p * REDUCED_ALPHA
        return@graphicsLayer
    }
    scaleX = 1f - p * SHEET_SHRINK_X.toPx() / size.width
    scaleY = 1f - p * SHEET_SHRINK_Y.toPx() / size.height
    transformOrigin = TransformOrigin(0.5f, 1f)
}

/**
 * M3's full-screen back: scales to 0.9 about the centre, shifts toward the finger by up to `width / 20 − 8 dp` and with
 * the touch's vertical travel by up to `height / 20 − 8 dp`, and rounds to 28 dp; a commit shrinks and fades it out.
 */
fun Modifier.predictiveBackPage(back: PredictiveBack): Modifier = graphicsLayer {
    val p = back.progress
    val e = back.exit
    if (back.reduced) {
        alpha = (1f - p * REDUCED_ALPHA) * (1f - e)
        return@graphicsLayer
    }
    if (p == 0f && e == 0f) return@graphicsLayer
    val scale = (1f - p * PAGE_SCALE) * (1f - e * PAGE_EXIT_SCALE)
    scaleX = scale
    scaleY = scale
    val maxX = size.width / 20f - PAGE_MARGIN.toPx()
    val maxY = size.height / 20f - PAGE_MARGIN.toPx()
    translationX = (if (back.fromLeft) 1f else -1f) * maxX * p
    translationY = (back.touchDy * PAGE_SCALE).coerceIn(-maxY, maxY) * p
    shape = RoundedCornerShape(PAGE_CORNER * if (e > 0f) 1f else p)
    clip = true
    alpha = 1f - e
}

/** Search results gathering back into the field: scale to 0.9 toward the top and fade to 0.3. */
fun Modifier.predictiveBackCollapse(back: PredictiveBack): Modifier = graphicsLayer {
    val p = back.progress
    alpha = 1f - p * 0.7f
    if (back.reduced) return@graphicsLayer
    val scale = 1f - p * PAGE_SCALE
    scaleX = scale
    scaleY = scale
    transformOrigin = TransformOrigin(0.5f, 0f)
}

/** A panel pulled back toward its menu: shifts 48 dp toward the finger and fades 40 %. */
fun Modifier.predictiveBackPanel(back: PredictiveBack): Modifier = graphicsLayer {
    val p = back.progress
    alpha = 1f - p * 0.4f
    if (back.reduced) return@graphicsLayer
    translationX = (if (back.fromLeft) 1f else -1f) * p * 48.dp.toPx()
}
