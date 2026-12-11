package app.parchment.components.map.markers

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp

private const val LOOP_MS = 2_500

/** A live plate's pulse: a disc 1.6 × [plate], growing 0.9 → 1.8 while fading 0.35 → 0 over the first 70 % of a 2.5 s loop. */
@Composable
fun LivePulse(color: Color, plate: Dp) {
    val progress by rememberInfiniteTransition(label = "live-pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 0 using LinearEasing
                1f at (LOOP_MS * 0.7f).toInt()
                1f at LOOP_MS
            },
            RepeatMode.Restart,
        ),
        label = "live-pulse-progress",
    )
    Box(
        Modifier.requiredSize(plate * 1.6f).graphicsLayer {
            val scale = 0.9f + 0.9f * progress
            scaleX = scale
            scaleY = scale
            alpha = 0.35f * (1f - progress)
        }.background(color, CircleShape),
    )
}
