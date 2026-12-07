package app.parchment.components.guidance.transit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.components.transit.trip.BoardingHint
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.RideCertainty
import app.parchment.lib.guidance.STALE_POSITION_MS
import app.parchment.lib.guidance.TransitStage
import app.parchment.lib.guidance.alightText
import app.parchment.lib.guidance.departureText
import app.parchment.lib.guidance.minutesUntil
import app.parchment.lib.guidance.rideCertainty
import app.parchment.lib.guidance.stageHeadline
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationCompact
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.waitWalkSeconds
import app.parchment.lib.units.formatDistance
import app.parchment.stores.guidance.TransitGuidanceState
import app.parchment.types.TimelineSegment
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

/** At or this close to the stop, the awaited vehicle is "At the stop". */
private const val VEHICLE_AT_STOP_METERS = 60.0

/** What the stage card can be asked to do. */
class StageActions(
    val onPickRun: () -> Unit,
    val onNextRun: () -> Unit,
    val onAnotherWay: () -> Unit,
    val onAlight: () -> Unit,
)

/**
 * The web's `TransitStageCard` in the banner's place: the line's bullet and where it's heading, then the countdown or
 * when to get off, large. Waiting it times the departure and says where the vehicle is; riding it counts the stops and
 * says what follows, with "I got off"; past the plan it offers the next run or another route.
 */
@Composable
fun TransitStageCard(
    stage: TransitStage,
    segments: List<TimelineSegment>,
    transit: TransitGuidanceState,
    nowMs: Double,
    use24Hour: Boolean,
    metric: Boolean,
    actions: StageActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    noLaterRun: Boolean = false,
) {
    val t = rememberTranslate()
    val segment = segments.getOrNull(stage.segmentIndex)
    val urgent = stageText(stage, nowMs, use24Hour, t)?.urgent ?: false
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (urgent) colors.tertiary else colors.primary,
        contentColor = if (urgent) colors.onTertiary else colors.onPrimary,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = if (compact) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (stage is TransitStage.Wait || stage is TransitStage.Riding) LineRow(stage, segment, transit, nowMs, metric, compact, t)
            when (stage) {
                is TransitStage.Wait -> if (!compact) Waiting(stage, segment, transit.runs.open, nowMs, use24Hour, actions.onPickRun, t)
                is TransitStage.Riding -> Riding(stage, segments, transit, nowMs, actions.onAlight, t)
                is TransitStage.MissedVehicle -> {
                    val line = segment?.lineName.orEmpty()
                    Headline(t("guidance.transit.missedVehicle", mapOf("line" to line)).trim())
                    val recovering = transit.recovery != null
                    if (!recovering && noLaterRun) Muted(t("guidance.transit.noLaterRun"))
                    if (!recovering) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CardButton(if (line.isNotEmpty()) t("guidance.transit.nextLine", mapOf("line" to line)) else t("guidance.transit.nextDeparture"), Modifier.weight(1f), enabled = !transit.rebooking && !noLaterRun, onClick = actions.onNextRun)
                        CardOutlinedButton(t("guidance.transit.anotherRoute"), Modifier.weight(1f), onClick = actions.onAnotherWay)
                    }
                }
                is TransitStage.MissedStop -> {
                    Headline(t("guidance.transit.missedStop", mapOf("stop" to stage.alight)))
                    Muted(t("guidance.transit.missedStopHint"))
                    CardOutlinedButton(t("guidance.transit.anotherRoute"), Modifier.fillMaxWidth(), onClick = actions.onAnotherWay)
                }
                is TransitStage.ToStop -> Unit
            }
        }
    }
}

