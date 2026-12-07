package app.parchment.components.transit.bullets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.bulletTextColor

/**
 * The web's `RouteBullet`: a line's coloured badge, a circle for one or two glyphs and a pill for a word. [color] and
 * [textColor] are GTFS hex, with or without `#`; without a colour it takes the primary with white glyphs.
 */
@Composable
fun RouteBullet(label: String, color: String?, textColor: String?, modifier: Modifier = Modifier, height: Dp = 22.dp) {
    val compact = label.length <= 2
    val background = color?.let { parseCssColor("#" + it.removePrefix("#"))?.let(::Color) } ?: MaterialTheme.colorScheme.primary
    val ink = if (color != null) parseCssColor(bulletTextColor(color, textColor))?.let(::Color) ?: MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimary
    val shape = if (compact) CircleShape else RoundedCornerShape(height * 3.5f / 14)
    Box(
        modifier
            .height(height)
            .defaultMinSize(minWidth = height)
            .background(background, shape)
            .border(1.dp, ink.copy(alpha = 0.15f), shape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
