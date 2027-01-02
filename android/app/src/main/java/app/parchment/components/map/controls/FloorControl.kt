package app.parchment.components.map.controls

import app.parchment.components.ui.onFloatingContainer
import app.parchment.lib.indoor.floorColumnHeight
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.focusOutline

/** The web's `FloorControl`: the floors of the venue in view, top first, over a button for its outside. */
@Composable
fun FloorControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val focus = state.indoorFocus
    // What leaves keeps its floors while it fades.
    var last by remember { mutableStateOf(focus) }
    if (focus != null) last = focus
    AnimatedVisibility(focus != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val shown = last ?: return@AnimatedVisibility
        val title = shown.name ?: stringResource(R.string.settings__mapSettings__controls__floors)
        val scroll = rememberScrollState()
        val row = with(LocalDensity.current) { MapControlMetrics.size.toPx() }
        LaunchedEffect(shown.venue, scroll.maxValue) {
            val selected = shown.levels.indexOfFirst { it.level == shown.level }
            if (selected >= 0) scroll.scrollTo(((selected + 0.5f) * row - scroll.viewportSize / 2f).roundToInt())
        }
        MapControlGroup(Modifier.floorColumn(shown.levels.size + 1).semantics { contentDescription = title }) {
            Column(Modifier.verticalScroll(scroll).selectableGroup()) {
                for (floor in shown.levels) FloorButton(floor.level == shown.level, floor.name, { state.showFloor(floor.level) }) {
                    Text(floor.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FloorButton(shown.level == null, stringResource(R.string.settings__mapSettings__controls__exterior), { state.showFloor(null) }) {
                    Icon(painterResource(R.drawable.ic_domain), contentDescription = null, Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun FloorButton(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (selected) colors.primary else colors.primary.copy(alpha = 0f), label = "floor")
    Box(
        Modifier
            .focusOutline(CircleShape, gap = (-2).dp)
            .size(MapControlMetrics.size)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.onPrimary else colors.onFloatingContainer, content)
    }
}

private fun Modifier.floorColumn(rows: Int): Modifier = layout { measurable, constraints ->
    val height = floorColumnHeight(rows, MapControlMetrics.size.toPx(), constraints.maxHeight.toFloat()).roundToInt()
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
