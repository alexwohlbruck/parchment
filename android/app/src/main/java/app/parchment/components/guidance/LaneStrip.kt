package app.parchment.components.guidance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.laneStrokes
import app.parchment.lib.i18n.rememberTranslate

private const val GLYPH_BOX = 24f
private const val GLYPH_STROKE = 2.6f
private const val DIMMED_ALPHA = 0.25f

/** `LaneStrip`: one arrow per approach lane, the lanes to use in the content colour and the rest dimmed. */
@Composable
fun LaneStrip(plan: LanePlan, kind: ManeuverKind, modifier: Modifier = Modifier) {
    val label = rememberTranslate()("guidance.lanes.label")
    val tint = LocalContentColor.current
    val lanes = remember(plan, kind) {
        plan.lanes.map { lane -> laneStrokes(lane, kind).map { Triple(PathParser().parsePathString(it.d).toPath(), it.mirrored, it.lit) } }
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
    ) {
        lanes.forEach { strokes ->
            Canvas(Modifier.size(44.dp)) {
                val unit = size.minDimension / GLYPH_BOX
                val stroke = Stroke(GLYPH_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
                strokes.forEach { (path, mirrored, lit) ->
                    withTransform({
                        scale(unit, unit, Offset.Zero)
                        if (mirrored) scale(-1f, 1f, Offset(GLYPH_BOX / 2, 0f))
                    }) {
                        drawPath(path, if (lit) tint else tint.copy(alpha = tint.alpha * DIMMED_ALPHA), style = stroke)
                    }
                }
            }
        }
    }
}
