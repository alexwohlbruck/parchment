package app.parchment.components.place.widgets

import app.parchment.components.ui.tabShift
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.place.card.PlaceCard
import app.parchment.components.place.card.PlaceListItem
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import app.parchment.components.ui.BlockHeader
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.Translate
import app.parchment.lib.place.parentToPlace
import app.parchment.lib.place.widgetQuery
import app.parchment.services.place.PlaceService
import app.parchment.types.Place
import app.parchment.types.RelatedPlacesData
import app.parchment.types.WidgetDescriptor
import app.parchment.types.WidgetType
import app.parchment.lib.place.decode
import kotlinx.coroutines.CancellationException

private const val PREVIEW_COUNT = 3

/** The heading a related-places widget and its tab share. */
fun relatedHeading(strategy: String, placeName: String?, t: Translate): String = when (strategy) {
    "children" -> if (placeName.isNullOrEmpty()) t("place.related.insideThisPlace", emptyMap()) else t("place.related.insideName", mapOf("name" to placeName))
    "parent" -> t("place.related.locatedIn", emptyMap())
    "admin" -> t("place.related.partOf", emptyMap())
    else -> t("place.related.relatedPlaces", emptyMap())
}

fun RelatedPlacesData.hasResults() = children.isNotEmpty() || parents.isNotEmpty()

/** Every row the widget lists: its children, or its parents as places. */
fun RelatedPlacesData.items(): List<Place> = if (strategy == "children") children else parents.map(::parentToPlace)

/**
 * `RelatedPlacesWidget` in Overview: a header that opens the widget's tab, with a count when there's more than
 * the preview, then up to 3 children (or every parent) as cards in a scroller bleeding to the sheet's edges.
 */
@Composable
fun RelatedPlacesPreview(
    data: RelatedPlacesData,
    heading: String,
    onOpenTab: () -> Unit,
    onOpenPlace: (Place) -> Unit,
    sideInset: Dp,
) {
    val hasMore = data.hasMore == true
    val count = if (data.strategy == "children") data.children.size else data.parents.size
    val preview = if (data.strategy == "children") data.children.take(PREVIEW_COUNT) else data.items()
    val state = rememberLazyListState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlockHeader(
            heading,
            Modifier.padding(horizontal = sideInset),
            count = if (hasMore || count > PREVIEW_COUNT) "$count${if (hasMore) "+" else ""}" else null,
            onClick = onOpenTab,
        )
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = sideInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
        ) {
            items(preview, key = { it.id }) { place -> PlaceCard(place, onClick = { onOpenPlace(place) }, modifier = Modifier.width(280.dp)) }
        }
    }
}

/** `RelatedPlacesTab`'s rows: children page in 20 at a time from where the list ends. */
@Stable
class RelatedPager(private val data: RelatedPlacesData, private val descriptor: WidgetDescriptor, private val service: PlaceService) {
    val children = mutableStateListOf<Place>().apply { addAll(data.children) }
    var hasMore by mutableStateOf(data.hasMore == true)
        private set
    var loading by mutableStateOf(false)
        private set

    val items: List<Place> get() = if (data.strategy == "children") children else data.items()

    /** A failed page is dropped quietly; the next scroll to the end tries again. */
    suspend fun loadMore() {
        if (loading || !hasMore) return
        loading = true
        try {
            val page = service.widget(WidgetType.RELATED_PLACES, widgetQuery(descriptor, complex = false) + ("offset" to children.size.toString()))
                .decode<RelatedPlacesData>() ?: return
            children.addAll(page.children)
            hasMore = page.hasMore == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            loading = false
        }
    }
}

/** The tab's list rows, as items of the panel's own list so they scroll with the sheet. */
fun LazyListScope.relatedPlacesTab(pager: RelatedPager, onOpenPlace: (Place) -> Unit) {
    itemsIndexed(pager.items, key = { _, place -> "related-${place.id}" }) { i, place ->
        Column(Modifier.animateItem().tabShift()) {
            if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp))
            PlaceListItem(place, onClick = { onOpenPlace(place) })
        }
    }
    if (pager.loading) {
        items(3, key = { "related-skeleton-$it" }) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(56.dp).shimmer(RoundedCornerShape(12.dp)))
        }
    } else if (pager.hasMore) {
        item(key = "related-more") {
            LaunchedEffect(pager.children.size) { pager.loadMore() }
            Box(Modifier.height(16.dp))
        }
    }
}
