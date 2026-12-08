package app.parchment.components.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

/**
 * Panels inside a sheet, switching on shared axis X: deeper panels come in from the end, and panels at depth 0
 * count as one. While [onBack] is set,
 * a predictive back gesture drags the panel back toward the menu and lets go to return there.
 */
@Composable
fun <T> PanelSwitch(panel: T, depth: (T) -> Int, onBack: (() -> Unit)?, content: @Composable (T) -> Unit) {
    val axis = rememberSharedAxisX()
    val back = remember { Animatable(0f) }
    val goBack by rememberUpdatedState(onBack)
    val pull = with(LocalDensity.current) { 48.dp.toPx() }
    PredictiveBackHandler(enabled = onBack != null) { events ->
        try {
            events.collect { back.snapTo(it.progress) }
            goBack?.invoke()
        } catch (e: CancellationException) {
            back.animateTo(0f)
            throw e
        }
    }
    LaunchedEffect(panel) { back.snapTo(0f) }
    AnimatedContent(
        targetState = panel,
        modifier = Modifier.graphicsLayer {
            translationX = back.value * pull
            alpha = 1f - back.value * 0.4f
        },
        transitionSpec = {
            val spec = axis.between(ahead = depth(targetState) > depth(initialState))
            (spec.targetContentEnter togetherWith spec.initialContentExit).using(SizeTransform(clip = false))
        },
        contentKey = { if (depth(it) == 0) 0 else it },
        label = "panel",
    ) { content(it) }
}

