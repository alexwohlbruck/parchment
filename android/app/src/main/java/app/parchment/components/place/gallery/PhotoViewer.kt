package app.parchment.components.place.gallery

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.types.PlacePhoto
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** A full-screen pager over [photos] from [start]: pinch and double-tap to zoom, drag down or close to dismiss. */
@Composable
fun PhotoViewer(photos: List<PlacePhoto>, start: Int, placeName: String, onClose: (current: Int) -> Unit) {
    val pager = rememberPagerState(initialPage = start) { photos.size }
    val scope = rememberCoroutineScope()
    val dismiss = remember { Animatable(0f) }
    val close = { onClose(pager.currentPage) }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = close)
        val fade = 1f - (abs(dismiss.value) / 1200f).coerceIn(0f, 0.7f)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade))) {
            HorizontalPager(pager, modifier = Modifier.fillMaxSize().graphicsLayer { translationY = dismiss.value }) { page ->
                ZoomableImage(
                    photos[page],
                    placeName,
                    onDrag = { delta -> scope.launch { dismiss.snapTo(dismiss.value + delta) } },
                    onDragEnd = {
                        scope.launch {
                            if (abs(dismiss.value) > 240f) close() else dismiss.animateTo(0f)
                        }
                    },
                )
            }
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${pager.currentPage + 1} / ${photos.size}",
                    color = Color.White,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                FilledTonalIconButton(onClick = close) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general_close))
                }
            }
            if (photos.size > 1) Row(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
            ) {
                FilledTonalIconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                    enabled = pager.currentPage > 0,
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.place_gallery_previousPhoto))
                }
                FilledTonalIconButton(
                    onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                    enabled = pager.currentPage < photos.lastIndex,
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = stringResource(R.string.place_gallery_nextPhoto))
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(photo: PlacePhoto, placeName: String, onDrag: (Float) -> Unit, onDragEnd: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = DOUBLE_TAP_ZOOM
                        offset = (Offset(size.width / 2f, size.height / 2f) - tap) * (DOUBLE_TAP_ZOOM - 1)
                    }
                })
            }
            .pointerInput(Unit) {
                // Only pinches and pans of a zoomed photo; a one-finger swipe at rest belongs to the pager.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            offset = if (scale == 1f) Offset.Zero else offset + event.calculatePan()
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, delta ->
                    if (scale == 1f) {
                        change.consume()
                        onDrag(delta)
                    }
                }
            },
    ) {
        AsyncImage(
            model = photo.url,
            contentDescription = photo.alt?.takeIf { it.isNotBlank() } ?: placeName,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        )
    }
}
