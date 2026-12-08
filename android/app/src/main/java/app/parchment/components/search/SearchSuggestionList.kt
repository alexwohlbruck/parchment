package app.parchment.components.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.library.BadgedIcon
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.bookmarks.FrequentTile
import app.parchment.components.library.iconPackOf
import app.parchment.components.recents.RecentRow
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.search.Suggestion
import app.parchment.lib.search.SuggestionGroup
import app.parchment.lib.search.SuggestionSection
import app.parchment.lib.search.SuggestionTarget
import app.parchment.lib.search.chipRows
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.components.offline.OfflineDataNotice

private val ROW_INSET = 16.dp

/** The search suggestions in the dashboard: a heading per group, categories as chips and everything else as rows. */
@Composable
fun SearchSuggestionList(state: SuggestionsState, onOpen: (Suggestion) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val keyboard = LocalSoftwareKeyboardController.current
    val list = rememberLazyListState()
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) keyboard?.hide() }

    when {
        state.loading -> Column(
            modifier.fillMaxWidth().padding(top = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            Text(t("palette.commands.search.loading", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.empty -> Text(
            t("palette.commands.search.noResults", emptyMap()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.fillMaxWidth().padding(start = ROW_INSET, end = ROW_INSET, top = 32.dp),
        )
        else -> LazyColumn(modifier.fillMaxSize().imePadding(), state = list) {
            if (state.offline) item(key = "offline-notice") {
                OfflineDataNotice(t("offlineMaps.notice.search", emptyMap()), Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 8.dp))
            }
            state.sections.forEach { section ->
                item(key = "heading-${section.group}") { GroupHeading(t(section.group.headingKey, emptyMap())) }
                when {
                    section.chips -> item(key = "chips-${section.group}") { CategoryChips(section, onOpen) }
                    section.group == SuggestionGroup.Frequents -> item(key = "tiles-${section.group}") { FrequentTiles(section, onOpen) }
                    else -> section.items.forEach { suggestion ->
                        item(key = "${section.group}-${suggestion.identity}") {
                            val recent = (suggestion.target as? SuggestionTarget.Recent)?.item
                            if (recent != null) {
                                RecentRow(recent, showTime = false, onOpen = { onOpen(suggestion) }, badges = suggestion.badges, startPadding = ROW_INSET, modifier = Modifier.animateItem())
                            } else {
                                SuggestionRow(suggestion, Modifier.animateItem()) { onOpen(suggestion) }
                            }
                        }
                    }
                }
            }
            item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
        }
    }
}

@Composable
private fun GroupHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, top = 12.dp, bottom = 4.dp),
    )
}

/** A suggestion's icon colour, from the category palette. */
@Composable
private fun suggestionColor(suggestion: Suggestion): String {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    return palette.colorFor(suggestion.iconCategory, LocalDarkTheme.current)
}

@Composable
private fun SuggestionRow(suggestion: Suggestion, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val t = rememberTranslate()
    val description = suggestion.brandCount?.let { t("palette.commands.search.brand.locationsCount", mapOf("count" to it.toString())) }
        ?: if (suggestion.target is SuggestionTarget.Brand) t("palette.commands.search.brand.seeAll", emptyMap()) else suggestion.description
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = ROW_INSET, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BadgedIcon(suggestion.badges) {
            if (suggestion.bullet != null) {
                Box(Modifier.widthIn(min = ItemIconSize.Sm.tile), contentAlignment = Alignment.Center) {
                    StationRouteBullet(suggestion.bullet, suggestion.bulletAt, size = BulletSize.Md)
                }
            } else if (suggestion.themeColor != null) {
                DataItemIcon(suggestion.icon, suggestion.iconPack, suggestion.themeColor, size = ItemIconSize.Sm, shape = ItemIconShape.Circle)
            } else {
                ItemIcon(
                    icon = suggestion.icon,
                    iconPack = iconPackOf(suggestion.iconPack),
                    customColor = suggestionColor(suggestion),
                    size = ItemIconSize.Sm,
                    variant = ItemIconVariant.Solid,
                    shape = ItemIconShape.Circle,
                    imageUrl = suggestion.imageUrl,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(suggestion.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The frequents as one sideways row of tiles; a tile opens its place. */
@Composable
private fun FrequentTiles(section: SuggestionSection, onOpen: (Suggestion) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = ROW_INSET, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(section.items, key = { it.identity }) { suggestion ->
            val bookmark = (suggestion.target as SuggestionTarget.Frequent).bookmark
            FrequentTile(bookmark, onClick = { onOpen(suggestion) }, Modifier.animateItem())
        }
    }
}

/** Two rows of chips that scroll sideways together, dealt alternately so the first few lead both. */
@Composable
private fun CategoryChips(section: SuggestionSection, onOpen: (Suggestion) -> Unit) {
    val t = rememberTranslate()
    Column(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = ROW_INSET),
        // Each chip's 48 dp touch target already leaves 8 dp above and below its 32 dp pill.
    ) {
        chipRows(section.items).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { chip ->
                    SuggestionChip(
                        onClick = { onOpen(chip) },
                        label = {
                            Text(
                                chip.titleKey?.let { t(it, emptyMap()) } ?: chip.title,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        },
                        icon = {
                            ItemIcon(
                                icon = chip.icon,
                                iconPack = iconPackOf(chip.iconPack),
                                customColor = suggestionColor(chip),
                                size = ItemIconSize.Xs,
                                variant = ItemIconVariant.Solid,
                                shape = ItemIconShape.Circle,
                            )
                        },
                        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    )
                }
            }
        }
    }
}
