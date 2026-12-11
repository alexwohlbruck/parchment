package app.parchment.components.place.gallery

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.shimmer
import app.parchment.lib.i18n.t
import app.parchment.types.PlacePhoto
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import kotlinx.coroutines.launch

private val STRIP_HEIGHT = 120.dp
private const val DEFAULT_ASPECT = 4f / 3f
private val PHOTO_SHAPE = RoundedCornerShape(12.dp)

/** The web's `PlaceGallery`: a snapping strip of photos at their own aspect, opening a full-screen viewer. */
@Composable
fun PlaceGallery(photos: List<PlacePhoto>, placeName: String, modifier: Modifier = Modifier) {
    if (photos.isEmpty()) return
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val viewer = LocalPhotoViewer.current
    LazyRow(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().height(STRIP_HEIGHT),
    ) {
        itemsIndexed(photos, key = { index, photo -> "$index:${photo.url}" }) { index, photo ->
            val label = t(R.string.place__gallery__viewPhoto, mapOf("n" to index + 1, "total" to photos.size))
            val key = photoKey(index, photo)
            Thumbnail(photo, label, Modifier.sharedPhoto(key, visible = viewer?.current != key)) {
                viewer?.open(PhotoViewing(photos, index, placeName) { last -> scope.launch { listState.animateScrollToItem(last) } })
            }
        }
    }
}

@Composable
private fun Thumbnail(photo: PlacePhoto, label: String, shared: Modifier, onClick: () -> Unit) {
    val painter = rememberAsyncImagePainter(photo.url)
    val state by painter.state.collectAsState()
    val known = photo.width?.let { w -> photo.height?.takeIf { it > 0 }?.let { h -> (w / h).toFloat() } }
    val loaded = (state as? AsyncImagePainter.State.Success)?.painter?.intrinsicSize?.let { it.width / it.height }?.takeIf { it.isFinite() && it > 0 }
    Box(
        Modifier
            .height(STRIP_HEIGHT)
            .aspectRatio(known ?: loaded ?: DEFAULT_ASPECT)
            .clip(PHOTO_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            is AsyncImagePainter.State.Success -> Image(painter, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().then(shared))
            is AsyncImagePainter.State.Error -> Text(
                stringResource(R.string.place__gallery__failedToLoad),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(12.dp),
            )
            else -> Box(Modifier.fillMaxSize().shimmer())
        }
    }
}
