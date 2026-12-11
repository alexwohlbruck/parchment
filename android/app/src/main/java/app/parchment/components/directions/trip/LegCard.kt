package app.parchment.components.directions.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.directions.SegmentIcon
import app.parchment.components.directions.cssColor
import app.parchment.components.directions.longDuration
import app.parchment.components.ui.DisclosureContent
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberChevronRotation
import app.parchment.lib.directions.LegDetail
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.Stretch
import app.parchment.lib.directions.StretchSurface
import app.parchment.lib.directions.comfortableShare
import app.parchment.lib.directions.formatFareBreakdown
import app.parchment.lib.directions.formatRentalFare
import app.parchment.lib.directions.headsUpHazards
import app.parchment.lib.directions.legHeadsUp
import app.parchment.lib.directions.legStretches
import app.parchment.lib.directions.stretchAt
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.directions.modeColor
import app.parchment.lib.directions.movingDuration
import app.parchment.lib.directions.waitMinutes
import app.parchment.lib.guidance.hazardCounts
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatElevation
import app.parchment.types.TimelineSegment
import kotlin.math.roundToInt

/** A walk across a forecourt has nothing to unfold. */
private const val MIN_FOLD_METERS = 150.0

/** What each mode's hazard line counts. */
private val COUNTED = mapOf(
    "walking" to listOf("crosswalk", "traffic_signals"),
    "cycling" to listOf("traffic_signals", "stop", "crosswalk"),
    "driving" to listOf("traffic_signals"),
)

/** Formats metres in the user's units. */
typealias DistanceFormat = (Double) -> String

