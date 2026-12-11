package app.parchment.components.directions

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.i18n.rememberTranslate

private const val CYCLE_MS = 1600
private val EASE = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * The web's `DirectionsLoading`: a short route whose line draws in while a dot glides from the start to the end, over
 * "Finding trips…". With animations off, the track stands still.
 */
@Composable
fun DirectionsLoading(modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val still = rememberReduceMotion()
    val cycle by rememberInfiniteTransition(label = "finding").animateFloat(
        0f, 1f, infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing), RepeatMode.Restart), label = "cycle",
    )
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val background = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Canvas(Modifier.size(150.dp, 14.dp)) {
            val mid = size.height / 2
            val start = 1.dp.toPx()
            val end = size.width - 1.dp.toPx()
            drawLine(muted.copy(alpha = 0.2f), Offset(start, mid), Offset(end, mid), 2.dp.toPx(), StrokeCap.Round)
            if (!still) {
                // The line draws over the first 55 %, holds, then fades; the dot travels with its tip.
                val travel = EASE.transform((cycle / 0.55f).coerceAtMost(1f))
                val fade = if (cycle > 0.78f) 1 - (cycle - 0.78f) / 0.22f else 1f
                val tip = start + (end - start) * travel
                drawLine(primary.copy(alpha = fade), Offset(start, mid), Offset(tip, mid), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(primary.copy(alpha = 0.16f * fade), 9.dp.toPx(), Offset(tip, mid))
                drawCircle(primary.copy(alpha = fade), 5.dp.toPx(), Offset(tip, mid))
            }
            drawCircle(primary, 3.5.dp.toPx(), Offset(3.5.dp.toPx(), mid))
            drawCircle(background, 3.5.dp.toPx(), Offset(size.width - 3.5.dp.toPx(), mid))
            drawCircle(muted.copy(alpha = 0.45f), 2.5.dp.toPx(), Offset(size.width - 3.5.dp.toPx(), mid), style = Stroke(2.dp.toPx()))
        }
        Text(t("directions.findingTrips", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = muted)
    }
}
