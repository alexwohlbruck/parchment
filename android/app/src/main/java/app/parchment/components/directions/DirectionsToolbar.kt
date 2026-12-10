package app.parchment.components.directions

import androidx.compose.foundation.layout.FlowRow
import android.text.format.DateFormat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.TRIP_SORTS
import app.parchment.lib.directions.formatClock
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.directions.TripView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val CONTROL_HEIGHT = 32.dp
/** Room each side of a 32 dp icon button, so neighbouring 48 dp touch targets don't overlap. */
private val ICON_TARGET_INSET = 4.dp
private val CONTROL_PADDING = PaddingValues(horizontal = 12.dp)

/** The row under the stops, like the web's: When, then Sort, View, Route preferences and Refresh at the far end, at the compact size. */
@Composable
fun DirectionsToolbar(
    departureTime: String?,
    arriveBy: String?,
    sort: String,
    view: TripView,
    grouped: Boolean,
    canRefresh: Boolean,
    refreshing: Boolean,
    onWhen: () -> Unit,
    onSort: (String) -> Unit,
    onView: (TripView) -> Unit,
    onGrouped: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onPreferences: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    // Wraps onto a second line when large text no longer fits one.
    FlowRow(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val set = departureTime != null || arriveBy != null
        OutlinedButton(
            onClick = onWhen,
            modifier = Modifier.height(CONTROL_HEIGHT),
            contentPadding = CONTROL_PADDING,
            colors = if (set) ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary) else ButtonDefaults.outlinedButtonColors(),
            border = if (set) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else ButtonDefaults.outlinedButtonBorder(),
        ) {
            LucideIcon("Clock", 16.dp)
            Spacer(Modifier.width(6.dp))
            Text(whenLabel(departureTime, arriveBy), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        SortSelect(sort, onSort)
        ViewMenu(view, grouped, onView, onGrouped)
        val preferences = t("directions.preferences.title", emptyMap())
        OutlinedIconButton(onClick = onPreferences, modifier = Modifier.padding(horizontal = ICON_TARGET_INSET).size(CONTROL_HEIGHT).semantics { contentDescription = preferences }) {
            LucideIcon("SlidersHorizontal", 16.dp)
        }
        if (canRefresh) {
            val spin by rememberInfiniteTransition(label = "refresh").animateFloat(
                0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "spin",
            )
            val label = t("directions.refresh", emptyMap())
            OutlinedIconButton(
                onClick = onRefresh,
                enabled = !refreshing,
                modifier = Modifier.padding(horizontal = ICON_TARGET_INSET).size(CONTROL_HEIGHT).semantics { contentDescription = label },
            ) {
                Box(Modifier.rotate(if (refreshing) spin else 0f)) { LucideIcon("RefreshCw", 16.dp) }
            }
        }
    }
}

/** "Now", "Leave 9:00 AM" or "Arrive by Dec 8, 9:00 AM": the time alone today, with the day otherwise. */
@Composable
private fun whenLabel(departureTime: String?, arriveBy: String?): String {
    val t = rememberTranslate()
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val iso = departureTime ?: arriveBy ?: return t("directions.waypointTime.nowShort", emptyMap())
    val instant = runCatching { Instant.parse(iso) }.getOrNull() ?: return t("directions.waypointTime.nowShort", emptyMap())
    val zone = ZoneId.systemDefault()
    val clock = formatClock(instant, use24Hour)
    val day = instant.atZone(zone).toLocalDate()
    val time = if (day == LocalDate.now(zone)) clock else "${DateTimeFormatter.ofPattern("MMM d").format(day)}, $clock"
    return t(if (departureTime != null) "directions.waypointTime.leaveAtTime" else "directions.waypointTime.arriveByTime", mapOf("time" to time))
}

/** The web's `TripSortSelect`: the current sort, and a menu of every sort. */
@Composable
private fun SortSelect(sort: String, onSort: (String) -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.height(CONTROL_HEIGHT), contentPadding = CONTROL_PADDING) {
            Text(t("directions.sort.$sort", emptyMap()), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TRIP_SORTS.forEach { value ->
                DropdownMenuItem(
                    text = { Text(t("directions.sort.$value", emptyMap())) },
                    trailingIcon = { if (value == sort) Icon(painterResource(R.drawable.ic_check), contentDescription = null) },
                    onClick = {
                        open = false
                        onSort(value)
                    },
                )
            }
        }
    }
}

/** Timeline or List as a radio pair, then Group by trip type. */
@Composable
private fun ViewMenu(view: TripView, grouped: Boolean, onView: (TripView) -> Unit, onGrouped: (Boolean) -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    val title = t("directions.view.title", emptyMap())
    Box {
        OutlinedIconButton(onClick = { open = true }, modifier = Modifier.padding(horizontal = ICON_TARGET_INSET).size(CONTROL_HEIGHT).semantics { contentDescription = title }) {
            LucideIcon(if (view == TripView.Timeline) "ChartGantt" else "List", 16.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TripView.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(t("directions.view.${option.id}", emptyMap())) },
                    leadingIcon = { RadioButton(selected = option == view, onClick = null) },
                    onClick = {
                        open = false
                        onView(option)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("directions.view.group", emptyMap())) },
                leadingIcon = { Checkbox(checked = grouped, onCheckedChange = null) },
                onClick = { onGrouped(!grouped) },
            )
        }
    }
}