/**
 * The web's `LegCard`, for walking, cycling, driving and shared bikes and scooters: the mode on the rail, where the leg goes
 * and how long it moves, then what to know on the way. [open] unfolds it to the streets it takes; [onHighlight] holds an
 * instruction's map point while its row is pressed. Folds expand with motion per 00c. M3:
 * [Lists](https://m3.material.io/components/lists/overview), [Cards](https://m3.material.io/components/cards/overview).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LegCard(
    segment: TimelineSegment,
    detail: LegDetail,
    segmentIndex: Int,
    title: String,
    railAbove: Color?,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    highlighted: Pair<Int, Int>?,
    onHighlight: (Pair<Int, Int>?) -> Unit,
    premium: Boolean,
    metric: Boolean,
    distance: DistanceFormat,
    arrival: String?,
    onUnlock: (String) -> Unit,
    modifier: Modifier = Modifier,
    guidance: (@Composable () -> Unit)? = null,
    /** Live: metres into this leg, when the traveller is on it. */
    progress: Double? = null,
) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val cycling = segment.mode == "cycling" || segment.mode == "biking"
    val rail = cssColor(modeColor(segment.mode))
    val stretches = remember(segment.id, detail) { legStretches(segment.mode, detail.instructions, detail.edges) }
    val foldable = segment.distance >= MIN_FOLD_METERS && (stretches.size > 1 || detail.instructions.size > 2)
    var turnsOpen by rememberSaveable(segment.id) { mutableStateOf(false) }

    val context = remember(segment.id, detail, metric) {
        buildList {
            detail.vehicleName?.takeIf { segment.ownership == "personal" && segment.mode != "walking" }?.let { add(it to false) }
            if (cycling) comfortableShare(detail.edges)?.let { add(t("directions.leg.comfortable", mapOf("pct" to (it * 100).roundToInt().toString())) to false) }
            val gain = if (segment.mode == "driving") 0.0 else detail.totalElevationGain ?: 0.0
            if (gain >= 10) add(formatElevation(gain, metric) to true)
        }
    }
    val headsUp = remember(segment.id, detail) { legHeadsUp(segment.mode, detail.hazards).take(2) }
    val counts = if (!premium) emptyList() else hazardCounts(detail.hazards)
        .filter { it.kind in COUNTED[if (cycling) "cycling" else segment.mode].orEmpty() }
        .map { t.plural("guidance.hazardCounts.${it.kind}", it.count, mapOf("n" to it.count.toString())) }
    val warnings = remember(segment.id, detail) {
        val hazards = headsUpHazards(segment.mode, detail.hazards)
        stretches.map { s -> hazards.filter { it.startDistance >= s.from && it.startDistance < s.to }.map { it.kind }.distinct() }
    }

    Box(modifier.fillMaxWidth().legCard(MaterialTheme.colorScheme.surfaceContainerHigh).rail(railAbove, rail, 24.dp).padding(bottom = ROW_GAP)) {
        SegmentIcon(
            segment.mode,
            Modifier.padding(top = 10.dp).timelineNode(TimelineNode.At(segmentIndex, 0.0)),
            segment.routeType,
            ring = MaterialTheme.colorScheme.surfaceContainerLow,
        )
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = CONTENT_START, end = 14.dp, top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        longDuration(movingDuration(segment.duration, segment.waitSeconds)),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = muted,
                    )
                }
                if (context.isNotEmpty()) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    context.forEachIndexed { i, (text, climb) ->
                        if (i > 0) Text(" · ", style = MaterialTheme.typography.bodySmall, color = muted.copy(alpha = 0.6f))
                        if (climb) LucideIcon("TrendingUp", 12.dp, Modifier.padding(end = 4.dp), tint = muted)
                        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = muted)
                    }
                }
                val wait = waitMinutes(segment.waitSeconds)
                if (wait > 0) Text(
                    t("directions.leg.wait", mapOf("minutes" to wait.toString())),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    modifier = Modifier.padding(top = 2.dp),
                )
                detail.shared?.let { SharedMobilityBox(it, t, onUnlock, Modifier.padding(top = 10.dp)) }
                guidance?.let { Box(Modifier.padding(top = 10.dp)) { it() } }
                if (headsUp.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    headsUp.forEach { item ->
                        val warning = warningColors()
                        val (ink, container) = if (item.severity == "low") muted to MaterialTheme.colorScheme.surfaceContainerHighest else warning.ink to warning.container
                        Row(
                            Modifier.height(24.dp).background(container, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LucideIcon("TriangleAlert", 12.dp, tint = ink)
                            Text(
                                (if (item.count > 1) "${item.count}× " else "") + t("guidance.hazards.${item.kind}"),
                                style = MaterialTheme.typography.labelMedium,
                                color = ink,
                            )
                            Text(
                                "· " + t("directions.leg.hazardAt", mapOf("distance" to distance(item.at))),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = ink.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            }
            if (foldable) {
                HorizontalDivider(Modifier.padding(start = CARD_START, top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                FoldFooter(
                    label = progress?.let { t("directions.leg.left", mapOf("distance" to distance((segment.distance - it).coerceAtLeast(0.0)))) }
                        ?: foldLabel(stretches, open, segment.distance, distance, t),
                    open = open,
                    onToggle = { onOpenChange(!open) },
                    modifier = Modifier.padding(start = CARD_START),
                )
            } else {
                Spacer(Modifier.height(12.dp))
            }
            if (foldable) DisclosureContent(open) {
                Column {
                    val current = progress?.let { stretchAt(stretches, it) } ?: -1
                    stretches.forEachIndexed { si, stretch ->
                        StretchRow(
                            stretch = stretch,
                            mode = segment.mode,
                            rail = rail,
                            warnings = warnings[si].map { t("guidance.hazards.$it") },
                            distance = distance,
                            onPress = { pressed -> onHighlight(if (pressed) segmentIndex to stretch.instructions.first() else null) },
                            node = TimelineNode.At(segmentIndex, stretch.from),
                            share = if (si == current) progress?.let { ((it - stretch.from) / (stretch.to - stretch.from).coerceAtLeast(1.0)).coerceIn(0.0, 1.0).toFloat() } else null,
                            modifier = Modifier.alpha(if (si < current) 0.4f else 1f),
                        )
                    }
                    Column(Modifier.padding(start = CONTENT_START, end = 14.dp, bottom = 4.dp)) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { turnsOpen = !turnsOpen },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                if (turnsOpen) t("directions.leg.hideTurns")
                                else t.plural("directions.leg.allTurns", detail.instructions.size, mapOf("n" to detail.instructions.size.toString())),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        DisclosureContent(turnsOpen) {
                            Column(Modifier.padding(bottom = 8.dp)) {
                                detail.instructions.forEachIndexed { index, instruction ->
                                    val key = segmentIndex to index
                                    val arrive = arrival != null && index == detail.instructions.lastIndex && instruction.maneuverKind() == ManeuverKind.Arrive
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 36.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (highlighted == key) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                                            .whilePressed(key) { pressed -> onHighlight(if (pressed) key else null) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        ManeuverIcon(instruction.maneuverKind(), Modifier.padding(top = 2.dp).size(14.dp), instruction.exitNumber, tint = muted)
                                        Text(if (arrive) arrival!! else instruction.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        if (instruction.distance > 0) Text(
                                            distance(instruction.distance),
                                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                            color = muted,
                                        )
                                    }
                                }
                            }
                        }
                        if (counts.isNotEmpty()) Text(counts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
            }
        }
    }
}

/** "via Elm St, 5th St" from the two longest named stretches while folded; the leg's distance open, or with no names. */
private fun foldLabel(stretches: List<Stretch>, open: Boolean, legDistance: Double, distance: DistanceFormat, t: app.parchment.lib.i18n.Translate): String {
    if (open) return distance(legDistance)
    val named = stretches.filter { it.name != null }
    val longest = named.sortedByDescending { it.to - it.from }.take(2).toSet()
    val streets = named.filter { it in longest }.joinToString(", ") { it.name!! }
    return if (streets.isNotEmpty()) t("directions.leg.via", mapOf("streets" to streets)) else distance(legDistance)
}

/** The fold's footer: what the leg runs along, and a chevron in a circle that turns as it opens. */
@Composable
fun FoldFooter(label: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable RowScope.() -> Unit)? = null) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = if (open) RoundedCornerShape(0.dp) else RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onToggle)
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) leading() else Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = muted, modifier = Modifier.size(16.dp).rotate(rememberChevronRotation(open)))
        }
    }
}

