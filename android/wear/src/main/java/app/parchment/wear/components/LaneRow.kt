package app.parchment.wear.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.LocalContentColor
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.laneStrokes
import app.parchment.lib.guidance.forManeuver
import app.parchment.lib.watch.WatchLane
import app.parchment.lib.watch.toPlan
import app.parchment.wear.R

private const val GLYPH_BOX = 24f
private const val GLYPH_STROKE = 2.6f
private const val DIMMED_ALPHA = 0.25f

/** Exception E10: the phone's `LaneStrip`, one arrow per approach lane, the lanes to use lit and the rest dimmed. */
@Composable
fun LaneRow(lanes: List<WatchLane>, kind: ManeuverKind, modifier: Modifier = Modifier, laneSize: Dp = 20.dp) {
    val tint = LocalContentColor.current
    val strokes = remember(lanes, kind) {
        lanes.toPlan().forManeuver(kind).lanes.map { lane -> laneStrokes(lane, kind).map { Triple(PathParser().parsePathString(it.d).toPath(), it.mirrored, it.lit) } }
    }
    val label = stringResource(R.string.guidance__lanes__label)
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterHorizontally)) {
        strokes.forEach { lane ->
            Canvas(Modifier.size(laneSize)) {
                val unit = size.minDimension / GLYPH_BOX
                val stroke = Stroke(GLYPH_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
                lane.forEach { (path, mirrored, lit) ->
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