@Composable
private fun LineRow(stage: TransitStage, segment: TimelineSegment?, transit: TransitGuidanceState, nowMs: Double, metric: Boolean, compact: Boolean, t: Translate) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        segment?.lineName?.let { RouteBullet(it, segment.lineColor, segment.lineTextColor, size = BulletSize.Md) }
        val toward = segment?.directionLabel?.ifEmpty { null } ?: segment?.headsign?.ifEmpty { null } ?: segment?.lineLongName
        if (toward != null) {
            LucideIcon("ArrowRight", 14.dp)
            Text(toward, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        } else Spacer(Modifier.weight(1f))
        val trailing = when {
            compact && stage is TransitStage.Wait -> departureText(stage.departureMs, nowMs, t)
            else -> whereabouts(stage, transit, nowMs, metric, t)
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1) }
    }
}

/** Where the awaited vehicle is, while the feed places it. */
private fun whereabouts(stage: TransitStage, transit: TransitGuidanceState, nowMs: Double, metric: Boolean, t: Translate): String? {
    val approach = transit.approach?.takeIf { stage is TransitStage.Wait && it.segmentIndex == stage.segmentIndex }?.approach ?: return null
    if (approach.passed || nowMs - approach.atMs > STALE_POSITION_MS) return null
    if (approach.meters < VEHICLE_AT_STOP_METERS) return t("guidance.transit.vehicleAtStop")
    return t("guidance.transit.vehicleAway", mapOf("distance" to formatDistance(approach.meters, metric)))
}

@Composable
private fun Waiting(stage: TransitStage.Wait, segment: TimelineSegment?, picking: Boolean, nowMs: Double, use24Hour: Boolean, onPickRun: () -> Unit, t: Translate) {
    Headline(departureText(stage.departureMs, nowMs, t))
    val label = t("guidance.transit.otherRuns")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable(onClick = onPickRun).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "${t("guidance.transit.from", mapOf("stop" to stage.stop))} · ${formatClock(Instant.ofEpochMilli(stage.departureMs.toLong()), use24Hour)}",
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        LucideIcon(if (picking) "ChevronUp" else "ChevronDown", 18.dp)
    }
    val position = segment?.let { GuidanceSegment.of(it).boardingPosition }
    if (position != null) BoardingHint(position, segment.lineColor, waitWalkSeconds(position, stage.departureMs, nowMs))
}

@Composable
private fun Riding(stage: TransitStage.Riding, segments: List<TimelineSegment>, transit: TransitGuidanceState, nowMs: Double, onAlight: () -> Unit, t: Translate) {
    Headline(alightText(stage, t))
    val stops = t.plural("guidance.transit.stopsLeft", stage.stopsLeft, mapOf("n" to stage.stopsLeft.toString()))
    val minutes = minutesUntil(stage.arrivalMs, nowMs)
    val detail = if (stage.alighting) null else minutes?.let { "$stops · ${formatDurationCompact(it * 60.0)}" } ?: stops
    val next = if (stage.stopsLeft > 1) t("guidance.transit.nextStop", mapOf("stop" to stage.nextStop)) else stage.alight
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(next, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val certainty = rideCertainty(transit.rideEstimate)
        if (detail != null && certainty != RideCertainty.Live) {
            val estimated = t("guidance.transit.estimated")
            LucideIcon(if (certainty == RideCertainty.Uncertain) "SignalZero" else "SignalLow", 14.dp, Modifier.semantics { contentDescription = estimated })
        }
        detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1) }
    }
    HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.24f))
    AfterRideLine(segments, stage.segmentIndex, onAlight)
}

@Composable
internal fun Headline(text: String) =
    Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), maxLines = 2)

@Composable
internal fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = 0.8f), maxLines = 2)

/** The card's main action, inverted out of its colour. */
@Composable
internal fun CardButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = LocalContentColor.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = surfaceUnder(), disabledContainerColor = ink.copy(alpha = 0.32f), disabledContentColor = surfaceUnder()),
    ) { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
internal fun CardOutlinedButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ink = LocalContentColor.current
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        border = BorderStroke(1.dp, ink.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = ink),
    ) { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** The card colour under the current content colour: primary or tertiary. */
@Composable
private fun surfaceUnder(): Color {
    val colors = MaterialTheme.colorScheme
    return if (LocalContentColor.current == colors.onTertiary) colors.tertiary else colors.primary
}