/** One street of an open leg: a dot on the rail, its name and length, its surface, climb and warnings, and the turns off it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StretchRow(
    stretch: Stretch,
    mode: String,
    rail: Color,
    warnings: List<String>,
    distance: DistanceFormat,
    onPress: (Boolean) -> Unit,
    node: TimelineNode,
    share: Float?,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tag = stretchTag(stretch, mode)?.let { t(it) }
    Box(modifier.fillMaxWidth().whilePressed(stretch.from) { onPress(it) }) {
        Box(
            Modifier
                .offset(x = RAIL_COLUMN / 2 - 5.dp, y = 15.dp)
                .timelineNode(node)
                .size(10.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                .padding(2.dp)
                .background(stretch.quality?.let { cssColor(it.color) } ?: rail, CircleShape),
        )
        Column(Modifier.padding(start = CONTENT_START, end = 14.dp)) {
            val current = if (share != null) {
                Modifier.padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 8.dp)
            } else Modifier
            Column(current.padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stretch.name ?: t("directions.leg.unnamed.${stretch.surface.id}"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (share != null) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(distance(stretch.to - stretch.from), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = muted)
                }
                if (tag != null || stretch.climb != null || warnings.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = 1.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tag != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            stretch.quality?.let { Box(Modifier.size(7.dp).background(cssColor(it.color), RoundedCornerShape(2.dp))) }
                            Text(tag, style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                        stretch.climb?.let { climb ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                LucideIcon("TrendingUp", 12.dp, tint = muted)
                                Text(t("directions.leg.climb", mapOf("pct" to climb.toString())), style = MaterialTheme.typography.bodySmall, color = muted)
                            }
                        }
                        val warning = warningColors().ink
                        warnings.forEach { text ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                LucideIcon("TriangleAlert", 12.dp, tint = warning)
                                Text(text, style = MaterialTheme.typography.bodySmall, color = warning)
                            }
                        }
                    }
                }
                if (share != null) Box(
                    Modifier.padding(top = 6.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
                ) {
                    Box(Modifier.fillMaxWidth(share).fillMaxHeight().clip(CircleShape).background(rail))
                }
            }
            stretch.exits.take(2).forEach { exit ->
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ManeuverIcon(exit.maneuverKind(), Modifier.size(14.dp), exit.exitNumber, tint = muted.copy(alpha = 0.8f))
                    Text(exit.text, style = MaterialTheme.typography.bodySmall, color = muted.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A stretch's surface tag key: stairs or sidewalk on foot, the bike facility on a bike, none when driving or unnamed. */
private fun stretchTag(stretch: Stretch, mode: String): String? {
    if (mode == "driving" || stretch.name == null) return null
    if (mode == "walking") return when (stretch.surface) {
        StretchSurface.Steps -> "directions.leg.surface.steps"
        StretchSurface.Path -> "directions.leg.surface.sidewalk"
        else -> null
    }
    return if (stretch.surface == StretchSurface.Unknown) null else "directions.leg.surface.${stretch.surface.id}"
}

/** The bike or scooter share: where to pick up and drop off, who runs it, how many are there, what it costs, and Unlock. */
@Composable
private fun SharedMobilityBox(shared: app.parchment.lib.directions.SharedMobility, t: app.parchment.lib.i18n.Translate, onUnlock: (String) -> Unit, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                shared.stationName?.let { from ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(from, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        shared.toStationName?.let { to ->
                            LucideIcon("ArrowRight", 12.dp, Modifier.padding(horizontal = 2.dp), tint = muted)
                            Text(to, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        }
                    }
                }
                Text(
                    shared.provider + if (shared.propulsionType == "electric_assist") " · " + t("directions.leg.eBike") else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
            shared.availableVehicles?.let { n ->
                Text(
                    t.plural("directions.leg.available.${if (shared.vehicleType == "scooter") "scooter" else "bike"}", n, mapOf("n" to n.toString())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        shared.pricing?.let { pricing ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(formatRentalFare(pricing, t), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(formatFareBreakdown(pricing, t), style = MaterialTheme.typography.bodySmall, color = muted)
            }
        }
        app.parchment.lib.safeHref(shared.unlockUri)?.let { href ->
            FilledTonalButton(onClick = { onUnlock(href) }, modifier = Modifier.fillMaxWidth(), contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                Text(t("directions.leg.unlockIn", mapOf("provider" to shared.provider)))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            }
        }
    }
}
