package app.parchment.components.map.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.map.MapCanvasState

@Composable
fun CompassControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = state.isRotated,
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier,
    ) {
        MapControlButton(onClick = state::resetNorth) {
            Icon(
                painterResource(R.drawable.ic_navigation),
                contentDescription = stringResource(R.string.map__controls__resetNorth),
                modifier = Modifier.rotate(-state.bearing),
            )
        }
    }
}
