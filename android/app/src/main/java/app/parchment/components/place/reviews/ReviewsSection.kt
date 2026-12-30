package app.parchment.components.place.reviews

import androidx.compose.ui.platform.LocalConfiguration
import app.parchment.components.moderation.ContentActionsMenu
import app.parchment.lib.moderation.ReportTarget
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.openInAppBrowser
import app.parchment.services.place.OwnReview
import kotlinx.coroutines.launch
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.Place
import java.text.NumberFormat
import java.time.Instant
import kotlin.math.roundToInt

/**
 * The web's `ReviewsSection`, expanded and read-only: the rating summary, every review divided from the next with
 * its source, date and helpful count, and a link to write one on Mangrove.
 */
@Composable
fun ReviewsSection(place: Place, openUrl: (String) -> Unit, onChanged: suspend () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val integrations by container.integrationsStore.records.collectAsStateWithLifecycle()
    val clientId = mangroveClientId(integrations)
    val writable = canReview(place, clientId)
    val model = rememberMangroveReviewState()
    var editing by remember(place.id) { mutableStateOf(false) }
    LaunchedEffect(place.id, clientId) { model.refresh(place, clientId) }
    val own = model.ownReview

    fun report(outcome: MangroveReviewState.Outcome?, success: String) {
        when (outcome) {
            MangroveReviewState.Outcome.Done -> {
                editing = false
                container.historyStore.show(t(success))
                scope.launch { onChanged() }
            }
            MangroveReviewState.Outcome.Expired -> container.historyStore.error(t("place.reviews.signIn.expired"))
            MangroveReviewState.Outcome.Failed -> container.historyStore.error(t("place.reviews.form.failed"))
            else -> Unit
        }
    }
    val successKey = if (own != null) "place.reviews.form.updated" else "place.reviews.form.posted"

    // The person's own review shows apart, so it leaves the list.
    val blocks by container.blocksStore.blocks.collectAsStateWithLifecycle()
    val reported by container.blocksStore.reported.collectAsStateWithLifecycle()
    val reviews = place.reviews.orEmpty().filter {
        (own == null || it.value.id != own.signature) &&
            !container.blocksStore.isHidden(ReportTarget.review(it, place.id, null), blocks, reported)
    }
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
                    Text(String.format(LocalConfiguration.current.locales[0], "%.1f", rating * 5), style = MaterialTheme.typography.displaySmall)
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
            when {
                editing -> {
                    ReviewForm(
                        own, model.accountName, model.saving || model.pending != null,
                        onSave = { input -> scope.launch { report(model.save(input), successKey) } },
                        onDelete = { scope.launch { report(model.remove(), "place.reviews.form.deleted") } },
                        onCancel = {
                            model.cancelPending()
                            editing = false
                        },
                    )
                    if (model.pending != null && clientId != null) {
                        MangroveSignIn(
                            model.signingIn,
                            onSignIn = { provider ->
                                scope.launch {
                                    val outcome = model.signIn(provider, clientId) { openInAppBrowser(context, it) }
                                    if (outcome == MangroveReviewState.Outcome.Failed && model.pending != null) container.historyStore.error(t("place.reviews.signIn.failed"))
                                    else report(outcome, successKey)
                                }
                            },
                            onCancel = model::cancelPending,
                        )
                    }
                }
                own != null -> OwnReviewCard(own) { editing = true }
                writable -> TextButton(onClick = { editing = true }, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(painterResource(R.drawable.ic_rate_review), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(t("place.reviews.write"))
                }
            }
            if (reviews.isEmpty() && own == null) Text(t("place.reviews.empty", emptyMap()), style = MaterialTheme.typography.bodyMedium, color = muted)
            reviews.forEachIndexed { i, attributed ->
                val review = attributed.value
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        review.rating?.let { StarRating(it, size = 12.dp) }
                        review.authorName?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
                        }
                        Spacer(Modifier.weight(1f))
                        ContentActionsMenu(ReportTarget.review(attributed, place.id, place.name?.value), t("moderation.reportReview"))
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
            mangrove?.takeUnless { writable }?.let { url ->
                TextButton(onClick = { openUrl(url) }, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                    Icon(painterResource(R.drawable.ic_rate_review), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(t("place.reviews.writeOnMangrove", emptyMap()))
                }
            }
        }
    }
}

/** The person's own review, above everyone else's, with Edit. */
@Composable
private fun OwnReviewCard(own: OwnReview, onEdit: () -> Unit) {
    val t = rememberTranslate()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StarRating(own.rating / 100.0, size = 12.dp)
            Text(t("place.reviews.yours"), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            TextButton(onClick = onEdit, contentPadding = ButtonDefaults.TextButtonWithIconContentPadding) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(t("place.reviews.form.edit"))
            }
        }
        if (own.opinion.isNotEmpty()) Text(own.opinion, style = MaterialTheme.typography.bodyMedium)
    }
}
