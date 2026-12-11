package app.parchment.components.directions

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon

/** The web's `ManeuverIcon`: the turn arrow drawn from the shared path data, with a roundabout's exit number inside. */
@Composable
fun ManeuverIcon(kind: ManeuverKind, modifier: Modifier = Modifier, exit: Int? = null, tint: Color = LocalContentColor.current) {
    val glyph = remember(kind) { maneuverIcon(kind) }
    val paths = remember(glyph) { PathParser().parsePathString(glyph.d).toPath() to glyph.faint?.let { PathParser().parsePathString(it).toPath() } }
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val unit = size.minDimension / MANEUVER_ICON_SIZE
        val stroke = Stroke(MANEUVER_ICON_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
        withTransform({
            scale(unit, unit, Offset.Zero)
            if (glyph.mirrored) scale(-1f, 1f, Offset(MANEUVER_ICON_SIZE / 2, 0f))
        }) {
            paths.second?.let { drawPath(it, tint.copy(alpha = tint.alpha * MANEUVER_FAINT_OPACITY), style = stroke) }
            drawPath(paths.first, tint, style = stroke)
        }
        if (kind == ManeuverKind.Roundabout && exit != null) {
            val text = measurer.measure(exit.toString(), TextStyle(fontSize = (5 * unit).toSp(), color = tint))
            drawText(text, topLeft = Offset(12 * unit - text.size.width / 2f, 11.5f * unit - text.size.height * 0.75f))
        }
    }
}
