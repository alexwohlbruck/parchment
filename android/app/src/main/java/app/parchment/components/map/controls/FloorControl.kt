package app.parchment.components.map.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import app.parchment.components.ui.floatingContainer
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
        Surface(
            modifier = Modifier.width(48.dp).semantics { contentDescription = title },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.floatingContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 3.dp,
        ) {
            Column(
                Modifier.heightIn(max = 288.dp).verticalScroll(rememberScrollState()).selectableGroup().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (floor in shown.levels) FloorButton(floor.level == shown.level, floor.name, { state.showFloor(floor.level) }) {
                    Text(floor.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider(Modifier.width(24.dp).padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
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
    Box(
        Modifier
            .focusOutline(CircleShape, gap = (-2).dp)
            .size(48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(4.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.floatingContainer),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected) colors.onPrimary else colors.onSurface, content)
    }
}
