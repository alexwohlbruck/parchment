package app.parchment.wear.components.map

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.parchment.wear.R
import kotlin.math.cos
import kotlin.math.sin

/** The map's ⓘ, inside the round screen at upper left, opening the credits the tiles need. */
@Composable
fun BoxScope.MapCreditsButton(credits: List<String>) {
    if (credits.isEmpty()) return
    var showing by remember { mutableStateOf(false) }
    val radius = LocalConfiguration.current.screenWidthDp.dp / 2 - BEZEL_MARGIN - IconButtonDefaults.ExtraSmallButtonSize / 2
    val label = stringResource(R.string.attribution__mapData)
    FilledTonalIconButton(
        onClick = { showing = true },
        modifier = Modifier
            .align(Alignment.Center)
            .offset(x = -radius * cos(ABOVE_LEFT), y = -radius * sin(ABOVE_LEFT))
            .size(IconButtonDefaults.ExtraSmallButtonSize),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f),
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Icon(Icons.Outlined.Info, label, Modifier.size(IconButtonDefaults.SmallIconSize))
    }
    AlertDialog(
        visible = showing,
        onDismissRequest = { showing = false },
        icon = { Icon(Icons.Outlined.Info, null) },
        title = { Text(label) },
    ) {
        credits.forEach { credit ->
            item { Text(credit, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private val BEZEL_MARGIN = 6.dp
/** Between Save-area and the time; below Save-area there's no room beside Search on a small watch. */
private const val ABOVE_LEFT = (40.0 * Math.PI / 180).toFloat()
