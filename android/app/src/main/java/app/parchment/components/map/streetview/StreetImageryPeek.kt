package app.parchment.components.map.streetview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.streetview.StreetOpenRequest
import app.parchment.types.Coordinates
import app.parchment.types.StreetImageryPreview
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException

private const val PEEK_RISE_DP = 8

/** The nearest street image to [at], or null while loading, when there's none, or on any failure. */
@Composable
fun rememberStreetImagery(at: Coordinates?): StreetImageryPreview? {
    val service = LocalAppContainer.current.streetImageryService
    var preview by remember { mutableStateOf<StreetImageryPreview?>(null) }
    LaunchedEffect(at) {
        preview = null
        preview = at?.let {
            try {
                service.preview(it)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
    return preview
}

/**
 * `StreetImageryPeek.vue` as Google Maps' Street View thumbnail: a 128 × 80 card over the map with the nearest
 * image to the place [at] and a street view badge. Tapping opens street view facing the place.
 */
@Composable
fun StreetImageryPeek(at: Coordinates?, visible: Boolean, onOpen: (StreetOpenRequest) -> Unit, modifier: Modifier = Modifier) {
    val preview = rememberStreetImagery(at)
    val streetView = LocalStreetView.current
    var failed by remember(preview?.imageId) { mutableStateOf(false) }
    var loaded by remember(preview?.imageId) { mutableStateOf(false) }
    val rise = { full: Int -> PEEK_RISE_DP * full / 80 }
    AnimatedVisibility(
        visible && preview != null && !failed,
        modifier,
        enter = fadeIn(tween(300, easing = LinearOutSlowInEasing)) + slideInVertically(tween(300, easing = LinearOutSlowInEasing), rise),
        exit = fadeOut(tween(200, easing = FastOutLinearInEasing)) + slideOutVertically(tween(200, easing = FastOutLinearInEasing), rise),
    ) {
        val shown = preview ?: return@AnimatedVisibility
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.95f else 1f, label = "press")
        val imageAlpha by animateFloatAsState(if (loaded) 1f else 0f, tween(500), label = "image")
        val label = rememberTranslate()("streetView.previewLabel")
        var bounds by remember { mutableStateOf<Rect?>(null) }
        ElevatedCard(
            onClick = {
                streetView.origin = bounds?.let { StreetOrigin(it, shown.thumbUrl) }
                onOpen(StreetOpenRequest(shown.imageId, shown.position, at))
            },
            interactionSource = interaction,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .size(128.dp, 80.dp)
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .scale(scale)
                .semantics { contentDescription = label },
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = shown.thumbUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = true },
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = imageAlpha
                        val settle = 1.04f - 0.04f * imageAlpha
                        scaleX = settle
                        scaleY = settle
                    },
                )
                Box(
                    Modifier.align(Alignment.BottomStart).padding(6.dp).size(20.dp).background(Color.Black.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_streetview), null, Modifier.size(14.dp), tint = Color.White)
                }
            }
        }
    }
}

/** The Route preview step's photo (`PreviewStepCard`): a 16:9 card with the nearest image to [at], opening street view. */
@Composable
fun StreetStepImage(at: Coordinates?, onOpen: (StreetOpenRequest) -> Unit, modifier: Modifier = Modifier) {
    val preview = rememberStreetImagery(at) ?: return
    var failed by remember(preview.imageId) { mutableStateOf(false) }
    var loaded by remember(preview.imageId) { mutableStateOf(false) }
    if (failed) return
    val imageAlpha by animateFloatAsState(if (loaded) 1f else 0f, tween(300), label = "image")
    val label = rememberTranslate()("guidance.preview.streetView")
    Card(
        onClick = { onOpen(StreetOpenRequest(preview.imageId, preview.position)) },
        shape = MaterialTheme.shapes.large,
        modifier = modifier.aspectRatio(16f / 9f).semantics { contentDescription = label },
    ) {
        AsyncImage(
            model = preview.thumbUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onSuccess = { loaded = true },
            onError = { failed = true },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = imageAlpha },
        )
    }
}
