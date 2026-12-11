package app.parchment.components.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/** A number or time that slides up to its next value, as a departure board's digits turn over. Still with Reduce Motion. */
@Composable
fun TickingText(text: String, style: TextStyle, color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    if (rememberReduceMotion()) {
        Text(text, style = style, color = color, maxLines = 1, modifier = modifier)
        return
    }
    AnimatedContent(
        text,
        modifier,
        transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) },
        label = "ticking",
    ) { Text(it, style = style, color = color, maxLines = 1) }
}
