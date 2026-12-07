package app.parchment.components.directions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.ADVICE_TICK_MS
import app.parchment.lib.directions.AdviceKind
import app.parchment.lib.directions.AdviceStatus
import app.parchment.lib.directions.AdviceTone
import app.parchment.lib.directions.getModeIcon
import app.parchment.lib.directions.getTravelModeColor
import kotlinx.coroutines.delay

/** Epoch ms, moving every [periodMs] (`useTransitClock`). */
@Composable
fun rememberNowMs(periodMs: Long = ADVICE_TICK_MS): Double {
    val now by produceState(System.currentTimeMillis().toDouble(), periodMs) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis().toDouble()
        }
    }
    return now
}

/** A tone's colour from the scheme: hurry and doubt in the tertiary, running and a likely miss in the error colour. */
@Composable
fun adviceToneColor(tone: AdviceTone): Color = when (tone) {
    AdviceTone.Plain -> MaterialTheme.colorScheme.onSurface
    AdviceTone.Hurry, AdviceTone.Doubt -> MaterialTheme.colorScheme.tertiary
    AdviceTone.Run, AdviceTone.Miss, AdviceTone.Cancelled -> MaterialTheme.colorScheme.error
    AdviceTone.Muted -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** `AdviceStatusLine.vue`: what to do, as one line; only the states asking the rider to act take a colour. */
@Composable
fun AdviceStatusLine(status: AdviceStatus, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    val tnum = style.copy(fontFeatureSettings = "tnum")
    val color = adviceToneColor(status.tone)
    val details = status.details.joinToString(" · ")
    Row(
        modifier.clearAndSetSemantics { contentDescription = listOfNotNull(status.word, details.ifEmpty { null }).joinToString(", ") },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        status.word?.let { word ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (status.kind == AdviceKind.Missed || status.kind == AdviceKind.Gone) LucideIcon("CircleSlash", 14.dp, tint = color)
                Text(word, style = tnum, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
            }
        }
        if (details.isNotEmpty()) Text(details, style = tnum, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** `CrossoverTip.vue`: another way that beats the best transit trip after a time, with that mode's icon in its colour. */
@Composable
fun CrossoverTip(text: String, iconMode: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LucideIcon(getModeIcon(iconMode), 16.dp, tint = cssColor(getTravelModeColor(iconMode)))
        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
