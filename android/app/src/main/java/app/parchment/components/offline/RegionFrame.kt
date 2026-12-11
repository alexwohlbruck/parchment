package app.parchment.components.offline

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** The square covers this share of the shorter side of the visible map. */
private const val SIDE_FRACTION = 0.8f
private const val DIM_ALPHA = 0.35f

/** The square in pixels, centred in the map between [top] and [bottom]. */
fun regionFrameSquare(width: Float, top: Float, bottom: Float): Rect {
    val height = (bottom - top).coerceAtLeast(0f)
    val side = minOf(width, height) * SIDE_FRACTION
    val center = Offset(width / 2, top + height / 2)
    return Rect(center.x - side / 2, center.y - side / 2, center.x + side / 2, center.y + side / 2)
}

/** `RegionFrame.vue`: the square an area is framed with, fixed over a dimmed map; its border turns the error colour while too large. */
@Composable
fun RegionFrame(tooLarge: Boolean, top: () -> Float, bottom: () -> Float, modifier: Modifier = Modifier) {
    val border by animateColorAsState(if (tooLarge) MaterialTheme.colorScheme.error else Color.White, label = "frame-border")
    Canvas(modifier.fillMaxSize()) {
        val square = regionFrameSquare(size.width, top(), bottom())
        val radius = CornerRadius(16.dp.toPx())
        val dim = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(square, radius))
        }
        drawPath(dim, Color.Black.copy(alpha = DIM_ALPHA))
        val stroke = 2.dp.toPx()
        drawRoundRect(
            border,
            topLeft = square.topLeft + Offset(stroke / 2, stroke / 2),
            size = Size(square.width - stroke, square.height - stroke),
            cornerRadius = CornerRadius(radius.x - stroke / 2),
            style = Stroke(stroke),
        )
    }
}
