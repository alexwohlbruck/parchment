package app.parchment.components.map.controls

import app.parchment.components.ui.floatingContainer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import androidx.compose.foundation.shape.CircleShape
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.ui.focusOutline
import app.parchment.components.map.MapCanvasState

/** The web's `ZoomControl`: zoom in over zoom out in one capsule split by a hairline, as Google Maps' on tablets. */
@Composable
fun ZoomControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.width(48.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.floatingContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 3.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZoomButton(R.drawable.ic_add, stringResource(R.string.map__controls__zoomIn)) { state.zoomBy(1.0) }
            HorizontalDivider(Modifier.width(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
            ZoomButton(R.drawable.ic_remove, stringResource(R.string.map__controls__zoomOut)) { state.zoomBy(-1.0) }
        }
    }
}

@Composable
private fun ZoomButton(icon: Int, label: String, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick = onClick, Modifier.focusOutline(CircleShape, gap = (-2).dp).size(48.dp)) {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}
