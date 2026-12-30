package app.parchment.components.transit.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.cssColor
import app.parchment.components.ui.HoverTooltip
import app.parchment.components.ui.DisclosureContent
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberChevronRotation
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationShort
import app.parchment.lib.transit.BoardingPosition
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationGuidanceWriter
import app.parchment.lib.transit.StationStep
import app.parchment.lib.transit.StationTransfer
import app.parchment.lib.transit.StationWalk
import app.parchment.lib.transit.WalkKind
import app.parchment.lib.transit.boardingCar
import app.parchment.lib.transit.platformSpot
import app.parchment.lib.transit.routeHex
import app.parchment.lib.transit.stationTransfer
import app.parchment.lib.transit.stationWalksAt

/** `StationGuidanceRows.vue`: how a change is made and the walks through the station belonging with segment [index]. */
@Composable
fun StationGuidanceRows(segments: List<GuidanceSegment>, index: Int, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val writer = StationGuidanceWriter(t)
    val transfer = stationTransfer(segments, index)
    val walks = stationWalksAt(segments, index).filter { placed ->
        placed.kind != WalkKind.Transfer || writer.signText(segments, placed) != null || (!placed.walk.estimate && placed.walk.steps.isNotEmpty())
    }
    val entrance = writer.entrancePhrase(segments.getOrNull(index)?.stationEntrance)
    if (transfer == null && walks.isEmpty() && entrance == null) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entrance?.let { EntranceRow(it, segments[index].stationEntrance?.role == "exit", segments[index].stationEntrance?.accessType == "elevator") }
        transfer?.let { TransferChip(it, writer) }
        walks.forEach { placed ->
            StationWalkSteps(placed.walk, writer, writer.signText(segments, placed), platformSpot(segments, placed.kind, placed.ride), timed = placed.kind != WalkKind.Transfer)
        }
    }
}

@Composable
private fun EntranceRow(text: String, exit: Boolean, elevator: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LucideIcon(if (elevator) "ArrowUpDown" else if (exit) "LogOut" else "LogIn", 14.dp, tint = muted)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** `TransferChip.vue`: the kind of change, then its time and how it's made. */
@Composable
private fun TransferChip(transfer: StationTransfer, writer: StationGuidanceWriter) {
    val t = rememberTranslate()
    val (kind, parts) = writer.transferParts(transfer)
    val estimated = if (transfer.isEstimate) t("directions.station.estimated") else null
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val chip = @Composable {
        Row(
            Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .clearAndSetSemantics { contentDescription = (listOf(kind) + parts + listOfNotNull(estimated)).joinToString(", ") },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            LucideIcon("ArrowLeftRight", 12.dp, tint = muted)
            Text(kind, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
            parts.forEach { Text("· $it", style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = muted, maxLines = 1) }
        }
    }
    if (estimated != null) HoverTooltip(estimated, below = true, content = chip) else chip()
}

/** `StationWalkSteps.vue`: a walk inside a station, its steps behind a disclosure, else the signs to follow. */
@Composable
private fun StationWalkSteps(walk: StationWalk, writer: StationGuidanceWriter, sign: String?, spot: String?, timed: Boolean) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val steps = if (walk.estimate) emptyList() else walk.steps
    val time = (if (walk.estimate) "≈ " else "") + formatDurationShort(walk.seconds, t("directions.duration.minutes"), t("directions.duration.seconds"))
    val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    when {
        steps.isEmpty() && sign != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LucideIcon("Signpost", 14.dp, tint = muted)
            Text(sign + if (timed) " · $time" else "", style = style)
        }
        steps.isEmpty() -> Text(t("directions.station.insideStation") + " · " + time, style = style, color = muted)
        else -> {
            var open by rememberSaveable { mutableStateOf(false) }
            Column {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(role = Role.Button) { open = !open },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        listOf(t("directions.station.insideStation"), writer.stepsCount(steps.size)).joinToString(" · ") + if (timed) " · $time" else "",
                        style = style,
                        color = muted,
                        modifier = Modifier.weight(1f),
                    )
                    LucideIcon("ChevronDown", 16.dp, Modifier.rotate(rememberChevronRotation(open)), tint = muted)
                }
                DisclosureContent(open) {
                    Column(Modifier.padding(top = 2.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        steps.forEachIndexed { i, step -> StepRow(step, writer.stepText(steps, i, spot), writer) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(step: StationStep, text: String, writer: StationGuidanceWriter) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val landmark = step.landmark?.takeUnless { it in step.instruction }
    val note = listOfNotNull(writer.levelChangeText(step.levelChange), landmark).joinToString(" · ")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LucideIcon(stationStepIcon(step), 14.dp, Modifier.padding(top = 2.dp), tint = muted)
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodySmall)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.labelSmall, color = muted)
        }
        if (step.duration >= 1) {
            Text(formatDurationShort(step.duration, t("directions.duration.minutes"), t("directions.duration.seconds")), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = muted)
        }
    }
}

/** `stationStepIcon` as Lucide glyphs. */
fun stationStepIcon(step: StationStep): String {
    val down = (step.levelChange ?: 0.0) < 0
    return when (step.type) {
        "stairs" -> if (down) "ChevronsDown" else "ChevronsUp"
        "escalator" -> if (down) "ArrowDownRight" else "ArrowUpRight"
        "elevator" -> "ArrowUpDown"
        "fare_gate" -> "Ticket"
        "enter" -> "LogIn"
        "exit" -> "LogOut"
        "platform" -> "TrainFrontTunnel"
        "board" -> "TrainFront"
        else -> "Footprints"
    }
}

/** `BoardingHint.vue`: five cars with the one to board in the line's colour, where to stand and why. */
@Composable
fun BoardingHint(position: BoardingPosition, lineColor: String?, waitSeconds: Double?, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val (headline, detail) = StationGuidanceWriter(t).boardingText(position, waitSeconds)
    val car = boardingCar(position, CARS)
    val fill = lineColor?.let { cssColor(routeHex(it)) } ?: MaterialTheme.colorScheme.onSurface
    val empty = MaterialTheme.colorScheme.outlineVariant
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(CARS) { i -> Box(Modifier.width(8.dp).size(8.dp).background(if (i == car) fill else empty, RoundedCornerShape(2.dp))) }
            LucideIcon("Play", 8.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column {
            Text(headline, style = MaterialTheme.typography.labelLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val CARS = 5
