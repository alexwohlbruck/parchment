package app.parchment.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** Stands in for a line of text that hasn't loaded, at the current text style's height. */
@Composable
fun TextPlaceholder(width: Dp, modifier: Modifier = Modifier) {
    val style = LocalTextStyle.current
    val (lineHeight, fontSize) = with(LocalDensity.current) { style.lineHeight.toDp() to style.fontSize.toDp() }
    Box(
        modifier
            .padding(vertical = (lineHeight - fontSize) / 2)
            .width(width)
            .height(fontSize)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
    )
}
