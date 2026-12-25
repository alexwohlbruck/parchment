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
import app.parchment.lib.directions.ROUNDABOUT_CENTER_X
import app.parchment.lib.directions.ROUNDABOUT_CENTER_Y
import app.parchment.lib.guidance.ManeuverLook
import androidx.compose.ui.text.font.FontWeight

/** The web's `ManeuverIcon`: the turn arrow drawn from the shared path data, with a roundabout's exit number inside. */
@Composable
fun ManeuverIcon(kind: ManeuverKind, modifier: Modifier = Modifier, exit: Int? = null, tint: Color = LocalContentColor.current) =
    ManeuverIcon(ManeuverLook(kind, exit = exit), modifier, tint)

/** A step's icon as driven: a roundabout drawn round to its exit, a U-turn toward the road's middle. */
@Composable
fun ManeuverIcon(look: ManeuverLook, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val glyph = remember(look) { look.glyph }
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
        look.ringLabel?.let { label ->
            val text = measurer.measure(label, TextStyle(fontSize = (5 * unit).toSp(), fontWeight = FontWeight.Bold, color = tint))
            drawText(text, topLeft = Offset(ROUNDABOUT_CENTER_X * unit - text.size.width / 2f, ROUNDABOUT_CENTER_Y * unit - text.size.height / 2f))
        }
    }
}
