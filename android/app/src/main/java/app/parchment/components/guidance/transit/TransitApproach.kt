package app.parchment.components.guidance.transit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.adviceToneColor
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.AdviceWriter
import app.parchment.lib.directions.RaceZoneKind
import app.parchment.lib.directions.approachRace
import app.parchment.lib.directions.arrivalZone
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.RunChoice
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.followingRuns
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.lib.transit.approachReach
import app.parchment.stores.guidance.RunChoices
import app.parchment.types.TimelineSegment
import kotlin.math.max

/**
 * The web's `TransitApproach` under the turn banner while walking to the stop: the ride's bullet, when it and the next
 * runs leave, whether you'll make it, and on foot the race of your walk against the departure. Tapping it lists the runs.
 */
@Composable
fun TransitApproach(
    stage: TransitStage.ToStop,
    segment: TimelineSegment?,
    runs: RunChoices,
    nowMs: Double,
    toStopSec: Double,
    onFoot: Boolean,
    runPace: Double?,
    use24Hour: Boolean,
    onToggle: () -> Unit,
    onChoose: (RunChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val runFactor = if (onFoot) runPace else null
    val race = approachRace(stage.departureMs, nowMs, toStopSec, runFactor)
    val reach = AdviceWriter(t) { formatClock(it, use24Hour) }.reachWord(approachReach(stage.departureMs, nowMs, toStopSec, runFactor))
    val comfortable = if (arrivalZone(race, nowMs) == RaceZoneKind.Calm) "early" else "ok"
    fun lead(ms: Double) = formatDurationCompact(max(0.0, (ms - nowMs) / 1000))
    val later = followingRuns(runs.choices, stage.departureMs).joinToString(", ") { (candidate) ->
        val other = candidate.line.takeIf { it.isNotEmpty() && it != segment?.lineName }?.let { "$it " }.orEmpty()
        other + lead(candidate.departureMs)
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val label = t("guidance.transit.otherRuns")
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggle).semantics { contentDescription = label }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                segment?.lineName?.let { RouteBullet(it, segment.lineColor, segment.lineTextColor) }
                Text(
                    buildAnnotatedString {
                        append(t("guidance.transit.inDuration", mapOf("duration" to lead(stage.departureMs))))
                        if (later.isNotEmpty()) withStyle(SpanStyle(color = muted)) { append(", $later") }
                    },
                    style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    reach?.first ?: t("guidance.transit.reach.$comfortable"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = reach?.let { adviceToneColor(it.second) } ?: MaterialTheme.colorScheme.primary,
                )
                LucideIcon(if (runs.open) "ChevronUp" else "ChevronDown", 18.dp, tint = muted)
            }
            if (onFoot) ApproachRace(race, nowMs, segment?.lineName, use24Hour, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            AnimatedVisibility(runs.open, enter = expandVertically(), exit = shrinkVertically()) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    RunPicker(runs, nowMs, use24Hour, onChoose, Modifier.padding(vertical = 4.dp))
                }
            }
        }
    }
}
