package app.parchment.wear.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.parchment.lib.transit.bulletHex
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet

/** Exception E2: a transit line's bullet in its own colours, which are data; sized to the label text style. */
@Composable
fun LineBullet(name: String, colour: String?, textColour: String?, modifier: Modifier = Modifier, description: String = name) {
    val fill = Color("#${bulletHex(colour)}".toColorInt())
    val ink = Color(bulletTextColor(colour, textColour).toColorInt())
    val compact = isCompactBullet(name)
    Box(
        modifier
            .semantics { contentDescription = description }
            .defaultMinSize(minWidth = 22.dp, minHeight = 22.dp)
            .background(fill, if (compact) CircleShape else RoundedCornerShape(6.dp))
            .padding(horizontal = if (compact) 0.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
