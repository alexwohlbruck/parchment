package app.parchment.components.map.placement

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

private val ARM = 12.dp

/** The fixed plus a touch-placed point aims with (`MapCrosshair.vue`): ink over a halo, so it reads on any map. */
fun DrawScope.drawPlacementCrosshair(at: Offset, ink: Color, halo: Color) {
    val arm = ARM.toPx()
    listOf(halo to 4.dp.toPx(), ink to 2.dp.toPx()).forEach { (color, width) ->
        drawLine(color, at.copy(x = at.x - arm), at.copy(x = at.x + arm), width, StrokeCap.Round)
        drawLine(color, at.copy(y = at.y - arm), at.copy(y = at.y + arm), width, StrokeCap.Round)
    }
}

/** The crosshair on its own layer over the map, at [target] while it gives one. */
@Composable
fun PlacementCrosshair(target: () -> Offset?) {
    val ink = MaterialTheme.colorScheme.onSurface
    val halo = MaterialTheme.colorScheme.surface
    Canvas(Modifier.fillMaxSize()) { target()?.let { drawPlacementCrosshair(it, ink, halo) } }
}
