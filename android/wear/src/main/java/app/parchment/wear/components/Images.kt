package app.parchment.wear.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
import app.parchment.lib.watch.WatchSnapshotRequest
import app.parchment.wear.stores.ImageStore

@Composable
private fun rememberImage(images: ImageStore, key: String?): Bitmap? {
    images.versions.collectAsStateWithLifecycle().value
    val version = key?.let { images.version(it) }
    val bitmap by produceState<Bitmap?>(null, key, version) { value = key?.takeIf { version != null }?.let { images.bitmap(it) } }
    return bitmap
}

/** Exception E4: a friend's picture the phone sent, clipped round, else the stock person icon. */
@Composable
fun Avatar(images: ImageStore, key: String?, size: Dp, modifier: Modifier = Modifier) {
    val bitmap = rememberImage(images, key)
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), null, modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        Icon(Icons.Filled.AccountCircle, null, modifier.size(size))
    }
}

/** Exception E1: the phone's snapshot as a plain image, nothing at all until one has arrived. */
@Composable
fun MapSnapshot(images: ImageStore, key: String, contentDescription: String?, modifier: Modifier = Modifier) {
    val bitmap = rememberImage(images, key) ?: return
    Image(bitmap.asImageBitmap(), contentDescription, modifier.fillMaxWidth().aspectRatio(bitmap.width / bitmap.height.toFloat()))
}

/** A snapshot request sized for this watch's screen: the inner circle on a round face, 16:10 on a square one. */
@Composable
fun snapshotSize(): Triple<Int, Int, Boolean> {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val width = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val round = configuration.isScreenRound
    return Triple(width, if (round) width else width * 10 / 16, round)
}

/** Asks the phone for [request] once per key while the screen shows. */
@Composable
fun RequestSnapshot(request: WatchSnapshotRequest?, send: (WatchSnapshotRequest) -> Unit) {
    LaunchedEffect(request?.key) { request?.let(send) }
}
