package app.parchment.components.search

import android.text.format.DateFormat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.lib.search.HoursFilter
import app.parchment.lib.search.HoursMode
import app.parchment.lib.search.HoursPreview
import app.parchment.lib.search.parseHoursFilter
import app.parchment.lib.search.roundToStep
import app.parchment.lib.search.serializeHoursFilter
import app.parchment.lib.search.weekdayLabel
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * The hours filter, like the web's `HoursFilter`: Open now, Open at or Open until, a day and a time for the last two, and a live
 * count of what the dialled filter would keep. Swiping it away discards the draft.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoursSheet(
    current: String?,
    preview: (String) -> HoursPreview,
    onApply: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val t = rememberTranslate()
    val now = remember { ZonedDateTime.now() }
    val today = now.dayOfWeek.value % 7
    val saved = parseHoursFilter(current) as? HoursFilter.Timed
    var mode by remember { mutableStateOf(parseHoursFilter(current)?.hoursMode ?: HoursMode.Now) }
    var day by remember { mutableStateOf(saved?.day?.takeIf { it != today }) }
    val start = saved?.time?.let(::roundToStep) ?: "%02d:00".format((now.hour + 1) % 24)
    val time = rememberTimePickerState(
        initialHour = start.substringBefore(':').toInt(),
        initialMinute = start.substringAfter(':').toInt(),
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    val dialled = roundToStep("%02d:%02d".format(time.hour, time.minute))
    val draft = serializeHoursFilter(if (mode == HoursMode.Now) HoursFilter.Now else HoursFilter.Timed(mode, dialled, day))
    // "Today" at a time already gone means the next time the clock reads it.
    val tomorrow = mode == HoursMode.At && day == null && LocalTime.parse(dialled) < now.toLocalTime().withSecond(0).withNano(0)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                HoursMode.entries.forEachIndexed { index, entry ->
                    SegmentedButton(
                        selected = mode == entry,
                        onClick = { mode = entry },
                        shape = SegmentedButtonDefaults.itemShape(index, HoursMode.entries.size),
                        label = { Text(t("search.hours.modes.${entry.id}", emptyMap()), maxLines = 1) },
                    )
                }
            }
            if (mode != HoursMode.Now) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = today + if (tomorrow) 1 else 0
                    (0 until 7).forEach { offset ->
                        val weekday = (first + offset) % 7
                        val value = if (offset == 0) null else weekday
                        FilterChip(
                            selected = day == value,
                            onClick = { day = value },
                            label = {
                                Text(if (offset == 0) t(if (tomorrow) "search.hours.tomorrow" else "search.hours.today", emptyMap()) else weekdayLabel(weekday))
                            },
                        )
                    }
                }
                TimeInput(time, Modifier.align(Alignment.CenterHorizontally))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (matches, unlisted) = preview(draft)
                Text(
                    listOfNotNull(
                        if (matches > 0) t("search.hours.preview.open", mapOf("count" to matches.toString())) else t("search.hours.preview.none", emptyMap()),
                        unlisted.takeIf { it > 0 }?.let { t("search.hours.preview.noHours", mapOf("count" to it.toString())) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (current != null) TextButton(onClick = { onApply(null) }) { Text(t("search.hours.clear", emptyMap())) }
                Button(onClick = { onApply(draft) }) { Text(t("search.hours.apply", emptyMap())) }
            }
        }
    }
}
