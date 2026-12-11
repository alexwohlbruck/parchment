package app.parchment.components.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.t
import app.parchment.lib.timeline.TimelineDays
import app.parchment.lib.timeline.TimelinePreset
import app.parchment.lib.timeline.TimelineRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** `TimelineRangeNav.vue`'s arrows and label: the label opens the calendar on the range's first day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineRangeBar(range: TimelineRange, onShift: (Int) -> Unit, onPickDay: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    var picking by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShift(-1) }) {
            Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = t("timeline.previous"))
        }
        TextButton(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
            Text(TimelineDays.rangeLabel(range), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        IconButton(onClick = { onShift(1) }) {
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = t("timeline.next"))
        }
    }
    if (picking) {
        val first = range.start.atZone(ZoneId.systemDefault()).toLocalDate()
        val state = rememberDatePickerState(initialSelectedDateMillis = first.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        LaunchedEffect(state.selectedDateMillis) {
            val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: return@LaunchedEffect
            if (picked != first) {
                picking = false
                onPickDay(picked)
            }
        }
        DatePickerDialog(onDismissRequest = { picking = false }, confirmButton = {}) {
            DatePicker(state, showModeToggle = false)
        }
    }
}

/** Today, This week and This month, none selected when the range matches none of them. */
@Composable
fun TimelinePresets(selected: TimelinePreset?, onSelect: (TimelinePreset) -> Unit, modifier: Modifier = Modifier) {
    val presets = TimelinePreset.entries
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth().padding(horizontal = 16.dp), space = SegmentedButtonDefaults.BorderWidth) {
        presets.forEachIndexed { index, preset ->
            SegmentedButton(
                selected = preset == selected,
                onClick = { onSelect(preset) },
                shape = SegmentedButtonDefaults.itemShape(index, presets.size),
                icon = {},
                label = { Text(t(preset.titleKey), maxLines = 1) },
            )
        }
    }
}

/** A title with an overflow menu beside it, clear of the sheet's own buttons. */
@Composable
fun TimelineTitleRow(title: String, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = app.parchment.components.sheet.SHEET_ACTIONS_INSET, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        trailing()
    }
}
