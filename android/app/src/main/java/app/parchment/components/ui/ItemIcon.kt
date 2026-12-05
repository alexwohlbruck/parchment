package app.parchment.components.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.lib.color.ThemeColor
import app.parchment.styles.LocalDarkTheme

enum class ItemIconVariant { Solid, Ghost }

/** A tinted icon tile, the web's `ItemIcon`. */
@Composable
fun ItemIcon(
    @DrawableRes icon: Int,
    color: ThemeColor,
    modifier: Modifier = Modifier,
    variant: ItemIconVariant = ItemIconVariant.Ghost,
    size: Dp = 32.dp,
) {
    val dark = LocalDarkTheme.current
    val base = Color(color.shade500)
    val (tint, background) = when (variant) {
        ItemIconVariant.Solid -> Color.White to base
        ItemIconVariant.Ghost -> Color(if (dark) color.shade300 else color.shade700) to
            base.copy(alpha = if (dark) 0.2f else 0.1f)
    }
    Box(
        modifier = modifier.size(size).background(background, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.6f))
    }
}
