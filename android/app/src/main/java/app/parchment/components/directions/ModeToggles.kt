package app.parchment.components.directions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.MODE_ICONS
import app.parchment.lib.directions.PICKABLE_MODES
import app.parchment.lib.directions.TravelTime
import app.parchment.lib.directions.toggleMode
import app.parchment.types.SelectedMode

private val MODE_LABELS = mapOf(
    SelectedMode.MULTI to "directions.tripModes.all",
    SelectedMode.WALKING to "directions.tripModes.walking",
    SelectedMode.BIKING to "directions.tripModes.cycling",
    SelectedMode.TRANSIT to "directions.tripModes.transit",
    SelectedMode.DRIVING to "directions.tripModes.driving",
)

/**
 * The web's `ModeToggles` as an M3 Expressive connected button group: All on its own, a divider, then walking, cycling,
 * transit and driving, any mix of them on at once. With [times], each shows its travel time under the icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModeToggles(selection: List<String>, times: Map<String, TravelTime>?, onSelect: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val minHeight = if (times != null) 52.dp else 40.dp
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeButton(SelectedMode.MULTI, selection.isEmpty(), times?.get(SelectedMode.MULTI), ToggleButtonDefaults.shapesFor(minHeight), minHeight) {
            onSelect(emptyList())
        }
        VerticalDivider(Modifier.height(24.dp).padding(horizontal = 4.dp))
        PICKABLE_MODES.forEachIndexed { index, mode ->
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                PICKABLE_MODES.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ModeButton(mode, mode in selection, times?.get(mode), shapes, minHeight) { onSelect(toggleMode(selection, mode)) }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.ModeButton(
    mode: String,
    checked: Boolean,
    time: TravelTime?,
    shapes: ToggleButtonShapes,
    minHeight: Dp,
    onClick: () -> Unit,
) {
    val t = rememberTranslate()
    val label = t(MODE_LABELS.getValue(mode), emptyMap())
    ToggleButton(
        checked = checked,
        onCheckedChange = { onClick() },
        shapes = shapes,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        modifier = Modifier
            .weight(1f)
            .heightIn(min = minHeight)
            .alpha(if (time == TravelTime.None) 0.4f else 1f)
            .semantics { contentDescription = label },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LucideIcon(MODE_ICONS.getValue(mode), 18.dp)
            if (time != null) TravelTimeLabel(time, Modifier.padding(top = 2.dp))
        }
    }
}
