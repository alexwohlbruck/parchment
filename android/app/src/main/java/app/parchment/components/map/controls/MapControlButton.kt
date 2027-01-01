package app.parchment.components.map.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.floatingContainer
import app.parchment.components.ui.focusOutline

/** The grid all controls over the map share; see docs/native/design/android.md. */
object MapControlMetrics {
    val size = 48.dp
    val prominentSize = 56.dp
    val prominentCorner = 16.dp
    val spacing = 8.dp
    val elevation = 3.dp
}

private val PRESSED_CORNER = 12.dp

/** A round button over the map that squares off under the finger. [selected] tints one that is on. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MapControlButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = MapControlMetrics.size,
    corner: Dp = size / 2,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val rounding by animateDpAsState(if (pressed) PRESSED_CORNER else corner, motion.fastSpatialSpec(), label = "corner")
    val container by animateColorAsState(if (selected) colors.primaryContainer else colors.floatingContainer, motion.defaultEffectsSpec(), label = "container")
    val ink by animateColorAsState(if (selected) colors.onPrimaryContainer else colors.onSurface, motion.defaultEffectsSpec(), label = "ink")
    val shape = RoundedCornerShape(rounding.coerceAtLeast(0.dp))
    Surface(
        onClick = onClick,
        modifier = modifier.focusOutline(shape).size(size).semantics { role = Role.Button },
        shape = shape,
        color = container,
        contentColor = ink,
        shadowElevation = MapControlMetrics.elevation,
        interactionSource = interactions,
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

/** Controls that belong together in one capsule, as wide as a [MapControlButton]. */
@Composable
fun MapControlGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.width(MapControlMetrics.size),
        shape = RoundedCornerShape(MapControlMetrics.size / 2),
        color = MaterialTheme.colorScheme.floatingContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = MapControlMetrics.elevation,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}
