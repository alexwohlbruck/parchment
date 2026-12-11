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
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.AutocompleteResult
import app.parchment.types.Place
import app.parchment.lib.directions.visibleArrivalPoints
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.lib.search.getSearchResultName

/** What a stop field suggests: Current location first when it applies, then the server's places. */
data class WaypointSuggestions(
    val currentLocation: Boolean,
    val results: List<AutocompleteResult>,
    val loading: Boolean,
)

/** The big place a trip ends in and the precise places to arrive at there (`useDestinationArrivals`). */
data class DestinationArrivals(val parent: Place?, val points: List<Place>, val selectedId: String?)

/** Lists a place's arrival points, indented under it, folding a long list behind "{count} more". */
private fun LazyListScope.arrivalPoints(
    parentKey: String,
    points: List<Place>,
    expanded: Boolean,
    onExpand: () -> Unit,
    selectedId: String?,
    onPick: (Place) -> Unit,
) {
    val visible = visibleArrivalPoints(points, expanded)
    items(visible.shown, key = { "arrival-$parentKey-${it.id}" }) { point ->
        val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
        PlaceRow(
            title = getSearchResultName(point),
            description = null,
            icon = getSearchResultIconName(point),
            iconPack = if (getSearchResultIconPack(point) == "maki") IconPack.Maki else IconPack.Lucide,
            color = palette.colorFor(getSearchResultCategory(point), LocalDarkTheme.current),
            indent = true,
            checked = point.id == selectedId,
            onClick = { onPick(point) },
            modifier = Modifier.animateItem(),
        )
    }
    if (visible.hidden > 0) item(key = "arrival-$parentKey-more") {
        Text(
            rememberTranslate()("directions.moreArrivalPoints", mapOf("count" to visible.hidden.toString())),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onExpand).padding(start = 72.dp, top = 14.dp),
        )
    }
}

/** A focused, untouched destination offers the place it's in and that place's points, the chosen one checked. */
fun LazyListScope.destinationArrivals(arrivals: DestinationArrivals, expanded: Boolean, onExpand: () -> Unit, onPick: (Place) -> Unit) {
    val parent = arrivals.parent
    if (parent != null) item(key = "arrival-parent") {
        val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
        PlaceRow(
            title = getSearchResultName(parent),
            description = null,
            icon = getSearchResultIconName(parent),
            iconPack = if (getSearchResultIconPack(parent) == "maki") IconPack.Maki else IconPack.Lucide,
            color = palette.colorFor(getSearchResultCategory(parent), LocalDarkTheme.current),
            checked = parent.id == arrivals.selectedId,
            onClick = { onPick(parent) },
        )
    }
    arrivalPoints("destination", arrivals.points, expanded, onExpand, arrivals.selectedId, onPick)
}

/** The suggestions in place of the results while a stop field is being edited, as plain place rows. */
fun LazyListScope.waypointSuggestions(
    suggestions: WaypointSuggestions,
    onCurrentLocation: () -> Unit,
    onPick: (AutocompleteResult) -> Unit,
    pointsFor: (String) -> List<Place> = { emptyList() },
    expanded: Set<String> = emptySet(),
    onExpand: (String) -> Unit = {},
    onPickPoint: (Place) -> Unit = {},
    onContact: (() -> Unit)? = null,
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
    if (onContact != null) item(key = "suggestion-contact") {
        SuggestionRow(
            title = rememberTranslate()("platform.contacts.choose", emptyMap()),
            description = null,
            icon = "Contact",
            iconPack = IconPack.Lucide,
            category = null,
            onClick = onContact,
            modifier = Modifier.animateItem(),
        )
    }
    suggestions.results.forEach { result ->
        item(key = "suggestion-${result.type}-${result.id}") {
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
        arrivalPoints(result.id, pointsFor(result.id), result.id in expanded, { onExpand(result.id) }, null, onPickPoint)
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

/** An arrival point or its parent: an extra-small icon, the name alone, a check on the chosen one. */
@Composable
private fun PlaceRow(
    title: String,
    description: String?,
    icon: String,
    iconPack: IconPack,
    color: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    indent: Boolean = false,
    checked: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(start = if (indent) 56.dp else 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ItemIcon(icon = icon, iconPack = iconPack, customColor = color, size = if (indent) ItemIconSize.Xs else ItemIconSize.Sm, variant = ItemIconVariant.Solid, shape = ItemIconShape.Circle)
        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (checked) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(app.parchment.R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun SuggestionRow(
    title: String,
    description: String?,
    icon: String,
    iconPack: IconPack,
    category: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit = {},
) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick)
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
        trailing()
    }
}
