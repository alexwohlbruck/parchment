package app.parchment.components.ui

import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Panels inside a sheet, switching on shared axis X: deeper panels come in from the end, and panels at depth 0
 * count as one. While [onBack] is set,
 * a predictive back gesture drags the panel back toward the menu and lets go to return there.
 */
@Composable
fun <T> PanelSwitch(panel: T, depth: (T) -> Int, onBack: (() -> Unit)?, content: @Composable (T) -> Unit) {
    val axis = rememberSharedAxisX()
    val back = rememberPredictiveBack(enabled = onBack != null) { onBack?.invoke() }
    AnimatedContent(
        targetState = panel,
        modifier = Modifier.predictiveBackPanel(back),
        transitionSpec = {
            val spec = axis.between(ahead = depth(targetState) > depth(initialState))
            (spec.targetContentEnter togetherWith spec.initialContentExit).using(SizeTransform(clip = false))
        },
        contentKey = { if (depth(it) == 0) 0 else it },
        label = "panel",
    ) { content(it) }
}

