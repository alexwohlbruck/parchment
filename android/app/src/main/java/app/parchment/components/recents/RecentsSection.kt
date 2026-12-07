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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.iconPackOf
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.SectionHeader
import app.parchment.components.ui.t
import app.parchment.lib.place.getPlaceRoute
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.recents.recentPlaceIdentity
import app.parchment.lib.recents.recentSearchIcon
import app.parchment.lib.recents.recentSearchIdentity
import app.parchment.lib.recents.recentSearchRoute
import app.parchment.lib.recents.recentSubtitle
import app.parchment.router.Route
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme

/** A place or a search, as one interleaved row. */
sealed interface RecentItem {
    val at: Long
    val identity: String

    class PlaceItem(val entry: RecentPlaceEntry) : RecentItem {
        override val at = entry.at
        override val identity = recentPlaceIdentity(entry)
    }

    class SearchItem(val entry: RecentSearchEntry) : RecentItem {
        override val at = entry.at
        override val identity = recentSearchIdentity(entry)
    }
}

/** Places and searches merged, newest first. */
@Composable
fun rememberRecentItems(): List<RecentItem> {
    val recents = LocalAppContainer.current.recentsStore
    val places by recents.places.entries.collectAsStateWithLifecycle()
    val searches by recents.searches.entries.collectAsStateWithLifecycle()
    return (places.map(RecentItem::PlaceItem) + searches.map(RecentItem::SearchItem)).sortedByDescending { it.at }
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

/** One recent as a compact place row, with its remove button and swipe to dismiss. */
@Composable
fun RecentRow(item: RecentItem, showTime: Boolean, onOpen: (Route) -> Unit) {
    val container = LocalAppContainer.current
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current
    val now = System.currentTimeMillis()
    fun ago(at: Long) = DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()
    val dismiss = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismiss.currentValue) {
        if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) container.recentsStore.forget(item.identity)
    }
    SwipeToDismissBox(
        state = dismiss,
        backgroundContent = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))) },
    ) {
        when (item) {
            is RecentItem.PlaceItem -> {
                val entry = item.entry
                CompactListRow(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
                    startPadding = 0.dp,
                    onClick = {
                        container.recentsStore.places.record(entry.copy(at = System.currentTimeMillis()))
                        onOpen(getPlaceRoute(entry.id))
                    },
                    leading = { entry.bullet?.let { RouteBullet(it.label, it.color, it.textColor) } ?: DataItemIcon(entry.icon ?: "MapPin", entry.iconPack, palette.colorFor(entry.category ?: "default", dark), size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost) },
                    headline = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = (if (showTime) recentSubtitle(entry.subtitle, entry.at, ::ago) else entry.subtitle)?.takeIf { it.isNotEmpty() }?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
                    trailing = { RemoveButton { container.recentsStore.forget(item.identity) } },
                )
            }
            is RecentItem.SearchItem -> {
                val entry = item.entry
                val (icon, pack) = recentSearchIcon(entry)
                CompactListRow(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
                    startPadding = 0.dp,
                    onClick = {
                        container.recentsStore.recordSearch(entry.copy(at = System.currentTimeMillis()))
                        onOpen(recentSearchRoute(entry))
                    },
                    leading = {
                        ItemIcon(
                            icon,
                            iconPack = iconPackOf(pack),
                            customColor = palette.colorFor(entry.iconCategory ?: "default", dark),
                            size = ItemIconSize.Sm,
                            variant = ItemIconVariant.Ghost,
                            imageUrl = entry.brandLogoUrl,
                        )
                    },
                    headline = { Text(entry.query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supporting = if (showTime) { { Text(ago(entry.at), maxLines = 1) } } else null,
                    trailing = { RemoveButton { container.recentsStore.forget(item.identity) } },
                )
            }
        }
    }
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = t("recents.remove"), modifier = Modifier.size(16.dp))
        }
    }
}

/** A transit line's bullet in its own colours. */
@Composable
private fun RouteBullet(label: String, color: String?, textColor: String?) {
    val background = color?.let { runCatching { Color(android.graphics.Color.parseColor(if (it.startsWith("#")) it else "#$it")) }.getOrNull() } ?: MaterialTheme.colorScheme.secondaryContainer
    val foreground = textColor?.let { runCatching { Color(android.graphics.Color.parseColor(if (it.startsWith("#")) it else "#$it")) }.getOrNull() } ?: MaterialTheme.colorScheme.onSecondaryContainer
    Box(Modifier.size(32.dp).background(background, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Text(label, color = foreground, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(2.dp))
    }
}

private const val PAGE_SIZE = 10
private val LOAD_MARGIN = 200.dp
