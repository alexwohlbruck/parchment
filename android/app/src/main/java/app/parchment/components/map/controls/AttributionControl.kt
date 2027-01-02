package app.parchment.components.map.controls

import app.parchment.components.ui.onFloatingContainer
import app.parchment.components.ui.floatingContainer
import app.parchment.components.map.engine.MapEngine
import app.parchment.LocalAppContainer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R

/**
 * The map's attribution ("i") as one of the map controls: a small `surfaceContainer` disc at the controls' elevation with
 * an "i" drawn in the theme, replacing MapLibre's bitmap. A tap opens About, which lists them. With [googleMark],
 * Google's mark sits beside it, as the Map Tiles API's policies require while Photorealistic 3D Tiles draw.
 */
@Composable
fun AttributionControl(engine: MapEngine, modifier: Modifier = Modifier, googleMark: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        AttributionButton(engine)
        if (googleMark) {
            Text(
                GOOGLE_MARK,
                style = MaterialTheme.typography.labelLarge.copy(shadow = Shadow(Color.Black.copy(alpha = 0.7f), blurRadius = 4f)),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun AttributionButton(engine: MapEngine) {
    val about = LocalAppContainer.current.aboutStore
    DisposableEffect(engine, about) {
        about.mapAttributions.value = engine::attributions
        onDispose { about.mapAttributions.value = { emptyList() } }
    }
    val label = stringResource(R.string.map__controls__mapInfo)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClickLabel = label, role = Role.Button) { about.open.value = true }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.floatingContainer,
            contentColor = MaterialTheme.colorScheme.onFloatingContainer,
            shadowElevation = 3.dp,
        ) {
            val ink = MaterialTheme.colorScheme.onFloatingContainer
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(20.dp)) {
                    val x = size.width / 2
                    drawCircle(ink, 1.5.dp.toPx(), Offset(x, 5.dp.toPx()))
                    drawLine(ink, Offset(x, 8.75.dp.toPx()), Offset(x, 15.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

private const val GOOGLE_MARK = "Google"
