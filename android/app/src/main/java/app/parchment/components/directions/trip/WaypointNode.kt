package app.parchment.components.directions.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.parchment.components.library.iconPackOf
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant

enum class WaypointNodeSize { Rail, Bar }

/**
 * The web's `WaypointNode`: a stop's icon on the timeline rail (28 dp) or the strip's bar (20 dp), or a hollow ring for an
 * origin with no icon of its own. [ring] is the surface the rail runs over, which keeps a gap around the node.
 */
@Composable
fun WaypointNode(stop: TripStop, size: WaypointNodeSize, modifier: Modifier = Modifier, ring: Color = MaterialTheme.colorScheme.surfaceContainerLow) {
    val rail = size == WaypointNodeSize.Rail
    val tile = if (rail) 28.dp else 20.dp
    if (stop.role != app.parchment.lib.directions.WaypointRole.Origin || stop.ownIcon) {
        ItemIcon(
            icon = stop.icon,
            modifier = modifier.size(tile).then(if (rail) Modifier.border(2.dp, ring, CircleShape) else Modifier),
            iconPack = iconPackOf(stop.iconPack),
            customColor = stop.customColor,
            size = if (rail) ItemIconSize.Sm else ItemIconSize.Xs,
            variant = ItemIconVariant.Solid,
            shape = ItemIconShape.Circle,
        )
    } else {
        Box(modifier.size(tile), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(if (rail) 16.dp else 10.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), CircleShape),
            )
        }
    }
}
