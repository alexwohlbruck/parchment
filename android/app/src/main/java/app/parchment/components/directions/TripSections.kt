package app.parchment.components.directions

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.directions.byRank
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.directions.getTripTypeIcon
import app.parchment.lib.directions.groupByTripType
import app.parchment.lib.directions.tripType
import app.parchment.lib.directions.typeSegments
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.types.TripOption
import kotlinx.coroutines.delay

private const val ENTRANCE_MS = 400
private const val STAGGER_MS = 45L
private const val STAGGER_CAP = 8
private val ENTRANCE_EASING = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The web's `TripSections`: the trips in rank order, or with [grouped] and two or more types, under a muted band per type.
 * [row] draws a trip given whether a band already names its type. [planned] identifies the plan, so a fresh one replays the
 * entrance.
 */
fun LazyListScope.tripSections(
    trips: List<TripOption>,
    grouped: Boolean,
    planned: Any,
    row: @Composable (trip: TripOption, hideType: Boolean) -> Unit,
) {
    val groups = groupByTripType(trips, { it.rank }, { it.typeSegments() })
    val sectioned = grouped && groups.size >= 2
    val sections = if (sectioned) groups.map { it.key to it.trips } else listOf(null to byRank(trips) { it.rank })
    var position = 0
    sections.forEachIndexed { sectionIndex, (key, members) ->
        if (key != null) item(key = "band-$key") { Box(Modifier.animateItem()) { TypeBand(key, members.first(), first = sectionIndex == 0) } }
        members.forEachIndexed { index, trip ->
            val order = position++
            item(key = "trip-${trip.id}") {
                Box(Modifier.animateItem().tripEntrance(planned, order)) {
                    row(trip, sectioned)
                    if (index < members.lastIndex) HorizontalDivider(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp), thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun TypeBand(key: String, lead: TripOption, first: Boolean) {
    val t = rememberTranslate()
    val segments = lead.typeSegments()
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)) {
        if (!first) HorizontalDivider(thickness = 0.5.dp)
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LucideIcon(getTripTypeIcon(segments), 12.dp, tint = cssColor(getTravelModeColor(tripType(segments).iconMode)))
            Text(t("directions.tripTypes.$key", emptyMap()), fontSize = 12.sp, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Rows fade and lift 10 dp in, each a little after the one above; with animations off, a plain fade. */
@Composable
private fun Modifier.tripEntrance(planned: Any, order: Int): Modifier {
    val reduced = rememberReduceMotion()
    val progress = remember(planned) { Animatable(0f) }
    LaunchedEffect(planned) {
        if (!reduced) delay(minOf(order, STAGGER_CAP) * STAGGER_MS)
        progress.animateTo(1f, tween(ENTRANCE_MS, easing = ENTRANCE_EASING))
    }
    return graphicsLayer {
        alpha = progress.value
        if (!reduced) translationY = (1 - progress.value) * 10.dp.toPx()
    }
}
