package app.parchment.components.map.layers

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.Card
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.mapstyle.Basemap

private val Basemap.icon
    get() = when (this) {
        Basemap.Standard -> R.drawable.ic_map
        Basemap.Hybrid -> R.drawable.ic_layers
        Basemap.Satellite -> R.drawable.ic_satellite_alt
    }

private val Basemap.label
    get() = when (this) {
        Basemap.Standard -> R.string.layers__selector__basemaps__standard
        Basemap.Hybrid -> R.string.layers__selector__basemaps__hybrid
        Basemap.Satellite -> R.string.layers__selector__basemaps__aerial
    }

/** Three equal tiles, single selection; Hybrid and Aerial wait for an imagery source. */
@Composable
fun BasemapPicker(selected: Basemap, imageryAvailable: Boolean, onSelect: (Basemap) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (basemap in Basemap.entries) {
            val isSelected = basemap == selected
            val enabled = basemap == Basemap.Standard || imageryAvailable
            val name = stringResource(basemap.label)
            val description = t(R.string.layers__selector__switchBasemap, mapOf("name" to name))
            OptionCard(
                selected = isSelected,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(64.dp)
                    .clip(CardDefaults.outlinedShape)
                    .selectable(isSelected, enabled = enabled, role = Role.RadioButton) { if (!isSelected) onSelect(basemap) }
                    .semantics { contentDescription = description },
            ) {
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(painterResource(basemap.icon), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(name, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

/** A selectable outlined card: the selected one takes the secondary container and a primary outline. */
@Composable
fun OptionCard(
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        colors = when {
            selected -> CardDefaults.cardColors(containerColor = colors.secondaryContainer, contentColor = colors.onSecondaryContainer)
            enabled -> CardDefaults.cardColors(containerColor = colors.groupedContainer)
            else -> CardDefaults.cardColors(containerColor = colors.groupedContainer, contentColor = colors.onSurface.copy(alpha = DISABLED_ALPHA))
        },
        border = if (selected) BorderStroke(2.dp, colors.primary) else null,
        content = content,
    )
}
