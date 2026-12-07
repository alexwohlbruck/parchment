package app.parchment.components.guidance

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.guidance.AlternativeCandidate
import app.parchment.lib.guidance.routeChoiceDelta
import app.parchment.lib.guidance.RouteChoiceDelta
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject

/**
 * The web's `RoutesPanel`: the route followed and the other ways to finish the segment, each with what it changes in the
 * large text. Holding a row draws its line faded; tapping takes it.
 */
@Composable
fun RoutesPanel(routes: AlternativeRoutes, onBack: () -> Unit) {
    val t = rememberTranslate()
    DisposableEffect(routes) {
        routes.fetchChoices()
        onDispose { routes.closeChoices() }
    }
    val choices = routes.choices
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = t("guidance.menu.back")) }
            Text(t("guidance.menu.routes"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        when {
            routes.loading && choices == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            choices == null || choices.candidates.isEmpty() -> Text(
                t("guidance.alternatives.empty"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
            else -> {
                val baseline = choices.current?.metrics?.duration ?: choices.remaining
                choices.candidates.forEachIndexed { i, candidate ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 24.dp))
                    val isCurrent = candidate === choices.current
                    RouteChoiceRow(
                        candidate,
                        headline = if (isCurrent) t("guidance.alternatives.current") else when (val delta = routeChoiceDelta(candidate.metrics.duration, baseline)) {
                            RouteChoiceDelta.Same -> t("guidance.alternatives.sameTime")
                            is RouteChoiceDelta.Faster -> t("guidance.alternatives.faster", mapOf("duration" to formatDurationCompact(delta.seconds)))
                            is RouteChoiceDelta.Slower -> t("guidance.alternatives.slower", mapOf("duration" to formatDurationCompact(delta.seconds)))
                        },
                        onPress = { pressed -> routes.preview(if (pressed && !isCurrent) candidate.route else null) },
                        onTake = { routes.takeChoice(candidate); onBack() },
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteChoiceRow(candidate: AlternativeCandidate<JsonObject>, headline: String, onPress: (Boolean) -> Unit, onTake: () -> Unit) {
    val t = rememberTranslate()
    val metrics = candidate.metrics
    val protected = (metrics.protectedShare * 100).roundToInt()
    val details = listOfNotNull(
        formatDurationCompact(metrics.duration),
        metrics.via?.let { t("guidance.alternatives.via", mapOf("street" to it)) },
        protected.takeIf { it > 0 }?.let { t("guidance.alternatives.protectedShare", mapOf("n" to it.toString())) },
    ).joinToString(" · ")
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pointerInput(candidate) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onPress(true)
                    waitForUpOrCancellation()
                    onPress(false)
                }
            }
            .clickable(onClick = onTake)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(headline, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        Text(
            details,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
