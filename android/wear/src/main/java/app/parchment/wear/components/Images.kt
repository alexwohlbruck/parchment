package app.parchment.wear.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.Icon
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
