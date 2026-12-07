package app.parchment.components.directions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.AutocompleteResult

/** What a stop field suggests: Current location first when it applies, then the server's places. */
data class WaypointSuggestions(
    val currentLocation: Boolean,
    val results: List<AutocompleteResult>,
    val loading: Boolean,
)

/** The suggestions in place of the results while a stop field is being edited, as plain place rows. */
fun LazyListScope.waypointSuggestions(
    suggestions: WaypointSuggestions,
    onCurrentLocation: () -> Unit,
    onPick: (AutocompleteResult) -> Unit,
) {
    if (suggestions.currentLocation) item(key = "suggestion-current-location") {
        val t = rememberTranslate()
        SuggestionRow(
            title = t("directions.currentLocation", emptyMap()),
            description = t("directions.useCurrentLocation", emptyMap()),
            icon = "LocateFixed",
            iconPack = IconPack.Lucide,
            category = null,
            onClick = onCurrentLocation,
            modifier = Modifier.animateItem(),
        )
    }
    items(suggestions.results, key = { "suggestion-${it.type}-${it.id}" }) { result ->
        SuggestionRow(
            title = result.title,
            description = result.description,
            icon = result.icon ?: "MapPin",
            iconPack = if (result.iconPack == "maki") IconPack.Maki else IconPack.Lucide,
            category = result.iconCategory ?: "default",
            onClick = { onPick(result) },
            modifier = Modifier.animateItem(),
        )
    }
    val empty = !suggestions.currentLocation && suggestions.results.isEmpty()
    if (empty) item(key = "suggestion-state") {
        Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
            if (suggestions.loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else Text(
                rememberTranslate()("directions.noResults", emptyMap()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SuggestionRow(
    title: String,
    description: String?,
    icon: String,
    iconPack: IconPack,
    category: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ItemIcon(
            icon = icon,
            iconPack = iconPack,
            customColor = category?.let { palette.colorFor(it, LocalDarkTheme.current) },
            size = ItemIconSize.Sm,
            variant = ItemIconVariant.Solid,
            shape = ItemIconShape.Circle,
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            description?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
