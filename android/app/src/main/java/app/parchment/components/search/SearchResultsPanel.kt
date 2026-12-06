package app.parchment.components.search

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.place.card.PlaceListItem
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.commonCategory
import app.parchment.lib.search.categoryIdTitle
import app.parchment.router.Route
import app.parchment.stores.place.colorFor
import app.parchment.stores.search.SearchKind
import app.parchment.stores.search.SearchState
import app.parchment.stores.search.kind
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Place
import coil3.compose.AsyncImage
import java.text.NumberFormat

private val SIDE = 16.dp
private val PEEK_MARGIN = 12.dp
private val LOAD_MARGIN = 400.dp
private const val SKELETON_ROWS = 6

/**
 * The results sheet: the header (icon, title, count or Updating…), then the error, loading, offline or empty state, or the
 * results as list rows. [above] sits between the header and the list, where 12b puts its filter bar.
 */
@Composable
fun SearchResultsPanel(
    route: Route.SearchResults,
    state: SearchState,
    onOpenPlace: (Place) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onPeek: (Dp) -> Unit,
    results: List<Place> = state.results,
    sectionBreak: Pair<Int, String>? = null,
    above: (LazyListScope.() -> Unit)? = null,
) {
    val t = rememberTranslate()
    val density = LocalDensity.current
    val list = rememberLazyListState()
    PageWhenNearEnd(list, state, onLoadMore)

    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = "header") {
            Box(Modifier.onSizeChanged { onPeek(with(density) { it.height.toDp() } + PEEK_MARGIN) }) {
                Header(route, state, results.firstOrNull())
            }
        }
        above?.invoke(this)
        when {
            state.failed && !state.loading && results.isEmpty() && state.results.isEmpty() -> item(key = "error") {
                EmptyState(
                    title = t("search.error.title", emptyMap()),
                    description = state.errorMessage ?: t("search.error.description", emptyMap()),
                    action = t("offline.retry", emptyMap()) to onRetry,
                ) { Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp)) }
            }
            state.searching && state.results.isEmpty() -> items(SKELETON_ROWS) { RowSkeleton() }
            state.offline && state.results.isEmpty() -> item(key = "offline") {
                EmptyState(
                    title = t("offline.emptyState.title", emptyMap()),
                    description = t("offline.emptyState.description", emptyMap()),
                    action = t("offline.retry", emptyMap()) to onRetry,
                ) { Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, modifier = Modifier.size(32.dp)) }
            }
            state.finished && results.isEmpty() -> item(key = "empty") {
                EmptyState(title = t("place.list.empty", emptyMap()), description = t("place.list.emptyDescription", emptyMap())) {
                    LucideIcon("SearchX", 32.dp)
                }
            }
            else -> itemsIndexed(results, key = { _, place -> place.id }) { index, place ->
                if (sectionBreak?.first == index) SectionBreak(sectionBreak.second, first = index == 0)
                else if (index > 0) HorizontalDivider(Modifier.padding(start = SIDE + 40.dp + 16.dp))
                PlaceListItem(place, onClick = { onOpenPlace(place) })
            }
        }
        if (state.loadingMore) item(key = "more") {
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
        item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }
}

/** Asks for the next page once the list's end is within [LOAD_MARGIN], and again after each page lands short. */
@Composable
private fun PageWhenNearEnd(list: LazyListState, state: SearchState, onLoadMore: () -> Unit) {
    val load by rememberUpdatedState(onLoadMore)
    val margin = with(LocalDensity.current) { LOAD_MARGIN.toPx() }
    LaunchedEffect(list, state.hasMore) {
        if (!state.hasMore) return@LaunchedEffect
        snapshotFlow {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@snapshotFlow false to 0
            val remaining = (info.totalItemsCount - 1 - last.index) * last.size + (last.offset + last.size - info.viewportEndOffset)
            (remaining < margin) to info.totalItemsCount
        }.collect { (near, _) -> if (near) load() }
    }
}

@Composable
private fun Header(route: Route.SearchResults, state: SearchState, first: Place?) {
    val t = rememberTranslate()
    val container = LocalAppContainer.current
    val categories by container.categoryStore.categories.collectAsStateWithLifecycle()
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current
    val kind = route.kind
    val stored = route.categoryId?.let { categories[it] }
    val common = route.categoryId?.let(::commonCategory)
    val title = when (kind) {
        SearchKind.Category -> route.categoryName ?: stored?.name ?: categoryIdTitle(route.categoryId!!)
        SearchKind.Brand -> state.brand?.name?.takeIf { it.isNotEmpty() } ?: route.brandName.orEmpty()
        SearchKind.Text -> t("search.results.title", emptyMap())
    }
    // While the first load runs, only the controls show.
    val showHeading = !state.loading || state.hasResults
    Row(
        Modifier.fillMaxWidth().padding(start = SIDE, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showHeading) when (kind) {
            SearchKind.Category -> {
                val icon = stored?.iconName ?: common?.icon
                if (icon != null) {
                    val category = route.categoryIconCategory ?: stored?.iconCategory ?: first?.icon?.category ?: "default"
                    ItemIcon(
                        icon = icon,
                        iconPack = if ((stored?.iconPack ?: "lucide") == "maki" && stored?.iconName != null) IconPack.Maki else IconPack.Lucide,
                        customColor = palette.colorFor(category, dark),
                        size = ItemIconSize.Md,
                        variant = ItemIconVariant.Solid,
                        shape = ItemIconShape.Circle,
                    )
                }
            }
            SearchKind.Brand -> BrandLogo(state.brand?.logoUrl)
            SearchKind.Text -> Unit
        }
        Column(Modifier.weight(1f)) {
            if (showHeading) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                val count = state.brand?.locationCount?.takeIf { kind == SearchKind.Brand }
                if (count != null || state.refreshing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        count?.let {
                            Text(
                                t("place.brand.locationsCount", mapOf("count" to NumberFormat.getIntegerInstance().format(it))),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.refreshing) Updating()
                    }
                }
            }
        }
        SheetHeaderControls()
    }
}

@Composable
private fun Updating() {
    val t = rememberTranslate()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp, color = MaterialTheme.colorScheme.primary)
        Text(t("search.results.updating", emptyMap()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** The brand's logo on a white tile, or its store icon without one. */
@Composable
private fun BrandLogo(url: String?) {
    if (url == null) {
        ItemIcon(icon = "Store", size = ItemIconSize.Md, variant = ItemIconVariant.Solid, shape = ItemIconShape.Circle)
        return
    }
    val shape = RoundedCornerShape(6.dp)
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(40.dp)
            .clip(shape)
            .background(Color.White)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(4.dp),
    )
}

@Composable
private fun SectionBreak(title: String, first: Boolean) {
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = SIDE, end = SIDE, top = if (first) 0.dp else 12.dp, bottom = 4.dp),
    )
}

/** A list row's shape while the first results load. */
@Composable
private fun RowSkeleton() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = SIDE, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(40.dp).shimmer(CircleShape))
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.6f).height(14.dp).shimmer(RoundedCornerShape(4.dp)))
            Box(Modifier.fillMaxWidth(0.4f).height(12.dp).shimmer(RoundedCornerShape(4.dp)))
            Box(Modifier.fillMaxWidth(0.75f).height(12.dp).shimmer(RoundedCornerShape(4.dp)))
        }
    }
}
