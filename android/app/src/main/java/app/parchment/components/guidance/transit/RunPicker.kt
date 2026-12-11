package app.parchment.components.guidance.transit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.adviceToneColor
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.AdviceTone
import app.parchment.lib.directions.AdviceWriter
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.RunChoice
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.stores.guidance.RunChoices
import java.time.Instant
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The web's `RunPicker`: the runs still to leave, soonest first, each with how reachable it is; some may let the rider
 * off a stop early, when the time at the door tells the rows apart. The booked run is checked.
 */
@Composable
fun RunPicker(runs: RunChoices, nowMs: Double, use24Hour: Boolean, onChoose: (RunChoice) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val writer = AdviceWriter(t) { formatClock(it, use24Hour) }
    val byDoor = runs.choices.any { it.exit != null }
    fun clock(ms: Double) = formatClock(Instant.ofEpochMilli(ms.toLong()), use24Hour)
    Column(modifier.fillMaxWidth()) {
        runs.choices.forEach { choice ->
            val candidate = choice.candidate
            val door = choice.doorMs
            val title = if (byDoor && door != null) t("guidance.transit.getThere", mapOf("time" to clock(door))) else formatDurationCompact(max(0.0, (candidate.departureMs - nowMs) / 1000))
            val exit = choice.exit
            val arrival = choice.arrivalMs
            val detail = listOfNotNull(
                clock(candidate.departureMs),
                when {
                    exit != null -> t("guidance.transit.offAtWalk", mapOf("stop" to runs.stopNames[exit.stop].orEmpty(), "minutes" to (exit.walkSec / 60).roundToInt().toString()))
                    arrival != null && !byDoor -> t("guidance.transit.arrivesAt", mapOf("time" to clock(arrival)))
                    else -> null
                },
            ).joinToString(" · ")
            val hint = writer.reachWord(choice.reach) ?: (t("directions.advice.status.spare", mapOf("minutes" to floor(choice.spareSec / 60).toInt().toString())) to AdviceTone.Muted)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { selected = choice.booked }.clickable(enabled = !choice.booked) { onChoose(choice) }.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RouteBullet(candidate.line, candidate.color, candidate.textColor, size = BulletSize.Md)
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                        color = if (choice.soonest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(hint.first, style = MaterialTheme.typography.labelLarge, color = adviceToneColor(hint.second))
                if (choice.booked) LucideIcon("Check", 18.dp, tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (runs.choices.isEmpty()) {
            Text(
                t(if (runs.loading) "guidance.transit.loadingRuns" else "guidance.transit.noOtherRuns"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
    }
}
