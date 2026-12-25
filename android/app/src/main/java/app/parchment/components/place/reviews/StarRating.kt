package app.parchment.components.place.reviews

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import kotlin.math.roundToInt

internal val starColor = Color(PaletteHue.Amber.shade(400))

/** Five stars filled to the 0–1 [rating] rounded to whole stars, as the web's `StarRating`. */
@Composable
fun StarRating(rating: Double, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    val filled = (rating * 5).roundToInt()
    val label = String.format(LocalConfiguration.current.locales[0], "%.1f / 5", rating * 5)
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        for (i in 1..5) {
            Icon(
                painterResource(if (i <= filled) R.drawable.ic_star else R.drawable.ic_star_outline),
                contentDescription = null,
                tint = if (i <= filled) starColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(size),
            )
        }
    }
}
