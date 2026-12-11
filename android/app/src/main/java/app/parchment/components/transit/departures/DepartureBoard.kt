package app.parchment.components.transit.departures

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.parchment.components.directions.adviceToneColor
import app.parchment.components.directions.cssColor
import app.parchment.components.transit.alerts.ServiceAlertBadge
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.lib.directions.AdviceTone
import app.parchment.lib.directions.AdviceWriter
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.BoardChip
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.Reach
import app.parchment.lib.transit.routeHex

private val CHIP_WIDTH = 78.dp
private val EDGE_FADE = 16.dp

/**
 * `DepartureBoard.vue`: the runs around the planned one as countdown chips in a row, landing on the first catchable
 * one. The planned run is outlined in the line's colour; tapping another moves the trip onto it.
 */
@Composable
fun DepartureBoard(
    chips: List<BoardChip>,
    leg: BoardLeg,
    busy: Boolean,
    onChoose: (Double) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val list = rememberLazyListState()
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(chips.map { it.run.ms }) {
        if (landed || chips.isEmpty()) return@LaunchedEffect
        landed = true
        val first = chips.indexOfFirst { !it.departed && it.reach != Reach.Unreachable }.takeIf { it >= 0 } ?: chips.indexOfFirst { !it.departed }
        if (first > 0) list.scrollToItem(first)
    }
    LazyRow(
        modifier
            .fillMaxWidth()
            .alpha(if (busy) 0.5f else 1f)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val fade = EDGE_FADE.toPx()
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, fade), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - fade, size.width),
                    topLeft = Offset(size.width - fade, 0f),
                    size = Size(fade, size.height),
                    blendMode = BlendMode.DstIn,
                )
            },
        state = list,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        userScrollEnabled = !busy,
    ) {
        items(chips, key = { it.run.ms }) { chip -> Chip(chip, leg, enabled = !busy) { onChoose(chip.run.ms) } }
    }
}

@Composable
private fun Chip(chip: BoardChip, leg: BoardLeg, enabled: Boolean, onClick: () -> Unit) {
    val t = rememberTranslate()
    val writer = remember(t) { AdviceWriter(t) { "" } }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val faint = MaterialTheme.colorScheme.outline
    val (word, tone) = when {
        chip.cancelled -> t("directions.advice.short.cancelled") to AdviceTone.Cancelled
        chip.departed -> null to AdviceTone.Muted
        chip.mayNotRun -> t("directions.advice.short.mayNotRun") to AdviceTone.Doubt
        else -> writer.reachWord(chip.reach)?.let { it.first to it.second } ?: (null to AdviceTone.Plain)
    }
    val route = chip.run.route ?: leg.lineName?.let { leg.route(it) }
    val shape = RoundedCornerShape(12.dp)
    val outline = leg.lineColor?.let { cssColor(routeHex(it)) } ?: MaterialTheme.colorScheme.primary
    Column(
        Modifier
            .width(CHIP_WIDTH)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
            .then(if (chip.planned) Modifier.border(2.dp, outline, shape) else Modifier)
            .clickable(enabled = enabled && !chip.planned, role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = chip.title
                selected = chip.planned
            }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.height(22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            route?.let { RouteBullet(it.shortName, it.color, it.textColor, Modifier.alpha(if (chip.isPast) 0.45f else 1f), shape = it.shape) }
            if (chip.run.realTime && !chip.isPast) RealtimeMark()
            chip.alert?.let { ServiceAlertBadge(it, Modifier.alpha(if (chip.isPast) 0.45f else 1f)) }
        }
        Text(
            chip.lead,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            textDecoration = if (chip.cancelled) TextDecoration.LineThrough else null,
            color = when {
                chip.isPast -> faint
                tone != AdviceTone.Plain -> adviceToneColor(tone)
                chip.arriving -> LiveGreen
                else -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
        )
        val foot = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
        when {
            word != null -> Text(word, style = foot, fontWeight = FontWeight.Medium, color = adviceToneColor(tone), maxLines = 1)
            chip.scheduled != null -> Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(chip.scheduled!!, style = foot, color = faint, textDecoration = TextDecoration.LineThrough, maxLines = 1)
                Text(
                    chip.clock,
                    style = foot,
                    color = if ((chip.delaySec ?: 0.0) > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                )
            }
            else -> Text(chip.clock, style = foot, color = if (chip.isPast) faint else muted, maxLines = 1)
        }
    }
}
