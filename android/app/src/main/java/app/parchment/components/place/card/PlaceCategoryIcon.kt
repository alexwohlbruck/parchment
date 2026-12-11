package app.parchment.components.place.card

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.color.parseCssColor
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Place

/** A place's category colour, as a CSS string, from the server's palette. */
@Composable
fun placeCategoryColor(place: Place?): String {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    return palette.colorFor(place?.icon?.category, LocalDarkTheme.current)
}

fun cssColor(css: String): Color = parseCssColor(css)?.let(::Color) ?: Color.Unspecified

/** A place's POI icon in its category colour, as the header wears it. */
@Composable
fun PlaceCategoryIcon(place: Place?, modifier: Modifier = Modifier) {
    ItemIcon(
        icon = place?.icon?.icon ?: "MapPin",
        iconPack = if (place?.icon?.iconPack == "maki") IconPack.Maki else IconPack.Lucide,
        customColor = placeCategoryColor(place),
        size = ItemIconSize.Xs,
        variant = ItemIconVariant.Solid,
        shape = ItemIconShape.Circle,
        modifier = modifier.size(20.dp),
    )
}
