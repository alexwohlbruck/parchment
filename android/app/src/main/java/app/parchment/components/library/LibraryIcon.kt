package app.parchment.components.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.library.CollectionIcon
import app.parchment.lib.library.placeBadgesById

fun iconPackOf(pack: String?) = if (pack == "maki") IconPack.Maki else IconPack.Lucide

/** An `ItemIcon` from stored data: a theme colour id, or a CSS colour for older rows. */
@Composable
fun DataItemIcon(
    icon: String?,
    iconPack: String?,
    color: String?,
    modifier: Modifier = Modifier,
    size: ItemIconSize = ItemIconSize.Md,
    variant: ItemIconVariant = ItemIconVariant.Solid,
    shape: ItemIconShape = ItemIconShape.Square,
) {
    val theme = ThemeColor.entries.firstOrNull { it.id == color }
    ItemIcon(
        icon ?: "Bookmark",
        modifier,
        iconPack = iconPackOf(iconPack),
        color = theme ?: ThemeColor.Cobalt,
        customColor = if (theme == null) color else null,
        size = size,
        variant = variant,
        shape = shape,
    )
}

@Composable
fun CollectionItemIcon(icon: CollectionIcon, modifier: Modifier = Modifier, size: ItemIconSize = ItemIconSize.Md, shape: ItemIconShape = ItemIconShape.Square, lastSaved: Boolean = false) {
    Box(modifier) {
        DataItemIcon(icon.icon, icon.iconPack, icon.color, size = size, shape = shape)
        if (lastSaved) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .size(14.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) { LucideIcon("Clock", 9.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A place's icon wearing its collections' [badges] at the top-right corner (`BadgedPlaceIcon`). */
@Composable
fun BadgedIcon(badges: List<CollectionIcon>, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Box(modifier) {
        icon()
        if (badges.isNotEmpty()) SavedBadges(badges, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
    }
}

/** Place id → the collection badges of the bookmark saving it, following the saved places as they change. */
@Composable
fun rememberPlaceBadges(): Map<String, List<CollectionIcon>> {
    val container = LocalAppContainer.current
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    return remember(bookmarks, collections) { placeBadgesById(bookmarks, collections) }
}

/** Tiny icons of a place's other collections at its icon's corner (`savedPlaceBadges`). */
@Composable
fun SavedBadges(badges: List<CollectionIcon>, modifier: Modifier = Modifier) {
    Box(modifier) {
        badges.take(3).forEachIndexed { index, badge ->
            DataItemIcon(
                badge.icon, badge.iconPack, badge.color,
                Modifier.offset(x = (index * -8).dp).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape),
                size = ItemIconSize.Xxs,
                shape = ItemIconShape.Circle,
            )
        }
    }
}
