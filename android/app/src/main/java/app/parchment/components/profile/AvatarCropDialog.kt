package app.parchment.components.profile

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.parchment.R
import app.parchment.lib.profile.CropState
import app.parchment.lib.profile.ImageSize
import app.parchment.lib.profile.MAX_ZOOM
import app.parchment.lib.profile.SourceRect
import app.parchment.lib.profile.clampCrop
import app.parchment.lib.profile.coverScale
import app.parchment.lib.profile.initialCrop
import app.parchment.lib.profile.sourceRect
import app.parchment.lib.profile.zoomAround
import kotlin.math.roundToInt

private val VIEWPORT = 256.dp

/** Frames a picked photo in a square: drag to pan, pinch or slide to zoom, like the web's `AvatarCropDialog`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AvatarCropDialog(image: Bitmap, onUse: (SourceRect) -> Unit, onDismiss: () -> Unit) {
    val viewport = with(LocalDensity.current) { VIEWPORT.toPx().toDouble() }
    val size = remember(image) { ImageSize(image.width.toDouble(), image.height.toDouble()) }
    var crop by remember(image, viewport) { mutableStateOf(initialCrop(size, viewport)) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(stringResource(R.string.profilePhoto__cropTitle)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.general__cancel))
                        }
                    },
                    actions = {
                        TextButton(onClick = { onUse(sourceRect(crop, size, viewport)) }) {
                            Text(stringResource(R.string.profilePhoto__save))
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            ) {
                CropViewport(image, size, crop, viewport) { crop = it }
                ZoomSlider(crop.zoom) { zoom -> crop = zoomAround(crop, zoom, viewport / 2, viewport / 2, size, viewport) }
            }
        }
    }
}

@Composable
private fun CropViewport(image: Bitmap, size: ImageSize, crop: CropState, viewport: Double, onCrop: (CropState) -> Unit) {
    val shape = RoundedCornerShape(percent = 28)
    val bitmap = remember(image) { image.asImageBitmap() }
    var current by remember { mutableStateOf(crop) }
    current = crop
    Box(
        Modifier
            .size(VIEWPORT)
            .clip(shape)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline, shape)
            .pointerInput(size, viewport) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val zoomed = zoomAround(current, current.zoom * zoom, centroid.x.toDouble(), centroid.y.toDouble(), size, viewport)
                    current = clampCrop(zoomed.copy(x = zoomed.x + pan.x, y = zoomed.y + pan.y), size, viewport)
                    onCrop(current)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val scale = coverScale(size, viewport) * crop.zoom
            drawImage(
                bitmap,
                dstOffset = IntOffset(crop.x.roundToInt(), crop.y.roundToInt()),
                dstSize = IntSize((size.width * scale).roundToInt(), (size.height * scale).roundToInt()),
            )
        }
    }
}

@Composable
private fun ZoomSlider(zoom: Double, onZoom: (Double) -> Unit) {
    val label = stringResource(R.string.profilePhoto__zoom)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = zoom.toFloat(),
            onValueChange = { onZoom(it.toDouble()) },
            valueRange = 1f..MAX_ZOOM.toFloat(),
            modifier = Modifier.width(VIEWPORT).semantics { contentDescription = label },
        )
        Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
