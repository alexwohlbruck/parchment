package app.parchment.components.ask

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.ask.toolIcon
import app.parchment.lib.i18n.t
import app.parchment.types.AskExchange
import app.parchment.types.AskStatus
import app.parchment.types.AskStep
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/**
 * `AskTrace.vue`: while running, the latest step's label and a ticking time over the open steps; once finished,
 * "Searched for Ns", which opens them.
 */
@Composable
fun AskTrace(exchange: AskExchange) {
    if (exchange.status == AskStatus.Running) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Loader(exchange)
            if (exchange.steps.isNotEmpty()) Steps(exchange.steps)
        }
        return
    }
    if (exchange.steps.isEmpty()) return
    var open by rememberSaveable(exchange.id) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "trace-chevron")
    val seconds = max(1L, ((exchange.finishedAt ?: System.currentTimeMillis()) - exchange.startedAt).toDouble().div(1000).roundToLong())
    Column {
        TextButton(onClick = { open = !open }, modifier = Modifier.padding(start = 0.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
            Text(t("ask.trace.searchedFor", mapOf("seconds" to seconds)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp).size(18.dp).rotate(turn),
            )
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Steps(exchange.steps, Modifier.padding(top = 4.dp, bottom = 4.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Loader(exchange: AskExchange) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(exchange.id) {
        while (true) {
            now = System.currentTimeMillis()
            delay(100)
        }
    }
    val label = exchange.steps.lastOrNull { it.status == AskStep.RUNNING }?.label ?: t("ask.starting")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LoadingIndicator(Modifier.size(24.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            String.format(Locale.ROOT, "%.1fs", max(0L, now - exchange.startedAt) / 1000.0),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun Steps(steps: List<AskStep>, modifier: Modifier = Modifier) {
    Row(modifier.height(IntrinsicSize.Min)) {
        VerticalDivider(Modifier.fillMaxHeight().padding(start = 11.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEach { Step(it) }
        }
    }
}

@Composable
private fun Step(step: AskStep) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(16.dp).padding(top = 1.dp), contentAlignment = Alignment.Center) {
            when (step.status) {
                AskStep.RUNNING -> CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
                AskStep.FAILED -> Icon(painterResource(R.drawable.ic_close), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                else -> LucideIcon(toolIcon(step.tool), 14.dp, tint = muted)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(step.label, style = MaterialTheme.typography.bodySmall)
            step.detail?.takeIf { it.isNotEmpty() }?.let { detail ->
                Text(
                    detail,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = muted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            step.found?.let { Text(t("ask.trace.found", mapOf("count" to it), count = it), style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}
