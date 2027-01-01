package app.parchment.components.map.controls

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import androidx.compose.foundation.shape.CircleShape
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.ui.focusOutline
import app.parchment.components.map.MapCanvasState

/** The web's `ZoomControl`: zoom in over zoom out in one capsule, as Google Maps' on tablets. */
@Composable
fun ZoomControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    MapControlGroup(modifier) {
        ZoomButton(R.drawable.ic_add, stringResource(R.string.map__controls__zoomIn)) { state.zoomBy(1.0) }
        ZoomButton(R.drawable.ic_remove, stringResource(R.string.map__controls__zoomOut)) { state.zoomBy(-1.0) }
    }
}

@Composable
private fun ZoomButton(icon: Int, label: String, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick = onClick, Modifier.focusOutline(CircleShape, gap = (-2).dp).size(MapControlMetrics.size)) {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}
