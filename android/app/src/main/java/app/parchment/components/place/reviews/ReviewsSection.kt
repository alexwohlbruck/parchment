package app.parchment.components.place.reviews

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.heading
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.map.layers.plural
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.types.Place
import java.text.NumberFormat
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The web's `ReviewsSection`, expanded and read-only: the rating summary, every review divided from the next with
 * its source, date and helpful count, and a link to write one on Mangrove.
 */
@Composable
fun ReviewsSection(place: Place, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val reviews = place.reviews.orEmpty()
    val rating = place.ratings?.rating?.value
    val reviewCount = place.ratings?.reviewCount?.value ?: 0.0
    val sourceNames = place.sources.associate { it.id to it.name }
    val mangrove = place.sources.firstOrNull { it.id == "mangrove" }?.url
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val numbers = NumberFormat.getIntegerInstance()
    val now = System.currentTimeMillis()

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        run {
            Text(t("place.reviews.title", emptyMap()), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            if (rating != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(String.format(Locale.getDefault(), "%.1f", rating * 5), style = MaterialTheme.typography.displaySmall)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        StarRating(rating)
                        if (reviewCount > 0) {
                            Text(
                                t.plural("place.reviews.ratings", reviewCount, mapOf("count" to numbers.format(reviewCount))),
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                            )
                        }
                    }
                }
            }
            if (reviews.isEmpty()) Text(t("place.reviews.empty", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = muted)
            reviews.forEachIndexed { i, attributed ->
                val review = attributed.value
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (review.rating != null || review.authorName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            review.rating?.let { StarRating(it, size = 12.dp) }
                            review.authorName?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium) }
                        }
                    }
                    Text(review.text, style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sourceNames[attributed.sourceId]?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
                        review.createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() }?.let {
                            Text(
                                DateUtils.getRelativeTimeSpanString(it.toEpochMilli(), now, DateUtils.MINUTE_IN_MILLIS).toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                            )
                        }
                        review.helpfulCount?.takeIf { it > 0 }?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(painterResource(R.drawable.ic_thumb_up), contentDescription = null, tint = muted, modifier = Modifier.size(14.dp))
                                Text(numbers.format(it), style = MaterialTheme.typography.bodySmall, color = muted)
                            }
                        }
                    }
                }
            }
            mangrove?.let { url ->
                TextButton(onClick = { openUrl(url) }, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                    Icon(painterResource(R.drawable.ic_rate_review), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(t("place.reviews.writeOnMangrove", emptyMap()))
                }
            }
        }
    }
}
