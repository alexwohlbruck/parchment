package app.parchment.components.directions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.directions.modeColor
import app.parchment.lib.directions.routeHex

/**
 * The web's `SegmentIcon`: a leg's mode or vehicle glyph on a circle in the line's colour, else the mode's. [ring] draws the
 * gap that sets it apart from the rail behind it.
 */
@Composable
fun SegmentIcon(
    mode: String,
    modifier: Modifier = Modifier,
    routeType: String? = null,
    lineColor: String? = null,
    lineTextColor: String? = null,
    size: Dp = 28.dp,
    ring: Color? = null,
) {
    val fill = cssColor(lineColor?.takeIf { it.isNotEmpty() }?.let(::routeHex) ?: modeColor(mode))
    val ink = lineTextColor?.takeIf { it.isNotEmpty() && !lineColor.isNullOrEmpty() }?.let { cssColor(routeHex(it)) } ?: Color.White
    Box(
        modifier.size(size).then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier).background(fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(getSegmentIcon(mode, routeType), if (size < 28.dp) 12.dp else 14.dp, tint = ink)
    }
}
