package app.parchment.components.place.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.BlockHeader
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.NearbyCategory
import app.parchment.types.Place
import app.parchment.types.PlaceBrand

/** The place's brand: the server's, else read from its `brand` and `brand:wikidata` tags. */
fun placeBrand(place: Place): PlaceBrand? {
    place.brand?.let { return it }
    val tags = place.tags ?: return null
    val wikidata = tags["brand:wikidata"]?.takeIf { it.isNotEmpty() }
    val name = tags["brand"]?.takeIf { it.isNotEmpty() }
    if (wikidata == null && name == null) return null
    val key = wikidata ?: "name:${name!!.trim().lowercase().replace(Regex("\\s+"), " ")}"
    return PlaceBrand(brandKey = key, name = name ?: wikidata!!, wikidata = wikidata)
}

/** The web's `BrandSeeAllChip`: browses every place of the brand. */
@Composable
fun BrandSeeAllChip(brand: PlaceBrand, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    AssistChip(
        onClick = onClick,
        label = { Text(t("place.brand.seeAll", mapOf("name" to brand.name))) },
        leadingIcon = {
            ItemIcon("Store", size = ItemIconSize.Xs, variant = ItemIconVariant.Solid, shape = ItemIconShape.Circle, imageUrl = brand.logoUrl)
        },
        modifier = modifier,
    )
}

/** The web's `NearbyCategories`: a header, then a chip per category, each browsing places of that kind. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NearbyCategories(categories: List<NearbyCategory>, onClick: (NearbyCategory) -> Unit, modifier: Modifier = Modifier) {
    if (categories.isEmpty()) return
    val t = rememberTranslate()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlockHeader(t("place.nearby.findNearby", emptyMap()))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { category ->
                AssistChip(
                    onClick = { onClick(category) },
                    label = { Text(category.name) },
                    leadingIcon = { CategoryChipIcon(category.icon, category.iconPack, category.iconCategory) },
                )
            }
        }
    }
}

/** A category's icon on a circle in the category colour, as category chips lead with. */
@Composable
fun CategoryChipIcon(icon: String?, iconPack: String?, iconCategory: String?) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    ItemIcon(
        icon ?: "MapPin",
        iconPack = if (icon == null || iconPack == "lucide") IconPack.Lucide else IconPack.Maki,
        customColor = palette.colorFor(iconCategory, LocalDarkTheme.current),
        size = ItemIconSize.Xs,
        variant = ItemIconVariant.Solid,
        shape = ItemIconShape.Circle,
    )
}
