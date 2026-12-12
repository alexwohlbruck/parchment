package app.parchment.wear.components.map

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import app.parchment.lib.map.WorldCamera
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.services.map.TileLoader
import app.parchment.wear.stores.ImageStore

/**
 * A still map in a stock `Card` for a list (31i *Previews in lists*): the crown keeps scrolling the list, a tap
 * opens the full map.
 */
/** How a screen embeds a map preview without knowing about tiles or location. */
typealias MapSlot = @Composable (content: MapContent, modifier: Modifier) -> Unit

@Composable
fun MapPreview(
    content: MapContent,
    loader: TileLoader,
    fix: MapFix?,
    images: ImageStore,
    metric: Boolean,
    open: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val state = remember(content) { MapCameraState(WorldCamera(0.5, 0.5, UNPLACED_ZOOM), following = content.follow) }
    Card(onClick = open, modifier = modifier.fillMaxWidth(), transformation = transformation) {
        MapCanvas(
            state, content, loader, fix, images, metric,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.small),
            interactive = false,
            selected = content.focus,
        )
    }
}
