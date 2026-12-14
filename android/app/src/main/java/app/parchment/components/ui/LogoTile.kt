package app.parchment.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter

/**
 * A brand's logo on the white it was drawn for, in light and dark, with a hairline edge. [fallback] shows while it
 * loads and when it fails; with none, a failed logo takes no space.
 */
@Composable
fun LogoTile(
    url: String,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    fallback: (@Composable () -> Unit)? = null,
) {
    val painter = rememberAsyncImagePainter(url)
    val state by painter.state.collectAsState()
    val loaded = state is AsyncImagePainter.State.Success
    if (state is AsyncImagePainter.State.Error) {
        fallback?.invoke()
        return
    }
    Box(modifier.size(size).clip(shape)) {
        if (!loaded) fallback?.invoke() ?: Box(Modifier.fillMaxSize().shimmer())
        AnimatedVisibility(loaded, enter = fadeIn(tween(200))) {
            Image(
                painter,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .background(LOGO_BACKING)
                    .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape)
                    .padding(size / 10),
            )
        }
    }
}

private val LOGO_BACKING = Color.White
