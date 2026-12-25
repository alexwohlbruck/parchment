package app.parchment.components.map.tools

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.isochrone.BAND_COUNTS
import app.parchment.lib.isochrone.CONTOUR_MINUTE_STEP
import app.parchment.lib.isochrone.MIN_CONTOUR_MINUTES
import app.parchment.lib.isochrone.maxMinutesForMode
import app.parchment.lib.measure.MeasureUnits
import app.parchment.stores.map.IsochroneError
import app.parchment.stores.map.IsochroneState
import app.parchment.stores.map.IsochroneStatus
import app.parchment.stores.map.IsochroneStore
import app.parchment.types.IsochroneMode
import java.util.Locale
import kotlin.math.roundToInt

private val MODES = listOf(
    IsochroneMode.Walk to (R.string.isochrone__modeWalk to R.drawable.ic_directions_walk),
    IsochroneMode.Bike to (R.string.isochrone__modeBike to R.drawable.ic_directions_bike),
    IsochroneMode.Car to (R.string.isochrone__modeCar to R.drawable.ic_directions_car),
    IsochroneMode.Transit to (R.string.isochrone__modeTransit to R.drawable.ic_train),
)
private const val GRID_COLUMNS = 3
private const val LOADING_ALPHA = 0.5f

/** Travel time's controls (`IsochroneTool.vue`): mode, direction, reach and rings, then the bands or what went wrong. */
@Composable
internal fun ColumnScope.IsochronePanel(iso: IsochroneState, store: IsochroneStore, units: MeasureUnits, locale: Locale) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segments(MODES.map { (mode, res) -> mode to res }, iso.mode, store::setMode) { (label, icon) ->
            Icon(painterResource(icon), contentDescription = stringResource(label), modifier = Modifier.size(18.dp))
        }
        Segments(listOf(false to R.string.isochrone__fromHere, true to R.string.isochrone__toHere), iso.arriveBy, store::setArriveBy) { label ->
            Text(stringResource(label), maxLines = 1)
        }
        Reach(iso, store)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.isochrone__bands), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Segments(BAND_COUNTS.map { it to it }, iso.bandCount, store::setBandCount, Modifier.width(168.dp)) { count ->
                val label = t(R.string.isochrone__bandsCount, mapOf("count" to count))
                Text(count.toString(), modifier = Modifier.semantics { contentDescription = label })
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp))
    Result(iso, store, units, locale)
}

@Composable
private fun <T, L> Segments(options: List<Pair<T, L>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), label: @Composable (L) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { index, (value, display) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { if (value != selected) onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
                label = { label(display) },
            )
        }
    }
}

@Composable
private fun Reach(iso: IsochroneState, store: IsochroneStore) {
    val view = LocalView.current
    val ceiling = maxMinutesForMode(iso.mode)
    var dragging by remember { mutableFloatStateOf(Float.NaN) }
    val shown = if (dragging.isNaN()) iso.maxMinutes else dragging.roundToInt()
    val minutes = t(R.string.isochrone__minutes, mapOf("count" to shown))
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.isochrone__reach), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(minutes, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
        }
        Slider(
            value = shown.toFloat(),
            onValueChange = { value ->
                val step = value.roundToInt()
                if (step != shown) view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                dragging = value
            },
            onValueChangeFinished = {
                if (!dragging.isNaN()) store.setMaxMinutes(dragging.roundToInt())
                dragging = Float.NaN
            },
            valueRange = MIN_CONTOUR_MINUTES.toFloat()..ceiling.toFloat(),
            steps = (ceiling - MIN_CONTOUR_MINUTES) / CONTOUR_MINUTE_STEP - 1,
            modifier = Modifier.semantics { stateDescription = minutes },
        )
    }
}

@Composable
private fun Result(iso: IsochroneState, store: IsochroneStore, units: MeasureUnits, locale: Locale) {
    when {
        iso.bands.isNotEmpty() -> Column(Modifier.alpha(if (iso.status == IsochroneStatus.Loading) LOADING_ALPHA else 1f)) {
            iso.bands.chunked(GRID_COLUMNS).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    row.forEach { band ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = band.opacity.toFloat()), RoundedCornerShape(3.dp)),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    t(R.string.isochrone__minutes, mapOf("count" to band.durationMinutes.roundToInt())),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            Text(
                                units.formatArea(band.reachableAreaSquareMeters, locale).orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            val stops = iso.meta?.reachableStops
            if (iso.mode == IsochroneMode.Transit && stops != null) Hint(t(R.string.isochrone__stopsReachable, mapOf("count" to stops)))
        }
        iso.status == IsochroneStatus.Error -> Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (iso.error == IsochroneError.Unreachable) R.string.isochrone__unreachable else R.string.isochrone__errorGeneric),
                style = MaterialTheme.typography.bodyMedium,
            )
            FilledTonalButton(onClick = store::retry, contentPadding = ButtonDefaults.ButtonWithIconContentPadding, modifier = Modifier.heightIn(min = 40.dp)) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.isochrone__retry))
            }
        }
        iso.status == IsochroneStatus.Loading -> Hint(stringResource(R.string.isochrone__loading))
        else -> Hint(stringResource(R.string.isochrone__empty))
    }
}
