package app.parchment.components.guidance.transit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.lib.directions.Race
import app.parchment.lib.directions.RaceZoneKind
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.spareZones
import app.parchment.lib.guidance.raceSpareText
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.styles.LocalDarkTheme
import java.time.Instant
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MIN = 60_000.0
private const val LATEST = -5 * MIN
private const val EARLIEST = 10 * MIN
private val TICKS = listOf(10, 5, 0, -5).map { it * MIN }

/** Half the width over which one zone's colour blends into the next, as a share of the track. */
private const val BLEND = 0.04f

/** Where a spare time sits on the track: the earliest arrival at the left. */
private fun at(spareMs: Double) = ((EARLIEST - min(EARLIEST, max(LATEST, spareMs))) / (EARLIEST - LATEST)).toFloat()

/** The web's zone data colours, light then dark. */
private val ZONE_COLORS = mapOf(
    RaceZoneKind.Calm to (Color(0xFF2A9D8F) to Color(0xFF5CC8B8)),
    RaceZoneKind.Leave to (Color(0xFF3F9B5A) to Color(0xFF6FCF7F)),
    RaceZoneKind.Hurry to (Color(0xFFE0A100) to Color(0xFFF5C542)),
    RaceZoneKind.Run to (Color(0xFFE86A1C) to Color(0xFFFF8A3D)),
    RaceZoneKind.TooFar to (Color(0xFFD93B3B) to Color(0xFFFF5C5C)),
)

@Composable
private fun zoneColor(kind: RaceZoneKind): Color = ZONE_COLORS.getValue(kind).let { (light, dark) -> if (LocalDarkTheme.current) dark else light }

/**
 * The web's `ApproachRace`: when the rider reaches the stop, on a fixed timeline from 10 minutes early to 5 late around
 * the departure, over the zones of what that arrival would mean. Walking slower drags the marker later.
 */
@Composable
fun ApproachRace(race: Race, nowMs: Double, lineName: String?, use24Hour: Boolean, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val label = t(
        "directions.advice.race.label",
        mapOf(
            "walk" to (race.walkMs / MIN).roundToInt().toString(),
            "train" to max(0, floor((race.departAtMs - nowMs) / MIN).toInt()).toString(),
            "line" to lineName.orEmpty(),
        ),
    )
    val marker by animateFloatAsState(at(race.spareMs), tween(700), label = "race-marker")
    val zones = spareZones(race, nowMs).reversed().map { Triple(zoneColor(it.kind), at(it.toMs), at(it.fromMs)) }.filter { it.third > it.second }
    val stops = zones.flatMapIndexed { i, (color, left, right) ->
        val edge = min(BLEND, (right - left) / 2)
        listOf((if (i == 0) 0f else left + edge) to color, (if (i == zones.lastIndex) 1f else right - edge) to color)
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val tnum = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        Positioned(marker) { Text(raceSpareText(race, t), style = tnum.copy(fontWeight = FontWeight.Medium)) }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(18.dp), contentAlignment = Alignment.CenterStart) {
            val width = maxWidth
            if (stops.size >= 2) Box(Modifier.fillMaxWidth().height(6.dp).background(Brush.horizontalGradient(*stops.toTypedArray()), RoundedCornerShape(3.dp)))
            Box(Modifier.offset(x = width * at(0.0) - 1.dp).width(2.dp).height(14.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), RoundedCornerShape(1.dp)))
            Dot(width * marker)
        }
        Box(Modifier.fillMaxWidth().height(16.dp)) {
            TICKS.forEachIndexed { i, spare ->
                val anchor = when (i) {
                    0 -> 0f
                    TICKS.lastIndex -> 1f
                    else -> 0.5f
                }
                Positioned(at(spare), anchor) {
                    Text(
                        formatClock(Instant.ofEpochMilli((race.departAtMs - spare).toLong()), use24Hour),
                        style = if (spare == 0.0) tnum.copy(fontWeight = FontWeight.Medium) else tnum,
                        color = if (spare == 0.0) MaterialTheme.colorScheme.onSurface else muted,
                    )
                }
            }
        }
    }
}

@Composable
private fun Dot(x: Dp) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.offset(x = x - 10.dp).size(20.dp).background(colors.primary.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(14.dp).background(colors.primary, CircleShape).border(2.dp, Color.White, CircleShape))
    }
}

/** Lays [content] out at [fraction] of the width, [anchor] of its own width left of that point, kept inside the row. */
@Composable
private fun Positioned(fraction: Float, anchor: Float = fraction, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
        val placeable = measurables.first().measure(constraints.copy(minWidth = 0))
        val width = constraints.maxWidth
        val x = (width * fraction - placeable.width * anchor).roundToInt().coerceIn(0, max(0, width - placeable.width))
        layout(width, placeable.height) { placeable.place(x, 0) }
    }
}
