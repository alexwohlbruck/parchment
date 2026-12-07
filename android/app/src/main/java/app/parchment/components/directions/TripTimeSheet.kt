package app.parchment.components.directions

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.components.map.layers.rememberTranslate
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * The web's `WaypointTimePopover` for the whole trip: Leave after or Arrive by, a day and a time. Leave now clears it; Done
 * applies it, never earlier than now. [onApply] gets the leave-after and arrive-by instants, at most one of them set.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripTimeSheet(
    departureTime: String?,
    arriveBy: String?,
    onApply: (departureTime: String?, arriveBy: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberTranslate()
    val zone = ZoneId.systemDefault()
    val now = remember { ZonedDateTime.now(zone) }
    val start = (departureTime ?: arriveBy)?.let { runCatching { Instant.parse(it).atZone(zone) }.getOrNull() } ?: now
    var arriving by remember { mutableStateOf(arriveBy != null) }
    var day by remember { mutableStateOf(start.toLocalDate()) }
    var picking by remember { mutableStateOf(false) }
    val time = rememberTimePickerState(start.hour, start.minute, DateFormat.is24HourFormat(LocalContext.current))
    val today = now.toLocalDate()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(t("directions.waypointTime.when", emptyMap()), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "directions.waypointTime.leaveAfter", true to "directions.waypointTime.arriveBy").forEachIndexed { index, (value, key) ->
                    SegmentedButton(
                        selected = arriving == value,
                        onClick = { arriving = value },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        label = { Text(t(key, emptyMap()), maxLines = 1) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = day == today, onClick = { day = today }, label = { Text(t("directions.waypointTime.today", emptyMap())) })
                FilterChip(selected = day == today.plusDays(1), onClick = { day = today.plusDays(1) }, label = { Text(t("directions.waypointTime.tomorrow", emptyMap())) })
                val other = day != today && day != today.plusDays(1)
                FilterChip(
                    selected = other,
                    onClick = { picking = true },
                    label = { Text(if (other) DateTimeFormatter.ofPattern("d MMM").format(day) else t("directions.waypointTime.other", emptyMap())) },
                )
            }
            TimePicker(time, Modifier.align(Alignment.CenterHorizontally))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onApply(null, null) }) { Text(t("directions.waypointTime.now", emptyMap())) }
                Spacer(Modifier.weight(1f))
                Button(onClick = {
                    val chosen = ZonedDateTime.of(day, LocalTime.of(time.hour, time.minute), zone).let { if (it.isBefore(now)) now.withSecond(0).withNano(0) else it }
                    val iso = chosen.toInstant().toString()
                    if (arriving) onApply(null, iso) else onApply(iso, null)
                }) { Text(t("general.done", emptyMap())) }
            }
        }
    }

    if (picking) {
        val dates = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isBefore(today)
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    dates.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    picking = false
                }) { Text(t("general.done", emptyMap())) }
            },
        ) { DatePicker(dates) }
    }
}
