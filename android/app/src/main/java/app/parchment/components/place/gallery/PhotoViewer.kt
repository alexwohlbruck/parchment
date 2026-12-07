package app.parchment.components.place.gallery

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import app.parchment.components.ui.rememberReduceMotion
import kotlinx.coroutines.CancellationException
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
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.types.PlacePhoto
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import kotlin.math.abs
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.5f

/** What the viewer shows: [photos] opened at [start], and [onClose] told the photo it closed on. */
class PhotoViewing(val photos: List<PlacePhoto>, val start: Int, val placeName: String, val onClose: (current: Int) -> Unit)

/** Opens the app's one photo viewer, which lies over everything in the main window so a photo can fly from its thumbnail. */
@Stable
class PhotoViewerState {
    var viewing by mutableStateOf<PhotoViewing?>(null)
        private set

    /** The photo on screen, which its thumbnail hides while it's open. */
    var current by mutableStateOf<String?>(null)
        internal set

    fun open(viewing: PhotoViewing) {
        current = photoKey(viewing.start, viewing.photos[viewing.start])
        this.viewing = viewing
    }

    internal fun close(page: Int) {
        val open = viewing ?: return
        viewing = null
        current = null
        open.onClose(page)
    }
}

val LocalPhotoViewer = staticCompositionLocalOf<PhotoViewerState?> { null }

/** The layout a photo moves in between its thumbnail and the viewer. */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalPhotoTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

internal fun photoKey(index: Int, photo: PlacePhoto) = "photo:$index:${photo.url}"

/** A photo that is the same element in its thumbnail and the viewer, shown where [visible]. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedPhoto(key: String, visible: Boolean): Modifier {
    val scope = LocalPhotoTransitionScope.current ?: return this
    if (rememberReduceMotion()) return this
    return with(scope) { this@sharedPhoto.sharedElementWithCallerManagedVisibility(rememberSharedContentState(key), visible) }
}

/**
 * The full-screen pager over the open photos: pinch and double-tap to zoom, drag down, close or go back to dismiss.
 * The back gesture shrinks the photo as it tracks the finger.
 */
@Composable
fun PhotoViewerOverlay(state: PhotoViewerState) {
    val viewing = state.viewing
    var last by remember { mutableStateOf<PhotoViewing?>(null) }
    if (viewing != null) last = viewing
    AnimatedVisibility(viewing != null, enter = fadeIn(), exit = fadeOut()) {
        last?.let { ViewerContent(it, open = viewing != null, state) }
    }
}

@Composable
private fun ViewerContent(viewing: PhotoViewing, open: Boolean, state: PhotoViewerState) {
    val photos = viewing.photos
    val pager = rememberPagerState(initialPage = viewing.start) { photos.size }
    val scope = rememberCoroutineScope()
    val dismiss = remember { Animatable(0f) }
    val back = remember { Animatable(0f) }
    val close = { state.close(pager.currentPage) }
    LaunchedEffect(pager.currentPage, open) { if (open) state.current = photoKey(pager.currentPage, photos[pager.currentPage]) }
    PredictiveBackHandler(enabled = open) { events ->
        try {
            events.collect { back.snapTo(it.progress) }
            close()
        } catch (e: CancellationException) {
            back.animateTo(0f)
            throw e
        }
    }
    val fade = 1f - (abs(dismiss.value) / 1200f).coerceIn(0f, 0.7f) - back.value * 0.5f
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = fade))) {
        HorizontalPager(
            pager,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationY = dismiss.value
                val shrink = 1f - back.value * 0.15f
                scaleX = shrink
                scaleY = shrink
            },
        ) { page ->
            ZoomableImage(
                photos[page],
                viewing.placeName,
                shared = Modifier.sharedPhoto(photoKey(page, photos[page]), visible = open && page == pager.currentPage),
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
                color = PHOTO_CHROME,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            FilledTonalIconButton(onClick = close) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__close))
            }
        }
        if (photos.size > 1) Row(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        ) {
            FilledTonalIconButton(
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                enabled = pager.currentPage > 0,
            ) {
                Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(R.string.place__gallery__previousPhoto))
            }
            FilledTonalIconButton(
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                enabled = pager.currentPage < photos.lastIndex,
            ) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = stringResource(R.string.place__gallery__nextPhoto))
            }
        }
    }
}

/** The viewer's counter sits on the scrim, which is black in every scheme. */
private val PHOTO_CHROME = Color.White

@Composable
private fun ZoomableImage(photo: PlacePhoto, placeName: String, shared: Modifier, onDrag: (Float) -> Unit, onDragEnd: () -> Unit) {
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
        // Sized to the photo itself, so its shared bounds meet the thumbnail's rather than the whole screen.
        val painter = rememberAsyncImagePainter(photo.url)
        val state by painter.state.collectAsState()
        val loaded = (state as? AsyncImagePainter.State.Success)?.painter?.intrinsicSize?.let { it.width / it.height }
        val aspect = photo.width?.let { w -> photo.height?.takeIf { it > 0 }?.let { h -> (w / h).toFloat() } } ?: loaded?.takeIf { it.isFinite() && it > 0 }
        Image(
            painter = painter,
            contentDescription = photo.alt?.takeIf { it.isNotBlank() } ?: placeName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .align(Alignment.Center)
                .then(if (aspect != null) Modifier.aspectRatio(aspect) else Modifier.fillMaxSize())
                .then(shared)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
