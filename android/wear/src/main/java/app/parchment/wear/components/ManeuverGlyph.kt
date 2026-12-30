package app.parchment.wear.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import app.parchment.lib.directions.MANEUVER_FAINT_OPACITY
import app.parchment.lib.directions.MANEUVER_ICON_SIZE
import app.parchment.lib.directions.MANEUVER_ICON_STROKE
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon

/**
 * Exception E3: the app's turn arrow from the shared path data, as a stock [Icon] tinted like any other, with a
 * roundabout's [exit] inside it as the phone draws it.
 */
@Composable
fun ManeuverGlyph(kind: ManeuverKind, contentDescription: String?, modifier: Modifier = Modifier, exit: Int? = null) {
    val vector = remember(kind) { maneuverVector(kind) }
    if (kind != ManeuverKind.Roundabout || exit == null) return Icon(vector, contentDescription, modifier)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val unit = maxWidth / MANEUVER_ICON_SIZE
        Icon(vector, contentDescription, Modifier.fillMaxSize())
        Text(
            exit.toString(),
            Modifier.offset(y = unit * EXIT_RAISE),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = with(LocalDensity.current) { (unit * EXIT_SIZE).toSp() }),
            color = LocalContentColor.current,
        )
    }
}

/** The exit number's size and lift above the glyph's centre, in the glyph's 24-unit box. */
private const val EXIT_SIZE = 5f
private const val EXIT_RAISE = -2f

fun maneuverKindOf(id: String?): ManeuverKind? = ManeuverKind.entries.firstOrNull { it.id == id }

private fun maneuverVector(kind: ManeuverKind): ImageVector {
    val glyph = maneuverIcon(kind)
    val size = MANEUVER_ICON_SIZE
    return ImageVector.Builder("maneuver-${kind.id}", size.dp, size.dp, size, size).apply {
        group(scaleX = if (glyph.mirrored) -1f else 1f, pivotX = size / 2) {
            glyph.faint?.let { stroke(it, MANEUVER_FAINT_OPACITY) }
            stroke(glyph.d, 1f)
        }
    }.build()
}

private fun ImageVector.Builder.stroke(d: String, alpha: Float) = addPath(
    pathData = PathParser().parsePathString(d).toNodes(),
    stroke = SolidColor(Color.Black),
    strokeAlpha = alpha,
    strokeLineWidth = MANEUVER_ICON_STROKE,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
)
