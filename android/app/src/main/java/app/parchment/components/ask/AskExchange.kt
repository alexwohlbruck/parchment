package app.parchment.components.ask

import app.parchment.components.moderation.ContentActionsMenu
import app.parchment.lib.moderation.ReportTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.ask.FIND_ON_WEB_SKILL
import app.parchment.lib.ask.siteName
import app.parchment.lib.ask.webUrl
import app.parchment.lib.i18n.t
import app.parchment.types.AskExchange
import app.parchment.types.AskStatus
import app.parchment.types.Place
import app.parchment.types.QueryIntent

/** What one exchange asks of the page. */
class AskExchangeActions(
    val retry: (AskExchange) -> Unit,
    val followUp: (String) -> Unit,
    val browse: (QueryIntent) -> Unit,
    val openPlace: (Place) -> Unit,
    val openUrl: (String) -> Unit,
)

/**
 * `AskExchange.vue` as Google Messages draws a conversation: the question as the user's own bubble, then the trace, the
 * answer, its trip, places, More nearby, sources and follow-ups, full width. Earlier exchanges sit at 60 %.
 */
@Composable
fun AskExchange(exchange: AskExchange, isLatest: Boolean, actions: AskExchangeActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().alpha(if (isLatest) 1f else 0.6f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Question(exchange)
        AskTrace(exchange)
        if (exchange.status == AskStatus.Error) EmptyState(
            title = t("ask.error"),
            description = exchange.error?.takeIf { it.isNotEmpty() && it != t("ask.error") },
            action = t("ask.retry") to { actions.retry(exchange) },
            modifier = Modifier.padding(vertical = 0.dp),
        ) { Icon(painterResource(R.drawable.ic_warning), contentDescription = null, modifier = Modifier.size(32.dp)) }
        if (exchange.text.isNotEmpty()) AskAnswerText(
            exchange.text,
            names = exchange.places.map { it.place.name?.value ?: it.place.placeType?.value.orEmpty() },
            reveals = exchange.status == AskStatus.Running,
            onMention = { index -> exchange.places.getOrNull(index)?.let { actions.openPlace(it.place) } },
        )
        if (exchange.text.isNotEmpty() && exchange.status == AskStatus.Done) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            ContentActionsMenu(ReportTarget.askAnswer("ask-${exchange.id}", exchange.text, exchange.question), t("moderation.reportAnswer"))
        }
        exchange.trip?.let { trip -> exchange.plan?.let { AskTripCard(trip, it) } }
        exchange.route?.let { AskRouteCard(it) }
        exchange.canvas?.let { AskCanvasRow(it) }
        if (exchange.isEmpty) EmptyState(t("ask.empty.title"), t("ask.empty.description")) { LucideIcon("MapPinOff", 32.dp) }
        if (exchange.drafts.isNotEmpty()) AskDraftCards(exchange.drafts.map { it.second })
        if (exchange.places.isNotEmpty()) AskPlaceCards(exchange.places, actions.openPlace, actions.openUrl)
        val browse = exchange.browse
        val category = browse?.category
        if (exchange.status == AskStatus.Done && category != null) {
            TextButton(onClick = { actions.browse(browse) }) {
                Text(t("ask.seeAll", mapOf("name" to category.name)))
                Icon(painterResource(R.drawable.ic_arrow_forward), contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(18.dp))
            }
        }
        Sources(exchange, actions.openUrl)
        val followUps = exchange.followUps.orEmpty()
        if (isLatest && exchange.status == AskStatus.Done && followUps.isNotEmpty()) FollowUps(followUps, actions.followUp)
    }
}

@Composable
private fun Question(exchange: AskExchange) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (exchange.skill == FIND_ON_WEB_SKILL) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(R.drawable.ic_public), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Text(t("ask.skills.findOnWeb"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.widthIn(max = maxWidth * 0.8f)) {
                Text(
                    exchange.question,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sources(exchange: AskExchange, openUrl: (String) -> Unit) {
    val sources = exchange.sources.orEmpty()
    if (sources.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Heading(t("ask.sources"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sources.forEach { source ->
                val url = webUrl(source.url)
                AssistChip(
                    onClick = { url?.let(openUrl) },
                    enabled = url != null,
                    label = { Text(siteName(source.url)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_public), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
}

/** M3 gives suggestion chips to suggested responses; one per line, so long questions read in full. */
@Composable
private fun FollowUps(followUps: List<String>, ask: (String) -> Unit) {
    Column {
        Heading(t("ask.followUps"))
        followUps.forEach { question ->
            SuggestionChip(onClick = { ask(question) }, label = { Text(question, maxLines = 2, modifier = Modifier.padding(vertical = 6.dp)) })
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
