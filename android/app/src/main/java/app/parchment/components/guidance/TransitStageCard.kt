package app.parchment.components.guidance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.TransitSegmentInput
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.departureText
import app.parchment.lib.guidance.stageHeadline
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import java.time.Instant

/** What a transit stage shows in place of the turn banner, or null for walking to the stop (the turns lead then). */
data class StageText(val headline: String, val detail: String?, val urgent: Boolean)

fun stageText(stage: TransitStage, nowMs: Double, use24Hour: Boolean, t: Translate): StageText? = when (stage) {
    is TransitStage.ToStop -> null
    is TransitStage.Wait -> StageText(
        stageHeadline(stage, nowMs, t)!!,
        "${t("guidance.transit.from", mapOf("stop" to stage.stop))} · ${formatClock(Instant.ofEpochMilli(stage.departureMs.toLong()), use24Hour)}",
        urgent = false,
    )
    is TransitStage.Riding -> StageText(
        stageHeadline(stage, nowMs, t)!!,
        listOfNotNull(
            t("guidance.transit.nextStop", mapOf("stop" to stage.nextStop)).takeIf { !stage.alighting && stage.stopsLeft > 1 },
            t.plural("guidance.transit.stopsLeft", stage.stopsLeft, mapOf("n" to stage.stopsLeft.toString())).takeIf { !stage.alighting },
        ).joinToString(" · ").ifEmpty { null },
        urgent = stage.alighting || stage.stopsLeft == 1,
    )
    is TransitStage.MissedVehicle -> StageText(t("guidance.transit.missedVehicle", mapOf("line" to "")).trim(), null, urgent = true)
    is TransitStage.MissedStop -> StageText(t("guidance.transit.missedStop", mapOf("stop" to stage.alight)), t("guidance.transit.missedStopHint"), urgent = true)
}

/**
 * The web's `TransitStageCard` in the banner's place: the line's bullet and where it's heading, then the countdown or
 * when to get off, large, and the stop or the stops left under it.
 */
@Composable
fun TransitStageCard(stage: TransitStage, segment: TransitSegmentInput?, nowMs: Double, use24Hour: Boolean, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val text = stageText(stage, nowMs, use24Hour, t)?.let {
        if (stage is TransitStage.MissedVehicle) it.copy(headline = t("guidance.transit.missedVehicle", mapOf("line" to segment?.lineName.orEmpty()))) else it
    } ?: return
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (text.urgent) colors.tertiary else colors.primary,
        contentColor = if (text.urgent) colors.onTertiary else colors.onPrimary,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val line = segment?.lineName
            if (line != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RouteBullet(line, segment.lineColor, segment.lineTextColor, size = BulletSize.Md)
                val toward = segment.directionLabel ?: segment.headsign
                if (toward != null) {
                    LucideIcon("ArrowRight", 14.dp)
                    Text(toward, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(text.headline, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), maxLines = 2)
            text.detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** Walking to the stop: when the ride leaves, under the turn banner (`TransitApproach`). */
@Composable
fun TransitApproachChip(stage: TransitStage.ToStop, nowMs: Double, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    GuidanceNoticeChip("${departureText(stage.departureMs, nowMs, t)} · ${stage.stop}", "Clock", modifier)
}
