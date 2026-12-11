package app.parchment.components.map.contextmenu

import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.map.ContextMenuItem
import app.parchment.lib.map.ExternalMapService
import app.parchment.lib.map.MeasureMenuRow

/** The label and Material symbol of an item that opens a submenu; null for any other item. */
internal fun submenuOf(item: ContextMenuItem): Pair<Int, Int>? = when (item) {
    is ContextMenuItem.CopyLocation -> R.string.map__contextMenu__copyLocation to R.drawable.ic_content_copy
    is ContextMenuItem.ViewIn -> R.string.map__contextMenu__viewIn to R.drawable.ic_open_in_new
    is ContextMenuItem.EditMap -> R.string.map__contextMenu__edit to R.drawable.ic_edit
    is ContextMenuItem.Measure -> R.string.map__contextMenu__measure to R.drawable.ic_straighten
    else -> null
}

/** A submenu's rows as dropdown items: the values to copy, the map services, or the editors. */
@Composable
internal fun SubmenuItems(item: ContextMenuItem, actions: ContextMenuActions) {
    when (item) {
        is ContextMenuItem.CopyLocation -> item.values.forEach { value ->
            DropdownMenuItem(text = { Text(value.label) }, onClick = { actions.copy(value) })
        }
        is ContextMenuItem.ViewIn -> item.services.forEach { service ->
            DropdownMenuItem(text = { Text(service.brand) }, leadingIcon = { ServiceIcon(service) }, onClick = { actions.viewIn(service) })
        }
        is ContextMenuItem.EditMap -> {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.quickEdit__addPlace)) },
                leadingIcon = { LucideIcon("MapPinPlus", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                onClick = actions.addPlace,
            )
            HorizontalDivider()
            item.editors.forEach { editor -> DropdownMenuItem(text = { Text(editor.brand) }, onClick = { actions.edit(editor) }) }
        }
        is ContextMenuItem.Measure -> MeasureMenuRow.entries.forEach { row ->
            val (label, icon) = measureRowOf(row, item.measuring)
            DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { SymbolIcon(icon) }, onClick = { actions.measure(row) })
        }
        else -> Unit
    }
}

private fun measureRowOf(row: MeasureMenuRow, measuring: Boolean): Pair<Int, Int> = when (row) {
    MeasureMenuRow.Distance -> (if (measuring) R.string.measure__addMeasurement else R.string.measure__distance) to R.drawable.ic_straighten
    MeasureMenuRow.Circle -> R.string.measure__circle to R.drawable.ic_adjust
    MeasureMenuRow.TravelTime -> R.string.isochrone__title to R.drawable.ic_radar
}

/** The brand glyph in its own colour, Apple's in the text colour, and a plain map for the rest, as the web shows them. */
@Composable
private fun ServiceIcon(service: ExternalMapService) {
    val (icon, tint) = when (service) {
        ExternalMapService.Osm -> R.drawable.ic_brand_openstreetmap to Color.Unspecified
        ExternalMapService.Google -> R.drawable.ic_brand_googlemaps to Color.Unspecified
        ExternalMapService.Apple -> R.drawable.ic_brand_apple to MaterialTheme.colorScheme.onSurface
        else -> R.drawable.ic_map to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(painterResource(icon), contentDescription = null, tint = tint)
}

/** The leading symbol and label of the directions items. */
internal fun actionOf(item: ContextMenuItem): Pair<Int, Int>? = when (item) {
    ContextMenuItem.DirectionsTo -> R.string.directions__directionsHere to R.drawable.ic_directions
    ContextMenuItem.DirectionsFrom -> R.string.directions__planRouteFromHere to R.drawable.ic_trip_origin
    ContextMenuItem.AddStop -> R.string.directions__addStop to R.drawable.ic_add_location_alt
    else -> null
}

@Composable
internal fun SymbolIcon(icon: Int, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Icon(painterResource(icon), contentDescription = null, tint = tint)
