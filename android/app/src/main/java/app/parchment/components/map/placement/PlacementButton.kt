package app.parchment.components.map.placement

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The button that places a point at the crosshair (Google Maps' Add point), at the bottom end of the map left above
 * [visibleBottom], in view pixels.
 */
@Composable
fun BoxScope.PlacementButton(
    visible: Boolean,
    label: String,
    @DrawableRes icon: Int,
    visibleBottom: () -> Float,
    containerHeight: Float,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .offset { IntOffset(0, (visibleBottom() - containerHeight).roundToInt()) }
            .padding(end = 16.dp, bottom = 16.dp),
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        ExtendedFloatingActionButton(
            onClick = { if (enabled) onClick() },
            icon = { Icon(painterResource(icon), contentDescription = null) },
            text = { Text(label) },
            modifier = Modifier.semantics { contentDescription = label },
            containerColor = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}
