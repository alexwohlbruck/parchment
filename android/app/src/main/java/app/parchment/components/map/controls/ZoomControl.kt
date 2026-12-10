package app.parchment.components.map.controls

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
import app.parchment.components.map.MapCanvasState

/** The web's `ZoomControl`: zoom in over zoom out in one capsule split by a hairline, as Google Maps' on tablets. */
@Composable
fun ZoomControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.width(48.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 3.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = { state.zoomBy(1.0) }, Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.map__controls__zoomIn))
            }
            HorizontalDivider(Modifier.width(24.dp), color = MaterialTheme.colorScheme.outlineVariant)
            IconButton(onClick = { state.zoomBy(-1.0) }, Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.map__controls__zoomOut))
            }
        }
    }
}
