package app.parchment.components.recents

import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.BadgedIcon
import app.parchment.lib.library.CollectionIcon
import app.parchment.components.library.iconPackOf
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.SectionHeader
import app.parchment.components.ui.t
import app.parchment.lib.recents.RecentItem
import app.parchment.lib.recents.mergeRecentItems
import app.parchment.lib.recents.recentSearchIcon
import app.parchment.lib.recents.recentSubtitle
import app.parchment.router.Route
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme

/** Places and searches merged, newest first. */
@Composable
fun rememberRecentItems(): List<RecentItem> {
    val recents = LocalAppContainer.current.recentsStore
    val places by recents.places.entries.collectAsStateWithLifecycle()
    val searches by recents.searches.entries.collectAsStateWithLifecycle()
    return remember(places, searches) { mergeRecentItems(places, searches) }
}

/**
 * The dashboard's Recents (`DashboardHome.vue`): hidden while empty, 10 rows then 10 more as the sheet scrolls near
 * its end. Each row opens its place or re-runs its search, and leaves with its X or a swipe.
 */
@Composable
fun RecentsSection(scrollState: ScrollState, onOpen: (Route) -> Unit) {
    val items = rememberRecentItems()
    if (items.isEmpty()) return
    var shown by rememberSaveable { mutableIntStateOf(PAGE_SIZE) }
    val margin = with(LocalDensity.current) { LOAD_MARGIN.toPx() }
    LaunchedEffect(scrollState.value, scrollState.maxValue, items.size) {
        if (shown < items.size && scrollState.maxValue - scrollState.value <= margin) shown += PAGE_SIZE
    }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(t("general.recents"))
        items.take(shown).forEach { item -> key(item.identity) { RecentRow(item, showTime = true, onOpen = onOpen) } }
    }
}

/** One recent as a compact place row, with its remove button and swipe to dismiss. [badges] are a saved place's collections. */
@Composable
fun RecentRow(
    item: RecentItem,
    showTime: Boolean,
    onOpen: (Route) -> Unit,
    badges: List<CollectionIcon> = emptyList(),
    startPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    val openRecent = rememberOpenRecent(onOpen)
    val now = System.currentTimeMillis()
    fun ago(at: Long) = DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()
    val dismiss = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismiss.currentValue) {
        if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) container.recentsStore.forget(item.identity)
    }
    SwipeToDismissBox(
        state = dismiss,
        modifier = modifier,
        backgroundContent = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))) },
    ) {
        when (item) {
            is RecentItem.PlaceItem -> {
                val entry = item.entry
                CompactListRow(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
                    startPadding = startPadding,
                    onClick = { openRecent(item) },
                    leading = { BadgedIcon(badges) { RecentItemIcon(item) } },
                    headline = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = (if (showTime) recentSubtitle(entry.subtitle, entry.at, ::ago) else entry.subtitle)?.takeIf { it.isNotEmpty() }?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    trailing = { RemoveButton { container.recentsStore.forget(item.identity) } },
                )
            }
            is RecentItem.SearchItem -> {
                val entry = item.entry
                CompactListRow(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
                    startPadding = startPadding,
                    onClick = { openRecent(item) },
                    leading = { RecentItemIcon(item) },
                    headline = { Text(entry.query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = if (showTime) { { Text(ago(entry.at), maxLines = 1) } } else null,
                    trailing = { RemoveButton { container.recentsStore.forget(item.identity) } },
                )
            }
        }
    }
}

/** Opens a recent, bumping a place to the top as visiting it again would. */
@Composable
fun rememberOpenRecent(onOpen: (Route) -> Unit): (RecentItem) -> Unit {
    val recents = LocalAppContainer.current.recentsStore
    return { item ->
        if (item is RecentItem.PlaceItem) recents.places.record(item.entry.copy(at = System.currentTimeMillis()))
        onOpen(item.route)
    }
}

/** A recent's glyph: a place's line bullet or category icon, a search's category or brand. */
@Composable
fun RecentItemIcon(item: RecentItem) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current
    when (item) {
        is RecentItem.PlaceItem -> {
            val entry = item.entry
            entry.bullet?.let { RouteBullet(it.label, it.color, it.textColor, size = BulletSize.Md) }
                ?: DataItemIcon(entry.icon ?: "MapPin", entry.iconPack, palette.colorFor(entry.category ?: "default", dark), size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
        }
        is RecentItem.SearchItem -> {
            val (icon, pack) = recentSearchIcon(item.entry)
            ItemIcon(
                icon,
                iconPack = iconPackOf(pack),
                customColor = palette.colorFor(item.entry.iconCategory ?: "default", dark),
                size = ItemIconSize.Sm,
                variant = ItemIconVariant.Ghost,
                imageUrl = item.entry.brandLogoUrl,
            )
        }
    }
}

/** A recent's name: a place's title or a search's query. */
val RecentItem.title: String
    get() = when (this) {
        is RecentItem.PlaceItem -> entry.title
        is RecentItem.SearchItem -> entry.query
    }

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = t("recents.remove"), modifier = Modifier.size(16.dp))
        }
    }
}

private const val PAGE_SIZE = 10
private val LOAD_MARGIN = 200.dp
