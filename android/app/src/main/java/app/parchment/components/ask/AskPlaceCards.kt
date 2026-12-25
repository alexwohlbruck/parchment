package app.parchment.components.ask

import app.parchment.components.ui.groupedContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.place.card.PlaceListItem
import app.parchment.lib.ask.webUrl
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatTimeAgo
import app.parchment.types.AskCitation
import app.parchment.types.AttributedValue
import app.parchment.types.Place
import app.parchment.types.Review
import java.time.Instant

/** Lines the reason and quotes up with the row's name, past its 40 dp icon. */
private val TEXT_INSET = 72.dp

/** The cited places in one card: each place's row, its reason, and up to two review quotes. */
@Composable
fun AskPlaceCards(citations: List<AskCitation>, onOpen: (Place) -> Unit, onOpenUrl: (String) -> Unit) {
    PlaceCard {
        citations.forEachIndexed { index, citation ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = TEXT_INSET), color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(bottom = if (citation.reason.isEmpty() && citation.reviews.isNullOrEmpty()) 0.dp else 12.dp)) {
                PlaceListItem(citation.place, onClick = { onOpen(citation.place) })
                Column(Modifier.padding(start = TEXT_INSET, end = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (citation.reason.isNotEmpty()) Text(citation.reason, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 0.dp))
                    citation.reviews.orEmpty().take(2).forEach { Quote(it, citation.place, onOpenUrl) }
                }
            }
        }
    }
}

/** Places a web lookup is still reading, shown before the answer, not yet tappable. */
@Composable
fun AskDraftCards(drafts: List<Place>) {
    PlaceCard {
        drafts.forEachIndexed { index, place ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = TEXT_INSET), color = MaterialTheme.colorScheme.outlineVariant)
            PlaceListItem(place, onClick = null)
        }
    }
}

@Composable
private fun PlaceCard(content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.groupedContainer, shape = MaterialTheme.shapes.large) {
        Column { content() }
    }
}

/** `AskReviewQuotes.vue`: the text in quotes with a leading bar, then the author, the source and how long ago. */
@Composable
private fun Quote(review: AttributedValue<Review>, place: Place, onOpenUrl: (String) -> Unit) {
    val t = rememberTranslate()
    val url = webUrl(review.value.url)
    val source = place.sources.firstOrNull { it.id == review.sourceId }?.name?.takeIf { it.isNotEmpty() } ?: review.sourceId
    val ago = review.value.createdAt?.let { runCatching { formatTimeAgo(Instant.parse(it), t) }.getOrNull() }
    val attribution = listOfNotNull(review.value.authorName, source, ago).filter { it.isNotEmpty() }.joinToString(" · ")
    Row(
        Modifier
            .height(IntrinsicSize.Min)
            .then(if (url != null) Modifier.clickable { onOpenUrl(url) } else Modifier),
    ) {
        Box(Modifier.width(2.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
        Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "“${review.value.text}”",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (attribution.isNotEmpty()) Text(attribution, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}
