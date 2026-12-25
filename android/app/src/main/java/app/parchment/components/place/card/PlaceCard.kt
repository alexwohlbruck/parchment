package app.parchment.components.place.card

import androidx.compose.ui.platform.LocalConfiguration
import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.runtime.getValue
import app.parchment.components.ui.NegativeColor
import app.parchment.components.ui.PositiveColor
import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.lib.search.placeTransitLine
import app.parchment.lib.search.toRoute
import app.parchment.R
import app.parchment.components.place.reviews.starColor
import app.parchment.components.library.BadgedIcon
import app.parchment.components.library.iconPackOf
import app.parchment.components.library.rememberPlaceBadges
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.place.placeContainer
import app.parchment.components.place.placeTitle
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.OpenState
import app.parchment.lib.place.getResultPlaceRoute
import app.parchment.lib.search.getSearchResultName
import app.parchment.router.PlaceRoute
import app.parchment.lib.place.PlaceDisplay
import app.parchment.lib.place.placeToDisplay
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Place
import java.text.NumberFormat


/** A place as its list rows show it, resolved against the category palette and the user's clock. */
@Composable
fun rememberPlaceDisplay(place: Place): PlaceDisplay {
    val t = rememberTranslate()
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return remember(place, palette, dark, use24Hour) {
        placeToDisplay(place, t, { palette.colorFor(it, dark) }, use24Hour)
    }
}

/**
 * The web's `PlaceCard` row (size `sm`, density `rich`) as a Material card: icon, name and rating, then the type
 * and hours, the summary, the address and the phone, each only when present. Tapping opens the place.
 */
@Composable
fun PlaceCard(place: Place, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val route = rememberPlaceRoute(place)
    Card(onClick = onClick, modifier = modifier.fillMaxWidth().placeContainer(route), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        PlaceRowContent(place, route, Modifier.padding(12.dp))
    }
}

/** The same place as a list row, for a vertical list of places; without [onClick] it doesn't open. */
@Composable
fun PlaceListItem(place: Place, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val route = rememberPlaceRoute(place)
    val tap = if (onClick != null) Modifier.placeContainer(route).clickable(onClick = onClick) else Modifier
    PlaceRowContent(place, route, modifier.fillMaxWidth().then(tap).padding(horizontal = 16.dp, vertical = 12.dp))
}

/** The place view a row opens, which its container transform meets. */
@Composable
private fun rememberPlaceRoute(place: Place): PlaceRoute? = remember(place.id) { getResultPlaceRoute(place, getSearchResultName(place)) as? PlaceRoute }

@Composable
private fun PlaceRowContent(place: Place, route: PlaceRoute?, modifier: Modifier) {
    val t = rememberTranslate()
    val item = rememberPlaceDisplay(place)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hoursRow = item.placeType != null || item.openState != null || item.hoursText != null
    val lines = listOf(hoursRow, item.summary != null, item.address != null, item.phone != null).count { it }
    Row(
        modifier,
        verticalAlignment = if (lines > 1) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BadgedIcon(rememberPlaceBadges()[place.id].orEmpty()) {
            val line = remember(place.id) { placeTransitLine(place)?.toRoute(place.id) }
            if (line != null) {
                Box(Modifier.widthIn(min = ItemIconSize.Md.tile), contentAlignment = Alignment.Center) {
                    StationRouteBullet(line, place.geometry?.value?.center, size = BulletSize.Md)
                }
            } else ItemIcon(
                icon = item.icon,
                iconPack = iconPackOf(item.iconPack),
                customColor = item.customColor,
                size = ItemIconSize.Md,
                variant = ItemIconVariant.Solid,
                shape = ItemIconShape.Circle,
                imageUrl = item.imageUrl,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).placeTitle(route))
                item.rating?.let { Rating(it, item.reviewCount) }
            }
            if (hoursRow) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.placeType?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1) }
                    if (item.openState != null || item.hoursText != null) {
                        val color = when (item.openState) {
                            OpenState.Open -> PositiveColor
                            OpenState.Closed -> NegativeColor
                            null -> muted
                        }
                        Text(
                            item.hoursText ?: t(if (item.openState == OpenState.Open) "place.listItem.openNow" else "place.hours.closed", emptyMap()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = color,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            item.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
            item.address?.let { DetailLine(R.drawable.ic_location_on, it, muted) }
            item.phone?.let { DetailLine(R.drawable.ic_call, it, muted) }
        }
    }
}

@Composable
private fun DetailLine(icon: Int, text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Rating(rating: Double, reviewCount: Double?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(String.format(LocalConfiguration.current.locales[0], "%.1f", rating), style = MaterialTheme.typography.bodyMedium)
        Icon(painterResource(R.drawable.ic_star), contentDescription = null, tint = starColor, modifier = Modifier.size(14.dp))
        reviewCount?.takeIf { it > 0 }?.let {
            Text("(${NumberFormat.getIntegerInstance().format(it)})", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
