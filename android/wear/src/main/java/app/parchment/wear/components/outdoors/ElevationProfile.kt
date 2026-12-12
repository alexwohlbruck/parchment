package app.parchment.wear.components.outdoors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.parchment.lib.outdoors.RouteElevation
import app.parchment.lib.units.formatElevation
import app.parchment.wear.R
import app.parchment.wear.components.t

/**
 * Exception E8: heights along a route as a filled area in the primary colour at 30 %, where you are as a 2 dp line,
 * and the highest and lowest as two labels.
 */
@Composable
fun ElevationProfile(profile: RouteElevation, metric: Boolean, modifier: Modifier = Modifier, position: Double? = null) {
    val fill = MaterialTheme.colorScheme.primary
    val marker = MaterialTheme.colorScheme.onSurface
    val description = climbText(profile, metric)
    Box(modifier.fillMaxWidth().height(HEIGHT).clearAndSetSemantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(HEIGHT)) {
            val span = maxOf(profile.highest - profile.lowest, MIN_SPAN)
            val floor = profile.lowest - span * 0.1
            val top = span * 1.2
            fun x(d: Double) = (d / profile.length * size.width).toFloat()
            fun y(e: Double) = (size.height - (e - floor) / top * size.height).toFloat()
            val area = Path().apply {
                moveTo(0f, size.height)
                profile.distances.zip(profile.elevations).forEach { (d, e) -> lineTo(x(d), y(e)) }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(area, fill.copy(alpha = 0.3f))
            position?.let { s -> drawLine(marker, Offset(x(s), 0f), Offset(x(s), size.height), strokeWidth = 2.dp.toPx()) }
        }
        Text(formatElevation(profile.highest, metric), Modifier.align(Alignment.TopStart), style = MaterialTheme.typography.labelSmall)
        Text(formatElevation(profile.lowest, metric), Modifier.align(Alignment.BottomStart), style = MaterialTheme.typography.labelSmall)
    }
}

/** *↑ 320 m ↓ 140 m*. */
@Composable
fun climbText(profile: RouteElevation, metric: Boolean): String =
    t(R.string.watch__route__ascent, "ascent" to formatElevation(profile.ascent, metric), "descent" to formatElevation(profile.descent, metric))

private val HEIGHT = 56.dp
private const val MIN_SPAN = 20.0
